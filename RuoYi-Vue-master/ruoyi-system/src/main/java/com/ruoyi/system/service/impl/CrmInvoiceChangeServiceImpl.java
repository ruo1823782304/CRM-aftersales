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
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.domain.CrmInvoiceChange;
import com.ruoyi.system.mapper.CrmInvoiceChangeMapper;
import com.ruoyi.system.mapper.CrmInvoiceMapper;
import com.ruoyi.system.service.ICrmInvoiceChangeService;
import com.ruoyi.system.utils.CrmChangeApprovalUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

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
        List<CrmInvoiceChange> rows = changeMapper.selectChangeList(query);
        Set<Long> delegatedIds = CrmNamedDataExemption.currentDelegatedTargetUserIds(
            CrmNamedDataExemption.MODULE_INVOICE);
        rows.forEach(row -> fillRowPermissions(row, delegatedIds));
        return rows;
    }

    @Override
    public CrmInvoiceChange selectChangeById(Long id)
    {
        CrmInvoiceChange row = changeMapper.selectChangeById(id);
        fillRowPermissions(row, CrmNamedDataExemption.currentDelegatedTargetUserIds(
            CrmNamedDataExemption.MODULE_INVOICE));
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
    public int saveDraft(CrmInvoiceChange change)
    {
        CrmInvoiceChange existing = change == null || change.getId() == null
            ? null : changeMapper.selectChangeById(change.getId());
        if (existing == null) throw new ServiceException("开票变更记录不存在");
        Long ownerId = resolveOwnerId(existing.getResponsibleUserId(), existing.getResponsible());
        if (!canEdit(ownerId, existing.getStatus()))
        {
            throw new ServiceException("无权修改该开票变更记录，或记录状态已变化");
        }
        CrmInvoiceChange update = new CrmInvoiceChange();
        update.setId(existing.getId());
        update.setChangedTime(change.getChangedTime());
        update.setChangeReason(change.getChangeReason() == null ? null : change.getChangeReason().trim());
        if (change.getChangedTime() != null && existing.getFirstInvoiceTime() != null)
        {
            LocalDate first = existing.getFirstInvoiceTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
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
    public int submitChange(CrmInvoiceChange change)
    {
        if (change == null || change.getId() == null) throw new ServiceException("开票变更记录不存在");
        CrmInvoiceChange existing = changeMapper.selectChangeById(change.getId());
        if (existing == null) throw new ServiceException("开票变更记录不存在");
        Long ownerId = resolveOwnerId(existing.getResponsibleUserId(), existing.getResponsible());
        boolean delegatedSubmit = CrmNamedDataExemption.canCurrentUserSubmitFor(
            CrmNamedDataExemption.MODULE_INVOICE, ownerId);
        if (!CrmChangeApprovalUtils.canSubmit(ownerId, existing.getStatus())
            && !(delegatedSubmit && "待提交".equals(existing.getStatus())))
        {
            throw new ServiceException("只能提交本人或获授权代办且状态为待提交的开票变更记录");
        }
        if (change.getChangedTime() == null) throw new ServiceException("变更后时间不能为空");
        if (change.getChangeReason() == null || change.getChangeReason().trim().isEmpty())
            throw new ServiceException("变更原因不能为空");
        change.setChangeReason(change.getChangeReason().trim());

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
    @Transactional(rollbackFor = Exception.class)
    public int approveAndDispatch(Long id, String approvalConclusion, String approvalResult)
    {
        CrmInvoiceChange existing = changeMapper.selectChangeById(id);
        if (existing == null) throw new ServiceException("开票变更记录不存在");
        Long ownerId = resolveOwnerId(existing.getResponsibleUserId(), existing.getResponsible());
        boolean namedOwnerApproval = CrmNamedDataExemption.canCurrentUserApproveOwn(
            CrmNamedDataExemption.MODULE_INVOICE, ownerId);
        if (!CrmChangeApprovalUtils.canApprove(ownerId, existing.getStatus())
            && !(namedOwnerApproval && "待审批".equals(existing.getStatus())))
        {
            throw new ServiceException("无权审批该开票变更记录，或记录状态已变化");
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

        CrmInvoiceChange upd = new CrmInvoiceChange();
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
            && existing.getInvoiceId() != null && existing.getChangedTime() != null)
        {
            invoiceMapper.updateInvoiceDueDate(existing.getInvoiceId(), existing.getChangedTime());
        }
        return rows;
    }

    private Long resolveOwnerId(Long responsibleUserId, String responsible)
    {
        return responsibleUserId != null ? responsibleUserId
            : CrmResponsibleUserUtils.resolveUserIdByNickName(responsible);
    }

    private void fillRowPermissions(CrmInvoiceChange row, Set<Long> delegatedIds)
    {
        if (row == null) return;
        Long ownerId = resolveOwnerId(row.getResponsibleUserId(), row.getResponsible());
        row.setResponsibleUserId(ownerId);
        boolean delegated = ownerId != null && delegatedIds.contains(ownerId);
        row.setCanEdit(canEdit(ownerId, row.getStatus(), delegated));
        row.setCanSubmit(CrmChangeApprovalUtils.canSubmit(ownerId, row.getStatus())
            || (delegated && "待提交".equals(row.getStatus())));
        boolean namedOwnerApproval = CrmNamedDataExemption.canCurrentUserApproveOwn(
            CrmNamedDataExemption.MODULE_INVOICE, ownerId);
        row.setCanApprove(!delegated && (CrmChangeApprovalUtils.canApprove(ownerId, row.getStatus())
            || (namedOwnerApproval && "待审批".equals(row.getStatus()))));
        row.setCanSelfApprove(!delegated && (CrmChangeApprovalUtils.canSelfApprove(ownerId, row.getStatus())
            || (namedOwnerApproval && "待审批".equals(row.getStatus()))));
    }

    private boolean canEdit(Long ownerId, String status)
    {
        return canEdit(ownerId, status, CrmNamedDataExemption.isCurrentDelegatedTarget(
            CrmNamedDataExemption.MODULE_INVOICE, ownerId));
    }

    private boolean canEdit(Long ownerId, String status, boolean delegated)
    {
        return "待提交".equals(status)
            && (CrmChangeApprovalUtils.canSubmit(ownerId, status)
                || delegated);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int triggerChange(Long invoiceId)
    {
        if (invoiceId == null) return 0;
        CrmInvoice inv = invoiceMapper.selectCrmInvoiceById(invoiceId);
        if (inv == null) return 0;
        changeMapper.deleteDuplicateOpenByBusinessKey(invoiceId, inv.getCustomerName(), inv.getPaymentRound());
        CrmInvoiceChange open = changeMapper.selectOpenByBusinessKey(
            invoiceId, inv.getCustomerName(), inv.getPaymentRound());
        if (open != null)
        {
            if ("待提交".equals(open.getStatus())
                && (open.getChangeCount() == null || open.getChangeCount() < 1))
            {
                Integer maxCnt = changeMapper.selectMaxCompletedChangeCountByBusinessKey(
                    inv.getCustomerName(), inv.getPaymentRound());
                CrmInvoiceChange update = new CrmInvoiceChange();
                update.setId(open.getId());
                update.setChangeCount(maxCnt == null ? 1 : maxCnt + 1);
                changeMapper.updateChange(update);
            }
            return 0;
        }

        Integer maxCnt = changeMapper.selectMaxCompletedChangeCountByBusinessKey(
            inv.getCustomerName(), inv.getPaymentRound());

        CrmInvoiceChange c = new CrmInvoiceChange();
        c.setInvoiceId(invoiceId);
        c.setCustomerName(inv.getCustomerName());
        c.setContractName(inv.getContractName());
        c.setResponsible(inv.getResponsible());
        c.setChangeRound(inv.getPaymentRound());
        c.setChangeAmount(inv.getAmount());
        c.setChangeCount(maxCnt == null ? 1 : maxCnt + 1);
        c.setFirstInvoiceTime(inv.getFirstInvoiceTime());
        c.setCurrentTime(inv.getInvoiceDueDate());
        c.setChangedTime(inv.getExpectedChangeTime());
        c.setChangeReason(inv.getChangeReason());
        c.setStatus("待提交");
        return changeMapper.insertChange(c);
    }

    @Override
    public int cleanupAbandoned(Long invoiceId)
    {
        if (invoiceId == null) return 0;
        CrmInvoice inv = invoiceMapper.selectCrmInvoiceById(invoiceId);
        return changeMapper.deleteAbandoned(invoiceId,
            inv == null ? null : inv.getCustomerName(), inv == null ? null : inv.getPaymentRound());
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
        for (CrmInvoiceChange r : rows)
            r.setCustomerName(com.ruoyi.system.utils.CrmCustomerNames.require(r.getCustomerName()));
        int ok = 0;
        for (CrmInvoiceChange r : rows)
        {
            if (r.getCustomerName() == null || r.getCustomerName().isEmpty()) continue;
            Long invId = invoiceMapper.selectIdByBusinessKey(r.getCustomerName(), r.getChangeRound());
            r.setInvoiceId(invId); // 匹配不到也允许入库(留空)
            if (r.getStatus() == null || r.getStatus().isEmpty()) r.setStatus("待提交");
            if (invId != null)
            {
                changeMapper.deleteDuplicateOpenByBusinessKey(invId, r.getCustomerName(), r.getChangeRound());
                if (("待提交".equals(r.getStatus()) || "待审批".equals(r.getStatus()))
                    && changeMapper.selectOpenByBusinessKey(invId, r.getCustomerName(), r.getChangeRound()) != null)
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
            ok++; // 按处理条数计数：ON DUPLICATE KEY UPDATE 命中更新会返回受影响行数2，不能直接累加
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int generateChanges()
    {
        changeMapper.deleteIneligibleOpenChanges();
        int generated = 0;
        for (CrmInvoice inv : invoiceMapper.selectChangeInvoices())
        {
            if (triggerChange(inv.getId()) > 0) generated++;
        }
        return generated;
    }
}
