package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmProjectHandoverAnomaly;

/**
 * 结项转售后异常Service接口
 */
public interface ICrmProjectHandoverAnomalyService
{
    /** 查询异常列表 */
    List<CrmProjectHandoverAnomaly> selectAnomalyList(CrmProjectHandoverAnomaly query);

    /** 查询单条异常 */
    CrmProjectHandoverAnomaly selectAnomalyById(Long id);

    /** 下属提交进度 */
    int submitProgress(CrmProjectHandoverAnomaly anomaly);

    /** 领导提交批注 */
    int submitNote(CrmProjectHandoverAnomaly anomaly);

    /** 领导下发（状态回到待提交，用户继续处理） */
    int dispatch(Long id, String leaderNote);

    /** 定时任务：自动生成异常记录 */
    void generateAnomalies();
}
