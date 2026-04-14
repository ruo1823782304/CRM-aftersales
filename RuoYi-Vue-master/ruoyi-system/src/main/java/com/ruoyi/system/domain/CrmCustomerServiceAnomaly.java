package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 客户服务异常对象 crm_customer_service_anomaly
 */
public class CrmCustomerServiceAnomaly extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 关联客户服务ID */
    private Long serviceId;

    /** 服务类型(回访/巡检/问题追踪记录表/服务报告) */
    @Excel(name = "服务类型", sort = 1)
    private String serviceType;

    // ========== JOIN fields from crm_customer_service ==========

    @Excel(name = "责任人", sort = 2)
    private String responsible;

    @Excel(name = "客户名称", sort = 3)
    private String customerName;

    @Excel(name = "客户等级", sort = 4)
    private String customerGrade;

    /** 动态计算的频率 */
    @Excel(name = "频率", sort = 5)
    private Integer frequency;

    /** 动态计算的已完成次数 */
    @Excel(name = "已完成次数", sort = 6)
    private Integer doneCount;

    /** 触发异常的截止日期 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "截止日期", width = 30, dateFormat = "yyyy-MM-dd", sort = 7)
    private Date deadlineDate;

    /** 截止前应完成次数 */
    @Excel(name = "应完成次数", sort = 8)
    private Integer expectedCount;

    /** 生成时实际完成次数 */
    @Excel(name = "实际完成次数", sort = 9)
    private Integer actualCount;

    /** 异常类别(一级/二级) */
    @Excel(name = "异常类别", sort = 10)
    private String anomalyCategory;

    /** 异常明细 */
    @Excel(name = "异常明细", sort = 11)
    private String anomalyDetail;

    /** 目前进度(历史追加) */
    @Excel(name = "目前进度", sort = 12)
    private String progress;

    /** 领导批注(历史追加) */
    @Excel(name = "领导批注", sort = 13)
    private String leaderNote;

    /** 状态(待提交/已提交/已办结) */
    @Excel(name = "状态", sort = 14)
    private String status;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getServiceId() { return serviceId; }
    public void setServiceId(Long serviceId) { this.serviceId = serviceId; }

    public String getServiceType() { return serviceType; }
    public void setServiceType(String serviceType) { this.serviceType = serviceType; }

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

    public Date getDeadlineDate() { return deadlineDate; }
    public void setDeadlineDate(Date deadlineDate) { this.deadlineDate = deadlineDate; }

    public Integer getExpectedCount() { return expectedCount; }
    public void setExpectedCount(Integer expectedCount) { this.expectedCount = expectedCount; }

    public Integer getActualCount() { return actualCount; }
    public void setActualCount(Integer actualCount) { this.actualCount = actualCount; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getCustomerGrade() { return customerGrade; }
    public void setCustomerGrade(String customerGrade) { this.customerGrade = customerGrade; }

    public Integer getFrequency() { return frequency; }
    public void setFrequency(Integer frequency) { this.frequency = frequency; }

    public Integer getDoneCount() { return doneCount; }
    public void setDoneCount(Integer doneCount) { this.doneCount = doneCount; }
}
