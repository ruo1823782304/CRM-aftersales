package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmWeeklyUpdateLog;
import com.ruoyi.system.domain.CrmWeeklySnapshot;
import com.ruoyi.system.domain.CrmWeeklyTrend;

/**
 * 周报汇总Service接口
 */
public interface ICrmWeeklyReportService
{
    /** 记录模块更新日志 */
    public void recordUpdate(Long userId, String userName, String moduleType, int recordCount);

    /** 获取指定周的提交矩阵 */
    public List<CrmWeeklyUpdateLog> getMatrix(String weekKey);

    /** 获取各模块汇总统计 */
    public List<Map<String, Object>> getModuleSummary(String weekKey);

    /** 获取趋势数据 */
    public List<CrmWeeklyTrend> getTrend(int weeks);

    /** 执行汇总 */
    public CrmWeeklySnapshot consolidate(Long userId, String userName, Long deptId, String weekKey);

    /** 获取快照 */
    public CrmWeeklySnapshot getSnapshot(Long id);

    /** 提交给上级 */
    public void submitToSuperior(Long snapshotId, Long submitToId);

    /** 快照趋势数据（定时任务调用） */
    public void snapshotTrend();

    /** 获取当前周标识 */
    public String getCurrentWeekKey();
}
