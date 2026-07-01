package com.ruoyi.system.domain.vo;

import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 数据查询请求条件。
 */
public class CrmDataQueryRequest extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private String tableKey;
    private String customerName;
    private Long managerUserId;
    private String managerName;
    private String timeColumn;
    private String beginTime;
    private String endTime;
    private String dataScope;
    private Integer pageNum;
    private Integer pageSize;

    public String getTableKey()
    {
        return tableKey;
    }

    public void setTableKey(String tableKey)
    {
        this.tableKey = tableKey;
    }

    public String getCustomerName()
    {
        return customerName;
    }

    public void setCustomerName(String customerName)
    {
        this.customerName = customerName;
    }

    public Long getManagerUserId()
    {
        return managerUserId;
    }

    public void setManagerUserId(Long managerUserId)
    {
        this.managerUserId = managerUserId;
    }

    public String getManagerName()
    {
        return managerName;
    }

    public void setManagerName(String managerName)
    {
        this.managerName = managerName;
    }

    public String getTimeColumn()
    {
        return timeColumn;
    }

    public void setTimeColumn(String timeColumn)
    {
        this.timeColumn = timeColumn;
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

    public String getDataScope()
    {
        return dataScope;
    }

    public void setDataScope(String dataScope)
    {
        this.dataScope = dataScope;
    }

    public Integer getPageNum()
    {
        return pageNum;
    }

    public void setPageNum(Integer pageNum)
    {
        this.pageNum = pageNum;
    }

    public Integer getPageSize()
    {
        return pageSize;
    }

    public void setPageSize(Integer pageSize)
    {
        this.pageSize = pageSize;
    }
}
