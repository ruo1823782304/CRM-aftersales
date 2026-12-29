package com.ruoyi.system.domain;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 补丁管理对象 crm_patch
 */
public class CrmPatch extends BaseEntity
{
    public static final String PUSHED = "已推送";
    public static final String NOT_PUSHED = "未推送";
    public static final String NO_PUSH = "确认不推送";
    public static final java.util.Set<String> PUSH_STATUSES = java.util.Set.of(PUSHED, NOT_PUSHED, NO_PUSH);
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 客服经理 */
    @Excel(name = "客服经理", sort = 1)
    private String serviceManager;

    /** 客服经理用户ID */
    private Long serviceManagerUserId;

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

    /** 补丁通知时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "补丁通知时间", width = 30, dateFormat = "yyyy/MM/dd", sort = 7)
    private Date patchNotifyTime;

    /** 补丁推送时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "补丁推送时间", width = 30, dateFormat = "yyyy/MM/dd", sort = 9)
    private Date patchPushTime;

    private Boolean noPushConfirmed;

    @Excel(name = "推送状态", sort = 10)
    private String pushStatusLabel;

    @Excel(name = "不推送原因", sort = 11)
    private String noPushReason;

    /** 接收人 */
    @Excel(name = "接收人", sort = 12)
    private String receiver;

    /** 接收人是否确认（是/否） */
    @Excel(name = "接收人是否确认", sort = 13)
    private String receiverConfirmed;

    /** 建议更新时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "建议更新时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 8)
    private Date suggestUpdateTime;

    /** 客户更新时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "客户更新时间", width = 30, dateFormat = "yyyy-MM-dd", sort = 14)
    private Date customerUpdateTime;

    /** 是否已更新（是/否） */
    @Excel(name = "是否已更新", sort = 15)
    private String updated;

    /** 备注（覆盖 BaseEntity.remark 以加 @Excel 注解） */
    @Excel(name = "备注", sort = 16)
    private String remark;

    // ---- 非持久化：时间范围查询参数 ----
    private String beginPatchPushTime;
    private String endPatchPushTime;
    private String beginSuggestUpdateTime;
    private String endSuggestUpdateTime;
    private String patchPushStatus;
    private String updatedStatus;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getServiceManager() { return serviceManager; }
    public void setServiceManager(String serviceManager) { this.serviceManager = serviceManager; }
    public Long getServiceManagerUserId() { return serviceManagerUserId; }
    public void setServiceManagerUserId(Long serviceManagerUserId) { this.serviceManagerUserId = serviceManagerUserId; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getProductModule() { return productModule; }
    public void setProductModule(String productModule) { this.productModule = productModule; }

    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }

    public String getPatchVersion() { return patchVersion; }
    public void setPatchVersion(String patchVersion) { this.patchVersion = patchVersion; }


    public Date getPatchNotifyTime() { return patchNotifyTime; }
    public void setPatchNotifyTime(Date patchNotifyTime) { this.patchNotifyTime = patchNotifyTime; }

    public Boolean getNoPushConfirmed() { return noPushConfirmed; }
    public void setNoPushConfirmed(Boolean confirmed) { this.noPushConfirmed = confirmed; }
    public String getPushStatusLabel() { return pushStatusLabel; }
    public void setPushStatusLabel(String label) { this.pushStatusLabel = label; }
    public String getNoPushReason() { return noPushReason; }
    public void setNoPushReason(String reason) { this.noPushReason = reason; }

    public Date getPatchPushTime() { return patchPushTime; }
    public void setPatchPushTime(Date patchPushTime) { this.patchPushTime = patchPushTime; }

    public String getReceiver() { return receiver; }
    public void setReceiver(String receiver) { this.receiver = receiver; }

    public String getReceiverConfirmed() { return receiverConfirmed; }
    public void setReceiverConfirmed(String receiverConfirmed) { this.receiverConfirmed = receiverConfirmed; }

    public Date getSuggestUpdateTime() { return suggestUpdateTime; }
    public void setSuggestUpdateTime(Date suggestUpdateTime) { this.suggestUpdateTime = suggestUpdateTime; }

    public Date getCustomerUpdateTime() { return customerUpdateTime; }
    public void setCustomerUpdateTime(Date customerUpdateTime) { this.customerUpdateTime = customerUpdateTime; }

    public String getUpdated() { return updated; }
    public void setUpdated(String updated) { this.updated = updated; }

    @Override
    public String getRemark() { return remark; }
    @Override
    public void setRemark(String remark) { this.remark = remark; }

    public String getBeginPatchPushTime() { return beginPatchPushTime; }
    public void setBeginPatchPushTime(String beginPatchPushTime) { this.beginPatchPushTime = beginPatchPushTime; }

    public String getEndPatchPushTime() { return endPatchPushTime; }
    public void setEndPatchPushTime(String endPatchPushTime) { this.endPatchPushTime = endPatchPushTime; }

    public String getBeginSuggestUpdateTime() { return beginSuggestUpdateTime; }
    public void setBeginSuggestUpdateTime(String beginSuggestUpdateTime) { this.beginSuggestUpdateTime = beginSuggestUpdateTime; }
    public String getEndSuggestUpdateTime() { return endSuggestUpdateTime; }
    public void setEndSuggestUpdateTime(String endSuggestUpdateTime) { this.endSuggestUpdateTime = endSuggestUpdateTime; }

    public String getPatchPushStatus() { return patchPushStatus; }
    public void setPatchPushStatus(String patchPushStatus) { this.patchPushStatus = patchPushStatus; }

    public String getUpdatedStatus() { return updatedStatus; }
    public void setUpdatedStatus(String updatedStatus) { this.updatedStatus = updatedStatus; }

    @Override
    public String toString() {
        return new ToStringBuilder(this, ToStringStyle.MULTI_LINE_STYLE)
            .append("id", getId())
            .append("serviceManager", getServiceManager())
            .append("customerName", getCustomerName())
            .append("productModule", getProductModule())
            .append("version", getVersion())
            .append("patchVersion", getPatchVersion())
            .append("patchNotifyTime", getPatchNotifyTime())
            .append("patchPushTime", getPatchPushTime())
            .append("receiver", getReceiver())
            .append("receiverConfirmed", getReceiverConfirmed())
            .append("suggestUpdateTime", getSuggestUpdateTime())
            .append("customerUpdateTime", getCustomerUpdateTime())
            .append("updated", getUpdated())
            .append("remark", getRemark())
            .append("createTime", getCreateTime())
            .append("updateTime", getUpdateTime())
            .toString();
    }
}
