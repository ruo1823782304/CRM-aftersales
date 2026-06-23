package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 摸家底对象 crm_mojiadi
 *
 * 字段命名规则：模版「调整前/调整后」两层表头的子字段，内部以 before/after 前缀拼接保证唯一，
 * 但导入/导出/页面显示仍还原为「调整前 + 客户名称」两行合并表头。
 * @Excel 注解仅用于周报汇总 Sheet（单行拼接表头），模块自身导入导出走自定义 POI 两层表头。
 */
public class CrmMojiadi extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 关注类型：本周调整/历史调整（新增/导入默认本周调整，每周一0点刷历史调整） */
    @Excel(name = "关注类型", sort = 1)
    private String focusType;

    /** 摸家底维护类型：新增数据/历史数据修正/删除数据 */
    @Excel(name = "摸家底维护类型", sort = 2)
    private String maintainType;

    /** 调整内容 */
    @Excel(name = "调整内容", sort = 3)
    private String adjustContent;

    /** 客服经理（数据权限定位字段） */
    @Excel(name = "客服经理", sort = 4)
    private String serviceManager;

    /** 客服经理用户ID */
    private Long responsibleUserId;

    // ===================== 调整前 =====================

    @Excel(name = "调整前_客户名称", sort = 5)
    private String beforeCustomerName;

    @Excel(name = "调整前_产品名称", sort = 6)
    private String beforeProductName;

    @Excel(name = "调整前_大版本", sort = 7)
    private String beforeMajorVersion;

    @Excel(name = "调整前_小版本", sort = 8)
    private String beforeMinorVersion;

    @Excel(name = "调整前_在用状态", sort = 9)
    private String beforeUsageStatus;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "调整前_确认日期", sort = 10, width = 20, dateFormat = "yyyy/MM/dd")
    private Date beforeConfirmDate;

    @Excel(name = "调整前_我方确认人", sort = 11)
    private String beforeOurConfirmer;

    @Excel(name = "调整前_客户方确认人", sort = 12)
    private String beforeCustomerConfirmer;

    @Excel(name = "调整前_备注说明", sort = 13, width = 40)
    private String beforeRemark;

    // ===================== 调整后 =====================

    @Excel(name = "调整后_客户名称", sort = 14)
    private String afterCustomerName;

    @Excel(name = "调整后_产品名称", sort = 15)
    private String afterProductName;

    @Excel(name = "调整后_大版本", sort = 16)
    private String afterMajorVersion;

    @Excel(name = "调整后_小版本", sort = 17)
    private String afterMinorVersion;

    @Excel(name = "调整后_在用状态", sort = 18)
    private String afterUsageStatus;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "调整后_确认日期", sort = 19, width = 20, dateFormat = "yyyy/MM/dd")
    private Date afterConfirmDate;

    @Excel(name = "调整后_我方确认人", sort = 20)
    private String afterOurConfirmer;

    @Excel(name = "调整后_客户方确认人", sort = 21)
    private String afterCustomerConfirmer;

    @Excel(name = "调整后_备注说明", sort = 22, width = 40)
    private String afterRemark;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护开始时间", sort = 23, width = 20, dateFormat = "yyyy/MM/dd")
    private Date maintainStartTime;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "维护结束时间", sort = 24, width = 20, dateFormat = "yyyy/MM/dd")
    private Date maintainEndTime;

    // ===================== getters / setters =====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getFocusType() { return focusType; }
    public void setFocusType(String focusType) { this.focusType = focusType; }

    public String getMaintainType() { return maintainType; }
    public void setMaintainType(String maintainType) { this.maintainType = maintainType; }

    public String getAdjustContent() { return adjustContent; }
    public void setAdjustContent(String adjustContent) { this.adjustContent = adjustContent; }

    public String getServiceManager() { return serviceManager; }
    public void setServiceManager(String serviceManager) { this.serviceManager = serviceManager; }

    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public String getBeforeCustomerName() { return beforeCustomerName; }
    public void setBeforeCustomerName(String beforeCustomerName) { this.beforeCustomerName = beforeCustomerName; }

    public String getBeforeProductName() { return beforeProductName; }
    public void setBeforeProductName(String beforeProductName) { this.beforeProductName = beforeProductName; }

    public String getBeforeMajorVersion() { return beforeMajorVersion; }
    public void setBeforeMajorVersion(String beforeMajorVersion) { this.beforeMajorVersion = beforeMajorVersion; }

    public String getBeforeMinorVersion() { return beforeMinorVersion; }
    public void setBeforeMinorVersion(String beforeMinorVersion) { this.beforeMinorVersion = beforeMinorVersion; }

    public String getBeforeUsageStatus() { return beforeUsageStatus; }
    public void setBeforeUsageStatus(String beforeUsageStatus) { this.beforeUsageStatus = beforeUsageStatus; }

    public Date getBeforeConfirmDate() { return beforeConfirmDate; }
    public void setBeforeConfirmDate(Date beforeConfirmDate) { this.beforeConfirmDate = beforeConfirmDate; }

    public String getBeforeOurConfirmer() { return beforeOurConfirmer; }
    public void setBeforeOurConfirmer(String beforeOurConfirmer) { this.beforeOurConfirmer = beforeOurConfirmer; }

    public String getBeforeCustomerConfirmer() { return beforeCustomerConfirmer; }
    public void setBeforeCustomerConfirmer(String beforeCustomerConfirmer) { this.beforeCustomerConfirmer = beforeCustomerConfirmer; }

    public String getBeforeRemark() { return beforeRemark; }
    public void setBeforeRemark(String beforeRemark) { this.beforeRemark = beforeRemark; }

    public String getAfterCustomerName() { return afterCustomerName; }
    public void setAfterCustomerName(String afterCustomerName) { this.afterCustomerName = afterCustomerName; }

    public String getAfterProductName() { return afterProductName; }
    public void setAfterProductName(String afterProductName) { this.afterProductName = afterProductName; }

    public String getAfterMajorVersion() { return afterMajorVersion; }
    public void setAfterMajorVersion(String afterMajorVersion) { this.afterMajorVersion = afterMajorVersion; }

    public String getAfterMinorVersion() { return afterMinorVersion; }
    public void setAfterMinorVersion(String afterMinorVersion) { this.afterMinorVersion = afterMinorVersion; }

    public String getAfterUsageStatus() { return afterUsageStatus; }
    public void setAfterUsageStatus(String afterUsageStatus) { this.afterUsageStatus = afterUsageStatus; }

    public Date getAfterConfirmDate() { return afterConfirmDate; }
    public void setAfterConfirmDate(Date afterConfirmDate) { this.afterConfirmDate = afterConfirmDate; }

    public String getAfterOurConfirmer() { return afterOurConfirmer; }
    public void setAfterOurConfirmer(String afterOurConfirmer) { this.afterOurConfirmer = afterOurConfirmer; }

    public String getAfterCustomerConfirmer() { return afterCustomerConfirmer; }
    public void setAfterCustomerConfirmer(String afterCustomerConfirmer) { this.afterCustomerConfirmer = afterCustomerConfirmer; }

    public String getAfterRemark() { return afterRemark; }
    public void setAfterRemark(String afterRemark) { this.afterRemark = afterRemark; }

    public Date getMaintainStartTime() { return maintainStartTime; }
    public void setMaintainStartTime(Date maintainStartTime) { this.maintainStartTime = maintainStartTime; }

    public Date getMaintainEndTime() { return maintainEndTime; }
    public void setMaintainEndTime(Date maintainEndTime) { this.maintainEndTime = maintainEndTime; }
}
