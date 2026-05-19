package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmContractAnomaly;

/**
 * 新签异常Mapper接口
 */
public interface CrmContractAnomalyMapper
{
    /**
     * 查询异常列表（JOIN合同表）
     */
    List<CrmContractAnomaly> selectAnomalyList(CrmContractAnomaly query);

    /**
     * 查询单条异常（JOIN合同表）
     */
    CrmContractAnomaly selectAnomalyById(Long id);

    /**
     * 查询该合同是否有未办结的异常记录
     */
    CrmContractAnomaly selectActiveByContractId(Long contractId);

    /**
     * 新增异常
     */
    int insertAnomaly(CrmContractAnomaly anomaly);

    /**
     * 更新异常
     */
    int updateAnomaly(CrmContractAnomaly anomaly);

    /**
     * 批量插入异常（定时任务用）
     */
    int batchInsert(List<CrmContractAnomaly> list);

    /**
     * 删除孤儿异常记录（关联合同已被删除）
     */
    int deleteOrphaned();

    /**
     * 反向清理：删除"未填写空壳"且关联合同已不再满足异常触发条件的异常。
     * 仅删除 status='待提交' 且 anomaly_category/anomaly_detail/progress/leader_note 全部为空的记录。
     */
    int deleteStaleShells();
}
