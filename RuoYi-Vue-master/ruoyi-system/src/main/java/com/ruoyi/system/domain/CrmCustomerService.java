package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 客户服务要求对象 crm_customer_service
 */
public class CrmCustomerService extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    @Excel(name = "客户经理", sort = 1)
    private String responsible;
    /** 负责人用户ID */
    private Long responsibleUserId;

    @Excel(name = "客户名称", sort = 2)
    private String customerName;

    @Excel(name = "客户分级", sort = 3)
    private String customerGrade;

    @Excel(name = "回访频率", sort = 4)
    private Integer visitFreq;

    @Excel(name = "回访已完成次数", sort = 5)
    private Integer visitDoneCount;

    @Excel(name = "巡检频率", sort = 6)
    private Integer inspectionFreq;

    @Excel(name = "巡检已完成次数", sort = 7)
    private Integer inspectionDoneCount;

    @Excel(name = "问题追踪记录表", sort = 8)
    private Integer issueTrackingFreq;

    @Excel(name = "问题追踪记录表已完成次数", sort = 9)
    private Integer issueTrackingDoneCount;

    @Excel(name = "服务报告(年)", sort = 10)
    private Integer serviceReportFreq;

    @Excel(name = "服务报告已完成次数", sort = 11)
    private Integer serviceReportDoneCount;

    @Excel(name = "任务下发情况", sort = 12, type = Excel.Type.EXPORT, width = 42, height = 64, wrapText = true)
    private String taskDispatchSummary;

    @Excel(name = "备注", sort = 13)
    private String remark;

    private Integer serviceYear;

    /** 是否已经由管理员正式确认年度任务。 */
    private Integer taskConfirmed;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date taskConfirmedTime;

    private Long taskConfirmedBy;

    private String taskConfirmedName;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getResponsible() { return responsible; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getCustomerGrade() { return customerGrade; }
    public void setCustomerGrade(String customerGrade) { this.customerGrade = customerGrade; }

    public Integer getVisitFreq() { return visitFreq; }
    public void setVisitFreq(Integer visitFreq) { this.visitFreq = visitFreq; }

    public Integer getVisitDoneCount() { return visitDoneCount; }
    public void setVisitDoneCount(Integer visitDoneCount) { this.visitDoneCount = visitDoneCount; }

    public Integer getInspectionFreq() { return inspectionFreq; }
    public void setInspectionFreq(Integer inspectionFreq) { this.inspectionFreq = inspectionFreq; }

    public Integer getInspectionDoneCount() { return inspectionDoneCount; }
    public void setInspectionDoneCount(Integer inspectionDoneCount) { this.inspectionDoneCount = inspectionDoneCount; }

    public Integer getIssueTrackingFreq() { return issueTrackingFreq; }
    public void setIssueTrackingFreq(Integer issueTrackingFreq) { this.issueTrackingFreq = issueTrackingFreq; }

    public Integer getIssueTrackingDoneCount() { return issueTrackingDoneCount; }
    public void setIssueTrackingDoneCount(Integer issueTrackingDoneCount) { this.issueTrackingDoneCount = issueTrackingDoneCount; }

    public Integer getServiceReportFreq() { return serviceReportFreq; }
    public void setServiceReportFreq(Integer serviceReportFreq) { this.serviceReportFreq = serviceReportFreq; }

    public Integer getServiceReportDoneCount() { return serviceReportDoneCount; }
    public void setServiceReportDoneCount(Integer serviceReportDoneCount) { this.serviceReportDoneCount = serviceReportDoneCount; }

    public String getTaskDispatchSummary() { return taskDispatchSummary; }
    public void setTaskDispatchSummary(String taskDispatchSummary) { this.taskDispatchSummary = taskDispatchSummary; }

    @Override
    public String getRemark() { return remark; }
    @Override
    public void setRemark(String remark) { this.remark = remark; }

    public Integer getServiceYear() { return serviceYear; }
    public void setServiceYear(Integer serviceYear) { this.serviceYear = serviceYear; }
    public Integer getTaskConfirmed() { return taskConfirmed; }
    public void setTaskConfirmed(Integer taskConfirmed) { this.taskConfirmed = taskConfirmed; }
    public Date getTaskConfirmedTime() { return taskConfirmedTime; }
    public void setTaskConfirmedTime(Date taskConfirmedTime) { this.taskConfirmedTime = taskConfirmedTime; }
    public Long getTaskConfirmedBy() { return taskConfirmedBy; }
    public void setTaskConfirmedBy(Long taskConfirmedBy) { this.taskConfirmedBy = taskConfirmedBy; }
    public String getTaskConfirmedName() { return taskConfirmedName; }
    public void setTaskConfirmedName(String taskConfirmedName) { this.taskConfirmedName = taskConfirmedName; }
}
