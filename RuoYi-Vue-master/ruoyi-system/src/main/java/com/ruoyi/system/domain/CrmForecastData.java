package com.ruoyi.system.domain;

import java.math.BigDecimal;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 月度预测数据明细对象 crm_forecast_data
 */
public class CrmForecastData extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 关联上传记录ID */
    private Long uploadId;

    /** 批次号 */
    private String batchNo;

    /** 预测月份(yyyy-MM) */
    private String forecastMonth;

    /** 表类型(xinqian/kaipiao_stock/huikuan_stock) */
    private String sheetType;

    /** 行号 */
    private Integer rowIndex;

    /** 行数据JSON */
    private String dataJson;

    /** 完成情况(预测本月完成/已完成/本月不可完成) */
    private String completeStatus;

    /** 业务主键(导入去重/覆盖用) */
    private String businessKey;

    /** 责任人(冗余) */
    private String responsible;

    /** 责任人用户ID(冗余) */
    private Long responsibleUserId;

    /** 责任人部门ID(冗余) */
    private Long responsibleDeptId;

    /** 客户名称(冗余) */
    private String customerName;

    /** 产品模块(冗余) */
    private String productModule;

    /** 合同编号(冗余) */
    private String contractNo;

    /** 回款笔次(冗余) */
    private String paymentRound;

    /** 合同类型/款项类型(冗余) */
    private String category;

    /** 口径金额(冗余) */
    private BigDecimal amount;

    /** 收入(冗余) */
    private BigDecimal income;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUploadId() { return uploadId; }
    public void setUploadId(Long uploadId) { this.uploadId = uploadId; }

    public String getBatchNo() { return batchNo; }
    public void setBatchNo(String batchNo) { this.batchNo = batchNo; }

    public String getForecastMonth() { return forecastMonth; }
    public void setForecastMonth(String forecastMonth) { this.forecastMonth = forecastMonth; }

    public String getSheetType() { return sheetType; }
    public void setSheetType(String sheetType) { this.sheetType = sheetType; }

    public Integer getRowIndex() { return rowIndex; }
    public void setRowIndex(Integer rowIndex) { this.rowIndex = rowIndex; }

    public String getDataJson() { return dataJson; }
    public void setDataJson(String dataJson) { this.dataJson = dataJson; }

    public String getCompleteStatus() { return completeStatus; }
    public void setCompleteStatus(String completeStatus) { this.completeStatus = completeStatus; }

    public String getBusinessKey() { return businessKey; }
    public void setBusinessKey(String businessKey) { this.businessKey = businessKey; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public Long getResponsibleDeptId() { return responsibleDeptId; }
    public void setResponsibleDeptId(Long responsibleDeptId) { this.responsibleDeptId = responsibleDeptId; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProductModule() { return productModule; }
    public void setProductModule(String productModule) { this.productModule = productModule; }

    public String getContractNo() { return contractNo; }
    public void setContractNo(String contractNo) { this.contractNo = contractNo; }

    public String getPaymentRound() { return paymentRound; }
    public void setPaymentRound(String paymentRound) { this.paymentRound = paymentRound; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public BigDecimal getIncome() { return income; }
    public void setIncome(BigDecimal income) { this.income = income; }
}
