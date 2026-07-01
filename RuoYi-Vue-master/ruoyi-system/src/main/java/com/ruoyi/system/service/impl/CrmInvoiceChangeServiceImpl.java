package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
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

        change.setStatus("待审批");
        return changeMapper.updateChange(change);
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
        upd.setStatus("已完结");
        return changeMapper.updateChange(upd);
    }

    @Override
    public int triggerChange(Long invoiceId)
    {
        if (invoiceId == null) return 0;
        // 一笔同时只有一条未完结变更：已有则不新建
        if (changeMapper.selectOpenByInvoiceId(invoiceId) != null) return 0;
        CrmInvoice inv = invoiceMapper.selectCrmInvoiceById(invoiceId);
        if (inv == null) return 0;

        Integer maxCnt = changeMapper.selectMaxChangeCount(invoiceId);
        CrmInvoiceChange last = changeMapper.selectLatestByInvoiceId(invoiceId);

        CrmInvoiceChange c = new CrmInvoiceChange();
        c.setInvoiceId(invoiceId);
        c.setCustomerName(inv.getCustomerName());
        c.setContractName(inv.getContractName());
        c.setResponsible(inv.getResponsible());
        c.setChangeRound(inv.getPaymentRound());
        c.setChangeAmount(inv.getAmount());
        c.setChangeCount(maxCnt == null ? null : maxCnt + 1);
        c.setFirstInvoiceTime(inv.getFirstInvoiceTime());
        c.setCurrentTime(inv.getInvoiceDueDate());
        c.setChangeReason(last == null ? "" : last.getChangeReason()); // 继承上一条变更原因
        c.setStatus("待提交");
        return changeMapper.insertChange(c);
    }

    @Override
    public int cleanupAbandoned(Long invoiceId)
    {
        return invoiceId == null ? 0 : changeMapper.deleteAbandoned(invoiceId);
    }

    @Override
    public int deleteChanges(Long[] ids)
    {
        return (ids == null || ids.length == 0) ? 0 : changeMapper.deleteByIds(ids);
    }

    @Override
    public int importChanges(List<CrmInvoiceChange> rows)
    {
        if (rows == null || rows.isEmpty()) return 0;
        int ok = 0;
        for (CrmInvoiceChange r : rows)
        {
            if (r.getCustomerName() == null || r.getCustomerName().isEmpty()) continue;
            Long invId = invoiceMapper.selectIdByBusinessKey(r.getCustomerName(), r.getContractName(), r.getChangeRound());
            r.setInvoiceId(invId); // 匹配不到也允许入库(留空)
            if (r.getStatus() == null || r.getStatus().isEmpty()) r.setStatus("待提交");
            changeMapper.insertChange(r); // upsert by uk_change
            ok++; // 按处理条数计数：ON DUPLICATE KEY UPDATE 命中更新会返回受影响行数2，不能直接累加
        }
        return ok;
    }

    @Override
    public void generateChanges()
    {
        for (CrmInvoice inv : invoiceMapper.selectChangeInvoices())
        {
            triggerChange(inv.getId());
        }
    }
}
