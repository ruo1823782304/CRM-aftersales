package com.ruoyi.system.domain.vo;

import com.ruoyi.common.core.domain.BaseEntity;

/**
 * CRM 操作日志查询条件
 */
public class CrmOperationLogQuery extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 用户账号或姓名 */
    private String user;

    /** 操作开始时间（yyyy-MM-dd HH:mm:ss） */
    private String beginTime;

    /** 操作结束时间（yyyy-MM-dd HH:mm:ss） */
    private String endTime;

    /** 操作内容关键词 */
    private String content;

    public String getUser()
    {
        return user;
    }

    public void setUser(String user)
    {
        this.user = user;
    }

    public String getBeginTime()
    {
        return beginTime;
    }

    public void setBeginTime(String beginTime)
    {
        this.beginTime = beginTime;
    }

    public String getEndTime()
    {
        return endTime;
    }

    public void setEndTime(String endTime)
    {
        this.endTime = endTime;
    }

    public String getContent()
    {
        return content;
    }

    public void setContent(String content)
    {
        this.content = content;
    }
}
