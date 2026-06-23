package com.ruoyi.system.domain;

import java.util.Date;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 补丁推送任务对象 crm_patch_task
 */
public class CrmPatchTask extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 产品模块 */
    private String productModule;

    /** 补丁版本编号 */
    private String patchVersion;

    /** 版本 */
    private String version;

    /** 运维补丁版本号 */
    private String opsPatchVersion;

    /** 建议更新时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date suggestUpdateTime;

    /** 状态(已下发/已完成) */
    private String status;

    /** 创建人 */
    private String createBy;

    // ---- 非持久化：前端传入推送对象 ----
    private List<Long> targetUserIds;

    // ---- 非持久化：任务明细数量统计 ----
    private Integer totalCount;
    private Integer confirmedCount;
    private Integer year;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getProductModule() { return productModule; }
    public void setProductModule(String productModule) { this.productModule = productModule; }

    public String getPatchVersion() { return patchVersion; }
    public void setPatchVersion(String patchVersion) { this.patchVersion = patchVersion; }

    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }

    public String getOpsPatchVersion() { return opsPatchVersion; }
    public void setOpsPatchVersion(String opsPatchVersion) { this.opsPatchVersion = opsPatchVersion; }

    public Date getSuggestUpdateTime() { return suggestUpdateTime; }
    public void setSuggestUpdateTime(Date suggestUpdateTime) { this.suggestUpdateTime = suggestUpdateTime; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    @Override
    public String getCreateBy() { return createBy; }
    @Override
    public void setCreateBy(String createBy) { this.createBy = createBy; }

    public List<Long> getTargetUserIds() { return targetUserIds; }
    public void setTargetUserIds(List<Long> targetUserIds) { this.targetUserIds = targetUserIds; }

    public Integer getTotalCount() { return totalCount; }
    public void setTotalCount(Integer totalCount) { this.totalCount = totalCount; }

    public Integer getConfirmedCount() { return confirmedCount; }
    public void setConfirmedCount(Integer confirmedCount) { this.confirmedCount = confirmedCount; }

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }
}
