package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.domain.CrmPatchAnomaly;
import com.ruoyi.system.mapper.CrmPatchAnomalyMapper;
import com.ruoyi.system.service.ICrmPatchAnomalyService;

/**
 * 补丁异常Service业务层处理
 */
@Service
public class CrmPatchAnomalyServiceImpl implements ICrmPatchAnomalyService
{
    @Autowired
    private CrmPatchAnomalyMapper anomalyMapper;

    @Override
    public List<CrmPatchAnomaly> selectAnomalyList(CrmPatchAnomaly query)
    {
        return anomalyMapper.selectAnomalyList(query);
    }

    @Override
    public CrmPatchAnomaly selectAnomalyById(Long id)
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

    @Override
    public int submitProgress(CrmPatchAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getProgress().trim();
        CrmPatchAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setProgress(appendHistory(existing != null ? existing.getProgress() : null, entry));
        anomaly.setStatus("已提交");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int submitNote(CrmPatchAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getLeaderNote().trim();
        CrmPatchAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setLeaderNote(appendHistory(existing != null ? existing.getLeaderNote() : null, entry));
        anomaly.setStatus("已批注");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmPatchAnomaly existing = anomalyMapper.selectAnomalyById(id);
        if (existing == null) return 0;
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();
        CrmPatchAnomaly upd = new CrmPatchAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    /**
     * 定时任务：每天凌晨 1:15 自动扫描补丁，为满足异常条件且无活跃异常记录的补丁创建异常记录。
     *
     * 异常条件：
     * 1. 建议更新时间已过但未更新（一级）
     * 2. 已推送但接收人未确认（二级）
     */
    @Override
    @Scheduled(cron = "0 0 9 * * MON", zone = "Asia/Shanghai")
    public synchronized void generateAnomalies()
    {
        // 1. 清理孤儿异常记录（补丁已被删除但异常记录残留）
        anomalyMapper.deleteOrphaned();

        // 2. 查询满足异常条件的补丁并生成（C-4：生成时自动判定类别/明细，术语统一为一类/二类，用户仍可手动改）
        List<CrmPatch> patches = anomalyMapper.selectAnomalyPatches();
        List<CrmPatchAnomaly> toInsert = new ArrayList<>();
        for (CrmPatch p : patches) {
            String[] cls = classifyPatch(p);
            CrmPatchAnomaly existing = anomalyMapper.selectActiveByPatchId(p.getId());
            if (existing == null) {
                CrmPatchAnomaly a = new CrmPatchAnomaly();
                a.setPatchId(p.getId());
                if (cls != null) { a.setAnomalyCategory(cls[0]); a.setAnomalyDetail(cls[1]); }
                toInsert.add(a);
            } else if (cls != null && "待提交".equals(existing.getStatus())
                    && (existing.getAnomalyCategory() == null || existing.getAnomalyCategory().isEmpty())) {
                CrmPatchAnomaly upd = new CrmPatchAnomaly();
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
     * C-4：按补丁现有字段自动判定异常「类别 + 明细」（术语统一为一类/二类）。
     * 一类=建议更新时间已过但补丁仍未推送；二类=已推送但接收人未确认。两条件互斥。
     */
    private String[] classifyPatch(CrmPatch p)
    {
        if (p.getSuggestUpdateTime() != null && (p.getPushStatusLabel() == null || CrmPatch.NOT_PUSHED.equals(p.getPushStatusLabel()))) {
            LocalDate suggest = p.getSuggestUpdateTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            if (suggest.isBefore(LocalDate.now())) {
                return new String[]{"一类", "建议更新日期截止前仍未推送补丁"};
            }
        }
        if (CrmPatch.PUSHED.equals(p.getPushStatusLabel()) && !"是".equals(p.getReceiverConfirmed())) {
            return new String[]{"二类", "补丁推送但未跟客户二次确认"};
        }
        return null;
    }
}
