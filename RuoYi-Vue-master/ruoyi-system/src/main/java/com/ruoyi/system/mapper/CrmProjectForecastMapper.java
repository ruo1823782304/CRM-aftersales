package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmProjectForecast;

/** 线索动作预测 Mapper。 */
public interface CrmProjectForecastMapper
{
    List<CrmProjectForecast> selectList(@Param("query") CrmProjectForecast query,
                                        @Param("visibleUserIds") List<Long> visibleUserIds);

    List<CrmProjectForecast> selectDetail(@Param("completeStatus") String completeStatus,
                                          @Param("visibleUserIds") List<Long> visibleUserIds);

    CrmProjectForecast selectById(Long id);

    List<CrmProjectForecast> selectByIds(@Param("ids") Long[] ids);

    CrmProjectForecast selectByClueName(String clueName);

    List<Map<String, Object>> selectProgressCounts(@Param("visibleUserIds") List<Long> visibleUserIds);

    Long selectTotalCustomerCount(@Param("visibleUserIds") List<Long> visibleUserIds);

    int insert(CrmProjectForecast row);

    int updateImported(CrmProjectForecast row);

    int updateProgress(CrmProjectForecast row);

    int deleteByIds(@Param("ids") Long[] ids);
}
