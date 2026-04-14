package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmPatchAnomaly;

/**
 * 补丁异常Service接口
 */
public interface ICrmPatchAnomalyService
{
    /** 查询异常列表 */
    List<CrmPatchAnomaly> selectAnomalyList(CrmPatchAnomaly query);

    /** 查询单条异常 */
    CrmPatchAnomaly selectAnomalyById(Long id);

    /** 下属提交进度（含异常类别、明细） */
    int submitProgress(CrmPatchAnomaly anomaly);

    /** 领导提交批注 */
    int submitNote(CrmPatchAnomaly anomaly);

    /** 领导办结 */
    int conclude(Long id);

    /** 领导下发（状态回到待提交，用户继续处理） */
    int dispatch(Long id, String leaderNote);

    /** 生成异常记录 */
    void generateAnomalies();
}
