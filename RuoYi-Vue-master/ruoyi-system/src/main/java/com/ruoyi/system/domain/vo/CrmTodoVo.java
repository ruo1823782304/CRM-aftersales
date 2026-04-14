package com.ruoyi.system.domain.vo;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * 我的待办 聚合视图对象
 */
public class CrmTodoVo
{
    /** 源记录ID */
    private Long id;

    /** 待办类别：新签/开票/回款/问题/补丁/客户服务 */
    private String category;

    /** 子类型：异常/变更 */
    private String subType;

    /** 数据来源标识：contract_anomaly, invoice_change 等 */
    private String sourceType;

    /** 待办状态：待处理/处理中 */
    private String todoStatus;

    /** 客户名称 */
    private String customerName;

    /** 责任人 */
    private String responsible;

    /** 责任人用户ID */
    private Long responsibleUserId;

    /** 创建时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date createTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getSubType() { return subType; }
    public void setSubType(String subType) { this.subType = subType; }

    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }

    public String getTodoStatus() { return todoStatus; }
    public void setTodoStatus(String todoStatus) { this.todoStatus = todoStatus; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public Long getResponsibleUserId() { return responsibleUserId; }
    public void setResponsibleUserId(Long responsibleUserId) { this.responsibleUserId = responsibleUserId; }

    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
}
