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
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.domain.CrmPaymentChange;
import com.ruoyi.system.mapper.CrmPaymentChangeMapper;
import com.ruoyi.system.mapper.CrmPaymentMapper;
import com.ruoyi.system.service.ICrmPaymentChangeService;

@Service
public class CrmPaymentChangeServiceImpl implements ICrmPaymentChangeService
{
    @Autowired
    private CrmPaymentChangeMapper changeMapper;

    @Autowired
    private CrmPaymentMapper paymentMapper;

    @Override
    public List<CrmPaymentChange> selectChangeList(CrmPaymentChange query)
    {
        return changeMapper.selectChangeList(query);
    }

    @Override
    public CrmPaymentChange selectChangeById(Long id)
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
    public int submitChange(CrmPaymentChange change)
    {
        CrmPaymentChange existing = changeMapper.selectChangeById(change.getId());
        if (existing == null) return 0;

        // 自动计算累计变更时间
        if (change.getChangedTime() != null && existing.getFirstPaymentTime() != null)
        {
            LocalDate first = existing.getFirstPaymentTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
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
        CrmPaymentChange existing = changeMapper.selectChangeById(id);
        if (existing == null) return 0;

        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + approvalResult.trim();

        CrmPaymentChange upd = new CrmPaymentChange();
        upd.setId(id);
        upd.setApprovalResult(appendHistory(existing.getApprovalResult(), entry));
        upd.setApprovalTime(new Date());
        upd.setStatus("已完结");
        return changeMapper.updateChange(upd);
    }

    @Override
    public int triggerChange(Long paymentId)
    {
        if (paymentId == null) return 0;
        // 一笔同时只有一条未完结变更：已有则不新建
        if (changeMapper.selectOpenByPaymentId(paymentId) != null) return 0;
        CrmPayment pay = paymentMapper.selectCrmPaymentById(paymentId);
        if (pay == null) return 0;

        Integer maxCnt = changeMapper.selectMaxChangeCount(paymentId);
        CrmPaymentChange last = changeMapper.selectLatestByPaymentId(paymentId);

        CrmPaymentChange c = new CrmPaymentChange();
        c.setPaymentId(paymentId);
        c.setCustomerName(pay.getCustomerName());
        c.setContractName(pay.getContractName());
        c.setResponsible(pay.getResponsible());
        c.setChangeRound(pay.getPaymentRound());
        c.setChangeAmount(pay.getAmount());
        c.setChangeCount(maxCnt == null ? null : maxCnt + 1);
        c.setFirstPaymentTime(pay.getFirstPaymentTime());
        c.setCurrentTime(pay.getPaymentDueDate());
        c.setChangeReason(last == null ? "" : last.getChangeReason()); // 继承上一条变更原因
        c.setStatus("待提交");
        return changeMapper.insertChange(c);
    }

    @Override
    public int cleanupAbandoned(Long paymentId)
    {
        return paymentId == null ? 0 : changeMapper.deleteAbandoned(paymentId);
    }

    @Override
    public int deleteChanges(Long[] ids)
    {
        return (ids == null || ids.length == 0) ? 0 : changeMapper.deleteByIds(ids);
    }

    @Override
    public int importChanges(List<CrmPaymentChange> rows)
    {
        if (rows == null || rows.isEmpty()) return 0;
        int ok = 0;
        for (CrmPaymentChange r : rows)
        {
            if (r.getCustomerName() == null || r.getCustomerName().isEmpty()) continue;
            Long payId = paymentMapper.selectIdByBusinessKey(r.getCustomerName(), r.getContractName(), r.getChangeRound());
            r.setPaymentId(payId); // 匹配不到也允许入库(留空)
            if (r.getStatus() == null || r.getStatus().isEmpty()) r.setStatus("待提交");
            ok += changeMapper.insertChange(r); // upsert by uk_change
        }
        return ok;
    }

    @Override
    public void generateChanges()
    {
        for (CrmPayment pay : paymentMapper.selectChangePayments())
        {
            triggerChange(pay.getId());
        }
    }
}
