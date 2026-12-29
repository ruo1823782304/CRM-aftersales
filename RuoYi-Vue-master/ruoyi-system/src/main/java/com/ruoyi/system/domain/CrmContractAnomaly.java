package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 新签异常对象 crm_contract_anomaly
 */
public class CrmContractAnomaly extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 关联合同ID */
    private Long contractId;

    // ========== 以下字段来自 JOIN crm_contract，不持久化 ==========

    /** 关注标识 */
    @Excel(name = "关注标识", sort = 1)
    private String focus;

    /** 客户经理 */
    @Excel(name = "客户经理", sort = 2)
    private String responsible;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 3)
    private String customerName;

    /** 产品模块 */
    @Excel(name = "产品模块", sort = 4)
    private String productMode;

    /** 异常类别(一类/二类/三类) */
    @Excel(name = "异常类别", sort = 5)
    private String anomalyCategory;

    /** 异常明细 */
    @Excel(name = "异常明细", sort = 6)
    private String anomalyDetail;

    /** 预计签署时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "预计签署时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 7)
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

    /** 维护开始时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护开始时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 11)
    private Date maintainStart;

    /** 维护结束时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护结束时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 12)
    private Date maintainEnd;

    /** 目前进度(下属填写) */
    @Excel(name = "目前进度", sort = 13)
    private String progress;

    /** 领导批注 */
    @Excel(name = "领导批注", sort = 14)
    private String leaderNote;

    /** 状态(待提交/已提交/已批注/已办结) */
    @Excel(name = "状态", sort = 15)
    private String status;

    /** 是否签署预售(是/否) —— 已超期异常填写，写回合同(C-3) */
    @Excel(name = "是否签署预售", sort = 16)
    private String presaleSigned;

    /** 预售到期时间 —— 已超期异常填写，写回合同(C-3) */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "预售到期时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 17)
    private Date presaleExpireDate;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getContractId() { return contractId; }
    public void setContractId(Long contractId) { this.contractId = contractId; }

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

    public String getFocus() { return focus; }
    public void setFocus(String focus) { this.focus = focus; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProductMode() { return productMode; }
    public void setProductMode(String productMode) { this.productMode = productMode; }

    public Date getSignDate() { return signDate; }
    public void setSignDate(Date signDate) { this.signDate = signDate; }

    public BigDecimal getEstimatedAmount() { return estimatedAmount; }
    public void setEstimatedAmount(BigDecimal estimatedAmount) { this.estimatedAmount = estimatedAmount; }

    public BigDecimal getActualAmount() { return actualAmount; }
    public void setActualAmount(BigDecimal actualAmount) { this.actualAmount = actualAmount; }

    public BigDecimal getDiffAmount() { return diffAmount; }
    public void setDiffAmount(BigDecimal diffAmount) { this.diffAmount = diffAmount; }

    public Date getMaintainStart() { return maintainStart; }
    public void setMaintainStart(Date maintainStart) { this.maintainStart = maintainStart; }

    public Date getMaintainEnd() { return maintainEnd; }
    public void setMaintainEnd(Date maintainEnd) { this.maintainEnd = maintainEnd; }

    public String getPresaleSigned() { return presaleSigned; }
    public void setPresaleSigned(String presaleSigned) { this.presaleSigned = presaleSigned; }

    public Date getPresaleExpireDate() { return presaleExpireDate; }
    public void setPresaleExpireDate(Date presaleExpireDate) { this.presaleExpireDate = presaleExpireDate; }
}
