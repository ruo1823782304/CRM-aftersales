package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 回款变更对象 crm_payment_change
 */
public class CrmPaymentChange extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long paymentId;

    // ========== JOIN fields from crm_payment ==========
    @Excel(name = "责任人", sort = 1)
    private String responsible;

    @Excel(name = "客户名称", sort = 2)
    private String customerName;

    @Excel(name = "合同名称", sort = 3)
    private String contractName;

    @Excel(name = "变更笔次", sort = 4)
    private String changeRound;

    @Excel(name = "变更金额", sort = 5)
    private BigDecimal changeAmount;

    @Excel(name = "变更次数", sort = 6)
    private Integer changeCount;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "第一次应回款时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 7)
    private Date firstPaymentTime;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "当前系统时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 8)
    private Date currentTime;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "变更后时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 9)
    private Date changedTime;

    @Excel(name = "累计变更时间", sort = 10)
    private String cumulativeChangeTime;

    @Excel(name = "变更原因", sort = 11)
    private String changeReason;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "审批时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss", sort = 12)
    private Date approvalTime;

    @Excel(name = "审批结果", sort = 13)
    private String approvalResult;

    @Excel(name = "状态", sort = 14)
    private String status;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getPaymentId() { return paymentId; }
    public void setPaymentId(Long paymentId) { this.paymentId = paymentId; }

    public String getChangeRound() { return changeRound; }
    public void setChangeRound(String changeRound) { this.changeRound = changeRound; }

    public BigDecimal getChangeAmount() { return changeAmount; }
    public void setChangeAmount(BigDecimal changeAmount) { this.changeAmount = changeAmount; }

    public Integer getChangeCount() { return changeCount; }
    public void setChangeCount(Integer changeCount) { this.changeCount = changeCount; }

    public Date getFirstPaymentTime() { return firstPaymentTime; }
    public void setFirstPaymentTime(Date firstPaymentTime) { this.firstPaymentTime = firstPaymentTime; }

    public Date getCurrentTime() { return currentTime; }
    public void setCurrentTime(Date currentTime) { this.currentTime = currentTime; }

    public Date getChangedTime() { return changedTime; }
    public void setChangedTime(Date changedTime) { this.changedTime = changedTime; }

    public String getCumulativeChangeTime() { return cumulativeChangeTime; }
    public void setCumulativeChangeTime(String cumulativeChangeTime) { this.cumulativeChangeTime = cumulativeChangeTime; }

    public String getChangeReason() { return changeReason; }
    public void setChangeReason(String changeReason) { this.changeReason = changeReason; }

    public Date getApprovalTime() { return approvalTime; }
    public void setApprovalTime(Date approvalTime) { this.approvalTime = approvalTime; }

    public String getApprovalResult() { return approvalResult; }
    public void setApprovalResult(String approvalResult) { this.approvalResult = approvalResult; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getContractName() { return contractName; }
    public void setContractName(String contractName) { this.contractName = contractName; }
}
