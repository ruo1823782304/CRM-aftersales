package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmContractAnomaly;
import com.ruoyi.system.mapper.CrmContractAnomalyMapper;
import com.ruoyi.system.mapper.CrmContractMapper;
import com.ruoyi.system.service.ICrmContractAnomalyService;

/**
 * 新签异常Service业务层处理
 */
@Service
public class CrmContractAnomalyServiceImpl implements ICrmContractAnomalyService
{
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");
    @Autowired
    private CrmContractAnomalyMapper anomalyMapper;

    @Autowired
    private CrmContractMapper contractMapper;

    @Override
    public List<CrmContractAnomaly> selectAnomalyList(CrmContractAnomaly query)
    {
        return anomalyMapper.selectAnomalyList(query);
    }

    @Override
    public CrmContractAnomaly selectAnomalyById(Long id)
    {
        return anomalyMapper.selectAnomalyById(id);
    }

    private String nowStr() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
    }

    private String appendHistory(String existing, String newEntry) {
        if (existing != null && !existing.isEmpty()) {
            return newEntry + "\n" + existing;
        }
        return newEntry;
    }

    /**
     * 下属提交进度：填写异常类别、异常明细、目前进度，状态变为已提交。
     * 进度追加到历史记录中（带时间戳和用户名）。
     */
    @Override
    public int submitProgress(CrmContractAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getProgress().trim();
        CrmContractAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setProgress(appendHistory(existing != null ? existing.getProgress() : null, entry));
        anomaly.setStatus("已提交");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        int rows = anomalyMapper.updateAnomaly(anomaly);

        // C-3：已超期异常填写的「是否签署预售/预售到期时间」写回关联合同（这两个字段属合同，异常表不持久化）
        if ((anomaly.getPresaleSigned() != null || anomaly.getPresaleExpireDate() != null)
                && existing != null && existing.getContractId() != null) {
            CrmContract cc = new CrmContract();
            cc.setId(existing.getContractId());
            if (anomaly.getPresaleSigned() != null) cc.setPresaleSigned(anomaly.getPresaleSigned());
            if (anomaly.getPresaleExpireDate() != null) cc.setPresaleExpireDate(anomaly.getPresaleExpireDate());
            contractMapper.updateCrmContract(cc);
        }
        return rows;
    }

    /**
     * 领导提交批注，追加到历史记录中（带时间戳和用户名），状态变为已批注
     */
    @Override
    public int submitNote(CrmContractAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getLeaderNote().trim();
        CrmContractAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setLeaderNote(appendHistory(existing != null ? existing.getLeaderNote() : null, entry));
        anomaly.setStatus("已批注");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    /**
     * 领导下发：追加批注，状态回到待提交，用户继续处理
     */
    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmContractAnomaly existing = anomalyMapper.selectAnomalyById(id);
        if (existing == null) {
            return 0;
        }
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();

        CrmContractAnomaly upd = new CrmContractAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    /**
     * 领导确认特殊异常（C-2 选项 b）：
     * 1. 关联合同的「特殊异常确认」置为「已确认」——供 C-5 在触发条件中豁免「不能签署」原因；
     * 2. 据豁免后的最新数据重新分类本异常：
     *    - 若该合同已无其余触发原因，异常会被列表的实时过滤自动隐藏（无需收口）；
     *    - 若仍有其他原因（如已超期），异常改归该原因继续展示、继续处理。
     * 不改 status，避免误隐藏仍真实存在的其他异常。
     */
    @Override
    public int confirmSpecial(Long anomalyId)
    {
        CrmContractAnomaly existing = anomalyMapper.selectAnomalyById(anomalyId);
        if (existing == null || existing.getContractId() == null) {
            return 0;
        }
        // 1. 合同「特殊异常确认」置已确认（仅更新该字段，复用通用 update mapper）
        CrmContract cc = new CrmContract();
        cc.setId(existing.getContractId());
        cc.setSpecialAnomalyConfirm("已确认");
        contractMapper.updateCrmContract(cc);

        // 2. 按豁免后的合同数据重新分类，并在批注历史里留痕
        CrmContract fresh = contractMapper.selectCrmContractById(existing.getContractId());
        String[] cls = fresh != null ? classifyContract(fresh) : null;
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：已确认特殊异常，豁免「不能签署」原因";
        CrmContractAnomaly upd = new CrmContractAnomaly();
        upd.setId(anomalyId);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        if (cls != null) { upd.setAnomalyCategory(cls[0]); upd.setAnomalyDetail(cls[1]); }
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    @Scheduled(cron = "0 0 9 * * MON", zone = "Asia/Shanghai")
    public void generateAnomaliesWeekly()
    {
        generateAnomalies();
        LoggerFactory.getLogger(CrmContractAnomalyServiceImpl.class).info("周一新签异常生成完成");
    }

    /**
     * 扫描合同，为满足异常条件且无活跃异常记录的合同创建异常记录。
     *
     * 执行步骤：
     * 1. 删除孤儿异常记录（关联合同已被删除）
     * 2. 反向清理：删除"未填写空壳"且关联合同已不再满足触发条件的异常
     * 3. 查询满足异常条件的合同并为其创建新异常记录（若不存在活跃记录）
     */
    @Override
    public synchronized void generateAnomalies()
    {
        // 1. 清理孤儿异常记录（合同已被删除但异常记录残留）
        anomalyMapper.deleteOrphaned();

        // 2. 反向清理：合同已不再满足触发条件且异常仍是空壳（未填写）的，自动删除
        anomalyMapper.deleteStaleShells();

        // 3. 查询并生成（C-4：生成时按字段自动判定异常类别/明细，用户后续仍可手动改）
        List<CrmContract> contracts = contractMapper.selectAnomalyContracts();
        List<CrmContractAnomaly> toInsert = new ArrayList<>();
        for (CrmContract c : contracts) {
            String[] cls = classifyContract(c);
            CrmContractAnomaly existing = anomalyMapper.selectActiveByContractId(c.getId());
            if (existing == null) {
                CrmContractAnomaly a = new CrmContractAnomaly();
                a.setContractId(c.getId());
                if (cls != null) { a.setAnomalyCategory(cls[0]); a.setAnomalyDetail(cls[1]); }
                toInsert.add(a);
            } else if (cls != null && ("预计/实际签署金额低于预测维护金额".equals(existing.getAnomalyDetail())
                    || "预计/实际签署金额低于预测金额".equals(existing.getAnomalyDetail())
                    || ("待提交".equals(existing.getStatus())
                    && (existing.getAnomalyCategory() == null || existing.getAnomalyCategory().isEmpty()
                        || (Set.of("已超期但未超过2个月", "超期2个月未签署").contains(cls[1])
                            && ("已超期但未超过2个月".equals(existing.getAnomalyDetail())
                                || "超期2个月未签署".equals(existing.getAnomalyDetail()))
                            && !cls[1].equals(existing.getAnomalyDetail())))))) {
                // 替换已移除的金额分类、补齐空壳分类并更新待提交超期分档，保留状态、进度和批注。
                CrmContractAnomaly upd = new CrmContractAnomaly();
                upd.setId(existing.getId());
                upd.setAnomalyCategory(cls[0]);
                upd.setAnomalyDetail(cls[1]);
                anomalyMapper.updateAnomaly(upd);
            }
        }
        if (!toInsert.isEmpty()) {
            anomalyMapper.batchInsert(toInsert);
        }
    }

    /**
     * C-4：按合同现有字段自动判定异常「类别 + 明细」。优先级 一类 &gt; 二类 &gt; 三类，命中即返回。
     * 取值对齐前端 ANOMALY_DETAIL_MAP。「不能签署」在已确认特殊异常时豁免（与 C-5 触发条件一致）。
     * 返回 {类别, 明细}；理论上进入异常列表的合同至少命中一条。
     */
    private String[] classifyContract(CrmContract c)
    {
        LocalDate today = LocalDate.now(CRM_ZONE);
        boolean confirmed = "已确认".equals(c.getSpecialAnomalyConfirm());

        // 1. 预售已到期 → 一类
        if (c.getPresaleExpireDate() != null) {
            LocalDate exp = Instant.ofEpochMilli(c.getPresaleExpireDate().getTime()).atZone(CRM_ZONE).toLocalDate();
            if (exp.isBefore(today)) return new String[]{"一类", "预售已到期"};
        }
        // 2. 不能应签尽签 → 一类（确认特殊异常后豁免）
        if (!confirmed && "否".equals(c.getCanSign())) {
            return new String[]{"一类", "不能应签尽签"};
        }
        // 3. 已超期分级：已签预售→三类；超期>2个月→一类；否则→二类
        if ("已超期".equals(c.getFocus()) && c.getMaintainStart() != null) {
            if ("是".equals(c.getPresaleSigned())) {
                return new String[]{"三类", "已超期但客户流程较长已签署预售"};
            }
            LocalDate start = Instant.ofEpochMilli(c.getMaintainStart().getTime()).atZone(CRM_ZONE).toLocalDate();
            long overdue = ChronoUnit.DAYS.between(start, today);
            if (overdue > 60) return new String[]{"一类", "超期2个月未签署"};
            return new String[]{"二类", "已超期但未超过2个月"};
        }
        // 4. 各档维护任务未按期跟进 → 三类
        return new String[]{"三类", "没有按照90/60/30/0的期限跟进新签任务"};
    }
}
