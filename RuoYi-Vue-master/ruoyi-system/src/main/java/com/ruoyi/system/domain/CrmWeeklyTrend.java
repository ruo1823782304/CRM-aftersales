package com.ruoyi.system.domain;

import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 周数据趋势统计对象 crm_weekly_trend
 */
public class CrmWeeklyTrend extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long id;

    /** 周标识 */
    private String weekKey;

    /** 模块类型 */
    private String moduleType;

    /** 总记录数 */
    private Integer totalCount;

    /** 本周新增数 */
    private Integer newCount;

    /** 本周变更数 */
    private Integer changedCount;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getWeekKey() { return weekKey; }
    public void setWeekKey(String weekKey) { this.weekKey = weekKey; }

    public String getModuleType() { return moduleType; }
    public void setModuleType(String moduleType) { this.moduleType = moduleType; }

    public Integer getTotalCount() { return totalCount; }
    public void setTotalCount(Integer totalCount) { this.totalCount = totalCount; }

    public Integer getNewCount() { return newCount; }
    public void setNewCount(Integer newCount) { this.newCount = newCount; }

    public Integer getChangedCount() { return changedCount; }
    public void setChangedCount(Integer changedCount) { this.changedCount = changedCount; }
}
