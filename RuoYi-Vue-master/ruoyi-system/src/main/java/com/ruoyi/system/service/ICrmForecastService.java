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
    /** 上传并解析月度预测Excel（3 张表：新签/存量开票/存量回款） */
    public Map<String, Object> importData(MultipartFile file, String forecastMonth,
                                          Long userId, String userName, Long deptId);

    /** 当前用户（管理员为全部）已有的预测月份列表 */
    public List<String> getMonths(Long userId);

    /** 某月某 sheet 的预测明细（含可编辑完成情况） */
    public List<CrmForecastData> getSheetData(Long userId, String forecastMonth, String sheetType,
                                              List<Long> managerUserIds, List<Long> deptIds);

    /** 某 sheet 列定义 */
    public List<Map<String, String>> getSheetColumns(String sheetType);

    /** 修改单行完成情况 */
    public int updateStatus(Long userId, Long id, String status);

    /** 修改当前月、权限范围内行的客户名称/产品模块 */
    public int updateEditableFields(Long userId, Long id, String customerName, String productModule, String reportingTime, String contractType, String paymentType);

    /** 在现有共享快照中新增当前工作表的一行，不替换其他数据。 */
    public int createRow(Long userId, String userName, Long deptId, String forecastMonth, String sheetType, Map<String, Object> values);

    /** 同步已完成：匹配最新已完成快照，命中行翻「已完成」，返回命中数 */
    public Map<String, Object> syncCompleted(Long userId, String forecastMonth);

    /** 兼容旧入口：共享快照已实时更新，仅返回当月快照统计，不再复制汇总 */
    public Map<String, Object> consolidate(String forecastMonth, Long userId, String userName, Long deptId,
                                           List<Long> deptIds);

    /** 删除预测明细行 */
    public int deleteByIds(Long userId, Long[] ids);

    /** 预测进度概览：按类别 预测/已完成/待完成/不可完成 + 差值 */
    public Map<String, Object> getOverview(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds);

    /** 预测进度金额下钻明细。 */
    public List<Map<String, Object>> getProgressDetails(Long userId, String forecastMonth,
                                                        String groupKey, String categoryKey, String metricKey,
                                                        List<Long> managerUserIds, List<Long> deptIds);

    /** 汇总：新签/存量开票/存量回款 三张透视 */
    public Map<String, Object> getSummary(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds);

    /** 汇总表金额下钻明细。 */
    public List<Map<String, Object>> getSummaryDetails(Long userId, String forecastMonth,
                                                       String sheetType, String category, String metricKey,
                                                       List<Long> managerUserIds, List<Long> deptIds);

    /** 新签差异：同时返回本月/去年同月及本年累计/去年同期金额。 */
    public Map<String, Object> getDiff(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds);

    /** 新签同期差异金额下钻明细。 */
    public List<Map<String, Object>> getDiffDetails(Long userId, String forecastMonth,
                                                    String category, String metricKey,
                                                    List<Long> managerUserIds, List<Long> deptIds);
}
