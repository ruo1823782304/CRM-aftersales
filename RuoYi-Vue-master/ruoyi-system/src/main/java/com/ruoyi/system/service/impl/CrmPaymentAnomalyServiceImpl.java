package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.domain.CrmPaymentAnomaly;
import com.ruoyi.system.mapper.CrmPaymentAnomalyMapper;
import com.ruoyi.system.mapper.CrmPaymentMapper;
import com.ruoyi.system.service.ICrmPaymentAnomalyService;
import com.ruoyi.system.service.ICrmPaymentService;

/**
 * 回款异常Service业务层处理
 */
@Service
public class CrmPaymentAnomalyServiceImpl implements ICrmPaymentAnomalyService
{
    @Autowired
    private CrmPaymentAnomalyMapper anomalyMapper;

    @Autowired
    private CrmPaymentMapper paymentMapper;

    @Autowired
    private ICrmPaymentService paymentService;

    @Override
    public List<CrmPaymentAnomaly> selectAnomalyList(CrmPaymentAnomaly query)
    {
        return anomalyMapper.selectAnomalyList(query);
    }

    @Override
    public CrmPaymentAnomaly selectAnomalyById(Long id)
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
    public int submitProgress(CrmPaymentAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getProgress().trim();
        CrmPaymentAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setProgress(appendHistory(existing != null ? existing.getProgress() : null, entry));
        anomaly.setStatus("已提交");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int submitNote(CrmPaymentAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getLeaderNote().trim();
        CrmPaymentAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setLeaderNote(appendHistory(existing != null ? existing.getLeaderNote() : null, entry));
        anomaly.setStatus("已批注");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmPaymentAnomaly existing = anomalyMapper.selectAnomalyById(id);
        if (existing == null) return 0;
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();
        CrmPaymentAnomaly upd = new CrmPaymentAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    /**
     * 定时任务：每天凌晨 1:25 自动扫描回款记录，为满足异常条件且无活跃异常记录的回款创建异常记录。
     * 异常条件：focus='已超期' 或 距到期<7天 或 变更次数>=3。
     */
    @Override
    @Scheduled(cron = "0 25 1 * * ?")
    public void generateAnomalies()
    {
        // 1. 清理孤儿异常记录（回款已被删除但异常记录残留）
        anomalyMapper.deleteOrphaned();

        // 2. 刷新所有回款 focus，确保查询条件基于最新值
        paymentService.refreshFocusAll();

        // 3. 查询并生成（C-4：生成时按字段自动判定异常类别/明细，用户后续仍可手动改）
        List<CrmPayment> payments = paymentMapper.selectAnomalyPayments();
        List<CrmPaymentAnomaly> toInsert = new ArrayList<>();
        for (CrmPayment pay : payments) {
            String[] cls = classifyPayment(pay);
            CrmPaymentAnomaly existing = anomalyMapper.selectActiveByPaymentId(pay.getId());
            if (existing == null) {
                CrmPaymentAnomaly a = new CrmPaymentAnomaly();
                a.setPaymentId(pay.getId());
                if (cls != null) { a.setAnomalyCategory(cls[0]); a.setAnomalyDetail(cls[1]); }
                toInsert.add(a);
            } else if (cls != null && "待提交".equals(existing.getStatus())
                    && (existing.getAnomalyCategory() == null || existing.getAnomalyCategory().isEmpty())) {
                CrmPaymentAnomaly upd = new CrmPaymentAnomaly();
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
     * C-4：按回款现有字段自动判定异常「类别 + 明细」。优先级 一类 &gt; 二类 &gt; 三类。
     * 触发条件（见 paymentAnomalyConditions）：已超期 / 距到期&lt;7天 / 变更次数&gt;=3。
     */
    private String[] classifyPayment(CrmPayment pay)
    {
        if ("已超期".equals(pay.getFocus())) {
            return new String[]{"一类", "已超期且未回款"};
        }
        if (pay.getChangeCount() != null && pay.getChangeCount() >= 3) {
            return new String[]{"一类", "变更次数≥3次"};
        }
        if (pay.getPaymentDueDate() != null) {
            LocalDate due = pay.getPaymentDueDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            if (ChronoUnit.DAYS.between(LocalDate.now(), due) < 7) {
                return new String[]{"二类", "到期前一周且需要变更回款"};
            }
        }
        return null;
    }
}
