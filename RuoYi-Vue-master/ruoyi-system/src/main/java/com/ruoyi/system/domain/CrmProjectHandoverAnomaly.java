package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 结项转售后异常对象 crm_project_handover_anomaly
 */
public class CrmProjectHandoverAnomaly extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 关联结项转售后ID */
    private Long handoverId;

    // ========== 异常表独有字段（持久化） ==========

    @Excel(name = "异常说明", sort = 9)
    private String anomalySituation;

    @Excel(name = "目前进度", sort = 10)
    private String progress;

    @Excel(name = "领导批注", sort = 11)
    private String leaderNote;

    @Excel(name = "状态", sort = 12)
    private String status;

    // ========== 以下字段来自 JOIN crm_project_handover，不持久化 ==========

    @Excel(name = "客户经理", sort = 1)
    private String serviceManager;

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

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getHandoverId() { return handoverId; }
    public void setHandoverId(Long handoverId) { this.handoverId = handoverId; }

    public String getAnomalySituation() { return anomalySituation; }
    public void setAnomalySituation(String anomalySituation) { this.anomalySituation = anomalySituation; }

    public String getProgress() { return progress; }
    public void setProgress(String progress) { this.progress = progress; }

    public String getLeaderNote() { return leaderNote; }
    public void setLeaderNote(String leaderNote) { this.leaderNote = leaderNote; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getServiceManager() { return serviceManager; }
    public void setServiceManager(String serviceManager) { this.serviceManager = serviceManager; }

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
}
