package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmForecastUpload;
import org.apache.ibatis.annotations.Param;

/**
 * 月度预测上传记录Mapper接口
 */
public interface CrmForecastUploadMapper
{
    public CrmForecastUpload selectById(Long id);

    public CrmForecastUpload selectByUploaderAndMonth(@Param("uploaderId") Long uploaderId,
                                                      @Param("forecastMonth") String forecastMonth);

    public CrmForecastUpload selectLatestByMonth(@Param("forecastMonth") String forecastMonth);

    /** 预测月份列表（uploaderId 为 null 时取全部，供管理员使用） */
    public List<String> selectMonths(@Param("uploaderId") Long uploaderId);

    public int insertCrmForecastUpload(CrmForecastUpload upload);

    public int updateCrmForecastUpload(CrmForecastUpload upload);

    public int deleteByMonth(@Param("forecastMonth") String forecastMonth);

    public int deleteByUploaderAndMonth(@Param("uploaderId") Long uploaderId,
                                        @Param("forecastMonth") String forecastMonth);
}
