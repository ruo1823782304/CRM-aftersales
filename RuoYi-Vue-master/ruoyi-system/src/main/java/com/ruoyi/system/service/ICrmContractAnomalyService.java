package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmContractAnomaly;

/**
 * 新签异常Service接口
 */
public interface ICrmContractAnomalyService
{
    /** 查询异常列表 */
    List<CrmContractAnomaly> selectAnomalyList(CrmContractAnomaly query);

    /** 查询单条异常 */
    CrmContractAnomaly selectAnomalyById(Long id);

    /** 下属提交进度（含异常类别、明细） */
    int submitProgress(CrmContractAnomaly anomaly);

    /** 领导提交批注 */
    int submitNote(CrmContractAnomaly anomaly);

    /** 领导办结（同时办结关联合同） */
    int conclude(Long id);

    /** 领导下发（状态回到待提交，用户继续处理） */
    int dispatch(Long id, String leaderNote);

    /** 定时任务：自动生成异常记录 */
    void generateAnomalies();
}
