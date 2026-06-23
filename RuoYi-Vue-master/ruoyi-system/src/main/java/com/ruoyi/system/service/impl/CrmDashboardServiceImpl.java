package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.WeekFields;
import java.util.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmInvoiceChange;
import com.ruoyi.system.domain.CrmPaymentChange;
import com.ruoyi.system.mapper.CrmCompletedDataMapper;
import com.ruoyi.system.mapper.CrmCompletedUploadMapper;
import com.ruoyi.system.mapper.CrmDashboardMapper;
import com.ruoyi.system.mapper.CrmInvoiceChangeMapper;
import com.ruoyi.system.mapper.CrmPaymentChangeMapper;
import com.ruoyi.system.service.ICrmDashboardService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 首页看板Service实现
 */
@Service
public class CrmDashboardServiceImpl implements ICrmDashboardService
{
    @Autowired
    private CrmDashboardMapper dashboardMapper;

    @Autowired
    private CrmCompletedUploadMapper uploadMapper;

    @Autowired
    private CrmCompletedDataMapper dataMapper;

    @Autowired
    private CrmInvoiceChangeMapper invoiceChangeMapper;

    @Autowired
    private CrmPaymentChangeMapper paymentChangeMapper;

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String HISTORY_STATUS_PREFIX = "历史导入-";

    // ===== Card 1: 已完成统计 =====

    @Override
    public Map<String, Object> getCompletedStats(String dataScope, String nickName, Long deptId)
    {
        Map<String, Object> result = new LinkedHashMap<>();

        // 1. 获取最新上传记录（全局，不按上传人过滤）
        CrmCompletedUpload query = new CrmCompletedUpload();
        List<CrmCompletedUpload> uploads = uploadMapper.selectList(query);
        CrmCompletedUpload currentUpload = firstCurrentUpload(uploads);
        if (currentUpload == null)
        {
            result.put("hasData", false);
            return result;
        }

        // 2. 可见人员姓名集合：统一走 CrmDataScopeUtils（基于 responsible_user_id，按当前登录人），
        //    与 ②③ 及各 SQL 看板块同源；入参 dataScope/nickName/deptId 已不再使用。
        Set<String> visibleNames = visibleNamesByUserScope();

        // 3. 获取当前数据并按人员归属过滤
        int currentYear = LocalDate.now().getYear();
        List<CrmCompletedData> allData = filterByVisibleNames(
            dataMapper.selectByUploadId(currentUpload.getId()), visibleNames);

        result.put("hasData", !allData.isEmpty());
        if (allData.isEmpty())
        {
            return result;
        }

        // 4. 去年同期数据
        List<CrmCompletedData> lastYearData = Collections.emptyList();
        int lastYear = currentYear - 1;
        for (CrmCompletedUpload u : uploads)
        {
            if (isUploadForYear(u, lastYear))
            {
                lastYearData = filterByVisibleNames(
                    dataMapper.selectByUploadId(u.getId()), visibleNames);
                break;
            }
        }

        LocalDate now = LocalDate.now();

        // 已完成新签
        Map<String, Object> xinqian = buildCompletedSection(allData, lastYearData, now,
            new String[]{"xinqian_standard", "xinqian_work_order", "xinqian_product", "xinqian_commerce"});
        result.put("xinqian", xinqian);

        // 已完成开票
        Map<String, Object> kaipiao = buildCompletedSection(allData, lastYearData, now,
            new String[]{"kaipiao"});
        result.put("kaipiao", kaipiao);

        // 已完成回款
        Map<String, Object> huikuan = buildCompletedSection(allData, lastYearData, now,
            new String[]{"huikuan"});
        result.put("huikuan", huikuan);

        return result;
    }

    /**
     * 按可见人员姓名过滤已完成数据行
     * 匹配字段：新签→客服专员，开票/回款→客户经理、售前经理
     */
    private List<CrmCompletedData> filterByVisibleNames(List<CrmCompletedData> data, Set<String> visibleNames)
    {
        if (visibleNames == null) return data;
        List<CrmCompletedData> filtered = new ArrayList<>();
        for (CrmCompletedData row : data)
        {
            Map<String, String> json = parseJson(row.getDataJson());
            if (json == null) continue;
            Set<String> personNames = getPersonNames(row.getSheetType(), json);
            for (String name : personNames)
            {
                if (visibleNames.contains(name))
                {
                    filtered.add(row);
                    break;
                }
            }
        }
        return filtered;
    }

    /** 从JSON中提取所有人员姓名字段 */
    private Set<String> getPersonNames(String sheetType, Map<String, String> json)
    {
        Set<String> names = new HashSet<>();
        switch (sheetType)
        {
            case "xinqian_standard":
            case "xinqian_product":
            case "xinqian_work_order":
            case "xinqian_commerce":
                addIfPresent(names, json.get("客服专员"));
                break;
            case "kaipiao":
            case "huikuan":
                addIfPresent(names, json.get("客户经理"));
                addIfPresent(names, json.get("售前经理"));
                break;
        }
        return names;
    }

    private void addIfPresent(Set<String> set, String value)
    {
        if (value != null && !value.trim().isEmpty()) set.add(value.trim());
    }

    private Map<String, Object> buildCompletedSection(
        List<CrmCompletedData> currentData, List<CrmCompletedData> lastYearData,
        LocalDate now, String[] sheetTypes)
    {
        Map<String, Object> section = new LinkedHashMap<>();
        Set<String> typeSet = new HashSet<>(Arrays.asList(sheetTypes));

        // 按大类分组聚合
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>(); // category -> [thisWeek, thisMonth, thisYear, lastYearSamePeriod]

        for (CrmCompletedData row : currentData)
        {
            if (!typeSet.contains(row.getSheetType())) continue;
            Map<String, String> json = parseJson(row.getDataJson());
            if (json == null) continue;

            String category = getCategory(row.getSheetType(), json);
            BigDecimal amount = getAmount(row.getSheetType(), json);
            LocalDate date = getDate(row.getSheetType(), json);

            if (category == null || amount == null) continue;

            groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal[] vals = groups.get(category);

            if (date != null)
            {
                if (isThisWeek(date, now)) vals[0] = vals[0].add(amount);
                if (isThisMonth(date, now)) vals[1] = vals[1].add(amount);
                if (isThisYear(date, now)) vals[2] = vals[2].add(amount);
            }
            else
            {
                // 无日期的按本年计
                vals[2] = vals[2].add(amount);
            }
        }

        // 去年同期
        for (CrmCompletedData row : lastYearData)
        {
            if (!typeSet.contains(row.getSheetType())) continue;
            Map<String, String> json = parseJson(row.getDataJson());
            if (json == null) continue;

            String category = getCategory(row.getSheetType(), json);
            BigDecimal amount = getAmount(row.getSheetType(), json);
            LocalDate date = getDate(row.getSheetType(), json);

            if (category == null || amount == null) continue;

            groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal[] vals = groups.get(category);

            if (date != null)
            {
                LocalDate lastYearNow = now.minusYears(1);
                if (isThisYear(date, lastYearNow))
                {
                    vals[3] = vals[3].add(amount);
                }
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal[] totals = new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};

        for (Map.Entry<String, BigDecimal[]> entry : groups.entrySet())
        {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("category", entry.getKey());
            r.put("thisWeek", entry.getValue()[0]);
            r.put("thisMonth", entry.getValue()[1]);
            r.put("thisYear", entry.getValue()[2]);
            r.put("lastYearSamePeriod", entry.getValue()[3]);
            rows.add(r);

            for (int i = 0; i < 4; i++) totals[i] = totals[i].add(entry.getValue()[i]);
        }

        section.put("rows", rows);
        section.put("totalThisWeek", totals[0]);
        section.put("totalThisMonth", totals[1]);
        section.put("totalThisYear", totals[2]);
        section.put("totalLastYear", totals[3]);

        return section;
    }

    private String getCategory(String sheetType, Map<String, String> json)
    {
        switch (sheetType)
        {
            case "xinqian_standard":
                return "标准维护";
            case "xinqian_product":
                return "制度升级";
            case "xinqian_work_order":
            case "xinqian_commerce":
                return "非专职商务";
            case "kaipiao":
                return mapAmountCategory(json.getOrDefault("开票大类", "其他"));
            case "huikuan":
                return mapAmountCategory(json.getOrDefault("回款大类", "其他"));
            default:
                return null;
        }
    }

    /** 开票/回款大类显示口径归并：原始值「商务款项」展示为「非专职商务」，其余原样 */
    private String mapAmountCategory(String raw)
    {
        if ("商务款项".equals(raw)) return "非专职商务";
        return raw;
    }

    private BigDecimal getAmount(String sheetType, Map<String, String> json)
    {
        String field;
        switch (sheetType)
        {
            case "xinqian_standard":
                field = "维护金额";
                break;
            case "xinqian_work_order":
            case "xinqian_product":
            case "xinqian_commerce":
                field = "售卖金额";
                break;
            case "kaipiao":
                field = "开票金额";
                break;
            case "huikuan":
                field = "回款金额";
                break;
            default:
                return null;
        }
        return parseBigDecimal(json.get(field));
    }

    private LocalDate getDate(String sheetType, Map<String, String> json)
    {
        String field;
        switch (sheetType)
        {
            case "xinqian_standard":
            case "xinqian_work_order":
                field = "签署时间";
                break;
            case "xinqian_product":
            case "xinqian_commerce":
                // 两种可能的字段名
                String val = json.get("合同签署时间");
                if (val == null || val.isEmpty()) val = json.get("签署时间");
                return parseDate(val);
            case "kaipiao":
                field = "实开票时间";
                break;
            case "huikuan":
                field = "实回款时间";
                break;
            default:
                return null;
        }
        return parseDate(json.get(field));
    }

    @Override
    public List<Map<String, Object>> getCompletedPivotData(String sheetType, String month,
        String responsible, String customerName)
    {
        // 由前端直接调用已有的 completedAnalysis/pivotData 接口即可
        // 这里不重复实现
        return Collections.emptyList();
    }

    // ===== Card 2: 各模块统计 =====

    /**
     * 按当前登录用户的数据权限构造 scope 参数：
     * 管理员 / dataScope=1 → userIds、names 均不写入（null），XML 内 <if> 跳过过滤
     * 其他角色 → 写入可见 userId 列表 + 昵称兜底列表
     */
    private Map<String, Object> buildScopeParams()
    {
        Map<String, Object> params = new LinkedHashMap<>();
        CrmContract tmp = new CrmContract();
        CrmDataScopeUtils.setResponsibleScope(tmp);
        Object userIds = tmp.getParams().get("responsibleUserIdScope");
        Object names = tmp.getParams().get("responsibleScope");
        if (userIds != null) params.put("userIds", userIds);
        if (names != null) params.put("names", names);
        return params;
    }

    private Map<String, Object> scopeWithYear(int year)
    {
        Map<String, Object> p = buildScopeParams();
        p.put("year", year);
        return p;
    }

    private Map<String, Object> scopeWithMonths(int months)
    {
        Map<String, Object> p = buildScopeParams();
        p.put("months", months);
        return p;
    }

    @Override
    public Map<String, Object> getContractStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> monthly = dashboardMapper.selectContractMonthlyStats(scopeWithYear(year));
        Map<String, BigDecimal> actuals = computeMonthlyActuals(year,
            new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", dashboardMapper.selectContractForecast(buildScopeParams()));
        result.put("forecastProgress", dashboardMapper.selectContractForecastProgress(buildScopeParams()));
        // ③已完成与预测分析：在已完成范围内按合同字段「签署金额变更方向」(增加/减少/相等) 分组，
        //   与合同列表 amount_change_direction 筛选同源，可点击下钻对账。completedActualAmount=已完成实际金额合计。
        List<Map<String, Object>> growthRows = dashboardMapper.selectContractGrowthByDirection(buildScopeParams());
        result.put("growthStats", growthRows);
        BigDecimal completedActual = BigDecimal.ZERO;
        for (Map<String, Object> g : growthRows)
        {
            completedActual = completedActual.add(toBig(g.get("actualAmount")));
        }
        result.put("completedActualAmount", completedActual);
        result.put("yearSummary", dashboardMapper.selectContractYearSummary(scopeWithYear(year)));
        result.put("anomalyByCategory", dashboardMapper.selectContractAnomalyByCategory(buildScopeParams()));
        result.put("anomalyDetails", dashboardMapper.selectContractAnomalyDetails(buildScopeParams()));
        result.put("anomalyTrend", dashboardMapper.selectContractAnomalyTrend(scopeWithMonths(12)));
        return result;
    }

    @Override
    public Map<String, Object> getInvoiceStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> monthly = dashboardMapper.selectInvoiceMonthlyStats(scopeWithYear(year));
        Map<String, BigDecimal> actuals = computeMonthlyActuals(year, new String[]{"kaipiao"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", dashboardMapper.selectInvoiceForecast(buildScopeParams()));
        result.put("pendingChanges", dashboardMapper.selectInvoicePendingChangeDetails(buildScopeParams()));
        result.put("yearSummary", dashboardMapper.selectInvoiceYearSummary(scopeWithYear(year)));
        result.put("anomalyStats", dashboardMapper.selectInvoiceAnomalyStats6Weeks(buildScopeParams()));
        result.put("anomalyDetails", dashboardMapper.selectInvoiceAnomalyDetails(buildScopeParams()));
        result.put("anomalyTrend", dashboardMapper.selectInvoiceAnomalyTrend(scopeWithMonths(12)));
        return result;
    }

    @Override
    public Map<String, Object> getPaymentStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> monthly = dashboardMapper.selectPaymentMonthlyStats(scopeWithYear(year));
        Map<String, BigDecimal> actuals = computeMonthlyActuals(year, new String[]{"huikuan"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", dashboardMapper.selectPaymentForecast(buildScopeParams()));
        result.put("pendingChanges", dashboardMapper.selectPaymentPendingChangeDetails(buildScopeParams()));
        result.put("yearSummary", dashboardMapper.selectPaymentYearSummary(scopeWithYear(year)));
        result.put("anomalyStats", dashboardMapper.selectPaymentAnomalyStats6Weeks(buildScopeParams()));
        result.put("anomalyDetails", dashboardMapper.selectPaymentAnomalyDetails(buildScopeParams()));
        result.put("anomalyTrend", dashboardMapper.selectPaymentAnomalyTrend(scopeWithMonths(12)));
        return result;
    }

    /**
     * 计算每月"已完成"金额（按 sheet 中的时间字段月份分组）。
     * 数据源：当前最新已完成 upload，按当前用户数据权限过滤。
     */
    private Map<String, BigDecimal> computeMonthlyActuals(int year, String[] sheetTypes)
    {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        List<CrmCompletedData> rows = currentVisibleData();
        Set<String> typeSet = new HashSet<>(Arrays.asList(sheetTypes));
        for (CrmCompletedData row : rows)
        {
            if (!typeSet.contains(row.getSheetType())) continue;
            Map<String, String> json = parseJson(row.getDataJson());
            if (json == null) continue;
            BigDecimal amount = getAmount(row.getSheetType(), json);
            LocalDate date = getDate(row.getSheetType(), json);
            if (amount == null || date == null) continue;
            if (date.getYear() != year) continue;
            String month = String.format("%04d-%02d", date.getYear(), date.getMonthValue());
            result.merge(month, amount, BigDecimal::add);
        }
        return result;
    }

    /**
     * 当前最新已完成 upload，按登录用户数据权限过滤后的全部行。
     * 数据权限口径与 completedStats(①已完成新签) 完全一致，保证看板各块"已完成"同源可对账。
     */
    private List<CrmCompletedData> currentVisibleData()
    {
        List<CrmCompletedUpload> uploads = uploadMapper.selectList(new CrmCompletedUpload());
        if (uploads.isEmpty()) return Collections.emptyList();
        CrmCompletedUpload upload = firstCurrentUpload(uploads);
        if (upload == null) return Collections.emptyList();
        return filterByVisibleNames(dataMapper.selectByUploadId(upload.getId()), visibleNamesByUserScope());
    }

    private CrmCompletedUpload firstCurrentUpload(List<CrmCompletedUpload> uploads)
    {
        if (uploads == null) return null;
        for (CrmCompletedUpload upload : uploads)
        {
            if (!isHistoryUpload(upload)) return upload;
        }
        return null;
    }

    private boolean isHistoryUpload(CrmCompletedUpload upload)
    {
        return upload != null && upload.getStatus() != null && upload.getStatus().startsWith(HISTORY_STATUS_PREFIX);
    }

    private boolean isUploadForYear(CrmCompletedUpload upload, int year)
    {
        if (upload == null) return false;
        if ((HISTORY_STATUS_PREFIX + year).equals(upload.getStatus())) return true;
        return !isHistoryUpload(upload) && upload.getCreateTime() != null && getYear(upload.getCreateTime()) == year;
    }

    /**
     * 已完成快照可见姓名集合：与 SQL 业务表同一套数据权限口径（基于 responsible_user_id，按当前登录人）。
     * 复用 CrmDataScopeUtils.setResponsibleScope 解析出的 responsibleScope
     * （= 可见 user_id 集合对应的昵称），保证 ①已完成新签 / ②③ 与各 SQL 看板块可见范围一致。
     * 返回 null = 不过滤（超管 / 全部数据权限）。
     */
    private Set<String> visibleNamesByUserScope()
    {
        CrmContract tmp = new CrmContract();
        CrmDataScopeUtils.setResponsibleScope(tmp);
        if (tmp.getParams().get("responsibleUserIdScope") == null) return null; // 不过滤
        Set<String> names = new HashSet<>();
        Object scope = tmp.getParams().get("responsibleScope");
        if (scope instanceof Collection)
        {
            for (Object n : (Collection<?>) scope)
            {
                if (n != null) names.add(String.valueOf(n).trim());
            }
        }
        return names;
    }

    private BigDecimal toBig(Object o)
    {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal) return (BigDecimal) o;
        try { return new BigDecimal(String.valueOf(o)); }
        catch (Exception e) { return BigDecimal.ZERO; }
    }

    /**
     * 把 SQL 查出的 monthlyStats（仅含 month + estimated）与已完成月度金额合并为 month/estimated/actual。
     * actuals 中有但 monthly 中没有的月份也会被补齐为 estimated=0 的行。
     */
    private List<Map<String, Object>> mergeMonthlyActuals(
        List<Map<String, Object>> monthly, Map<String, BigDecimal> actuals)
    {
        Map<String, Map<String, Object>> byMonth = new LinkedHashMap<>();
        if (monthly != null)
        {
            for (Map<String, Object> row : monthly)
            {
                String month = String.valueOf(row.get("month"));
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("month", month);
                entry.put("estimated", row.getOrDefault("estimated", BigDecimal.ZERO));
                entry.put("actual", BigDecimal.ZERO);
                byMonth.put(month, entry);
            }
        }
        for (Map.Entry<String, BigDecimal> e : actuals.entrySet())
        {
            Map<String, Object> entry = byMonth.computeIfAbsent(e.getKey(), m -> {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("month", m);
                x.put("estimated", BigDecimal.ZERO);
                x.put("actual", BigDecimal.ZERO);
                return x;
            });
            entry.put("actual", e.getValue());
        }
        List<Map<String, Object>> sorted = new ArrayList<>(byMonth.values());
        sorted.sort(Comparator.comparing(m -> String.valueOf(m.get("month"))));
        return sorted;
    }

    @Override
    public Map<String, Object> getIssueStats()
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("anomalyStats", dashboardMapper.selectIssueAnomalyStats(buildScopeParams()));
        result.put("anomalyDetails", dashboardMapper.selectIssueAnomalyDetails(buildScopeParams()));
        result.put("statusSummary", dashboardMapper.selectIssueStatusSummary(buildScopeParams()));
        result.put("byManager", dashboardMapper.selectIssueByManager(buildScopeParams()));
        return result;
    }

    @Override
    public Map<String, Object> getPatchStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("monthlyStats", dashboardMapper.selectPatchMonthlyStats(scopeWithYear(year)));
        result.put("overallStats", dashboardMapper.selectPatchOverallStats(buildScopeParams()));
        result.put("moduleStats", dashboardMapper.selectPatchModuleStats(buildScopeParams()));
        result.put("taskModuleStats", dashboardMapper.selectPatchTaskModuleStats(scopeWithYear(year)));
        result.put("details", dashboardMapper.selectPatchDetails(buildScopeParams()));
        result.put("byManager", dashboardMapper.selectPatchByManager(buildScopeParams()));
        result.put("anomalyStats", dashboardMapper.selectPatchAnomalyStats(buildScopeParams()));
        result.put("anomalyDetails", dashboardMapper.selectPatchAnomalyDetails(buildScopeParams()));
        result.put("anomalyTrend", dashboardMapper.selectPatchAnomalyTrend(scopeWithMonths(12)));
        return result;
    }

    @Override
    public Map<String, Object> getServiceStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("progressByManager", dashboardMapper.selectServiceProgressByManager(scopeWithYear(year)));
        result.put("anomalyStats", dashboardMapper.selectServiceAnomalyStats(buildScopeParams()));
        result.put("anomalyTrend", dashboardMapper.selectServiceAnomalyTrend(scopeWithMonths(12)));
        return result;
    }

    @Override
    public Map<String, Object> getHandoverStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("statusStats", dashboardMapper.selectHandoverStatusStats(buildScopeParams()));
        result.put("monthlyStats", dashboardMapper.selectHandoverMonthlyStats(scopeWithYear(year)));
        result.put("anomalyStats", dashboardMapper.selectHandoverAnomalyStats(buildScopeParams()));
        result.put("anomalyByManager", dashboardMapper.selectHandoverAnomalyByManager(buildScopeParams()));
        return result;
    }

    @Override
    public Map<String, Object> getMojiadiStats()
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("managerStats", dashboardMapper.selectMojiadiManagerStats(buildScopeParams()));
        return result;
    }

    @Override
    public List<Map<String, Object>> getAnomalyTrend(String module, int months)
    {
        Map<String, Object> p = scopeWithMonths(months);
        switch (module)
        {
            case "contract": return dashboardMapper.selectContractAnomalyTrend(p);
            case "invoice": return dashboardMapper.selectInvoiceAnomalyTrend(p);
            case "payment": return dashboardMapper.selectPaymentAnomalyTrend(p);
            case "patch": return dashboardMapper.selectPatchAnomalyTrend(p);
            case "service": return dashboardMapper.selectServiceAnomalyTrend(p);
            default: return Collections.emptyList();
        }
    }

    @Override
    public Map<String, Object> getAnomalyStats(String module)
    {
        Map<String, Object> p = buildScopeParams();
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows;
        switch (module)
        {
            case "contract": rows = dashboardMapper.selectContractAnomalyDetailStats(p); break;
            case "invoice":  rows = dashboardMapper.selectInvoiceAnomalyDetailStats(p); break;
            case "payment":  rows = dashboardMapper.selectPaymentAnomalyDetailStats(p); break;
            case "patch":    rows = dashboardMapper.selectPatchAnomalyDetailStats(p); break;
            case "issue":    rows = dashboardMapper.selectIssueSituationStats(p); break;
            case "service":  rows = dashboardMapper.selectServiceAnomalyStats(p); break;
            case "handover": rows = dashboardMapper.selectHandoverAnomalyStats(p); break;
            default:         rows = Collections.emptyList();
        }
        result.put("rows", rows);
        return result;
    }

    // ===== 工具方法 =====

    private Map<String, String> parseJson(String json)
    {
        try
        {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() {});
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private BigDecimal parseBigDecimal(String val)
    {
        if (val == null || val.trim().isEmpty()) return BigDecimal.ZERO;
        try
        {
            return new BigDecimal(val.trim().replace(",", ""));
        }
        catch (Exception e)
        {
            return BigDecimal.ZERO;
        }
    }

    private LocalDate parseDate(String val)
    {
        if (val == null || val.trim().isEmpty()) return null;
        try
        {
            if (val.contains(" "))
            {
                return LocalDate.parse(val.trim(), DTF);
            }
            return LocalDate.parse(val.trim(), DF);
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private boolean isThisWeek(LocalDate date, LocalDate now)
    {
        WeekFields wf = WeekFields.of(Locale.getDefault());
        return date.getYear() == now.getYear()
            && date.get(wf.weekOfYear()) == now.get(wf.weekOfYear());
    }

    private boolean isThisMonth(LocalDate date, LocalDate now)
    {
        return date.getYear() == now.getYear() && date.getMonthValue() == now.getMonthValue();
    }

    private boolean isThisYear(LocalDate date, LocalDate now)
    {
        return date.getYear() == now.getYear();
    }

    private int getYear(Date date)
    {
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().getYear();
    }

    // ===== Card 3: 变更统计 =====

    @Override
    public Map<String, Object> getInvoiceChangeStats()
    {
        CrmInvoiceChange query = new CrmInvoiceChange();
        CrmDataScopeUtils.setResponsibleScope(query);
        List<Map<String, Object>> statusRows = invoiceChangeMapper.selectChangeStatusCount(query);
        List<Map<String, Object>> monthlyRows = invoiceChangeMapper.selectChangeMonthlyCount(query);
        return buildChangeStatsResult(statusRows, monthlyRows);
    }

    @Override
    public Map<String, Object> getPaymentChangeStats()
    {
        CrmPaymentChange query = new CrmPaymentChange();
        CrmDataScopeUtils.setResponsibleScope(query);
        List<Map<String, Object>> statusRows = paymentChangeMapper.selectChangeStatusCount(query);
        List<Map<String, Object>> monthlyRows = paymentChangeMapper.selectChangeMonthlyCount(query);
        return buildChangeStatsResult(statusRows, monthlyRows);
    }

    private Map<String, Object> buildChangeStatsResult(List<Map<String, Object>> statusRows,
                                                        List<Map<String, Object>> monthlyRows)
    {
        Map<String, Long> statusCount = new LinkedHashMap<>();
        statusCount.put("待处理", 0L);
        statusCount.put("处理中", 0L);
        long total = 0;
        if (statusRows != null)
        {
            for (Map<String, Object> row : statusRows)
            {
                Object s = row.get("status");
                Object c = row.get("cnt");
                if (s == null || c == null) continue;
                long cnt = ((Number) c).longValue();
                statusCount.merge(String.valueOf(s), cnt, Long::sum);
                total += cnt;
            }
        }

        // 补齐近 6 个月，缺失月份填 0
        List<Map<String, Object>> monthly = new ArrayList<>();
        Map<String, Long> monthMap = new HashMap<>();
        if (monthlyRows != null)
        {
            for (Map<String, Object> row : monthlyRows)
            {
                Object m = row.get("month");
                Object c = row.get("cnt");
                if (m == null || c == null) continue;
                monthMap.put(String.valueOf(m), ((Number) c).longValue());
            }
        }
        DateTimeFormatter ym = DateTimeFormatter.ofPattern("yyyy-MM");
        LocalDate anchor = LocalDate.now().withDayOfMonth(1).minusMonths(5);
        for (int i = 0; i < 6; i++)
        {
            String key = anchor.plusMonths(i).format(ym);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("month", key);
            entry.put("count", monthMap.getOrDefault(key, 0L));
            monthly.add(entry);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("statusCount", statusCount);
        result.put("total", total);
        result.put("monthly", monthly);
        return result;
    }
}
