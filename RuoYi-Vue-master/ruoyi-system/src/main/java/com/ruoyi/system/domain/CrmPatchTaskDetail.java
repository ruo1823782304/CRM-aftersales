package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 补丁推送任务明细对象 crm_patch_task_detail
 */
public class CrmPatchTaskDetail extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 关联任务ID */
    private Long taskId;

    /** 客服经理 */
    private String serviceManager;

    /** 客户名称 */
    private String customerName;

    /** 产品模块 */
    private String productModule;

    /** 版本 */
    private String version;

    /** 补丁版本编号 */
    private String patchVersion;

    /** 运维补丁版本号 */
    private String opsPatchVersion;

    /** 建议更新时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date suggestUpdateTime;

    /** 状态(待确认/已确认) */
    private String status;

    /** 确认时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date confirmTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getTaskId() { return taskId; }
    public void setTaskId(Long taskId) { this.taskId = taskId; }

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

    public Date getSuggestUpdateTime() { return suggestUpdateTime; }
    public void setSuggestUpdateTime(Date suggestUpdateTime) { this.suggestUpdateTime = suggestUpdateTime; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Date getConfirmTime() { return confirmTime; }
    public void setConfirmTime(Date confirmTime) { this.confirmTime = confirmTime; }
}
