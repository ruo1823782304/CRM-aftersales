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

    /** 按项目编号查询（导入 upsert 用） */
    CrmProjectHandover selectByProjectNo(@Param("projectNo") String projectNo);

    List<CrmProjectHandover> selectByIds(Long[] ids);

    /** 查询满足异常触发条件的记录（已打回 / 待处理且流程到达≥7日未处理） */
    List<CrmProjectHandover> selectAnomalyHandovers();

    int insertHandover(CrmProjectHandover handover);

    int updateHandover(CrmProjectHandover handover);

    int deleteByIds(Long[] ids);
}
