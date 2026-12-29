package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/** 中标信息对象 crm_bid_info。 */
public class CrmBidInfo extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    @Excel(name = "中标时间", sort = 1)
    private String bidTimeType;

    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "中标日期", sort = 2, width = 16, dateFormat = "yyyy-MM-dd")
    private Date bidDate;

    @Excel(name = "客户名称", sort = 3)
    private String customerName;

    @Excel(name = "线索编号", sort = 4)
    private String leadNumber;

    @Excel(name = "线索名称", sort = 5)
    private String leadName;

    @Excel(name = "客户关系责任人", sort = 6)
    private String customerRelationOwner;

    private Long responsibleUserId;

    @Excel(name = "中标金额", sort = 7, cellType = Excel.ColumnType.NUMERIC)
    private BigDecimal bidAmount;

    @Excel(name = "合同是否已签署", sort = 8)
    private String contractSigned;

    @Excel(name = "合同编号", sort = 9)
    private String contractNo;

    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "合同签署日期", sort = 10, width = 16, dateFormat = "yyyy-MM-dd")
    private Date contractSignDate;

    @Excel(name = "产品名称", sort = 11, wrapText = true)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    private String productName;

    @Excel(name = "前后期状态", sort = 12, wrapText = true)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    private String phaseStatus;

    public String getProductName() { return productName; }
    public void setProductName(String value) { productName = value; }
    public String getPhaseStatus() { return phaseStatus; }
    public void setPhaseStatus(String value) { phaseStatus = value; }

    private Integer importYear;
    /** 查询字段，格式 yyyy-MM。 */
    private String bidMonth;
    /** 查询字段，中标年份。 */
    private Integer bidYear;
    private boolean contractNeedsReview;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getBidTimeType() { return bidTimeType; }
    public void setBidTimeType(String bidTimeType) { this.bidTimeType = bidTimeType; }
    public Date getBidDate() { return bidDate; }
    public void setBidDate(Date bidDate) { this.bidDate = bidDate; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getLeadNumber() { return leadNumber; }
    public void setLeadNumber(String leadNumber) { this.leadNumber = leadNumber; }
    public String getLeadName() { return leadName; }
    public void setLeadName(String leadName) { this.leadName = leadName; }
    public String getCustomerRelationOwner() { return customerRelationOwner; }
    public void setCustomerRelationOwner(String customerRelationOwner) { this.customerRelationOwner = customerRelationOwner; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public BigDecimal getBidAmount() { return bidAmount; }
    public void setBidAmount(BigDecimal bidAmount) { this.bidAmount = bidAmount; }
    public boolean isContractNeedsReview() { return contractNeedsReview; }
    public void setContractNeedsReview(boolean contractNeedsReview) { this.contractNeedsReview = contractNeedsReview; }

    public String getContractNo() { return contractNo; }
    public void setContractNo(String contractNo) { this.contractNo = contractNo; }
    public Date getContractSignDate() { return contractSignDate; }
    public void setContractSignDate(Date contractSignDate) { this.contractSignDate = contractSignDate; }
    public String getContractSigned() { return contractSigned; }
    public void setContractSigned(String contractSigned) { this.contractSigned = contractSigned; }
    public Integer getImportYear() { return importYear; }
    public void setImportYear(Integer importYear) { this.importYear = importYear; }
    public String getBidMonth() { return bidMonth; }
    public void setBidMonth(String bidMonth) { this.bidMonth = bidMonth; }
    public Integer getBidYear() { return bidYear; }
    public void setBidYear(Integer bidYear) { this.bidYear = bidYear; }
}
