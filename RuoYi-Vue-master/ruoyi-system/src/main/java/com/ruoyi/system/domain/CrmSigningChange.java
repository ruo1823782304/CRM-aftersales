package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 线索变更对象 crm_signing_change
 */
public class CrmSigningChange extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long leadId;

    // 申请生成时保存来源快照，保留历史数据。
    @Excel(name = "客户经理", sort = 1)
    private String responsible;
    private Long responsibleUserId;

    @Excel(name = "客户名称", sort = 2)
    private String customerName;

    @Excel(name = "线索名称", sort = 3)
    private String leadName;

    @Excel(name = "线索编号", sort = 4)
    private String leadNumber;
    @Excel(name = "变更类型", sort = 5, combo = { "投标变更", "签合变更" })
    private String changeType;
    public String getChangeType() { return changeType; }
    public void setChangeType(String value) { changeType = value; }

    @Excel(name = "变更金额（万元）", sort = 6)
    private BigDecimal changeAmount;

    @Excel(name = "变更次数", sort = 7)
    private Integer changeCount;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "首次截止时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 8)
    private Date firstSigningTime;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "当前截止时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 9)
    private Date currentTime;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "变更后时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 10)
    private Date changedTime;

    @Excel(name = "累计变更时间", sort = 11)
    private String cumulativeChangeTime;

    @Excel(name = "变更原因", sort = 12)
    private String changeReason;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "审批时间", width = 30, dateFormat = "yyyy/MM/dd", sort = 13)
    private Date approvalTime;

    @Excel(name = "审批结果", sort = 14)
    private String approvalResult;

    @Excel(name = "状态", sort = 15)
    private String status;

    @Excel(name = "审批人", sort = 16)
    private String approverName;
    private Long approverUserId;

    @Excel(name = "审批方式", sort = 17)
    private String approvalMethod;

    @Excel(name = "审批操作人", sort = 18)
    private String approvalOperatorName;
    private Long approvalOperatorUserId;

    @Excel(name = "审批结论", sort = 19)
    private String approvalConclusion;

    /** 当前登录用户的记录级操作权限（非数据库字段）。 */
    private Boolean canEdit;
    private Boolean canSubmit;
    private Boolean canApprove;
    private Boolean canSelfApprove;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getLeadId() { return leadId; }
    public void setLeadId(Long leadId) { this.leadId = leadId; }

    public String getLeadNumber() { return leadNumber; }
    public void setLeadNumber(String leadNumber) { this.leadNumber = leadNumber; }

    public BigDecimal getChangeAmount() { return changeAmount; }
    public void setChangeAmount(BigDecimal changeAmount) { this.changeAmount = changeAmount; }

    public Integer getChangeCount() { return changeCount; }
    public void setChangeCount(Integer changeCount) { this.changeCount = changeCount; }

    public Date getFirstSigningTime() { return firstSigningTime; }
    public void setFirstSigningTime(Date firstSigningTime) { this.firstSigningTime = firstSigningTime; }

    public Date getCurrentTime() { return currentTime; }
    public void setCurrentTime(Date currentTime) { this.currentTime = currentTime; }

    public Date getChangedTime() { return changedTime; }
    public void setChangedTime(Date changedTime) { this.changedTime = changedTime; }

    public String getCumulativeChangeTime() { return cumulativeChangeTime; }
    public void setCumulativeChangeTime(String cumulativeChangeTime) { this.cumulativeChangeTime = cumulativeChangeTime; }

    public String getChangeReason() { return changeReason; }
    public void setChangeReason(String changeReason) { this.changeReason = changeReason; }

    public Date getApprovalTime() { return approvalTime; }
    public void setApprovalTime(Date approvalTime) { this.approvalTime = approvalTime; }

    public String getApprovalResult() { return approvalResult; }
    public void setApprovalResult(String approvalResult) { this.approvalResult = approvalResult; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getLeadName() { return leadName; }
    public void setLeadName(String leadName) { this.leadName = leadName; }

    public Long getApproverUserId() { return approverUserId; }
    public void setApproverUserId(Long approverUserId) { this.approverUserId = approverUserId; }
    public String getApproverName() { return approverName; }
    public void setApproverName(String approverName) { this.approverName = approverName; }
    public String getApprovalMethod() { return approvalMethod; }
    public void setApprovalMethod(String approvalMethod) { this.approvalMethod = approvalMethod; }
    public Long getApprovalOperatorUserId() { return approvalOperatorUserId; }
    public void setApprovalOperatorUserId(Long approvalOperatorUserId) { this.approvalOperatorUserId = approvalOperatorUserId; }
    public String getApprovalOperatorName() { return approvalOperatorName; }
    public void setApprovalOperatorName(String approvalOperatorName) { this.approvalOperatorName = approvalOperatorName; }
    public String getApprovalConclusion() { return approvalConclusion; }
    public void setApprovalConclusion(String approvalConclusion) { this.approvalConclusion = approvalConclusion; }
    public Boolean getCanEdit() { return canEdit; }
    public void setCanEdit(Boolean canEdit) { this.canEdit = canEdit; }
    public Boolean getCanSubmit() { return canSubmit; }
    public void setCanSubmit(Boolean canSubmit) { this.canSubmit = canSubmit; }
    public Boolean getCanApprove() { return canApprove; }
    public void setCanApprove(Boolean canApprove) { this.canApprove = canApprove; }
    public Boolean getCanSelfApprove() { return canSelfApprove; }
    public void setCanSelfApprove(Boolean canSelfApprove) { this.canSelfApprove = canSelfApprove; }
}
