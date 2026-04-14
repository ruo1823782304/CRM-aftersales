package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmPatchAnomaly;
import com.ruoyi.system.domain.CrmPatch;

/**
 * 补丁异常Mapper接口
 */
public interface CrmPatchAnomalyMapper
{
    /** 查询异常列表（JOIN补丁表） */
    List<CrmPatchAnomaly> selectAnomalyList(CrmPatchAnomaly query);

    /** 查询单条异常（JOIN补丁表） */
    CrmPatchAnomaly selectAnomalyById(Long id);

    /** 查询该补丁是否有未办结的异常记录 */
    CrmPatchAnomaly selectActiveByPatchId(Long patchId);

    /** 新增异常 */
    int insertAnomaly(CrmPatchAnomaly anomaly);

    /** 更新异常 */
    int updateAnomaly(CrmPatchAnomaly anomaly);

    /** 批量插入异常（定时任务/手动生成用） */
    int batchInsert(List<CrmPatchAnomaly> list);

    /** 删除孤儿异常记录（关联补丁已被删除） */
    int deleteOrphaned();

    /** 查询满足异常条件的补丁（截止日已过但未更新，或已推送但未确认） */
    List<CrmPatch> selectAnomalyPatches();
}
