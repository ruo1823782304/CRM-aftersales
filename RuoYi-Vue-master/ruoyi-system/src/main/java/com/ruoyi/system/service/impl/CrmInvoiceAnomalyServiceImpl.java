package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.domain.CrmInvoiceAnomaly;
import com.ruoyi.system.mapper.CrmInvoiceAnomalyMapper;
import com.ruoyi.system.mapper.CrmInvoiceMapper;
import com.ruoyi.system.service.ICrmInvoiceAnomalyService;
import com.ruoyi.system.service.ICrmInvoiceService;

/**
 * 开票异常Service业务层处理
 */
@Service
public class CrmInvoiceAnomalyServiceImpl implements ICrmInvoiceAnomalyService
{
    @Autowired
    private CrmInvoiceAnomalyMapper anomalyMapper;

    @Autowired
    private CrmInvoiceMapper invoiceMapper;

    @Autowired
    private ICrmInvoiceService invoiceService;

    @Override
    public List<CrmInvoiceAnomaly> selectAnomalyList(CrmInvoiceAnomaly query)
    {
        return anomalyMapper.selectAnomalyList(query);
    }

    @Override
    public CrmInvoiceAnomaly selectAnomalyById(Long id)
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
    public int submitProgress(CrmInvoiceAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getProgress().trim();
        CrmInvoiceAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setProgress(appendHistory(existing != null ? existing.getProgress() : null, entry));
        anomaly.setStatus("已提交");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int submitNote(CrmInvoiceAnomaly anomaly)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getLeaderNote().trim();
        CrmInvoiceAnomaly existing = anomalyMapper.selectAnomalyById(anomaly.getId());
        anomaly.setLeaderNote(appendHistory(existing != null ? existing.getLeaderNote() : null, entry));
        anomaly.setStatus("已批注");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int conclude(Long id)
    {
        CrmInvoiceAnomaly anomaly = anomalyMapper.selectAnomalyById(id);
        if (anomaly == null) {
            return 0;
        }
        CrmInvoiceAnomaly upd = new CrmInvoiceAnomaly();
        upd.setId(id);
        upd.setStatus("已办结");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmInvoiceAnomaly existing = anomalyMapper.selectAnomalyById(id);
        if (existing == null) return 0;
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();
        CrmInvoiceAnomaly upd = new CrmInvoiceAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    /**
     * 定时任务：每天凌晨 1:15 自动扫描发票，为满足异常条件且无活跃异常记录的发票创建异常记录。
     * 异常条件：focus='已超期' 或 距到期<7天 或 变更次数>=3。
     */
    @Override
    @Scheduled(cron = "0 15 1 * * ?")
    public void generateAnomalies()
    {
        // 1. 清理孤儿异常记录（发票已被删除但异常记录残留）
        anomalyMapper.deleteOrphaned();

        // 2. 刷新所有发票 focus，确保查询条件基于最新值
        invoiceService.refreshFocusAll();

        // 3. 查询并生成
        List<CrmInvoice> invoices = invoiceMapper.selectAnomalyInvoices();
        List<CrmInvoiceAnomaly> toInsert = new ArrayList<>();
        for (CrmInvoice inv : invoices) {
            CrmInvoiceAnomaly existing = anomalyMapper.selectActiveByInvoiceId(inv.getId());
            if (existing == null) {
                CrmInvoiceAnomaly a = new CrmInvoiceAnomaly();
                a.setInvoiceId(inv.getId());
                toInsert.add(a);
            }
        }
        if (!toInsert.isEmpty()) {
            anomalyMapper.batchInsert(toInsert);
        }
    }
}
