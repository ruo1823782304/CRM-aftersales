package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 客户服务已完成对象 crm_customer_service_done
 */
public class CrmCustomerServiceDone extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 关注标识（非周五保留用户值；每周五按完成时间刷新为本周新增/历史完成） */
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
    @Excel(name = "回访邮件反馈时间", sort = 7, width = 30, dateFormat = "yyyy-MM-dd")
    private Date visitEmailFeedbackTime;

    @Excel(name = "遗留事项", sort = 8)
    private String remainingIssues;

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
    public void setVisitEmailFeedbackTime(Date visitEmailFeedbackTime) { this.visitEmailFeedbackTime = visitEmailFeedbackTime; }

    public String getRemainingIssues() { return remainingIssues; }
    public void setRemainingIssues(String remainingIssues) { this.remainingIssues = remainingIssues; }
}
