package com.ruoyi.system.domain.vo;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 数据查询表元数据。
 */
public class CrmDataQueryTable implements Serializable
{
    private static final long serialVersionUID = 1L;

    private String tableKey;
    private String tableName;
    private String tableLabel;
    private List<CrmDataQueryColumn> columns = new ArrayList<>();
    private List<CrmDataQueryColumn> timeColumns = new ArrayList<>();
    private String defaultTimeColumn;
    private boolean supportsCustomerFilter;
    private boolean supportsManagerFilter;

    public String getTableKey()
    {
        return tableKey;
    }

    public void setTableKey(String tableKey)
    {
        this.tableKey = tableKey;
    }

    public String getTableName()
    {
        return tableName;
    }

    public void setTableName(String tableName)
    {
        this.tableName = tableName;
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

    public List<CrmDataQueryColumn> getTimeColumns()
    {
        return timeColumns;
    }

    public void setTimeColumns(List<CrmDataQueryColumn> timeColumns)
    {
        this.timeColumns = timeColumns;
    }

    public String getDefaultTimeColumn()
    {
        return defaultTimeColumn;
    }

    public void setDefaultTimeColumn(String defaultTimeColumn)
    {
        this.defaultTimeColumn = defaultTimeColumn;
    }

    public boolean isSupportsCustomerFilter()
    {
        return supportsCustomerFilter;
    }

    public void setSupportsCustomerFilter(boolean supportsCustomerFilter)
    {
        this.supportsCustomerFilter = supportsCustomerFilter;
    }

    public boolean isSupportsManagerFilter()
    {
        return supportsManagerFilter;
    }

    public void setSupportsManagerFilter(boolean supportsManagerFilter)
    {
        this.supportsManagerFilter = supportsManagerFilter;
    }
}
