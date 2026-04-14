package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 补丁异常对象 crm_patch_anomaly
 */
public class CrmPatchAnomaly extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 关联补丁ID */
    private Long patchId;

    // ========== 以下字段来自 JOIN crm_patch，不持久化 ==========

    /** 客服经理 */
    @Excel(name = "客服经理", sort = 1)
    private String serviceManager;

    /** 客户名称 */
    @Excel(name = "客户名称", sort = 2)
    private String customerName;

    /** 产品模块 */
    @Excel(name = "产品模块", sort = 3)
    private String productModule;

    /** 版本 */
    @Excel(name = "版本", sort = 4)
    private String version;

    /** 补丁版本编号 */
    @Excel(name = "补丁版本编号", sort = 5)
    private String patchVersion;

    /** 运维补丁版本号 */
    @Excel(name = "运维补丁版本号", sort = 6)
    private String opsPatchVersion;

    /** 补丁推送时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "补丁推送时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss", sort = 7)
    private Date patchPushTime;

    /** 接收人 */
    @Excel(name = "接收人", sort = 8)
    private String receiver;

    /** 接收人是否确认 */
    @Excel(name = "接收人是否确认", sort = 9)
    private String receiverConfirmed;

    /** 客户更新时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "客户更新时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 10)
    private Date customerUpdateTime;

    /** 异常类别(一级/二级) */
    @Excel(name = "异常类别", sort = 11)
    private String anomalyCategory;

    /** 异常明细 */
    @Excel(name = "异常明细", sort = 12)
    private String anomalyDetail;

    /** 目前进度(下属填写) */
    @Excel(name = "目前进度", sort = 13)
    private String progress;

    /** 领导批注 */
    @Excel(name = "领导批注", sort = 14)
    private String leaderNote;

    /** 状态(待提交/已提交/已批注/已办结) */
    @Excel(name = "状态", sort = 15)
    private String status;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getPatchId() { return patchId; }
    public void setPatchId(Long patchId) { this.patchId = patchId; }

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

    public String getServiceManager() { return serviceManager; }
    public void setServiceManager(String serviceManager) { this.serviceManager = serviceManager; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProductModule() { return productModule; }
    public void setProductModule(String productModule) { this.productModule = productModule; }

    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }

    public String getPatchVersion() { return patchVersion; }
    public void setPatchVersion(String patchVersion) { this.patchVersion = patchVersion; }

    public String getOpsPatchVersion() { return opsPatchVersion; }
    public void setOpsPatchVersion(String opsPatchVersion) { this.opsPatchVersion = opsPatchVersion; }

    public Date getPatchPushTime() { return patchPushTime; }
    public void setPatchPushTime(Date patchPushTime) { this.patchPushTime = patchPushTime; }

    public String getReceiver() { return receiver; }
    public void setReceiver(String receiver) { this.receiver = receiver; }

    public String getReceiverConfirmed() { return receiverConfirmed; }
    public void setReceiverConfirmed(String receiverConfirmed) { this.receiverConfirmed = receiverConfirmed; }

    public Date getCustomerUpdateTime() { return customerUpdateTime; }
    public void setCustomerUpdateTime(Date customerUpdateTime) { this.customerUpdateTime = customerUpdateTime; }
}
