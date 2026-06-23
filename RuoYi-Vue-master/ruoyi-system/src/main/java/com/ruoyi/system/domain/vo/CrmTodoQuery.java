package com.ruoyi.system.domain.vo;

import java.util.Date;
import org.springframework.format.annotation.DateTimeFormat;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 我的待办 查询参数
 */
public class CrmTodoQuery extends BaseEntity
{
    /** 客户名称（模糊） */
    private String customerName;

    /** 待办类别：新签/开票/回款/问题/补丁/客户服务 */
    private String category;

    /** 责任人（模糊） */
    private String responsible;

    /** 待办状态：待处理/处理中 */
    private String todoStatus;

    /** 日期范围-开始 */
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date startTime;

    /** 日期范围-结束 */
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date endTime;

    /** 当前登录用户ID（后端注入，用于代办归属判断） */
    private Long currentUserId;

    /** 当前登录用户昵称（后端注入，责任人姓名兜底匹配） */
    private String currentNickName;

    public Long getCurrentUserId() { return currentUserId; }
    public void setCurrentUserId(Long currentUserId) { this.currentUserId = currentUserId; }

    public String getCurrentNickName() { return currentNickName; }
    public void setCurrentNickName(String currentNickName) { this.currentNickName = currentNickName; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getResponsible() { return responsible; }
    public void setResponsible(String responsible) { this.responsible = responsible; }

    public String getTodoStatus() { return todoStatus; }
    public void setTodoStatus(String todoStatus) { this.todoStatus = todoStatus; }

    public Date getStartTime() { return startTime; }
    public void setStartTime(Date startTime) { this.startTime = startTime; }

    public Date getEndTime() { return endTime; }
    public void setEndTime(Date endTime) { this.endTime = endTime; }
}
