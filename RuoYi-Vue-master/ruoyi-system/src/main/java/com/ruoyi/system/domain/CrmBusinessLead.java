package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import java.time.LocalDate;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/** 线索跟进对象 crm_business_lead。 */
// 旧周报快照仍可能携带废弃属性；仅忽略这些已移除字段，不改写历史快照。
@JsonIgnoreProperties({"leadStatus", "leadType", "leadCategory", "leadRegion", "businessDirection", "businessLine",
    "leadDescription", "productInfo", "ourParticipants", "externalParticipants", "externalParticipantTitles", "externalContact",
    "discoveryScenario", "expectedProjectDirector", "feedbackInfo", "registrant", "projectApprovalDate", "bidFlag",
    "currentStakeNumber", "freezeDeadline", "feedbackFrequency", "followUpPlan", "focusFlag", "expectedOutputAmount"})
public class CrmBusinessLead extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    @JsonIgnore
    private String leaderSummaryJson;
    @JsonIgnore
    public String getLeaderSummaryJson() { return leaderSummaryJson; }
    public void setLeaderSummaryJson(String value) { leaderSummaryJson = value; }

    private java.util.Map<String, Object> leaderSummaries = java.util.Collections.emptyMap();
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public java.util.Map<String, Object> getLeaderSummaries() { return leaderSummaries; }
    public void setLeaderSummaries(java.util.Map<String, Object> value) { leaderSummaries = value; }

    private String leaderSummaryVersion;
    private boolean leaderSummaryRead;
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public String getLeaderSummaryVersion() { return leaderSummaryVersion; }
    public void setLeaderSummaryVersion(String value) { leaderSummaryVersion = value; }
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public boolean isLeaderSummaryRead() { return leaderSummaryRead; }
    public void setLeaderSummaryRead(boolean value) { leaderSummaryRead = value; }

    private String leadDisposition;
    @Excel(name = "跟进情况", sort = 0, defaultValue = "跟进中", combo = { "线索放弃", "中标未签署合同", "中标已签署合同", "跟进中" })
    private String followUpStatus;
    private LocalDate unsignedAwardDate;
    @JsonIgnore
    private String signingDeadline;
    @JsonIgnore
    private Integer signingRemainingDays;
    private String followUpStatuses;
    @Excel(name = "产出（金额：万元）", sort = 4, cellType = Excel.ColumnType.NUMERIC)
    private BigDecimal outputAmount;
    private String contractSigned;
    @Excel(name = "合同编号", sort = 5)
    private String contractNo;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "预计签署时间", sort = 28, width = 16, dateFormat = "yyyy-MM-dd")
    private Date expectedSignDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "预计投果时间", sort = 29, width = 16, dateFormat = "yyyy-MM-dd")
    private Date expectedBidResultDate;
    private String contractCustomer;
    private String contractProduct;
    private boolean bidLinked;
    private boolean contractNeedsReview;


    @Excel(name = "客户性质", sort = 1, combo = { "无商务客户", "责任商务客户", "新客户", "非责任商务客户" })
    private String customerNature;
    @Excel(name = "推广产品", sort = 2, combo = {
        "制度升级", "版本升级类", "新品推广-S金数", "新品推广-财务公司EAST", "新品推广-数据治理",
        "新品推广-统一监管报送", "新品推广-一表通", "新品推广-征信", "功能改造类", "接口改造类"
    })
    private String promotionProduct;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "应完成时间", sort = 6, width = 16, dateFormat = "yyyy-MM-dd")
    private Date expectedCompletionDate;
    @Excel(name = "时间周期", sort = 7, cellType = Excel.ColumnType.NUMERIC, combo = { "14", "28", "42", "56" })
    private Integer cycleDays;
    @Excel(name = "是否需要变更", sort = 32, combo = { "是", "否" })
    private String needChange;
    @Excel(name = "是否生成变更", sort = 34, combo = { "是", "否" })
    private String generateChange;
    @Excel(name = "变更类型", sort = 33, combo = { "投标变更", "签合变更" })
    private String changeType;
    @Excel(name = "剩余时间", sort = 31, handler = SigningRemainingHandler.class, backgroundColor = org.apache.poi.ss.usermodel.IndexedColors.GREY_25_PERCENT)
    private Integer stageRemainingDays;
    @Excel(name = "截止时间", sort = 30, width = 16, dateFormat = "yyyy-MM-dd", backgroundColor = org.apache.poi.ss.usermodel.IndexedColors.GREY_25_PERCENT)
    private String stageDeadline;
    public String getStageDeadline() { return stageDeadline; }
    public void setStageDeadline(String value) { stageDeadline = value; }
    public String getChangeType() { return changeType; }
    public void setChangeType(String value) { changeType = value; }
    public Integer getStageRemainingDays() { return stageRemainingDays; }
    public void setStageRemainingDays(Integer value) { stageRemainingDays = value; }
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private LocalDate signingDueDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonIgnore
    private Date expectedChangeDate;
    @JsonIgnore
    private Integer changeCount;
    @JsonIgnore
    private String anomalyReason;
    @Excel(name = "当前节点", sort = 8, combo = { "立项", "交流", "预算", "报价", "投标", "投果-中标", "投果-败标" })
    private String currentStage;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "打桩日期", sort = 9, width = 16, dateFormat = "yyyy-MM-dd")
    private Date stakeDate;
    @JsonIgnore
    private String stakeStatus;
    @Excel(name = "交流群是否回传", sort = 10, combo = { "是", "否" })
    private String groupChatReturned;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "回传日期", sort = 11, width = 16, dateFormat = "yyyy-MM-dd")
    private Date returnDate;
    @JsonIgnore
    private String fiveStakeExecution;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonIgnore
    private Date fiveStakeDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonIgnore
    private Date fiveStakeReviewDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "搞清核心决策人打桩日期", sort = 12, width = 24, dateFormat = "yyyy-MM-dd")
    private Date decisionMakerStakeDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "搞清最主要竞争对手打桩日期", sort = 13, width = 24, dateFormat = "yyyy-MM-dd")
    private Date competitorStakeDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "谋定更高价格方案打桩日期", sort = 14, width = 24, dateFormat = "yyyy-MM-dd")
    private Date higherPricePlanStakeDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "谋定中标方案打桩日期", sort = 15, width = 24, dateFormat = "yyyy-MM-dd")
    private Date winningPlanStakeDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "拿谋定方案去影响核心决策人打桩日期", sort = 16, width = 24, dateFormat = "yyyy-MM-dd")
    private Date influenceDecisionMakerStakeDate;
    @Excel(name = "客户是否有预算", sort = 17, combo = { "是", "否" })
    private String customerHasBudget;
    @JsonAlias("customerHasIntendedVendor")
    @Excel(name = "我司是否是意向厂商", sort = 18, combo = { "是", "否" })
    private String ourCompanyIsIntendedVendor;
    @Excel(name = "工程是否握手", sort = 19, combo = { "是", "否" })
    private String projectHasHandshake;
    @Excel(name = "状态分类", sort = 20, combo = {
        "意向沟通", "方案交流", "关系建联", "需求确认", "采购竞争", "价格磋商", "预售沟通", "合同签署"
    })
    private String statusCategory;
    @Excel(name = "跟进情况说明", sort = 21, width = 40)
    private String followUpDescription;
    @Excel(name = "客户名称", sort = 22, width = 28)
    private String customerName;
    @Excel(name = "线索名称", sort = 23, width = 30)
    private String leadName;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private Date registrationDate;
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "确认线索日期", sort = 24, width = 16, dateFormat = "yyyy-MM-dd")
    private Date leadConfirmationDate;
    @Excel(name = "业务负责人", sort = 27)
    private String businessOwner;
    @Excel(name = "客户关系负责人", sort = 26)
    private String customerRelationOwner;
    private Long responsibleUserId;
    private String responsibleUserIds;
    @Excel(name = "线索编号", sort = 25)
    private String leadNumber;

    public static class SigningRemainingHandler implements com.ruoyi.common.utils.poi.ExcelHandlerAdapter
    {
        @Override
        public Object format(Object value, String[] args, org.apache.poi.ss.usermodel.Cell cell, org.apache.poi.ss.usermodel.Workbook workbook)
        {
            if (value == null) return "—";
            int days = ((Number) value).intValue();
            return days < 0 ? "超期 " + -(long) days + " 天" : days + " 天";
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    @JsonIgnore
    public LocalDate getUnsignedAwardDate() { return unsignedAwardDate; }
    public void setUnsignedAwardDate(LocalDate date) { this.unsignedAwardDate = date; }
    public String getSigningDeadline() { return signingDeadline; }
    public void setSigningDeadline(String deadline) { this.signingDeadline = deadline; }
    public Integer getSigningRemainingDays() { return signingRemainingDays; }
    public void setSigningRemainingDays(Integer days) { this.signingRemainingDays = days; }
    public String getFollowUpStatus() { return followUpStatus; }
    public void setFollowUpStatus(String status) { this.followUpStatus = status; }
    public String getFollowUpStatuses() { return followUpStatuses; }
    public void setFollowUpStatuses(String statuses) { this.followUpStatuses = statuses; }
    public String getLeadDisposition() { return leadDisposition; }
    public void setLeadDisposition(String leadDisposition) { this.leadDisposition = leadDisposition; }

    public BigDecimal getOutputAmount() { return outputAmount; }
    public void setOutputAmount(BigDecimal outputAmount) { this.outputAmount = outputAmount; }

    public String getContractSigned() { return contractSigned; }
    public void setContractSigned(String contractSigned) { this.contractSigned = contractSigned; }

    public String getContractNo() { return contractNo; }
    public void setContractNo(String contractNo) { this.contractNo = contractNo; }

    public Date getExpectedSignDate() { return expectedSignDate; }
    public void setExpectedSignDate(Date value) { expectedSignDate = value; }
    public Date getExpectedBidResultDate() { return expectedBidResultDate; }
    public void setExpectedBidResultDate(Date value) { expectedBidResultDate = value; }

    public String getContractCustomer() { return contractCustomer; }
    public void setContractCustomer(String contractCustomer) { this.contractCustomer = contractCustomer; }

    public String getContractProduct() { return contractProduct; }
    public void setContractProduct(String contractProduct) { this.contractProduct = contractProduct; }

    public boolean isBidLinked() { return bidLinked; }
    public void setBidLinked(boolean bidLinked) { this.bidLinked = bidLinked; }

    public boolean isContractNeedsReview() { return contractNeedsReview; }
    public void setContractNeedsReview(boolean contractNeedsReview) { this.contractNeedsReview = contractNeedsReview; }

    public String getCustomerNature() { return customerNature; }
    public void setCustomerNature(String customerNature) { this.customerNature = customerNature; }
    public String getPromotionProduct() { return promotionProduct; }
    public void setPromotionProduct(String promotionProduct) { this.promotionProduct = promotionProduct; }
    public Date getExpectedCompletionDate() { return expectedCompletionDate; }
    public void setExpectedCompletionDate(Date expectedCompletionDate) { this.expectedCompletionDate = expectedCompletionDate; }
    public Integer getCycleDays() { return cycleDays; }
    public void setCycleDays(Integer cycleDays) { this.cycleDays = cycleDays; }
    public String getNeedChange() { return needChange; }
    public void setNeedChange(String needChange) { this.needChange = needChange; }
    public String getGenerateChange() { return generateChange; }
    public void setGenerateChange(String value) { this.generateChange = value; }
    public LocalDate getSigningDueDate() { return signingDueDate; }
    public void setSigningDueDate(LocalDate value) { this.signingDueDate = value; }
    public Date getExpectedChangeDate() { return expectedChangeDate; }
    public void setExpectedChangeDate(Date expectedChangeDate) { this.expectedChangeDate = expectedChangeDate; }
    public Integer getChangeCount() { return changeCount; }
    public void setChangeCount(Integer changeCount) { this.changeCount = changeCount; }
    public String getAnomalyReason() { return anomalyReason; }
    public void setAnomalyReason(String anomalyReason) { this.anomalyReason = anomalyReason; }
    public String getCurrentStage() { return currentStage; }
    public void setCurrentStage(String currentStage) { this.currentStage = currentStage; }
    public Date getDecisionMakerStakeDate() { return decisionMakerStakeDate; }
    public void setDecisionMakerStakeDate(Date value) { decisionMakerStakeDate = value; }
    public Date getCompetitorStakeDate() { return competitorStakeDate; }
    public void setCompetitorStakeDate(Date value) { competitorStakeDate = value; }
    public Date getHigherPricePlanStakeDate() { return higherPricePlanStakeDate; }
    public void setHigherPricePlanStakeDate(Date value) { higherPricePlanStakeDate = value; }
    public Date getWinningPlanStakeDate() { return winningPlanStakeDate; }
    public void setWinningPlanStakeDate(Date value) { winningPlanStakeDate = value; }
    public Date getInfluenceDecisionMakerStakeDate() { return influenceDecisionMakerStakeDate; }
    public void setInfluenceDecisionMakerStakeDate(Date value) { influenceDecisionMakerStakeDate = value; }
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
    public String getCustomerHasBudget() { return customerHasBudget; }
    public void setCustomerHasBudget(String customerHasBudget) { this.customerHasBudget = customerHasBudget; }
    public String getOurCompanyIsIntendedVendor() { return ourCompanyIsIntendedVendor; }
    public void setOurCompanyIsIntendedVendor(String ourCompanyIsIntendedVendor) { this.ourCompanyIsIntendedVendor = ourCompanyIsIntendedVendor; }
    public String getProjectHasHandshake() { return projectHasHandshake; }
    public void setProjectHasHandshake(String projectHasHandshake) { this.projectHasHandshake = projectHasHandshake; }
    public String getStatusCategory() { return statusCategory; }
    public void setStatusCategory(String statusCategory) { this.statusCategory = statusCategory; }
    public String getFollowUpDescription() { return followUpDescription; }
    public void setFollowUpDescription(String followUpDescription) { this.followUpDescription = followUpDescription; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getLeadName() { return leadName; }
    public void setLeadName(String leadName) { this.leadName = leadName; }
    public Date getRegistrationDate() { return registrationDate; }
    public void setRegistrationDate(Date registrationDate) { this.registrationDate = registrationDate; }
    public Date getLeadConfirmationDate() { return leadConfirmationDate; }
    public void setLeadConfirmationDate(Date leadConfirmationDate) { this.leadConfirmationDate = leadConfirmationDate; }
    public String getBusinessOwner() { return businessOwner; }
    public void setBusinessOwner(String businessOwner) { this.businessOwner = businessOwner; }
    public String getCustomerRelationOwner() { return customerRelationOwner; }
    public void setCustomerRelationOwner(String customerRelationOwner) { this.customerRelationOwner = customerRelationOwner; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public String getResponsibleUserIds() { return responsibleUserIds; }
    public void setResponsibleUserIds(String responsibleUserIds) { this.responsibleUserIds = responsibleUserIds; }
    public String getLeadNumber() { return leadNumber; }
    public void setLeadNumber(String leadNumber) { this.leadNumber = leadNumber; }
}
