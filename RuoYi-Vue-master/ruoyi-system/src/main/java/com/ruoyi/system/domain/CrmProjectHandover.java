package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 结项转售后对象 crm_project_handover
 */
public class CrmProjectHandover extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    @Excel(name = "客服经理", sort = 1)
    private String serviceManager;

    /** 客服经理用户ID */
    private Long responsibleUserId;

    @Excel(name = "客户名称", sort = 2)
    private String customerName;

    @Excel(name = "项目编号", sort = 3)
    private String projectNo;

    @Excel(name = "项目名称", sort = 4)
    private String projectName;

    @Excel(name = "项目经理", sort = 5)
    private String projectManager;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "流程到达时间", sort = 6, width = 30, dateFormat = "yyyy/MM/dd")
    private Date flowArriveTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "流程处理时间", sort = 7, width = 30, dateFormat = "yyyy/MM/dd")
    private Date flowHandleTime;

    @Excel(name = "流程状态", sort = 8)
    private String flowStatus;

    @Excel(name = "是否有遗留问题", sort = 9)
    private String hasLegacyIssue;

    @Excel(name = "遗留问题处理方案", sort = 10, width = 40)
    private String legacyIssueSolution;

    /** 调整类型：本周修改/历史完成（新增/导入默认本周修改，每周二0点刷历史完成） */
    @Excel(name = "调整类型", sort = 11)
    private String adjustType;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getServiceManager() { return serviceManager; }
    public void setServiceManager(String serviceManager) { this.serviceManager = serviceManager; }

    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProjectNo() { return projectNo; }
    public void setProjectNo(String projectNo) { this.projectNo = projectNo; }

    public String getProjectName() { return projectName; }
    public void setProjectName(String projectName) { this.projectName = projectName; }

    public String getProjectManager() { return projectManager; }
    public void setProjectManager(String projectManager) { this.projectManager = projectManager; }

    public Date getFlowArriveTime() { return flowArriveTime; }
    public void setFlowArriveTime(Date flowArriveTime) { this.flowArriveTime = flowArriveTime; }

    public Date getFlowHandleTime() { return flowHandleTime; }
    public void setFlowHandleTime(Date flowHandleTime) { this.flowHandleTime = flowHandleTime; }

    public String getFlowStatus() { return flowStatus; }
    public void setFlowStatus(String flowStatus) { this.flowStatus = flowStatus; }

    public String getHasLegacyIssue() { return hasLegacyIssue; }
    public void setHasLegacyIssue(String hasLegacyIssue) { this.hasLegacyIssue = hasLegacyIssue; }

    public String getLegacyIssueSolution() { return legacyIssueSolution; }
    public void setLegacyIssueSolution(String legacyIssueSolution) { this.legacyIssueSolution = legacyIssueSolution; }

    public String getAdjustType() { return adjustType; }
    public void setAdjustType(String adjustType) { this.adjustType = adjustType; }
}
