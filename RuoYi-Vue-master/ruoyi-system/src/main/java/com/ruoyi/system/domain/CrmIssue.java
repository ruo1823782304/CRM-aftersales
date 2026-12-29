package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 售后问题对象 crm_issue
 */
public class CrmIssue extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 异常情况 */
    @Excel(name = "异常情况", sort = 1, combo = {
            "补丁未推送导致", "补丁引发问题", "补丁未按期提供",
            "大批量问题（同客户同产品一周内问题≥5个）", "售后解决的需求",
            "一级故障（宕机等）", "迟报漏报错报", "客诉问题",
            "超期30天未解决", "问题挂起", "验证中问题过多（单人≥10条）", "无问题"
    })
    private String anomalySituation;

    /** 原因 */
    @Excel(name = "原因", sort = 2, width = 60)
    private String cause;

    /** 后续计划 */
    @Excel(name = "后续计划", sort = 3, width = 60)
    private String followUpPlan;

    /** 问题类型(问题/产品优化/需求工单) */
    @Excel(name = "问题类型", sort = 5, combo = {"问题", "产品优化", "需求工单"})
    private String issueCategory;

    /** 跟进责任 */
    @Excel(name = "跟进责任", sort = 6, combo = {"技术支持", "客服", "产品"})
    private String followResponsibility;

    /** 问题留存时间（天） */
    @Excel(name = "问题留存时间", sort = 7)
    private Long retainDays;

    /** 问题留存性质 */
    @Excel(name = "问题留存性质", sort = 8)
    private String retainNature;

    /** 问题状态 */
    @Excel(name = "问题状态", sort = 9, combo = {
            "待分配", "待解决", "待审核", "待验证", "审核打回到分配人", "验证打回到分配人", "关闭"
    })
    private String issueStatus;

    /** 目前进度 */
    @Excel(name = "目前进度", sort = 10)
    private String currentProgress;

    /** 首要责任人 */
    @Excel(name = "首要责任人", sort = 11)
    private String primaryResponsible;

    /** 首要责任人用户ID */
    private Long primaryResponsibleUserId;

    /** 问题编号 */
    @Excel(name = "问题编号", sort = 12)
    private String issueNo;

    /** 标题 */
    @Excel(name = "标题", sort = 13)
    private String title;

    /** 提出时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "提出时间", sort = 14, width = 30, dateFormat = "yyyy/MM/dd")
    private Date submitTime;

    /** 问题描述 */
    @Excel(name = "问题描述", sort = 15, width = 50)
    private String description;

    /** 分配人 */
    @Excel(name = "分配人", sort = 16)
    private String assigner;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 17)
    private String customerName;

    /** 产品解决方案 */
    @Excel(name = "产品解决方案", sort = 18)
    private String productSolution;

    /** 合同名称 */
    @Excel(name = "合同名称", sort = 19, width = 40)
    private String contractName;

    /** 问题类别(原始) */
    @Excel(name = "问题类别", sort = 20)
    private String issueType;

    /** 当前状态 */
    @Excel(name = "当前状态", sort = 21)
    private String currentStatus;

    /** 提出人 */
    @Excel(name = "提出人", sort = 22)
    private String submitter;

    /** 分配人解决方案 */
    @Excel(name = "分配人解决方案", sort = 23, width = 40)
    private String assignerSolution;

    /** 登记时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "登记时间", sort = 24, width = 30, dateFormat = "yyyy/MM/dd")
    private Date registerTime;

    /** 关闭时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "关闭时间", sort = 25, width = 30, dateFormat = "yyyy/MM/dd")
    private Date closeTime;

    /** 解决时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "解决时间", sort = 26, width = 30, dateFormat = "yyyy/MM/dd")
    private Date resolveTime;

    /** 预估工时 */
    @Excel(name = "预估工时", sort = 27)
    private BigDecimal estimatedHours;

    /** 登记人 */
    @Excel(name = "登记人", sort = 28)
    private String registrant;

    /** 登记人用户ID */
    private Long registrantUserId;

    /** 领导批注 */
    private String leaderNote;

    /** 提交状态 */
    private String submitStatus;

    /** 系统共享星标（0未标星，1已标星）。 */
    private Integer starred;

    /** 当前登录用户是否可快捷修改星标（非数据库字段）。 */
    private Boolean canStar;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getAnomalySituation() { return anomalySituation; }
    public void setAnomalySituation(String anomalySituation) { this.anomalySituation = anomalySituation; }

    public String getCause() { return cause; }
    public void setCause(String cause) { this.cause = cause; }

    public String getFollowUpPlan() { return followUpPlan; }
    public void setFollowUpPlan(String followUpPlan) { this.followUpPlan = followUpPlan; }

    public String getIssueCategory() { return issueCategory; }
    public void setIssueCategory(String issueCategory) { this.issueCategory = issueCategory; }

    public String getFollowResponsibility() { return followResponsibility; }
    public void setFollowResponsibility(String followResponsibility) { this.followResponsibility = followResponsibility; }

    public Long getRetainDays() { return retainDays; }
    public void setRetainDays(Long retainDays) { this.retainDays = retainDays; }
    public String getRetainNature() { return retainNature; }
    public void setRetainNature(String retainNature) { this.retainNature = retainNature; }

    public String getIssueStatus() { return issueStatus; }
    public void setIssueStatus(String issueStatus) { this.issueStatus = issueStatus; }

    public String getCurrentProgress() { return currentProgress; }
    public void setCurrentProgress(String currentProgress) { this.currentProgress = currentProgress; }

    public String getPrimaryResponsible() { return primaryResponsible; }
    public void setPrimaryResponsible(String primaryResponsible) { this.primaryResponsible = primaryResponsible; }
    public Long getPrimaryResponsibleUserId() { return primaryResponsibleUserId; }
    public void setPrimaryResponsibleUserId(Long primaryResponsibleUserId) { this.primaryResponsibleUserId = primaryResponsibleUserId; }

    public String getIssueNo() { return issueNo; }
    public void setIssueNo(String issueNo) { this.issueNo = issueNo; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public Date getSubmitTime() { return submitTime; }
    public void setSubmitTime(Date submitTime) { this.submitTime = submitTime; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getAssigner() { return assigner; }
    public void setAssigner(String assigner) { this.assigner = assigner; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProductSolution() { return productSolution; }
    public void setProductSolution(String productSolution) { this.productSolution = productSolution; }

    public String getContractName() { return contractName; }
    public void setContractName(String contractName) { this.contractName = contractName; }

    public String getIssueType() { return issueType; }
    public void setIssueType(String issueType) { this.issueType = issueType; }

    public String getCurrentStatus() { return currentStatus; }
    public void setCurrentStatus(String currentStatus) { this.currentStatus = currentStatus; }

    public String getSubmitter() { return submitter; }
    public void setSubmitter(String submitter) { this.submitter = submitter; }

    public String getAssignerSolution() { return assignerSolution; }
    public void setAssignerSolution(String assignerSolution) { this.assignerSolution = assignerSolution; }

    public Date getRegisterTime() { return registerTime; }
    public void setRegisterTime(Date registerTime) { this.registerTime = registerTime; }

    public Date getCloseTime() { return closeTime; }
    public void setCloseTime(Date closeTime) { this.closeTime = closeTime; }

    public Date getResolveTime() { return resolveTime; }
    public void setResolveTime(Date resolveTime) { this.resolveTime = resolveTime; }

    public BigDecimal getEstimatedHours() { return estimatedHours; }
    public void setEstimatedHours(BigDecimal estimatedHours) { this.estimatedHours = estimatedHours; }

    public String getRegistrant() { return registrant; }
    public void setRegistrant(String registrant) { this.registrant = registrant; }
    public Long getRegistrantUserId() { return registrantUserId; }
    public void setRegistrantUserId(Long registrantUserId) { this.registrantUserId = registrantUserId; }

    public String getLeaderNote() { return leaderNote; }
    public void setLeaderNote(String leaderNote) { this.leaderNote = leaderNote; }

    public String getSubmitStatus() { return submitStatus; }
    public void setSubmitStatus(String submitStatus) { this.submitStatus = submitStatus; }

    public Integer getStarred() { return starred; }
    public void setStarred(Integer starred) { this.starred = starred; }
    public Boolean getCanStar() { return canStar; }
    public void setCanStar(Boolean canStar) { this.canStar = canStar; }
}
