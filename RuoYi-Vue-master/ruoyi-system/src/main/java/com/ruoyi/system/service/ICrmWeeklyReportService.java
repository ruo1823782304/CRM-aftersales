package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmWeeklyTrend;

/**
 * 周报汇总Service接口
 */
public interface ICrmWeeklyReportService
{
    /** 记录模块更新日志 */
    public void recordUpdate(Long userId, String userName, String moduleType, int recordCount);

    /** 显式提交本周某模块数据（提交矩阵置绿；提交后该模块再被修改会自动回退为未提交） */
    public void submitWeek(Long userId, String userName, String moduleType);
    public Map<String, Object> submitWeek(Long userId, String userName, String moduleType, String confirmationToken);

    /** 当前用户当前报告周的指定模块是否已提交 */
    public boolean isWeekSubmitted(Long userId, String moduleType);

    /** 获取指定周的提交矩阵（按 deptId 取该组长本部门+子部门全部下属，透视为每人一行） */
    public List<Map<String, Object>> getMatrix(String weekKey, Long deptId);

    /** 获取各模块汇总统计（提交人数/应提交按 deptId 的下属口径） */
    public List<Map<String, Object>> getModuleSummary(String weekKey, Long deptId);

    /** 获取趋势数据 */
    public List<CrmWeeklyTrend> getTrend(int weeks);

    /** 快照趋势数据（定时任务调用） */
    public void snapshotTrend();

    /** 获取当前周标识 */
    public String getCurrentWeekKey();
}
