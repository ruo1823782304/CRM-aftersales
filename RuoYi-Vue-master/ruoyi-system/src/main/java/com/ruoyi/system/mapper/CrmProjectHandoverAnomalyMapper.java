package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmProjectHandoverAnomaly;

/**
 * 结项转售后异常Mapper接口
 */
public interface CrmProjectHandoverAnomalyMapper
{
    /** 查询异常列表（JOIN主表） */
    List<CrmProjectHandoverAnomaly> selectAnomalyList(CrmProjectHandoverAnomaly query);

    /** 查询单条异常（JOIN主表） */
    CrmProjectHandoverAnomaly selectAnomalyById(Long id);

    /** 查询该记录是否有未办结的异常 */
    CrmProjectHandoverAnomaly selectActiveByHandoverId(Long handoverId);

    /** 新增异常 */
    int insertAnomaly(CrmProjectHandoverAnomaly anomaly);

    /** 更新异常 */
    int updateAnomaly(CrmProjectHandoverAnomaly anomaly);

    /** 批量插入异常（定时任务用） */
    int batchInsert(List<CrmProjectHandoverAnomaly> list);

    /** 删除孤儿异常记录（关联记录已被删除） */
    int deleteOrphaned();

    /** 反向清理：删除"未填写空壳"且关联记录已不再满足异常触发条件的异常 */
    int deleteStaleShells();
}
