package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmForecastData;
import org.apache.ibatis.annotations.Param;

/**
 * 月度预测数据明细Mapper接口
 */
public interface CrmForecastDataMapper
{
    /** 按 月份+sheet 取行，visibleUserIds 为 null 时取全部（管理员） */
    public List<CrmForecastData> selectByMonthAndSheet(@Param("visibleUserIds") List<Long> visibleUserIds,
                                                       @Param("forecastMonth") String forecastMonth,
                                                       @Param("sheetType") String sheetType,
                                                       @Param("managerUserIds") List<Long> managerUserIds,
                                                       @Param("deptIds") List<Long> deptIds);

    /** 按 月份 取全部 sheet 行，visibleUserIds 为 null 时取全部（管理员） */
    public List<CrmForecastData> selectByMonth(@Param("visibleUserIds") List<Long> visibleUserIds,
                                               @Param("forecastMonth") String forecastMonth,
                                               @Param("managerUserIds") List<Long> managerUserIds,
                                               @Param("deptIds") List<Long> deptIds);

    public List<String> selectMonthsByResponsibleUserIds(@Param("visibleUserIds") List<Long> visibleUserIds);

    public CrmForecastData selectById(@Param("id") Long id);

    public CrmForecastData selectByBusinessKey(@Param("forecastMonth") String forecastMonth,
                                               @Param("sheetType") String sheetType,
                                               @Param("responsibleUserId") Long responsibleUserId,
                                               @Param("businessKey") String businessKey);

    public int batchInsert(@Param("list") List<CrmForecastData> list);

    public int updateByBusinessKey(CrmForecastData data);

    public int updateStatus(@Param("id") Long id, @Param("status") String status);

    public int deleteByUploadId(@Param("uploadId") Long uploadId);

    public int deleteByMonth(@Param("forecastMonth") String forecastMonth);

    public int deleteByMonthAndResponsibleUserIds(@Param("forecastMonth") String forecastMonth,
                                                  @Param("userIds") List<Long> userIds);

    public int deleteDuplicatesByBusinessKey(@Param("forecastMonth") String forecastMonth,
                                             @Param("sheetType") String sheetType,
                                             @Param("responsibleUserId") Long responsibleUserId,
                                             @Param("businessKey") String businessKey,
                                             @Param("keepId") Long keepId);

    public int deleteByIds(@Param("ids") Long[] ids);
}
