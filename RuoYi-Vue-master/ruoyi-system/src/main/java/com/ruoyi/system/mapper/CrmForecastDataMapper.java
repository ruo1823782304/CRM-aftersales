package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmForecastData;
import org.apache.ibatis.annotations.Param;

/**
 * 月度预测数据明细Mapper接口
 */
public interface CrmForecastDataMapper
{
    /** 按 月份+sheet 取行，uploaderId 为 null 时取全部（管理员） */
    public List<CrmForecastData> selectByMonthAndSheet(@Param("uploaderId") Long uploaderId,
                                                       @Param("forecastMonth") String forecastMonth,
                                                       @Param("sheetType") String sheetType);

    /** 按 月份 取全部 sheet 行，uploaderId 为 null 时取全部（管理员） */
    public List<CrmForecastData> selectByMonth(@Param("uploaderId") Long uploaderId,
                                               @Param("forecastMonth") String forecastMonth);

    public CrmForecastData selectById(@Param("id") Long id);

    public int batchInsert(@Param("list") List<CrmForecastData> list);

    public int updateStatus(@Param("id") Long id, @Param("status") String status);

    public int deleteByUploadId(@Param("uploadId") Long uploadId);
}
