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

        change.setStatus("已提交");
        return changeMapper.updateChange(change);
    }

    @Override
    public int approveAndConclude(Long id, String approvalResult)
    {
        CrmPaymentChange existing = changeMapper.selectChangeById(id);
        if (existing == null) return 0;

        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + approvalResult.trim();

        CrmPaymentChange upd = new CrmPaymentChange();
        upd.setId(id);
        upd.setApprovalResult(appendHistory(existing.getApprovalResult(), entry));
        upd.setApprovalTime(new Date());
        upd.setStatus("已办结");
        return changeMapper.updateChange(upd);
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
        upd.setStatus("待提交");
        return changeMapper.updateChange(upd);
    }

    @Override
    @Scheduled(cron = "0 25 1 * * ?")
    public void generateChanges()
    {
        changeMapper.deleteOrphaned();

        List<CrmPayment> payments = paymentMapper.selectChangePayments();
        List<CrmPaymentChange> toInsert = new ArrayList<>();
        for (CrmPayment pay : payments)
        {
            CrmPaymentChange active = changeMapper.selectActiveByPaymentId(pay.getId());
            if (active == null)
            {
                CrmPaymentChange c = new CrmPaymentChange();
                c.setPaymentId(pay.getId());
                c.setChangeRound(pay.getPaymentRound());
                c.setChangeAmount(pay.getAmount());
                c.setChangeCount(pay.getChangeCount());
                c.setFirstPaymentTime(pay.getFirstPaymentTime());
                c.setCurrentTime(pay.getPaymentDueDate());
                toInsert.add(c);
            }
        }
        if (!toInsert.isEmpty())
        {
            changeMapper.batchInsert(toInsert);
        }
    }
}
