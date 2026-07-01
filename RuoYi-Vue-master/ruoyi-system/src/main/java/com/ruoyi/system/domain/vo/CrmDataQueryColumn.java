package com.ruoyi.system.domain.vo;

import java.io.Serializable;

/**
 * 数据查询列元数据。
 */
public class CrmDataQueryColumn implements Serializable
{
    private static final long serialVersionUID = 1L;

    private String columnName;
    private String columnLabel;
    private String dataType;
    private boolean dateColumn;

    public CrmDataQueryColumn()
    {
    }

    public CrmDataQueryColumn(String columnName, String columnLabel, String dataType, boolean dateColumn)
    {
        this.columnName = columnName;
        this.columnLabel = columnLabel;
        this.dataType = dataType;
        this.dateColumn = dateColumn;
    }

    public String getColumnName()
    {
        return columnName;
    }

    public void setColumnName(String columnName)
    {
        this.columnName = columnName;
    }

    public String getColumnLabel()
    {
        return columnLabel;
    }

    public void setColumnLabel(String columnLabel)
    {
        this.columnLabel = columnLabel;
    }

    public String getDataType()
    {
        return dataType;
    }

    public void setDataType(String dataType)
    {
        this.dataType = dataType;
    }

    public boolean isDateColumn()
    {
        return dateColumn;
    }

    public void setDateColumn(boolean dateColumn)
    {
        this.dateColumn = dateColumn;
    }
}
