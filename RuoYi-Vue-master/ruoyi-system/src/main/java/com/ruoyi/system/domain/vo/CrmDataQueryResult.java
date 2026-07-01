package com.ruoyi.system.domain.vo;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 数据查询分页结果。
 */
public class CrmDataQueryResult implements Serializable
{
    private static final long serialVersionUID = 1L;

    private String tableKey;
    private String tableLabel;
    private List<CrmDataQueryColumn> columns = new ArrayList<>();
    private List<Map<String, Object>> rows = new ArrayList<>();
    private long total;
    private int pageNum;
    private int pageSize;

    public String getTableKey()
    {
        return tableKey;
    }

    public void setTableKey(String tableKey)
    {
        this.tableKey = tableKey;
    }

    public String getTableLabel()
    {
        return tableLabel;
    }

    public void setTableLabel(String tableLabel)
    {
        this.tableLabel = tableLabel;
    }

    public List<CrmDataQueryColumn> getColumns()
    {
        return columns;
    }

    public void setColumns(List<CrmDataQueryColumn> columns)
    {
        this.columns = columns;
    }

    public List<Map<String, Object>> getRows()
    {
        return rows;
    }

    public void setRows(List<Map<String, Object>> rows)
    {
        this.rows = rows;
    }

    public long getTotal()
    {
        return total;
    }

    public void setTotal(long total)
    {
        this.total = total;
    }

    public int getPageNum()
    {
        return pageNum;
    }

    public void setPageNum(int pageNum)
    {
        this.pageNum = pageNum;
    }

    public int getPageSize()
    {
        return pageSize;
    }

    public void setPageSize(int pageSize)
    {
        this.pageSize = pageSize;
    }
}
