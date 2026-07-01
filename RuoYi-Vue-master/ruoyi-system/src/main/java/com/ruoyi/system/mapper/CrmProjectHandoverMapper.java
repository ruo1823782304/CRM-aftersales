package com.ruoyi.system.mapper;

import java.util.List;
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

    /** 查询满足异常触发条件的记录（已打回 / 待处理且流程到达≥7日未处理） */
    List<CrmProjectHandover> selectAnomalyHandovers();

    int insertHandover(CrmProjectHandover handover);

    int updateHandover(CrmProjectHandover handover);

    int deleteByIds(Long[] ids);

    /** 每周二0点把所有「本周修改」刷为「历史完成」 */
    int updateAdjustTypeToHistory();
}
