package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 合同管理对象 crm_contract
 */
public class CrmContract extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 关注标识 */
    @Excel(name = "关注标识", sort = 1)
    private String focus;

    /** 客户经理 */
    @Excel(name = "客户经理", sort = 2)
    private String responsible;

    /** 负责人用户ID */
    private Long responsibleUserId;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 3)
    private String customerName;

    /** 产品模块 */
    @Excel(name = "产品模块", sort = 4)
    private String productMode;

    /** 是否能正常签署 */
    @Excel(name = "是否能正常签署", sort = 5)
    private String canSign;

    /** 预计签署时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "预计签署时间", sort = 7, width = 30, dateFormat = "yyyy-MM-dd")
    private Date signDate;

    /** 预测维护金额 */
    @Excel(name = "预测维护金额", sort = 8)
    private BigDecimal estimatedAmount;

    /** 预计/实际签署金额 */
    @Excel(name = "预计/实际签署金额", sort = 9)
    private BigDecimal actualAmount;

    /** 差异金额 */
    @Excel(name = "差异金额", sort = 10)
    private BigDecimal diffAmount;

    /** 本年预计开票金额 */
    @Excel(name = "本年预计开票金额", sort = 11)
    private BigDecimal annualInvoiceAmount;

    /** 维护开始时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护开始时间", sort = 12, width = 30, dateFormat = "yyyy-MM-dd")
    private Date maintainStart;

    /** 维护结束时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护结束时间", sort = 13, width = 30, dateFormat = "yyyy-MM-dd")
    private Date maintainEnd;

    /** 90D 任务是否完成 */
    @Excel(name = "90D 任务是否完成", sort = 14)
    private String task90d;

    /** 60D 任务是否完成 */
    @Excel(name = "60D 任务是否完成", sort = 15)
    private String task60d;

    /** 30D 任务是否完成 */
    @Excel(name = "30D 任务是否完成", sort = 16)
    private String task30d;

    /** 0D 任务是否完成 */
    @Excel(name = "0D 任务是否完成", sort = 17)
    private String task0d;

    /** 目前进度 */
    @Excel(name = "目前进度", sort = 18)
    private String currentStatus;

    /** 合同编号 */
    @Excel(name = "合同编号", sort = 19)
    private String contractNo;

    /** 签署金额变更方向(增加/减少/相等) —— 系统自动计算 */
    @Excel(name = "签署金额变更方向", sort = 20)
    private String amountChangeDirection;

    /** 签署金额变更原因 —— 用户填写，年底对账用 */
    @Excel(name = "签署金额变更原因", sort = 21)
    private String amountChangeReason;

    /** 特殊异常确认(无需确认/已确认) —— 列表默认隐藏 */
    private String specialAnomalyConfirm;

    /** 是否签署预售(是/否) —— 已超期异常填写 */
    private String presaleSigned;

    /** 预售到期时间 —— 已超期异常填写 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date presaleExpireDate;

    /** 看板"预测维度"下钻用的合成查询条件（应完成/已完成/待完成/超期待完成/正常待完成/不能完成）；非数据库列 */
    private String forecastStatus;

    // ===================== getters / setters =====================

    public void setId(Long id)               { this.id = id; }
    public Long getId()                      { return id; }

    public void setFocus(String focus)        { this.focus = focus; }
    public String getFocus()                 { return focus; }

    public void setResponsible(String responsible) { this.responsible = responsible; }
    public String getResponsible()           { return responsible; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public Long getResponsibleUserId()       { return responsibleUserId; }

    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerName()          { return customerName; }

    public void setProductMode(String productMode) { this.productMode = productMode; }
    public String getProductMode()           { return productMode; }

    public void setCanSign(String canSign)   { this.canSign = canSign; }
    public String getCanSign()               { return canSign; }

    public void setSignDate(Date signDate)   { this.signDate = signDate; }
    public Date getSignDate()                { return signDate; }

    public void setEstimatedAmount(BigDecimal estimatedAmount) { this.estimatedAmount = estimatedAmount; }
    public BigDecimal getEstimatedAmount()   { return estimatedAmount; }

    public void setActualAmount(BigDecimal actualAmount) { this.actualAmount = actualAmount; }
    public BigDecimal getActualAmount()      { return actualAmount; }

    public void setDiffAmount(BigDecimal diffAmount) { this.diffAmount = diffAmount; }
    public BigDecimal getDiffAmount()        { return diffAmount; }

    public void setAnnualInvoiceAmount(BigDecimal annualInvoiceAmount) { this.annualInvoiceAmount = annualInvoiceAmount; }
    public BigDecimal getAnnualInvoiceAmount() { return annualInvoiceAmount; }

    public void setMaintainStart(Date maintainStart) { this.maintainStart = maintainStart; }
    public Date getMaintainStart()           { return maintainStart; }

    public void setMaintainEnd(Date maintainEnd) { this.maintainEnd = maintainEnd; }
    public Date getMaintainEnd()             { return maintainEnd; }

    public void setTask90d(String task90d)   { this.task90d = task90d; }
    public String getTask90d()               { return task90d; }

    public void setTask60d(String task60d)   { this.task60d = task60d; }
    public String getTask60d()               { return task60d; }

    public void setTask30d(String task30d)   { this.task30d = task30d; }
    public String getTask30d()               { return task30d; }

    public void setTask0d(String task0d)     { this.task0d = task0d; }
    public String getTask0d()                { return task0d; }

    public void setCurrentStatus(String currentStatus) { this.currentStatus = currentStatus; }
    public String getCurrentStatus()         { return currentStatus; }

    public void setContractNo(String contractNo) { this.contractNo = contractNo; }
    public String getContractNo()            { return contractNo; }

    public void setAmountChangeDirection(String amountChangeDirection) { this.amountChangeDirection = amountChangeDirection; }
    public String getAmountChangeDirection() { return amountChangeDirection; }

    public void setAmountChangeReason(String amountChangeReason) { this.amountChangeReason = amountChangeReason; }
    public String getAmountChangeReason()    { return amountChangeReason; }

    public void setSpecialAnomalyConfirm(String specialAnomalyConfirm) { this.specialAnomalyConfirm = specialAnomalyConfirm; }
    public String getSpecialAnomalyConfirm() { return specialAnomalyConfirm; }

    public void setPresaleSigned(String presaleSigned) { this.presaleSigned = presaleSigned; }
    public String getPresaleSigned()         { return presaleSigned; }

    public void setPresaleExpireDate(Date presaleExpireDate) { this.presaleExpireDate = presaleExpireDate; }
    public Date getPresaleExpireDate()       { return presaleExpireDate; }

    public void setForecastStatus(String forecastStatus) { this.forecastStatus = forecastStatus; }
    public String getForecastStatus()        { return forecastStatus; }

    @Override
    public String toString() {
        return new ToStringBuilder(this, ToStringStyle.MULTI_LINE_STYLE)
            .append("id", getId())
            .append("focus", getFocus())
            .append("responsible", getResponsible())
            .append("customerName", getCustomerName())
            .append("productMode", getProductMode())
            .append("canSign", getCanSign())
            .append("signDate", getSignDate())
            .append("estimatedAmount", getEstimatedAmount())
            .append("actualAmount", getActualAmount())
            .append("diffAmount", getDiffAmount())
            .append("annualInvoiceAmount", getAnnualInvoiceAmount())
            .append("maintainStart", getMaintainStart())
            .append("maintainEnd", getMaintainEnd())
            .append("task90d", getTask90d())
            .append("task60d", getTask60d())
            .append("task30d", getTask30d())
            .append("task0d", getTask0d())
            .append("currentStatus", getCurrentStatus())
            .append("contractNo", getContractNo())
            .append("amountChangeDirection", getAmountChangeDirection())
            .append("amountChangeReason", getAmountChangeReason())
            .append("specialAnomalyConfirm", getSpecialAnomalyConfirm())
            .append("presaleSigned", getPresaleSigned())
            .append("presaleExpireDate", getPresaleExpireDate())
            .append("createTime", getCreateTime())
            .append("updateTime", getUpdateTime())
            .toString();
    }
}
