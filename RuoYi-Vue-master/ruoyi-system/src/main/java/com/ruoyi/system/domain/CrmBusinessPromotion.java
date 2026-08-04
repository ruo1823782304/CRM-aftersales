package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/** 商务推广对象 crm_business_promotion。 */
public class CrmBusinessPromotion extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    @Excel(name = "发文名称", sort = 1)
    private String publicationName;

    @Excel(name = "客户经理", sort = 2)
    private String serviceManager;

    private Long responsibleUserId;

    @Excel(name = "客户名称", sort = 3)
    private String customerName;

    @Excel(name = "产品名称", sort = 4)
    private String productName;

    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @Excel(name = "通知时间", sort = 5, width = 16, dateFormat = "yyyy-MM-dd")
    private Date notificationDate;

    @Excel(name = "跟进状态", sort = 6)
    private String followStatus;

    @Excel(name = "是否商务客户", sort = 7)
    private String isBusinessCustomer;

    @Excel(name = "报价", sort = 8, cellType = Excel.ColumnType.NUMERIC)
    private BigDecimal quotation;

    @Excel(name = "成交价", sort = 9, cellType = Excel.ColumnType.NUMERIC)
    private BigDecimal dealPrice;

    @Excel(name = "是否签署预售", sort = 10)
    private String isPresaleSigned;

    @Excel(name = "是否签署合同", sort = 11)
    private String isContractSigned;

    @Excel(name = "进度", sort = 12, width = 50)
    private String progress;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPublicationName() { return publicationName; }
    public void setPublicationName(String publicationName) { this.publicationName = publicationName; }
    public String getServiceManager() { return serviceManager; }
    public void setServiceManager(String serviceManager) { this.serviceManager = serviceManager; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public Date getNotificationDate() { return notificationDate; }
    public void setNotificationDate(Date notificationDate) { this.notificationDate = notificationDate; }
    public String getFollowStatus() { return followStatus; }
    public void setFollowStatus(String followStatus) { this.followStatus = followStatus; }
    public String getIsBusinessCustomer() { return isBusinessCustomer; }
    public void setIsBusinessCustomer(String isBusinessCustomer) { this.isBusinessCustomer = isBusinessCustomer; }
    public BigDecimal getQuotation() { return quotation; }
    public void setQuotation(BigDecimal quotation) { this.quotation = quotation; }
    public BigDecimal getDealPrice() { return dealPrice; }
    public void setDealPrice(BigDecimal dealPrice) { this.dealPrice = dealPrice; }
    public String getIsPresaleSigned() { return isPresaleSigned; }
    public void setIsPresaleSigned(String isPresaleSigned) { this.isPresaleSigned = isPresaleSigned; }
    public String getIsContractSigned() { return isContractSigned; }
    public void setIsContractSigned(String isContractSigned) { this.isContractSigned = isContractSigned; }
    public String getProgress() { return progress; }
    public void setProgress(String progress) { this.progress = progress; }
}
