package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmWeeklyUpdateLog;
import org.apache.ibatis.annotations.Param;

/**
 * 周报更新日志Mapper接口
 */
public interface CrmWeeklyUpdateLogMapper
{
    public List<CrmWeeklyUpdateLog> selectByWeekKey(@Param("weekKey") String weekKey);

    public CrmWeeklyUpdateLog selectByUserModuleWeek(@Param("userId") Long userId,
                                                      @Param("moduleType") String moduleType,
                                                      @Param("weekKey") String weekKey);

    public int insertCrmWeeklyUpdateLog(CrmWeeklyUpdateLog log);

    public int updateCrmWeeklyUpdateLog(CrmWeeklyUpdateLog log);
}
