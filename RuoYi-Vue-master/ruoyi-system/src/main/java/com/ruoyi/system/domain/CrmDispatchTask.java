package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 通用任务实例对象 crm_dispatch_task
 * 三类来源共用：新签 / 客户服务 / 补丁。
 */
public class CrmDispatchTask extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 任务来源(新签/客户服务/补丁) */
    @Excel(name = "任务来源", sort = 3)
    private String source;

    /** 来源行ID */
    private Long refId;

    /** 来源分组键(新签=task_name) */
    private String refKey;

    /** 任务名称 */
    @Excel(name = "任务名称", sort = 4)
    private String taskName;

    /** 任务节点 */
    @Excel(name = "任务节点", sort = 5)
    private String node;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 1)
    private String customerName;

    /** 产品模块/服务项 */
    @Excel(name = "产品模块/服务项", sort = 6)
    private String productMode;

    /** 责任人 */
    @Excel(name = "责任人", sort = 2)
    private String responsible;

    /** 责任人用户ID */
    private Long responsibleUserId;

    /** 标准化任务描述 */
    @Excel(name = "任务描述", sort = 7)
    private String taskDesc;

    /** 金额/频率(展示用) */
    @Excel(name = "金额/频率", sort = 8)
    private String amountOrFreq;

    /** 下发时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date dispatchTime;

    /** 完成窗口开始 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date windowStart;

    /** 完成窗口结束 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "完成窗口截止", sort = 9, width = 30, dateFormat = "yyyy-MM-dd")
    private Date windowEnd;

    /** 到期时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date dueDate;

    /** 状态(待下发/待处理/已处理) */
    private String status;

    /** 非持久化：前端业务状态(已超期/即将到期/待处理/未触发/已完成) */
    @Excel(name = "状态", sort = 10)
    private String businessStatus;

    /** 处理时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "处理时间", sort = 11, width = 30, dateFormat = "yyyy-MM-dd")
    private Date processTime;

    /** 处理描述 */
    @Excel(name = "处理描述", sort = 12)
    private String processDesc;

    /** 提交物路径 */
    @Excel(name = "提交物路径", sort = 13)
    private String submitPath;

    /** 客户服务任务处理字段（不持久化到任务表，提交时同步到客户服务已完成） */
    private String completionMethod;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date completionTime;

    private String contact;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date visitEmailFeedbackTime;

    private String remainingIssues;

    /** 任务年度 */
    private Integer taskYear;

    /** 非持久化：前端搜索关键词 */
    private String keyword;

    /** 非持久化：产品模块/服务项模糊搜索 */
    private String moduleKeyword;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public Long getRefId() { return refId; }
    public void setRefId(Long refId) { this.refId = refId; }

    public String getRefKey() { return refKey; }
    public void setRefKey(String refKey) { this.refKey = refKey; }

    public String getTaskName() { return taskName; }
    public void setTaskName(String taskName) { this.taskName = taskName; }

    public String getNode() { return node; }
    public void setNode(String node) { this.node = node; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProductMode() { return productMode; }
    public void setProductMode(String productMode) { this.productMode = productMode; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public String getTaskDesc() { return taskDesc; }
    public void setTaskDesc(String taskDesc) { this.taskDesc = taskDesc; }

    public String getAmountOrFreq() { return amountOrFreq; }
    public void setAmountOrFreq(String amountOrFreq) { this.amountOrFreq = amountOrFreq; }

    public Date getDispatchTime() { return dispatchTime; }
    public void setDispatchTime(Date dispatchTime) { this.dispatchTime = dispatchTime; }

    public Date getWindowStart() { return windowStart; }
    public void setWindowStart(Date windowStart) { this.windowStart = windowStart; }

    public Date getWindowEnd() { return windowEnd; }
    public void setWindowEnd(Date windowEnd) { this.windowEnd = windowEnd; }

    public Date getDueDate() { return dueDate; }
    public void setDueDate(Date dueDate) { this.dueDate = dueDate; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getBusinessStatus() { return businessStatus; }
    public void setBusinessStatus(String businessStatus) { this.businessStatus = businessStatus; }

    public Date getProcessTime() { return processTime; }
    public void setProcessTime(Date processTime) { this.processTime = processTime; }

    public String getProcessDesc() { return processDesc; }
    public void setProcessDesc(String processDesc) { this.processDesc = processDesc; }

    public String getSubmitPath() { return submitPath; }
    public void setSubmitPath(String submitPath) { this.submitPath = submitPath; }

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

    public Integer getTaskYear() { return taskYear; }
    public void setTaskYear(Integer taskYear) { this.taskYear = taskYear; }

    public String getKeyword() { return keyword; }
    public void setKeyword(String keyword) { this.keyword = keyword; }

    public String getModuleKeyword() { return moduleKeyword; }
    public void setModuleKeyword(String moduleKeyword) { this.moduleKeyword = moduleKeyword; }
}
