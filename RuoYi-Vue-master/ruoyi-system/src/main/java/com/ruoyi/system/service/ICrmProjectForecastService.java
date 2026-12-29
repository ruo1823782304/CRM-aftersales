package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmProjectForecast;

/** 线索动作预测 Service。 */
public interface ICrmProjectForecastService
{
    List<CrmProjectForecast> selectList(Long viewerUserId, CrmProjectForecast query);

    Map<String, Object> getOptions(Long viewerUserId);

    Map<String, Object> importRows(Long viewerUserId, List<CrmProjectForecast> rows);

    int updateProgress(Long viewerUserId, CrmProjectForecast row);

    int deleteByIds(Long viewerUserId, Long[] ids);

    List<Map<String, Object>> getProgressSummary(Long viewerUserId);

    List<CrmProjectForecast> getProgressDetail(Long viewerUserId, String completeStatus);
}
