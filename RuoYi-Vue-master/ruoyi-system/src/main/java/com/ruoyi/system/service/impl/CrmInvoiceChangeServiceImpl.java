package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.domain.CrmInvoiceChange;
import com.ruoyi.system.mapper.CrmInvoiceChangeMapper;
import com.ruoyi.system.mapper.CrmInvoiceMapper;
import com.ruoyi.system.service.ICrmInvoiceChangeService;

@Service
public class CrmInvoiceChangeServiceImpl implements ICrmInvoiceChangeService
{
    @Autowired
    private CrmInvoiceChangeMapper changeMapper;

    @Autowired
    private CrmInvoiceMapper invoiceMapper;

    @Override
    public List<CrmInvoiceChange> selectChangeList(CrmInvoiceChange query)
    {
        return changeMapper.selectChangeList(query);
    }

    @Override
    public CrmInvoiceChange selectChangeById(Long id)
    {
        return changeMapper.selectChangeById(id);
    }

    private String nowStr()
    {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
    }

    private String appendHistory(String existing, String newEntry)
    {
        if (existing != null && !existing.isEmpty())
        {
            return newEntry + "\n" + existing;
        }
        return newEntry;
    }

    @Override
    public int submitChange(CrmInvoiceChange change)
    {
        CrmInvoiceChange existing = changeMapper.selectChangeById(change.getId());
        if (existing == null) return 0;

        // 自动计算累计变更时间
        if (change.getChangedTime() != null && existing.getFirstInvoiceTime() != null)
        {
            LocalDate first = existing.getFirstInvoiceTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            LocalDate changed = change.getChangedTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            long days = ChronoUnit.DAYS.between(first, changed);
            change.setCumulativeChangeTime(days + "天");
        }

        change.setStatus("已提交");
        return changeMapper.updateChange(change);
    }

    @Override
    public int approveAndConclude(Long id, String approvalResult)
    {
        CrmInvoiceChange existing = changeMapper.selectChangeById(id);
        if (existing == null) return 0;

        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + approvalResult.trim();

        CrmInvoiceChange upd = new CrmInvoiceChange();
        upd.setId(id);
        upd.setApprovalResult(appendHistory(existing.getApprovalResult(), entry));
        upd.setApprovalTime(new Date());
        upd.setStatus("已办结");
        return changeMapper.updateChange(upd);
    }

    @Override
    public int approveAndDispatch(Long id, String approvalResult)
    {
        CrmInvoiceChange existing = changeMapper.selectChangeById(id);
        if (existing == null) return 0;

        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + approvalResult.trim();

        CrmInvoiceChange upd = new CrmInvoiceChange();
        upd.setId(id);
        upd.setApprovalResult(appendHistory(existing.getApprovalResult(), entry));
        upd.setApprovalTime(new Date());
        upd.setStatus("待提交");
        return changeMapper.updateChange(upd);
    }

    @Override
    @Scheduled(cron = "0 20 1 * * ?")
    public void generateChanges()
    {
        changeMapper.deleteOrphaned();

        List<CrmInvoice> invoices = invoiceMapper.selectChangeInvoices();
        List<CrmInvoiceChange> toInsert = new ArrayList<>();
        for (CrmInvoice inv : invoices)
        {
            CrmInvoiceChange active = changeMapper.selectActiveByInvoiceId(inv.getId());
            if (active == null)
            {
                CrmInvoiceChange c = new CrmInvoiceChange();
                c.setInvoiceId(inv.getId());
                c.setChangeRound(inv.getPaymentRound());
                c.setChangeAmount(inv.getAmount());
                c.setChangeCount(inv.getChangeCount());
                c.setFirstInvoiceTime(inv.getFirstInvoiceTime());
                c.setCurrentTime(inv.getInvoiceDueDate());
                toInsert.add(c);
            }
        }
        if (!toInsert.isEmpty())
        {
            changeMapper.batchInsert(toInsert);
        }
    }
}
