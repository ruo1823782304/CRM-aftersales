package com.ruoyi.system.domain;

import java.math.BigDecimal;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 新签任务源对象 crm_dispatch_contract
 * 任务名称为分组键（非唯一）：一个任务名称下可挂同一客户的多条不同产品模块行。
 */
public class CrmDispatchContract extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 任务名称（分组键，用户可编辑） */
    @Excel(name = "任务名称", sort = 1)
    private String taskName;

    /** 关注标识 */
    @Excel(name = "关注标识", sort = 2)
    private String focus;

    /** 客户经理 */
    @Excel(name = "客户经理", sort = 3)
    private String responsible;

    /** 负责人用户ID */
    private Long responsibleUserId;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 4)
    private String customerName;

    /** 产品模块 */
    @Excel(name = "产品模块", sort = 5)
    private String productMode;

    /** 是否能正常签署 */
    @Excel(name = "是否能正常签署", sort = 6)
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

    /** 维护开始时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护开始时间", sort = 11, width = 30, dateFormat = "yyyy-MM-dd")
    private Date maintainStart;

    /** 维护结束时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护结束时间", sort = 12, width = 30, dateFormat = "yyyy-MM-dd")
    private Date maintainEnd;

    /** 90D 任务是否完成 */
    @Excel(name = "90D 任务是否完成", sort = 13)
    private String task90d;

    /** 60D 任务是否完成 */
    @Excel(name = "60D 任务是否完成", sort = 14)
    private String task60d;

    /** 30D 任务是否完成 */
    @Excel(name = "30D 任务是否完成", sort = 15)
    private String task30d;

    /** 0D 任务是否完成 */
    @Excel(name = "0D 任务是否完成", sort = 16)
    private String task0d;

    /** 目前进度 */
    @Excel(name = "目前进度", sort = 17)
    private String currentStatus;

    /** 合同编号 */
    @Excel(name = "合同编号", sort = 18)
    private String contractNo;

    /** 任务年度 */
    private Integer taskYear;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTaskName() { return taskName; }
    public void setTaskName(String taskName) { this.taskName = taskName; }

    public String getFocus() { return focus; }
    public void setFocus(String focus) { this.focus = focus; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProductMode() { return productMode; }
    public void setProductMode(String productMode) { this.productMode = productMode; }

    public String getCanSign() { return canSign; }
    public void setCanSign(String canSign) { this.canSign = canSign; }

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

    public String getTask90d() { return task90d; }
    public void setTask90d(String task90d) { this.task90d = task90d; }

    public String getTask60d() { return task60d; }
    public void setTask60d(String task60d) { this.task60d = task60d; }

    public String getTask30d() { return task30d; }
    public void setTask30d(String task30d) { this.task30d = task30d; }

    public String getTask0d() { return task0d; }
    public void setTask0d(String task0d) { this.task0d = task0d; }

    public String getCurrentStatus() { return currentStatus; }
    public void setCurrentStatus(String currentStatus) { this.currentStatus = currentStatus; }

    public String getContractNo() { return contractNo; }
    public void setContractNo(String contractNo) { this.contractNo = contractNo; }

    public Integer getTaskYear() { return taskYear; }
    public void setTaskYear(Integer taskYear) { this.taskYear = taskYear; }
}
