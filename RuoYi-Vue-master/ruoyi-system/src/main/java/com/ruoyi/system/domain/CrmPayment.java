package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 回款管理对象 crm_payment
 */
public class CrmPayment extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 9)
    private String customerName;

    /** 款项类型 */
    @Excel(name = "款项类型", sort = 1)
    private String paymentType;

    /** 回款笔次 */
    @Excel(name = "回款笔次", sort = 14)
    private String paymentRound;

    /** 应付金额 */
    @Excel(name = "应付金额", sort = 16)
    private BigDecimal amount;

    /** 实际回款金额（旧字段，保留兼容） */
    private BigDecimal paidAmount;

    /** 是否需要回款（旧字段，保留兼容） */
    private String paid;

    /** 回款日期（旧字段，保留兼容） */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date paymentDate;

    /** 回款责任人 */
    @Excel(name = "回款责任人", sort = 17)
    private String responsible;
    /** 负责人用户ID */
    private Long responsibleUserId;

    /** 周报状态（旧字段，保留兼容） */
    private String weeklyStatus;

    /** 是否需要变更（是/否） */
    @Excel(name = "是否需要变更", sort = 2)
    private String needChange;

    /** 是否生成变更（是/否）—— 仅 needChange=是 时填写，两者皆是触发生成变更；列表默认隐藏，不入导入模板 */
    private String generateChange;

    /** 预计变更时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "预计变更时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 3)
    private Date expectedChangeTime;

    /** 变更原因 */
    @Excel(name = "变更原因", sort = 4)
    private String changeReason;

    /** 本次变更次数 */
    @Excel(name = "本次变更次数", sort = 5)
    private Integer changeCount;

    /** 累积变更时间 */
    @Excel(name = "累积变更时间", sort = 6)
    private String cumulativeChangeTime;

    /** 关注标识 */
    @Excel(name = "关注标识", sort = 7)
    private String focus;

    /** 应回款时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "应回款时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 8)
    private Date paymentDueDate;

    /** 实回款时间（隐藏字段，源数据导入；不入导入/导出模板，供 G-2 当年筛选/G-3 判 focus 用） */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date actualPaymentTime;

    /** 合同编号 */
    @Excel(name = "合同编号", sort = 10)
    private String contractNo;

    /** 合同名称 */
    @Excel(name = "合同名称", sort = 11)
    private String contractName;

    /** 合同金额 */
    @Excel(name = "合同金额", sort = 13)
    private BigDecimal contractAmount;

    /** 支付条件 */
    @Excel(name = "支付条件", sort = 15)
    private String paymentCondition;

    /** 开票时间（旧字段，保留兼容，不参与导入导出） */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date invoiceTime;

    /** 第一次应回款时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "第一次应回款时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 12)
    private Date firstPaymentTime;

    // ===================== getter / setter =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getPaymentType() { return paymentType; }
    public void setPaymentType(String paymentType) { this.paymentType = paymentType; }

    public String getPaymentRound() { return paymentRound; }
    public void setPaymentRound(String paymentRound) { this.paymentRound = paymentRound; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }

    public String getPaid() { return paid; }
    public void setPaid(String paid) { this.paid = paid; }

    public Date getPaymentDate() { return paymentDate; }
    public void setPaymentDate(Date paymentDate) { this.paymentDate = paymentDate; }

    public String getResponsible() { return responsible; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }
    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public String getWeeklyStatus() { return weeklyStatus; }
    public void setWeeklyStatus(String weeklyStatus) { this.weeklyStatus = weeklyStatus; }

    public String getNeedChange() { return needChange; }
    public void setNeedChange(String needChange) { this.needChange = needChange; }

    public String getGenerateChange() { return generateChange; }
    public void setGenerateChange(String generateChange) { this.generateChange = generateChange; }

    public Date getExpectedChangeTime() { return expectedChangeTime; }
    public void setExpectedChangeTime(Date expectedChangeTime) { this.expectedChangeTime = expectedChangeTime; }

    public String getChangeReason() { return changeReason; }
    public void setChangeReason(String changeReason) { this.changeReason = changeReason; }

    public Integer getChangeCount() { return changeCount; }
    public void setChangeCount(Integer changeCount) { this.changeCount = changeCount; }

    public String getCumulativeChangeTime() { return cumulativeChangeTime; }
    public void setCumulativeChangeTime(String cumulativeChangeTime) { this.cumulativeChangeTime = cumulativeChangeTime; }

    public String getFocus() { return focus; }
    public void setFocus(String focus) { this.focus = focus; }

    public Date getPaymentDueDate() { return paymentDueDate; }
    public void setPaymentDueDate(Date paymentDueDate) { this.paymentDueDate = paymentDueDate; }

    public Date getActualPaymentTime() { return actualPaymentTime; }
    public void setActualPaymentTime(Date actualPaymentTime) { this.actualPaymentTime = actualPaymentTime; }

    public String getContractNo() { return contractNo; }
    public void setContractNo(String contractNo) { this.contractNo = contractNo; }

    public String getContractName() { return contractName; }
    public void setContractName(String contractName) { this.contractName = contractName; }

    public BigDecimal getContractAmount() { return contractAmount; }
    public void setContractAmount(BigDecimal contractAmount) { this.contractAmount = contractAmount; }

    public String getPaymentCondition() { return paymentCondition; }
    public void setPaymentCondition(String paymentCondition) { this.paymentCondition = paymentCondition; }

    public Date getInvoiceTime() { return invoiceTime; }
    public void setInvoiceTime(Date invoiceTime) { this.invoiceTime = invoiceTime; }

    public Date getFirstPaymentTime() { return firstPaymentTime; }
    public void setFirstPaymentTime(Date firstPaymentTime) { this.firstPaymentTime = firstPaymentTime; }

    @Override
    public String toString() {
        return new ToStringBuilder(this, ToStringStyle.MULTI_LINE_STYLE)
            .append("id", getId())
            .append("customerName", getCustomerName())
            .append("paymentType", getPaymentType())
            .append("paymentRound", getPaymentRound())
            .append("amount", getAmount())
            .append("responsible", getResponsible())
            .append("needChange", getNeedChange())
            .append("expectedChangeTime", getExpectedChangeTime())
            .append("changeReason", getChangeReason())
            .append("changeCount", getChangeCount())
            .append("cumulativeChangeTime", getCumulativeChangeTime())
            .append("focus", getFocus())
            .append("paymentDueDate", getPaymentDueDate())
            .append("contractNo", getContractNo())
            .append("contractName", getContractName())
            .append("contractAmount", getContractAmount())
            .append("paymentCondition", getPaymentCondition())
            .append("createTime", getCreateTime())
            .append("updateTime", getUpdateTime())
            .toString();
    }
}
