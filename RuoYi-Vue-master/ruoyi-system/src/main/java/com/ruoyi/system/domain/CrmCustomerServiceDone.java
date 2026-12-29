package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 客户服务已完成对象 crm_customer_service_done
 */
public class CrmCustomerServiceDone extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 关注标识（周五01:00后导入及周五定时刷新；其他时间保留用户值） */
    @Excel(name = "关注标识", sort = 0)
    private String focus;

    @Excel(name = "客户经理", sort = 1)
    private String responsible;
    /** 负责人用户ID */
    private Long responsibleUserId;

    @Excel(name = "客户名称", sort = 2)
    private String customerName;

    @Excel(name = "服务类型", sort = 3)
    private String serviceType;

    @Excel(name = "完成方式", sort = 4)
    private String completionMethod;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "完成时间", sort = 5, width = 30, dateFormat = "yyyy-MM-dd")
    private Date completionTime;

    @Excel(name = "客户对接人", sort = 6)
    private String contact;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date visitEmailFeedbackTime;
    @JsonIgnore
    private boolean visitEmailFeedbackTimeSpecified;

    @Excel(name = "接触人员", sort = 16)
    private String visitContactPerson;

    @Excel(name = "级别", sort = 17)
    private String visitContactLevel;

    @Excel(name = "部门", sort = 18)
    private String visitContactDepartment;

    @Excel(name = "接触形式", sort = 19)
    private String visitContactMethod;

    @Excel(name = "回访邮件内容", sort = 20)
    private String visitEmailContent;

    @JsonIgnore
    private boolean visitDetailsSpecified;

    @Excel(name = "遗留事项", sort = 8)
    private String remainingIssues;

    /** 关联客户服务要求。 */
    private Long serviceRequirementId;

    @Excel(name = "计划年份", sort = 9)
    private Integer planYear;

    private Integer planMonth;
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "预计完成时间", sort = 10, width = 30, dateFormat = "yyyy-MM-dd")
    private Date expectedCompletionTime;
    @JsonIgnore
    private boolean expectedCompletionTimeSpecified;

    @Excel(name = "服务次数", sort = 11)
    private Integer planSequence;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "下发日期", sort = 12, width = 30, dateFormat = "yyyy-MM-dd")
    private Date dispatchDate;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "截止日期", sort = 13, width = 30, dateFormat = "yyyy-MM-dd")
    private Date deadlineDate;

    @Excel(name = "任务状态", sort = 14)
    private String taskStatus;

    /** 内部激活时间，不区分录入来源。 */
    @JsonIgnore
    private Date activatedAt;

    /** 要求ID+服务类型+年度+服务次数，供幂等生成。 */
    private String systemTaskKey;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getFocus() { return focus; }
    public void setFocus(String focus) { this.focus = focus; }

    public String getResponsible() { return responsible; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getServiceType() { return serviceType; }
    public void setServiceType(String serviceType) { this.serviceType = serviceType; }

    public String getCompletionMethod() { return completionMethod; }
    public void setCompletionMethod(String completionMethod) { this.completionMethod = completionMethod; }

    public Date getCompletionTime() { return completionTime; }
    public void setCompletionTime(Date completionTime) { this.completionTime = completionTime; }

    public String getContact() { return contact; }
    public void setContact(String contact) { this.contact = contact; }

    public Date getVisitEmailFeedbackTime() { return visitEmailFeedbackTime; }
    public void setVisitEmailFeedbackTime(Date visitEmailFeedbackTime)
    {
        this.visitEmailFeedbackTime = visitEmailFeedbackTime;
        this.visitEmailFeedbackTimeSpecified = true;
    }
    @JsonIgnore
    public boolean isVisitEmailFeedbackTimeSpecified() { return visitEmailFeedbackTimeSpecified; }

    public String getVisitContactPerson() { return visitContactPerson; }
    public void setVisitContactPerson(String value)
    {
        this.visitContactPerson = value;
        this.visitDetailsSpecified = true;
    }
    public String getVisitContactLevel() { return visitContactLevel; }
    public void setVisitContactLevel(String value)
    {
        this.visitContactLevel = value;
        this.visitDetailsSpecified = true;
    }
    public String getVisitContactDepartment() { return visitContactDepartment; }
    public void setVisitContactDepartment(String value)
    {
        this.visitContactDepartment = value;
        this.visitDetailsSpecified = true;
    }
    public String getVisitContactMethod() { return visitContactMethod; }
    public void setVisitContactMethod(String value)
    {
        this.visitContactMethod = value;
        this.visitDetailsSpecified = true;
    }
    public String getVisitEmailContent() { return visitEmailContent; }
    public void setVisitEmailContent(String value)
    {
        this.visitEmailContent = value;
        this.visitDetailsSpecified = true;
    }
    @JsonIgnore
    public boolean isVisitDetailsSpecified() { return visitDetailsSpecified; }

    public String getRemainingIssues() { return remainingIssues; }
    public void setRemainingIssues(String remainingIssues) { this.remainingIssues = remainingIssues; }

    public Long getServiceRequirementId() { return serviceRequirementId; }
    public void setServiceRequirementId(Long serviceRequirementId) { this.serviceRequirementId = serviceRequirementId; }
    public Integer getPlanYear() { return planYear; }
    public void setPlanYear(Integer planYear) { this.planYear = planYear; }
    public Integer getPlanMonth() { return planMonth; }
    public void setPlanMonth(Integer planMonth) { this.planMonth = planMonth; }
    public Date getExpectedCompletionTime() { return expectedCompletionTime; }
    public void setExpectedCompletionTime(Date time)
    {
        this.expectedCompletionTime = time;
        this.expectedCompletionTimeSpecified = true;
    }
    @JsonIgnore
    public boolean isExpectedCompletionTimeSpecified() { return expectedCompletionTimeSpecified; }
    public Integer getPlanSequence() { return planSequence; }
    public void setPlanSequence(Integer planSequence) { this.planSequence = planSequence; }
    public Date getDispatchDate() { return dispatchDate; }
    public void setDispatchDate(Date dispatchDate) { this.dispatchDate = dispatchDate; }
    public Date getDeadlineDate() { return deadlineDate; }
    public void setDeadlineDate(Date deadlineDate) { this.deadlineDate = deadlineDate; }
    public String getTaskStatus() { return taskStatus; }
    public void setTaskStatus(String taskStatus) { this.taskStatus = taskStatus; }
    public Date getActivatedAt() { return activatedAt; }
    public void setActivatedAt(Date activatedAt) { this.activatedAt = activatedAt; }
    public String getSystemTaskKey() { return systemTaskKey; }
    public void setSystemTaskKey(String systemTaskKey) { this.systemTaskKey = systemTaskKey; }
}
