package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 开票异常对象 crm_invoice_anomaly
 */
public class CrmInvoiceAnomaly extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 关联发票ID */
    private Long invoiceId;

    // ========== 以下字段来自 JOIN crm_invoice，不持久化 ==========

    /** 款项类型 */
    @Excel(name = "款项类型", sort = 1)
    private String paymentType;

    /** 关注标识 */
    @Excel(name = "关注标识", sort = 2)
    private String focus;

    /** 应开票时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "应开票时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 3)
    private Date invoiceDueDate;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 4)
    private String customerName;

    /** 合同编号 */
    @Excel(name = "合同编号", sort = 5)
    private String contractNo;

    /** 合同名称 */
    @Excel(name = "合同名称", sort = 6)
    private String contractName;

    /** 合同金额 */
    @Excel(name = "合同金额", sort = 7)
    private BigDecimal contractAmount;

    /** 回款笔次 */
    @Excel(name = "回款笔次", sort = 8)
    private String paymentRound;

    /** 支付条件 */
    @Excel(name = "支付条件", sort = 9)
    private String paymentCondition;

    /** 应付金额 */
    @Excel(name = "应付金额", sort = 10)
    private BigDecimal amount;

    /** 开票责任人 */
    @Excel(name = "开票责任人", sort = 11)
    private String responsible;

    /** 开票责任人用户ID（JOIN字段，不持久化） */
    private Long responsibleUserId;

    /** 变更次数 */
    @Excel(name = "变更次数", sort = 12)
    private Integer changeCount;

    /** 异常类别(一类/二类) */
    @Excel(name = "异常类别", sort = 13)
    private String anomalyCategory;

    /** 异常明细 */
    @Excel(name = "异常明细", sort = 14)
    private String anomalyDetail;

    /** 目前进度(下属填写) */
    @Excel(name = "目前进度", sort = 15)
    private String progress;

    /** 领导批注 */
    @Excel(name = "领导批注", sort = 16)
    private String leaderNote;

    /** 状态(待提交/已提交/已批注/已办结) */
    @Excel(name = "状态", sort = 17)
    private String status;

    /** 当前登录用户的记录级权限（非数据库字段）。 */
    private Boolean canEdit;
    private Boolean canSubmit;
    private Boolean canProcess;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getInvoiceId() { return invoiceId; }
    public void setInvoiceId(Long invoiceId) { this.invoiceId = invoiceId; }

    public String getAnomalyCategory() { return anomalyCategory; }
    public void setAnomalyCategory(String anomalyCategory) { this.anomalyCategory = anomalyCategory; }

    public String getAnomalyDetail() { return anomalyDetail; }
    public void setAnomalyDetail(String anomalyDetail) { this.anomalyDetail = anomalyDetail; }

    public String getProgress() { return progress; }
    public void setProgress(String progress) { this.progress = progress; }

    public String getLeaderNote() { return leaderNote; }
    public void setLeaderNote(String leaderNote) { this.leaderNote = leaderNote; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getPaymentType() { return paymentType; }
    public void setPaymentType(String paymentType) { this.paymentType = paymentType; }

    public String getFocus() { return focus; }
    public void setFocus(String focus) { this.focus = focus; }

    public Date getInvoiceDueDate() { return invoiceDueDate; }
    public void setInvoiceDueDate(Date invoiceDueDate) { this.invoiceDueDate = invoiceDueDate; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getContractNo() { return contractNo; }
    public void setContractNo(String contractNo) { this.contractNo = contractNo; }

    public String getContractName() { return contractName; }
    public void setContractName(String contractName) { this.contractName = contractName; }

    public BigDecimal getContractAmount() { return contractAmount; }
    public void setContractAmount(BigDecimal contractAmount) { this.contractAmount = contractAmount; }

    public String getPaymentRound() { return paymentRound; }
    public void setPaymentRound(String paymentRound) { this.paymentRound = paymentRound; }

    public String getPaymentCondition() { return paymentCondition; }
    public void setPaymentCondition(String paymentCondition) { this.paymentCondition = paymentCondition; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public Integer getChangeCount() { return changeCount; }
    public void setChangeCount(Integer changeCount) { this.changeCount = changeCount; }

    public Boolean getCanEdit() { return canEdit; }
    public void setCanEdit(Boolean canEdit) { this.canEdit = canEdit; }

    public Boolean getCanSubmit() { return canSubmit; }
    public void setCanSubmit(Boolean canSubmit) { this.canSubmit = canSubmit; }

    public Boolean getCanProcess() { return canProcess; }
    public void setCanProcess(Boolean canProcess) { this.canProcess = canProcess; }
}
