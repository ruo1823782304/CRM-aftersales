package com.ruoyi.system.service.impl;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.domain.CrmSigningChange;
import com.ruoyi.system.mapper.CrmBusinessLeadMapper;
import com.ruoyi.system.mapper.CrmSigningChangeMapper;
import com.ruoyi.system.service.ICrmSigningChangeService;
import com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils;
import com.ruoyi.system.utils.CrmChangeApprovalUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.system.utils.CrmSigningChangeRules;

@Service
public class CrmSigningChangeServiceImpl implements ICrmSigningChangeService
{
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    @Autowired private CrmSigningChangeMapper changeMapper;
    @Autowired private CrmBusinessLeadMapper leadMapper;

    @Override public List<CrmSigningChange> selectChangeList(CrmSigningChange query)
    {
        List<CrmSigningChange> rows = changeMapper.selectChangeList(query);
        rows.forEach(this::fillPermissions);
        return rows;
    }

    @Override public CrmSigningChange selectChangeById(Long id)
    {
        CrmSigningChange row = changeMapper.selectChangeById(id);
        if (row != null) fillPermissions(row);
        return row;
    }

    private void fillPermissions(CrmSigningChange row)
    {
        row.setCanSubmit(CrmChangeApprovalUtils.canSubmit(row.getResponsibleUserId(), row.getStatus()));
        row.setCanEdit(Boolean.TRUE.equals(row.getCanSubmit()));
        row.setCanApprove(CrmChangeApprovalUtils.canApprove(row.getResponsibleUserId(), row.getStatus()));
        row.setCanSelfApprove(CrmChangeApprovalUtils.canSelfApprove(row.getResponsibleUserId(), row.getStatus()));
    }

    private CrmSigningChange requireChange(Long id)
    {
        CrmSigningChange row = id == null ? null : selectChangeById(id);
        if (row == null) throw new ServiceException("线索变更记录不存在");
        return row;
    }

    private CrmBusinessLead requireEligible(CrmSigningChange change)
    {
        CrmBusinessLead lead = leadMapper.selectByIdForUpdate(change.getLeadId());
        if (!CrmSigningChangeRules.isEligible(lead)) throw new ServiceException("仅投标或中标未签署合同的线索可申请线索变更");
        if (!java.util.Objects.equals(CrmSigningChangeRules.changeType(lead), change.getChangeType()))
            throw new ServiceException("线索阶段已变化，请重新生成对应类型的变更");
        if (!java.util.Objects.equals(lead.getResponsibleUserId(), change.getResponsibleUserId()))
            throw new ServiceException("线索负责人已变化，请刷新后重试");
        if (!"是".equals(lead.getNeedChange()) || !"是".equals(lead.getGenerateChange()))
            throw new ServiceException("该线索已取消生成变更，请刷新后重试");
        return lead;
    }

    private static Date date(LocalDate value) { return value == null ? null : Date.from(value.atStartOfDay(ZONE).toInstant()); }
    private static LocalDate local(Date value) { return java.time.Instant.ofEpochMilli(value.getTime()).atZone(ZONE).toLocalDate(); }

    private CrmSigningChange draft(CrmSigningChange request, CrmSigningChange existing)
    {
        CrmSigningChange update = new CrmSigningChange();
        update.setId(existing.getId());
        update.setChangedTime(request.getChangedTime());
        update.setChangeReason(request.getChangeReason() == null ? "" : request.getChangeReason().trim());
        if (update.getChangeReason().length() > 2000) throw new ServiceException("变更原因不能超过2000字");
        if (request.getChangedTime() != null && existing.getFirstSigningTime() != null)
            update.setCumulativeChangeTime(ChronoUnit.DAYS.between(local(existing.getFirstSigningTime()), local(request.getChangedTime())) + "天");
        return update;
    }

    @Override @Transactional(rollbackFor = Exception.class)
    public int saveDraft(CrmSigningChange request)
    {
        CrmSigningChange existing = requireChange(request == null ? null : request.getId());
        if (!Boolean.TRUE.equals(existing.getCanEdit())) throw new ServiceException("仅本人可修改待提交的线索变更");
        requireEligible(existing);
        return changeMapper.updateChange(draft(request, existing));
    }

    @Override @Transactional(rollbackFor = Exception.class)
    public int submitChange(CrmSigningChange request)
    {
        CrmSigningChange existing = requireChange(request == null ? null : request.getId());
        if (!Boolean.TRUE.equals(existing.getCanSubmit())) throw new ServiceException("只能提交本人且状态为待提交的线索变更");
        CrmBusinessLead lead = requireEligible(existing);
        if (request.getChangedTime() == null) throw new ServiceException("变更后时间不能为空");
        if (request.getChangeReason() == null || request.getChangeReason().trim().isEmpty()) throw new ServiceException("变更原因不能为空");
        if (!java.util.Objects.equals(date(CrmSigningChangeRules.deadline(lead)), existing.getCurrentTime()))
            throw new ServiceException("截止时间已变化，请核对后重新生成变更");
        CrmSigningChange update = draft(request, existing);
        update.setStatus("待审批");
        return changeMapper.updateChange(update);
    }

    @Override @Transactional(rollbackFor = Exception.class)
    public int approveAndDispatch(Long id, String conclusion, String opinion)
    {
        CrmSigningChange existing = requireChange(id);
        if (!Boolean.TRUE.equals(existing.getCanApprove())) throw new ServiceException("无权审批该线索变更，或状态已变化");
        conclusion = CrmChangeApprovalUtils.requireConclusion(conclusion);
        if (opinion == null || opinion.trim().isEmpty()) throw new ServiceException("审批意见不能为空");
        if (opinion.length() > 2000) throw new ServiceException("审批意见不能超过2000字");
        CrmBusinessLead lead = leadMapper.selectByIdForUpdate(existing.getLeadId());
        if (lead != null && !java.util.Objects.equals(lead.getResponsibleUserId(), existing.getResponsibleUserId()))
            throw new ServiceException("线索负责人已变化，请刷新后重试");
        if ("通过".equals(conclusion)) {
            if (!CrmSigningChangeRules.isEligible(lead) || existing.getChangedTime() == null
                || !java.util.Objects.equals(CrmSigningChangeRules.changeType(lead), existing.getChangeType()))
                throw new ServiceException("线索已签约、放弃或删除，不能通过线索变更");
            if (!java.util.Objects.equals(date(CrmSigningChangeRules.deadline(lead)), existing.getCurrentTime()))
                throw new ServiceException("截止时间已变化，请重新核对");
        }
        SysUser operator = CrmRoleLevelUtils.getCurrentResolvedUser();
        CrmSigningChange update = new CrmSigningChange();
        update.setId(id); update.setStatus("已完结"); update.setApprovalConclusion(conclusion);
        update.setApprovalTime(new Date()); update.setApproverUserId(operator.getUserId());
        update.setApproverName(operator.getNickName()); update.setApprovalOperatorUserId(operator.getUserId());
        update.setApprovalOperatorName(operator.getNickName());
        update.setApprovalMethod(Boolean.TRUE.equals(existing.getCanSelfApprove()) ? "最高层级自审" : "上级审批");
        String entry = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date()) + " "
            + operator.getNickName() + "【" + conclusion + "】：" + opinion.trim();
        update.setApprovalResult(entry + (existing.getApprovalResult() == null ? "" : "\n" + existing.getApprovalResult()));
        int rows = changeMapper.updateChange(update);
        if (rows != 1) throw new ServiceException("记录状态已变化，请刷新后重试");
        if ("通过".equals(conclusion) && changeMapper.applyApprovedDeadline(existing.getLeadId(), existing.getChangedTime()) != 1)
            throw new ServiceException("回写截止时间失败，请刷新后重试");
        return rows;
    }

    @Override @Transactional(rollbackFor = Exception.class)
    public int triggerChange(Long leadId)
    {
        CrmBusinessLead lead = leadMapper.selectByIdForUpdate(leadId);
        if (!CrmSigningChangeRules.isEligible(lead) || !"是".equals(lead.getNeedChange()) || !"是".equals(lead.getGenerateChange())) return 0;
        CrmSigningChange open = changeMapper.selectOpenByLeadNumber(lead.getLeadNumber());
        if (open != null) {
            if (java.util.Objects.equals(open.getChangeType(), CrmSigningChangeRules.changeType(lead))
                && java.util.Objects.equals(open.getCurrentTime(), date(CrmSigningChangeRules.deadline(lead)))) return 0;
            if ("待审批".equals(open.getStatus())) throw new ServiceException("已有待审批线索变更，请先完成审批后再生成新阶段变更");
            changeMapper.deleteAbandoned(leadId);
        }
        LocalDate deadline = CrmSigningChangeRules.deadline(lead);
        if (deadline == null) throw new ServiceException("缺少当前节点的打桩日期或周期，无法生成线索变更");
        if (lead.getResponsibleUserId() == null) throw new ServiceException("客户关系负责人未关联有效用户，无法生成变更");
        CrmSigningChange change = new CrmSigningChange();
        change.setChangeType(CrmSigningChangeRules.changeType(lead));
        change.setLeadId(leadId); change.setLeadNumber(lead.getLeadNumber()); change.setLeadName(lead.getLeadName());
        change.setCustomerName(lead.getCustomerName()); change.setResponsible(lead.getCustomerRelationOwner());
        change.setResponsibleUserId(lead.getResponsibleUserId()); change.setChangeAmount(lead.getOutputAmount());
        Integer previous = changeMapper.selectMaxCompletedChangeCount(lead.getLeadNumber());
        change.setChangeCount(previous == null ? 1 : previous + 1);
        change.setFirstSigningTime(date(CrmSigningChangeRules.completion(lead)));
        change.setCurrentTime(date(deadline)); change.setStatus("待提交"); change.setChangeReason("");
        return changeMapper.insertChange(change);
    }

    @Override public int cleanupAbandoned(Long leadId) { return changeMapper.deleteAbandoned(leadId); }
    @Override public int deleteChanges(Long[] ids) {
        if (ids == null || ids.length == 0) return 0;
        for (Long id : ids) {
            CrmSigningChange row = changeMapper.selectChangeById(id);
            if (row != null) com.ruoyi.system.utils.CrmNamedDataExemption.checkWrite(row.getResponsibleUserId());
        }
        return changeMapper.deleteByIds(ids);
    }

    @Override @Transactional(rollbackFor = Exception.class)
    public int generateChanges()
    {
        CrmBusinessLead query = new CrmBusinessLead();
        CrmBusinessLeadPermissionUtils.applyReadScope(query);
        int count = 0;
        for (CrmBusinessLead lead : leadMapper.selectList(query))
            if (CrmBusinessLeadPermissionUtils.canCurrentUserWrite(lead)) count += triggerChange(lead.getId());
        return count;
    }

    @Override @Transactional(rollbackFor = Exception.class)
    public int importChanges(List<CrmSigningChange> rows)
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) throw new ServiceException("仅管理员可导入历史线索变更");
        int count = 0;
        for (CrmSigningChange row : rows) {
            if (row.getLeadNumber() == null || row.getLeadNumber().isBlank()) throw new ServiceException("线索编号不能为空");
            CrmBusinessLead lead = leadMapper.selectByLeadNumberForUpdate(row.getLeadNumber());
            if (lead == null) throw new ServiceException("未找到线索：" + row.getLeadNumber());
            com.ruoyi.system.utils.CrmNamedDataExemption.checkWrite(lead.getResponsibleUserId());
            row.setLeadId(lead.getId()); row.setResponsibleUserId(lead.getResponsibleUserId());
            row.setResponsible(lead.getCustomerRelationOwner()); row.setCustomerName(com.ruoyi.system.utils.CrmCustomerNames.require(lead.getCustomerName())); row.setLeadName(lead.getLeadName());
            if (row.getStatus() == null || row.getStatus().isBlank()) row.setStatus("待提交");
            if (!Set.of("待提交", "待审批", "已完结").contains(row.getStatus())) throw new ServiceException("变更状态不正确");
            if (row.getChangeType() == null || row.getChangeType().isBlank()) row.setChangeType("签合变更");
            if (!Set.of("投标变更", "签合变更").contains(row.getChangeType())) throw new ServiceException("变更类型只能为投标变更或签合变更");
            CrmSigningChange open = changeMapper.selectOpenByLeadNumber(row.getLeadNumber());
            if (!"已完结".equals(row.getStatus()) && open != null) { count++; continue; }
            if ("已完结".equals(row.getStatus())) {
                row.setApprovalConclusion(CrmChangeApprovalUtils.requireConclusion(row.getApprovalConclusion()));
                if (row.getApprovalTime() == null || row.getApprovalResult() == null || row.getApprovalResult().isBlank())
                    throw new ServiceException("历史已完结记录必须填写审批时间和审批结果");
            }
            Integer previous = changeMapper.selectMaxCompletedChangeCount(row.getLeadNumber());
            if (row.getChangeCount() == null || !"已完结".equals(row.getStatus())) row.setChangeCount(previous == null ? 1 : previous + 1);
            if (row.getChangeCount() < 1) throw new ServiceException("变更次数必须大于0");
            if (open != null && java.util.Objects.equals(open.getChangeCount(), row.getChangeCount()))
                throw new ServiceException("该变更次数有进行中申请，不能导入覆盖");
            if ("不通过".equals(row.getApprovalConclusion())) {
                row.setChangeCount(null);
                if (changeMapper.selectRejectedHistoryId(row) != null) { count++; continue; }
            }
            changeMapper.insertChange(row);
            count++;
        }
        return count;
    }
}
