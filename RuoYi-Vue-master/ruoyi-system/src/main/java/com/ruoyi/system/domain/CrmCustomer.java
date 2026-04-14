package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 客户管理对象 crm_customer
 */
public class CrmCustomer extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 客户经理 */
    @Excel(name = "客户经理", sort = 1)
    private String customerManager;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 2)
    private String customerName;

    /** 客户机构类型 */
    @Excel(name = "客户机构类型", sort = 3)
    private String customerType;

    /** 客户级别 */
    @Excel(name = "客户级别", sort = 4)
    private String customerLevel;

    /** 客户地区 */
    @Excel(name = "客户地区", sort = 5)
    private String customerArea;

    /** 产品模块 */
    @Excel(name = "产品模块", sort = 6)
    private String productModule;

    /** 版本 */
    @Excel(name = "版本", sort = 7)
    private String version;

    /** 是否收费模块 */
    @Excel(name = "是否收费模块", sort = 8)
    private String isPaidModule;

    /** 目前补丁 */
    @Excel(name = "目前补丁", sort = 9)
    private String currentPatch;

    /** 维护开始时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护开始时间", sort = 10, dateFormat = "yyyy-MM-dd")
    private Date maintainStart;

    /** 维护结束时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护结束时间", sort = 11, dateFormat = "yyyy-MM-dd")
    private Date maintainEnd;

    /** 维护金额 */
    @Excel(name = "维护金额", sort = 12)
    private BigDecimal maintainAmount;

    /** 状态（0正常 1停用） */
    private String status;

    public void setId(Long id) { this.id = id; }
    public Long getId() { return id; }

    public void setCustomerManager(String customerManager) { this.customerManager = customerManager; }
    public String getCustomerManager() { return customerManager; }

    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerName() { return customerName; }

    public void setCustomerType(String customerType) { this.customerType = customerType; }
    public String getCustomerType() { return customerType; }

    public void setCustomerLevel(String customerLevel) { this.customerLevel = customerLevel; }
    public String getCustomerLevel() { return customerLevel; }

    public void setCustomerArea(String customerArea) { this.customerArea = customerArea; }
    public String getCustomerArea() { return customerArea; }

    public void setProductModule(String productModule) { this.productModule = productModule; }
    public String getProductModule() { return productModule; }

    public void setVersion(String version) { this.version = version; }
    public String getVersion() { return version; }

    public void setIsPaidModule(String isPaidModule) { this.isPaidModule = isPaidModule; }
    public String getIsPaidModule() { return isPaidModule; }

    public void setCurrentPatch(String currentPatch) { this.currentPatch = currentPatch; }
    public String getCurrentPatch() { return currentPatch; }

    public void setMaintainStart(Date maintainStart) { this.maintainStart = maintainStart; }
    public Date getMaintainStart() { return maintainStart; }

    public void setMaintainEnd(Date maintainEnd) { this.maintainEnd = maintainEnd; }
    public Date getMaintainEnd() { return maintainEnd; }

    public void setMaintainAmount(BigDecimal maintainAmount) { this.maintainAmount = maintainAmount; }
    public BigDecimal getMaintainAmount() { return maintainAmount; }

    public void setStatus(String status) { this.status = status; }
    public String getStatus() { return status; }
}
