package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Date;
import com.ruoyi.system.domain.CrmProjectHandover;
import org.apache.ibatis.annotations.Param;

/**
 * 结项转售后Mapper接口
 */
public interface CrmProjectHandoverMapper
{
    List<CrmProjectHandover> selectList(CrmProjectHandover query);

    CrmProjectHandover selectById(Long id);

    /** 按客户名称+项目名称查询（导入 upsert 复合主键用） */
    CrmProjectHandover selectByCustomerAndProjectName(@Param("customerName") String customerName,
                                                      @Param("projectName") String projectName);

    List<CrmProjectHandover> selectByIds(Long[] ids);

    /** 查询满足异常触发条件的记录（仅待处理且流程到达≥7日未处理） */
    List<CrmProjectHandover> selectAnomalyHandovers();

    int insertHandover(CrmProjectHandover handover);

    int updateHandover(CrmProjectHandover handover);

    int deleteByIds(Long[] ids);

    /** 按上周五至本周四的窗口批量刷新关注标识。 */
    int refreshAdjustTypes(@Param("weekStart") Date weekStart, @Param("weekEnd") Date weekEnd);

}
