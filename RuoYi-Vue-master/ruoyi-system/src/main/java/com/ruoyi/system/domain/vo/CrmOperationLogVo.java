package com.ruoyi.system.domain.vo;

import java.util.Date;
import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * CRM 操作日志列表项
 */
public class CrmOperationLogVo
{
    /** 日志主键 */
    private Long operId;

    /** 用户显示名 */
    private String user;

    /** 操作时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date operTime;

    /** 操作内容 */
    private String operationContent;

    public Long getOperId()
    {
        return operId;
    }

    public void setOperId(Long operId)
    {
        this.operId = operId;
    }

    public String getUser()
    {
        return user;
    }

    public void setUser(String user)
    {
        this.user = user;
    }

    public Date getOperTime()
    {
        return operTime;
    }

    public void setOperTime(Date operTime)
    {
        this.operTime = operTime;
    }

    public String getOperationContent()
    {
        return operationContent;
    }

    public void setOperationContent(String operationContent)
    {
        this.operationContent = operationContent;
    }
}
