package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/** 线索跟进对象 crm_business_lead。 */
public class CrmBusinessLead extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    @Excel(name = "客户性质", sort = 1)
    private String customerNature;
    @Excel(name = "推广产品", sort = 2)
    private String promotionProduct;
    @Excel(name = "预计产出\n（金额：万元）", sort = 3, cellType = Excel.ColumnType.NUMERIC)
    private BigDecimal expectedOutputAmount;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "应完成时间", sort = 4, width = 16, dateFormat = "yyyy-MM-dd")
    private Date expectedCompletionDate;
    @Excel(name = "时间周期", sort = 5, cellType = Excel.ColumnType.NUMERIC)
    private Integer cycleDays;
    @Excel(name = "是否需要变更", sort = 6)
    private String needChange;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "预计变更时间", sort = 7, width = 16, dateFormat = "yyyy-MM-dd")
    private Date expectedChangeDate;
    @Excel(name = "变更次数", sort = 8, cellType = Excel.ColumnType.NUMERIC)
    private Integer changeCount;
    @Excel(name = "异常原因", sort = 9, width = 30)
    private String anomalyReason;
    @Excel(name = "当前节点", sort = 10)
    private String currentStage;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "打桩日期", sort = 11, width = 16, dateFormat = "yyyy-MM-dd")
    private Date stakeDate;
    @Excel(name = "打桩情况", sort = 12, width = 30)
    private String stakeStatus;
    @Excel(name = "交流群是否回传", sort = 13)
    private String groupChatReturned;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "回传日期", sort = 14, width = 16, dateFormat = "yyyy-MM-dd")
    private Date returnDate;
    @Excel(name = "五个桩子执行情况", sort = 15, width = 28)
    private String fiveStakeExecution;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "五个桩子打桩日期", sort = 16, width = 18, dateFormat = "yyyy-MM-dd")
    private Date fiveStakeDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "五个桩子review日期", sort = 17, width = 20, dateFormat = "yyyy-MM-dd")
    private Date fiveStakeReviewDate;
    @Excel(name = "状态分类", sort = 18)
    private String statusCategory;
    @Excel(name = "跟进情况说明", sort = 19, width = 40)
    private String followUpDescription;
    @Excel(name = "线索状态", sort = 20)
    private String leadStatus;
    @Excel(name = "线索类型", sort = 21)
    private String leadType;
    @Excel(name = "线索分类", sort = 22)
    private String leadCategory;
    @Excel(name = "客户名称", sort = 23, width = 28)
    private String customerName;
    @Excel(name = "线索区域", sort = 24)
    private String leadRegion;
    @Excel(name = "业务方向", sort = 25)
    private String businessDirection;
    @Excel(name = "业务条线", sort = 26)
    private String businessLine;
    @Excel(name = "线索描述", sort = 27, width = 40)
    private String leadDescription;
    @Excel(name = "产品信息", sort = 28, width = 30)
    private String productInfo;
    @Excel(name = "线索名称", sort = 29, width = 30)
    private String leadName;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "登记日期", sort = 30, width = 16, dateFormat = "yyyy-MM-dd")
    private Date registrationDate;
    @Excel(name = "我方参与人", sort = 31)
    private String ourParticipants;
    @Excel(name = "外方参与人", sort = 32)
    private String externalParticipants;
    @Excel(name = "外方参与人职务", sort = 33)
    private String externalParticipantTitles;
    @Excel(name = "外方参与联系方式", sort = 34)
    private String externalContact;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "确认线索日期", sort = 35, width = 16, dateFormat = "yyyy-MM-dd")
    private Date leadConfirmationDate;
    @Excel(name = "发现场景", sort = 36)
    private String discoveryScenario;
    @Excel(name = "预计项目总监", sort = 37)
    private String expectedProjectDirector;
    @Excel(name = "反馈信息", sort = 38, width = 30)
    private String feedbackInfo;
    @Excel(name = "登记人", sort = 39)
    private String registrant;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "立项日期", sort = 40, width = 16, dateFormat = "yyyy-MM-dd")
    private Date projectApprovalDate;
    @Excel(name = "业务负责人", sort = 41)
    private String businessOwner;
    @Excel(name = "客户关系负责人", sort = 42)
    private String customerRelationOwner;
    private Long responsibleUserId;
    private String responsibleUserIds;
    @Excel(name = "是否投标", sort = 43)
    private String bidFlag;
    @Excel(name = "当前桩子编号", sort = 44)
    private String currentStakeNumber;
    @Excel(name = "线索编号", sort = 45)
    private String leadNumber;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "冻结截止日期", sort = 46, width = 16, dateFormat = "yyyy-MM-dd")
    private Date freezeDeadline;
    @Excel(name = "反馈频度", sort = 47)
    private String feedbackFrequency;
    @Excel(name = "后续计划说明", sort = 48, width = 40)
    private String followUpPlan;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCustomerNature() { return customerNature; }
    public void setCustomerNature(String customerNature) { this.customerNature = customerNature; }
    public String getPromotionProduct() { return promotionProduct; }
    public void setPromotionProduct(String promotionProduct) { this.promotionProduct = promotionProduct; }
    public BigDecimal getExpectedOutputAmount() { return expectedOutputAmount; }
    public void setExpectedOutputAmount(BigDecimal expectedOutputAmount) { this.expectedOutputAmount = expectedOutputAmount; }
    public Date getExpectedCompletionDate() { return expectedCompletionDate; }
    public void setExpectedCompletionDate(Date expectedCompletionDate) { this.expectedCompletionDate = expectedCompletionDate; }
    public Integer getCycleDays() { return cycleDays; }
    public void setCycleDays(Integer cycleDays) { this.cycleDays = cycleDays; }
    public String getNeedChange() { return needChange; }
    public void setNeedChange(String needChange) { this.needChange = needChange; }
    public Date getExpectedChangeDate() { return expectedChangeDate; }
    public void setExpectedChangeDate(Date expectedChangeDate) { this.expectedChangeDate = expectedChangeDate; }
    public Integer getChangeCount() { return changeCount; }
    public void setChangeCount(Integer changeCount) { this.changeCount = changeCount; }
    public String getAnomalyReason() { return anomalyReason; }
    public void setAnomalyReason(String anomalyReason) { this.anomalyReason = anomalyReason; }
    public String getCurrentStage() { return currentStage; }
    public void setCurrentStage(String currentStage) { this.currentStage = currentStage; }
    public Date getStakeDate() { return stakeDate; }
    public void setStakeDate(Date stakeDate) { this.stakeDate = stakeDate; }
    public String getStakeStatus() { return stakeStatus; }
    public void setStakeStatus(String stakeStatus) { this.stakeStatus = stakeStatus; }
    public String getGroupChatReturned() { return groupChatReturned; }
    public void setGroupChatReturned(String groupChatReturned) { this.groupChatReturned = groupChatReturned; }
    public Date getReturnDate() { return returnDate; }
    public void setReturnDate(Date returnDate) { this.returnDate = returnDate; }
    public String getFiveStakeExecution() { return fiveStakeExecution; }
    public void setFiveStakeExecution(String fiveStakeExecution) { this.fiveStakeExecution = fiveStakeExecution; }
    public Date getFiveStakeDate() { return fiveStakeDate; }
    public void setFiveStakeDate(Date fiveStakeDate) { this.fiveStakeDate = fiveStakeDate; }
    public Date getFiveStakeReviewDate() { return fiveStakeReviewDate; }
    public void setFiveStakeReviewDate(Date fiveStakeReviewDate) { this.fiveStakeReviewDate = fiveStakeReviewDate; }
    public String getStatusCategory() { return statusCategory; }
    public void setStatusCategory(String statusCategory) { this.statusCategory = statusCategory; }
    public String getFollowUpDescription() { return followUpDescription; }
    public void setFollowUpDescription(String followUpDescription) { this.followUpDescription = followUpDescription; }
    public String getLeadStatus() { return leadStatus; }
    public void setLeadStatus(String leadStatus) { this.leadStatus = leadStatus; }
    public String getLeadType() { return leadType; }
    public void setLeadType(String leadType) { this.leadType = leadType; }
    public String getLeadCategory() { return leadCategory; }
    public void setLeadCategory(String leadCategory) { this.leadCategory = leadCategory; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getLeadRegion() { return leadRegion; }
    public void setLeadRegion(String leadRegion) { this.leadRegion = leadRegion; }
    public String getBusinessDirection() { return businessDirection; }
    public void setBusinessDirection(String businessDirection) { this.businessDirection = businessDirection; }
    public String getBusinessLine() { return businessLine; }
    public void setBusinessLine(String businessLine) { this.businessLine = businessLine; }
    public String getLeadDescription() { return leadDescription; }
    public void setLeadDescription(String leadDescription) { this.leadDescription = leadDescription; }
    public String getProductInfo() { return productInfo; }
    public void setProductInfo(String productInfo) { this.productInfo = productInfo; }
    public String getLeadName() { return leadName; }
    public void setLeadName(String leadName) { this.leadName = leadName; }
    public Date getRegistrationDate() { return registrationDate; }
    public void setRegistrationDate(Date registrationDate) { this.registrationDate = registrationDate; }
    public String getOurParticipants() { return ourParticipants; }
    public void setOurParticipants(String ourParticipants) { this.ourParticipants = ourParticipants; }
    public String getExternalParticipants() { return externalParticipants; }
    public void setExternalParticipants(String externalParticipants) { this.externalParticipants = externalParticipants; }
    public String getExternalParticipantTitles() { return externalParticipantTitles; }
    public void setExternalParticipantTitles(String externalParticipantTitles) { this.externalParticipantTitles = externalParticipantTitles; }
    public String getExternalContact() { return externalContact; }
    public void setExternalContact(String externalContact) { this.externalContact = externalContact; }
    public Date getLeadConfirmationDate() { return leadConfirmationDate; }
    public void setLeadConfirmationDate(Date leadConfirmationDate) { this.leadConfirmationDate = leadConfirmationDate; }
    public String getDiscoveryScenario() { return discoveryScenario; }
    public void setDiscoveryScenario(String discoveryScenario) { this.discoveryScenario = discoveryScenario; }
    public String getExpectedProjectDirector() { return expectedProjectDirector; }
    public void setExpectedProjectDirector(String expectedProjectDirector) { this.expectedProjectDirector = expectedProjectDirector; }
    public String getFeedbackInfo() { return feedbackInfo; }
    public void setFeedbackInfo(String feedbackInfo) { this.feedbackInfo = feedbackInfo; }
    public String getRegistrant() { return registrant; }
    public void setRegistrant(String registrant) { this.registrant = registrant; }
    public Date getProjectApprovalDate() { return projectApprovalDate; }
    public void setProjectApprovalDate(Date projectApprovalDate) { this.projectApprovalDate = projectApprovalDate; }
    public String getBusinessOwner() { return businessOwner; }
    public void setBusinessOwner(String businessOwner) { this.businessOwner = businessOwner; }
    public String getCustomerRelationOwner() { return customerRelationOwner; }
    public void setCustomerRelationOwner(String customerRelationOwner) { this.customerRelationOwner = customerRelationOwner; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public String getResponsibleUserIds() { return responsibleUserIds; }
    public void setResponsibleUserIds(String responsibleUserIds) { this.responsibleUserIds = responsibleUserIds; }
    public String getBidFlag() { return bidFlag; }
    public void setBidFlag(String bidFlag) { this.bidFlag = bidFlag; }
    public String getCurrentStakeNumber() { return currentStakeNumber; }
    public void setCurrentStakeNumber(String currentStakeNumber) { this.currentStakeNumber = currentStakeNumber; }
    public String getLeadNumber() { return leadNumber; }
    public void setLeadNumber(String leadNumber) { this.leadNumber = leadNumber; }
    public Date getFreezeDeadline() { return freezeDeadline; }
    public void setFreezeDeadline(Date freezeDeadline) { this.freezeDeadline = freezeDeadline; }
    public String getFeedbackFrequency() { return feedbackFrequency; }
    public void setFeedbackFrequency(String feedbackFrequency) { this.feedbackFrequency = feedbackFrequency; }
    public String getFollowUpPlan() { return followUpPlan; }
    public void setFollowUpPlan(String followUpPlan) { this.followUpPlan = followUpPlan; }
}
