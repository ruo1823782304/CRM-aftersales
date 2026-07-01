package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.system.domain.CrmForecastData;

/**
 * 月度预测Service接口
 */
public interface ICrmForecastService
{
    /** 上传并解析月度预测Excel（3 张表：新签/存量开票/存量回款）；同人同月覆盖 */
    public Map<String, Object> importData(MultipartFile file, String forecastMonth,
                                          Long userId, String userName, Long deptId);

    /** 当前用户（管理员为全部）已有的预测月份列表 */
    public List<String> getMonths(Long userId);

    /** 某月某 sheet 的预测明细（含可编辑完成情况） */
    public List<CrmForecastData> getSheetData(Long userId, String forecastMonth, String sheetType);

    /** 某 sheet 列定义 */
    public List<Map<String, String>> getSheetColumns(String sheetType);

    /** 修改单行完成情况 */
    public int updateStatus(Long id, String status);

    /** 同步已完成：匹配最新已完成快照，命中行翻「已完成」，返回命中数 */
    public Map<String, Object> syncCompleted(Long userId, String forecastMonth);

    /** 预测进度概览：按类别 预测/已完成/待完成/不可完成 + 差值 */
    public Map<String, Object> getOverview(Long userId, String forecastMonth);

    /** 汇总：新签/存量开票/存量回款 三张透视 */
    public Map<String, Object> getSummary(Long userId, String forecastMonth);

    /** 差异：26 年预测 vs 25 年同期 */
    public Map<String, Object> getDiff(Long userId, String forecastMonth);
}
