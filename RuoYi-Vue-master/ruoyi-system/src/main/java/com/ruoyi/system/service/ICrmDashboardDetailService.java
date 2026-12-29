package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;

/** 首页看板明细查询服务。 */
public interface ICrmDashboardDetailService
{
    default Map<String, String> getDetailColumns(String moduleType, String metricKey)
    {
        return getDetailColumns(moduleType, metricKey, Map.of());
    }

    Map<String, String> getDetailColumns(String moduleType, String metricKey, Map<String, String> filters);

    List<Map<String, Object>> getDetailRows(String moduleType, String metricKey, Map<String, String> filters);
}
