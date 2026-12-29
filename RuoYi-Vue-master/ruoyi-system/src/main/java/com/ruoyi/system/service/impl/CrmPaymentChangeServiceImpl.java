package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Set;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.core.domain.entity.SysUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.domain.CrmPaymentChange;
import com.ruoyi.system.mapper.CrmPaymentChangeMapper;
import com.ruoyi.system.mapper.CrmPaymentMapper;
import com.ruoyi.system.service.ICrmPaymentChangeService;
import com.ruoyi.system.utils.CrmChangeApprovalUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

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
        List<CrmPaymentChange> rows = changeMapper.selectChangeList(query);
        Set<Long> delegatedIds = CrmNamedDataExemption.currentDelegatedTargetUserIds(
            CrmNamedDataExemption.MODULE_PAYMENT);
        rows.forEach(row -> fillRowPermissions(row, delegatedIds));
        return rows;
    }

    @Override
    public CrmPaymentChange selectChangeById(Long id)
    {
        CrmPaymentChange row = changeMapper.selectChangeById(id);
        fillRowPermissions(row, CrmNamedDataExemption.currentDelegatedTargetUserIds(
            CrmNamedDataExemption.MODULE_PAYMENT));
        return row;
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
    public int saveDraft(CrmPaymentChange change)
    {
        CrmPaymentChange existing = change == null || change.getId() == null
            ? null : changeMapper.selectChangeById(change.getId());
        if (existing == null) throw new ServiceException("回款变更记录不存在");
        Long ownerId = resolveOwnerId(existing.getResponsibleUserId(), existing.getResponsible());
        if (!canEdit(ownerId, existing.getStatus()))
        {
            throw new ServiceException("无权修改该回款变更记录，或记录状态已变化");
        }
        CrmPaymentChange update = new CrmPaymentChange();
        update.setId(existing.getId());
        update.setChangedTime(change.getChangedTime());
        update.setChangeReason(change.getChangeReason() == null ? null : change.getChangeReason().trim());
        if (change.getChangedTime() != null && existing.getFirstPaymentTime() != null)
        {
            LocalDate first = existing.getFirstPaymentTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            LocalDate changed = change.getChangedTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            update.setCumulativeChangeTime(ChronoUnit.DAYS.between(first, changed) + "天");
        }
        else
        {
            update.setCumulativeChangeTime(change.getCumulativeChangeTime());
        }
        return changeMapper.updateChange(update);
    }

    @Override
    public int submitChange(CrmPaymentChange change)
    {
        if (change == null || change.getId() == null) throw new ServiceException("回款变更记录不存在");
        CrmPaymentChange existing = changeMapper.selectChangeById(change.getId());
        if (existing == null) throw new ServiceException("回款变更记录不存在");
        Long ownerId = resolveOwnerId(existing.getResponsibleUserId(), existing.getResponsible());
        boolean delegatedSubmit = CrmNamedDataExemption.canCurrentUserSubmitFor(
            CrmNamedDataExemption.MODULE_PAYMENT, ownerId);
        if (!CrmChangeApprovalUtils.canSubmit(ownerId, existing.getStatus())
            && !(delegatedSubmit && "待提交".equals(existing.getStatus())))
        {
            throw new ServiceException("只能提交本人或获授权代办且状态为待提交的回款变更记录");
        }
        if (change.getChangedTime() == null) throw new ServiceException("变更后时间不能为空");
        if (change.getChangeReason() == null || change.getChangeReason().trim().isEmpty())
            throw new ServiceException("变更原因不能为空");
        change.setChangeReason(change.getChangeReason().trim());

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
    @Transactional(rollbackFor = Exception.class)
    public int approveAndDispatch(Long id, String approvalConclusion, String approvalResult)
    {
        CrmPaymentChange existing = changeMapper.selectChangeById(id);
        if (existing == null) throw new ServiceException("回款变更记录不存在");
        Long ownerId = resolveOwnerId(existing.getResponsibleUserId(), existing.getResponsible());
        boolean namedOwnerApproval = CrmNamedDataExemption.canCurrentUserApproveOwn(
            CrmNamedDataExemption.MODULE_PAYMENT, ownerId);
        if (!CrmChangeApprovalUtils.canApprove(ownerId, existing.getStatus())
            && !(namedOwnerApproval && "待审批".equals(existing.getStatus())))
        {
            throw new ServiceException("无权审批该回款变更记录，或记录状态已变化");
        }
        if (approvalResult == null || approvalResult.trim().isEmpty())
        {
            throw new ServiceException("审批意见不能为空");
        }
        String conclusion = CrmChangeApprovalUtils.requireConclusion(approvalConclusion);

        SysUser operator = CrmRoleLevelUtils.getCurrentResolvedUser();
        String operatorName = operator == null ? SecurityUtils.getUsername() : operator.getNickName();
        boolean selfApproval = operator != null && operator.getUserId().equals(ownerId);
        String entry = nowStr() + " " + operatorName + "【" + conclusion + "】：" + approvalResult.trim();

        CrmPaymentChange upd = new CrmPaymentChange();
        upd.setId(id);
        upd.setApprovalResult(appendHistory(existing.getApprovalResult(), entry));
        upd.setApprovalTime(new Date());
        upd.setApproverUserId(operator == null ? SecurityUtils.getUserId() : operator.getUserId());
        upd.setApproverName(operatorName);
        upd.setApprovalMethod(namedOwnerApproval ? "指定账号审核" : (selfApproval ? "最高层级自审" : "上级审批"));
        upd.setApprovalOperatorUserId(operator == null ? SecurityUtils.getUserId() : operator.getUserId());
        upd.setApprovalOperatorName(operatorName);
        upd.setApprovalConclusion(conclusion);
        upd.setStatus("已完结");
        int rows = changeMapper.updateChange(upd);
        if (rows > 0 && "通过".equals(conclusion)
            && existing.getPaymentId() != null && existing.getChangedTime() != null)
        {
            paymentMapper.updatePaymentDueDate(existing.getPaymentId(), existing.getChangedTime());
        }
        return rows;
    }

    private Long resolveOwnerId(Long responsibleUserId, String responsible)
    {
        return responsibleUserId != null ? responsibleUserId
            : CrmResponsibleUserUtils.resolveUserIdByNickName(responsible);
    }

    private void fillRowPermissions(CrmPaymentChange row, Set<Long> delegatedIds)
    {
        if (row == null) return;
        Long ownerId = resolveOwnerId(row.getResponsibleUserId(), row.getResponsible());
        row.setResponsibleUserId(ownerId);
        boolean delegated = ownerId != null && delegatedIds.contains(ownerId);
        row.setCanEdit(canEdit(ownerId, row.getStatus(), delegated));
        row.setCanSubmit(CrmChangeApprovalUtils.canSubmit(ownerId, row.getStatus())
            || (delegated && "待提交".equals(row.getStatus())));
        boolean namedOwnerApproval = CrmNamedDataExemption.canCurrentUserApproveOwn(
            CrmNamedDataExemption.MODULE_PAYMENT, ownerId);
        row.setCanApprove(!delegated && (CrmChangeApprovalUtils.canApprove(ownerId, row.getStatus())
            || (namedOwnerApproval && "待审批".equals(row.getStatus()))));
        row.setCanSelfApprove(!delegated && (CrmChangeApprovalUtils.canSelfApprove(ownerId, row.getStatus())
            || (namedOwnerApproval && "待审批".equals(row.getStatus()))));
    }

    private boolean canEdit(Long ownerId, String status)
    {
        return canEdit(ownerId, status, CrmNamedDataExemption.isCurrentDelegatedTarget(
            CrmNamedDataExemption.MODULE_PAYMENT, ownerId));
    }

    private boolean canEdit(Long ownerId, String status, boolean delegated)
    {
        return "待提交".equals(status)
            && (CrmChangeApprovalUtils.canSubmit(ownerId, status)
                || delegated);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int triggerChange(Long paymentId)
    {
        if (paymentId == null) return 0;
        CrmPayment pay = paymentMapper.selectCrmPaymentById(paymentId);
        if (pay == null) return 0;
        changeMapper.deleteDuplicateOpenByBusinessKey(paymentId, pay.getCustomerName(), pay.getPaymentRound());
        CrmPaymentChange open = changeMapper.selectOpenByBusinessKey(
            paymentId, pay.getCustomerName(), pay.getPaymentRound());
        if (open != null)
        {
            if ("待提交".equals(open.getStatus())
                && (open.getChangeCount() == null || open.getChangeCount() < 1))
            {
                Integer maxCnt = changeMapper.selectMaxCompletedChangeCountByBusinessKey(
                    pay.getCustomerName(), pay.getPaymentRound());
                CrmPaymentChange update = new CrmPaymentChange();
                update.setId(open.getId());
                update.setChangeCount(maxCnt == null ? 1 : maxCnt + 1);
                changeMapper.updateChange(update);
            }
            return 0;
        }

        Integer maxCnt = changeMapper.selectMaxCompletedChangeCountByBusinessKey(
            pay.getCustomerName(), pay.getPaymentRound());

        CrmPaymentChange c = new CrmPaymentChange();
        c.setPaymentId(paymentId);
        c.setCustomerName(pay.getCustomerName());
        c.setContractName(pay.getContractName());
        c.setResponsible(pay.getResponsible());
        c.setChangeRound(pay.getPaymentRound());
        c.setChangeAmount(pay.getAmount());
        c.setChangeCount(maxCnt == null ? 1 : maxCnt + 1);
        c.setFirstPaymentTime(pay.getFirstPaymentTime());
        c.setCurrentTime(pay.getPaymentDueDate());
        c.setChangedTime(pay.getExpectedChangeTime());
        c.setChangeReason(pay.getChangeReason());
        c.setStatus("待提交");
        return changeMapper.insertChange(c);
    }

    @Override
    public int cleanupAbandoned(Long paymentId)
    {
        if (paymentId == null) return 0;
        CrmPayment pay = paymentMapper.selectCrmPaymentById(paymentId);
        return changeMapper.deleteAbandoned(paymentId,
            pay == null ? null : pay.getCustomerName(), pay == null ? null : pay.getPaymentRound());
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
        for (CrmPaymentChange r : rows)
            r.setCustomerName(com.ruoyi.system.utils.CrmCustomerNames.require(r.getCustomerName()));
        int ok = 0;
        for (CrmPaymentChange r : rows)
        {
            if (r.getCustomerName() == null || r.getCustomerName().isEmpty()) continue;
            Long payId = paymentMapper.selectIdByBusinessKey(r.getCustomerName(), r.getChangeRound());
            r.setPaymentId(payId); // 匹配不到也允许入库(留空)
            if (r.getStatus() == null || r.getStatus().isEmpty()) r.setStatus("待提交");
            if (payId != null)
            {
                changeMapper.deleteDuplicateOpenByBusinessKey(payId, r.getCustomerName(), r.getChangeRound());
                if (("待提交".equals(r.getStatus()) || "待审批".equals(r.getStatus()))
                    && changeMapper.selectOpenByBusinessKey(payId, r.getCustomerName(), r.getChangeRound()) != null)
                {
                    ok++;
                    continue;
                }
                if (r.getChangeCount() == null || r.getChangeCount() < 1)
                {
                    Integer maxCnt = changeMapper.selectMaxCompletedChangeCountByBusinessKey(
                        r.getCustomerName(), r.getChangeRound());
                    r.setChangeCount(maxCnt == null ? 1 : maxCnt + 1);
                }
            }
            changeMapper.insertChange(r); // upsert by uk_change
            ok++;
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int generateChanges()
    {
        changeMapper.deleteIneligibleOpenChanges();
        int generated = 0;
        for (CrmPayment pay : paymentMapper.selectChangePayments())
        {
            if (triggerChange(pay.getId()) > 0) generated++;
        }
        return generated;
    }
}
