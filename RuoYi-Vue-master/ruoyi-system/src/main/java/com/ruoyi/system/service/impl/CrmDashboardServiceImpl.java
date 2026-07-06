package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.WeekFields;
import java.util.*;
import java.util.function.Supplier;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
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
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmDashboardService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 首页看板Service实现
 */
@Service
public class CrmDashboardServiceImpl implements ICrmDashboardService
{
    private static final Logger log = LoggerFactory.getLogger(CrmDashboardServiceImpl.class);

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

    @Autowired
    private ICrmCompletedService completedService;

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String HISTORY_STATUS_PREFIX = "历史导入-";

    // ===== Card 1: 已完成统计 =====

    @Override
    public Map<String, Object> getCompletedStats(String dataScope, String nickName, Long deptId)
    {
        Map<String, Object> result = new LinkedHashMap<>();

        // 首页顶部“已完成”三表复用「已完成分析」口径：当前快照、历史快照和历史权限过滤都走 ICrmCompletedService。
        CrmCompletedUpload currentUpload = currentCompletedUpload();
        if (currentUpload == null)
        {
            result.put("hasData", false);
            return result;
        }

        int currentYear = LocalDate.now().getYear();
        List<CrmCompletedData> allData = completedRows(currentUpload);

        result.put("hasData", !allData.isEmpty());
        if (allData.isEmpty())
        {
            return result;
        }

        List<CrmCompletedData> lastYearData = Collections.emptyList();
        CrmCompletedUpload lastYearUpload = historyUploadForYear(currentYear - 1);
        if (lastYearUpload != null) lastYearData = completedRows(lastYearUpload);

        LocalDate now = LocalDate.now();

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

    private CrmCompletedUpload currentCompletedUpload()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long userId = loginUser.getUser().isAdmin() ? null : loginUser.getUserId();
        return completedService.getLatestUpload(userId);
    }

    private CrmCompletedUpload historyUploadForYear(int year)
    {
        String status = HISTORY_STATUS_PREFIX + year;
        for (CrmCompletedUpload upload : completedService.getUploadList(null, null))
        {
            if (status.equals(upload.getStatus())) return upload;
        }
        return null;
    }

    private List<CrmCompletedData> completedRows(CrmCompletedUpload upload)
    {
        if (upload == null) return Collections.emptyList();
        List<CrmCompletedData> rows = new ArrayList<>();
        for (String sheetType : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce", "kaipiao", "huikuan"})
        {
            rows.addAll(completedService.getSheetData(upload.getId(), sheetType));
        }
        return rows;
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
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>(); // category -> [thisWeek, biWeek, thisMonth, thisYear, lastYearSamePeriod]

        for (CrmCompletedData row : currentData)
        {
            if (!typeSet.contains(row.getSheetType())) continue;
            Map<String, String> json = parseJson(row.getDataJson());
            if (json == null) continue;

            String category = getCategory(row.getSheetType(), json);
            BigDecimal amount = getAmount(row.getSheetType(), json);
            LocalDate date = getDate(row.getSheetType(), json);

            if (category == null || amount == null) continue;

            groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal[] vals = groups.get(category);

            if (isThisWeekByNature(row.getSheetType(), json)) vals[0] = vals[0].add(amount);
            if (date != null)
            {
                if (isInBiWeek(date, now)) vals[1] = vals[1].add(amount);
                if (isThisMonth(date, now)) vals[2] = vals[2].add(amount);
                if (isThisYear(date, now)) vals[3] = vals[3].add(amount);
            }
            else
            {
                // 无日期的按本年计
                vals[3] = vals[3].add(amount);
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

            groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal[] vals = groups.get(category);

            if (date != null)
            {
                if (isCompletedAnalysisLastYearSamePeriod(date, now))
                {
                    vals[4] = vals[4].add(amount);
                }
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal[] totals = new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};

        for (Map.Entry<String, BigDecimal[]> entry : groups.entrySet())
        {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("category", entry.getKey());
            r.put("thisWeek", entry.getValue()[0]);
            r.put("biWeek", entry.getValue()[1]);
            r.put("thisMonth", entry.getValue()[2]);
            r.put("thisYear", entry.getValue()[3]);
            r.put("lastYearSamePeriod", entry.getValue()[4]);
            rows.add(r);

            for (int i = 0; i < 5; i++) totals[i] = totals[i].add(entry.getValue()[i]);
        }

        section.put("rows", rows);
        section.put("totalThisWeek", totals[0]);
        section.put("totalBiWeek", totals[1]);
        section.put("totalThisMonth", totals[2]);
        section.put("totalThisYear", totals[3]);
        section.put("totalLastYear", totals[4]);

        return section;
    }

    private boolean isThisWeekByNature(String sheetType, Map<String, String> json)
    {
        String field;
        if ("kaipiao".equals(sheetType)) field = "开票性质";
        else if ("huikuan".equals(sheetType)) field = "回款性质";
        else field = "新签性质";
        String nature = json.getOrDefault(field, "");
        return nature.contains("本周") && !nature.contains("非本周");
    }

    /**
     * 计算看板「已完成新签-标准维护」行的本周/本月/本年金额：取自业务表 crm_contract（focus='已完成'，actual_amount，实时），
     * 按当前登录人数据权限过滤；签署时间从当前快照 xinqian_standard 按「合同编号」匹配补齐。
     * 匹配不到日期的合同按本年计（与快照无日期记录同口径）。
     * @return [本周, 本月, 本年]
     */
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

    private <T> T safeDashboardValue(String label, T fallback, Supplier<T> supplier)
    {
        try
        {
            T value = supplier.get();
            return value == null ? fallback : value;
        }
        catch (Exception e)
        {
            log.warn("{}失败，首页看板已降级为空数据", label, e);
            return fallback;
        }
    }

    private List<Map<String, Object>> safeDashboardRows(String label, Supplier<List<Map<String, Object>>> supplier)
    {
        return safeDashboardValue(label, new ArrayList<>(), supplier);
    }

    private Map<String, Object> safeDashboardMap(String label, Supplier<Map<String, Object>> supplier)
    {
        return safeDashboardValue(label, new LinkedHashMap<>(), supplier);
    }

    private Map<String, BigDecimal> safeMonthlyActuals(String label, int year, String[] sheetTypes)
    {
        return safeDashboardValue(label, new LinkedHashMap<>(), () -> computeMonthlyActuals(year, sheetTypes));
    }

    @Override
    public Map<String, Object> getContractStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> monthly = safeDashboardRows("新签月度应完成统计",
            () -> dashboardMapper.selectContractMonthlyStats(scopeWithYear(year)));
        Map<String, BigDecimal> actuals = safeMonthlyActuals("新签已完成月度统计", year,
            new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", safeDashboardRows("新签预测统计",
            () -> dashboardMapper.selectContractForecast(buildScopeParams())));
        result.put("forecastProgress", safeDashboardRows("新签预测维度统计",
            () -> dashboardMapper.selectContractForecastProgress(buildScopeParams())));
        // ③已完成与预测分析：在已完成范围内按合同字段「签署金额变更方向」(增加/减少/相等) 分组，
        //   与合同列表 amount_change_direction 筛选同源，可点击下钻对账。completedActualAmount=已完成实际金额合计。
        List<Map<String, Object>> growthRows = safeDashboardRows("新签已完成与预测分析",
            () -> dashboardMapper.selectContractGrowthByDirection(buildScopeParams()));
        result.put("growthStats", growthRows);
        BigDecimal completedActual = BigDecimal.ZERO;
        for (Map<String, Object> g : growthRows)
        {
            completedActual = completedActual.add(toBig(g.get("actualAmount")));
        }
        result.put("completedActualAmount", completedActual);
        result.put("yearSummary", safeDashboardMap("新签年度汇总",
            () -> dashboardMapper.selectContractYearSummary(scopeWithYear(year))));
        result.put("anomalyByCategory", safeDashboardRows("新签异常分类",
            () -> dashboardMapper.selectContractAnomalyByCategory(buildScopeParams())));
        result.put("anomalyDetails", safeDashboardRows("新签异常明细",
            () -> dashboardMapper.selectContractAnomalyDetails(buildScopeParams())));
        result.put("anomalyTrend", safeDashboardRows("新签异常趋势",
            () -> dashboardMapper.selectContractAnomalyTrend(scopeWithMonths(12))));
        return result;
    }

    @Override
    public Map<String, Object> getInvoiceStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> monthly = safeDashboardRows("开票月度应开票统计",
            () -> dashboardMapper.selectInvoiceMonthlyStats(scopeWithYear(year)));
        Map<String, BigDecimal> actuals = safeMonthlyActuals("开票已完成月度统计", year, new String[]{"kaipiao"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", safeDashboardRows("开票预测统计",
            () -> dashboardMapper.selectInvoiceForecast(buildScopeParams())));
        result.put("pendingChanges", safeDashboardRows("开票变更待审批统计",
            () -> dashboardMapper.selectInvoicePendingChangeDetails(buildScopeParams())));
        result.put("yearSummary", safeDashboardMap("开票年度汇总",
            () -> dashboardMapper.selectInvoiceYearSummary(scopeWithYear(year))));
        result.put("anomalyStats", safeDashboardRows("开票异常统计",
            () -> dashboardMapper.selectInvoiceAnomalyStats6Weeks(buildScopeParams())));
        result.put("anomalyDetails", safeDashboardRows("开票异常明细",
            () -> dashboardMapper.selectInvoiceAnomalyDetails(buildScopeParams())));
        result.put("anomalyTrend", safeDashboardRows("开票异常趋势",
            () -> dashboardMapper.selectInvoiceAnomalyTrend(scopeWithMonths(12))));
        return result;
    }

    @Override
    public Map<String, Object> getPaymentStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> monthly = safeDashboardRows("回款月度应回款统计",
            () -> dashboardMapper.selectPaymentMonthlyStats(scopeWithYear(year)));
        Map<String, BigDecimal> actuals = safeMonthlyActuals("回款已完成月度统计", year, new String[]{"huikuan"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", safeDashboardRows("回款预测统计",
            () -> dashboardMapper.selectPaymentForecast(buildScopeParams())));
        result.put("pendingChanges", safeDashboardRows("回款变更待审批统计",
            () -> dashboardMapper.selectPaymentPendingChangeDetails(buildScopeParams())));
        result.put("yearSummary", safeDashboardMap("回款年度汇总",
            () -> dashboardMapper.selectPaymentYearSummary(scopeWithYear(year))));
        result.put("anomalyStats", safeDashboardRows("回款异常统计",
            () -> dashboardMapper.selectPaymentAnomalyStats6Weeks(buildScopeParams())));
        result.put("anomalyDetails", safeDashboardRows("回款异常明细",
            () -> dashboardMapper.selectPaymentAnomalyDetails(buildScopeParams())));
        result.put("anomalyTrend", safeDashboardRows("回款异常趋势",
            () -> dashboardMapper.selectPaymentAnomalyTrend(scopeWithMonths(12))));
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
        result.put("anomalyStats", safeDashboardRows("售后问题异常统计",
            () -> dashboardMapper.selectIssueAnomalyStats(buildScopeParams())));
        result.put("anomalyDetails", safeDashboardRows("售后问题异常明细",
            () -> dashboardMapper.selectIssueAnomalyDetails(buildScopeParams())));
        result.put("statusSummary", safeDashboardRows("售后问题状态汇总",
            () -> dashboardMapper.selectIssueStatusSummary(buildScopeParams())));
        result.put("byManager", safeDashboardRows("售后问题按人统计",
            () -> dashboardMapper.selectIssueByManager(buildScopeParams())));
        return result;
    }

    @Override
    public Map<String, Object> getPatchStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("monthlyStats", safeDashboardRows("补丁月度统计",
            () -> dashboardMapper.selectPatchMonthlyStats(scopeWithYear(year))));
        result.put("overallStats", safeDashboardMap("补丁总体统计",
            () -> dashboardMapper.selectPatchOverallStats(buildScopeParams())));
        result.put("moduleStats", safeDashboardRows("补丁模块统计",
            () -> dashboardMapper.selectPatchModuleStats(buildScopeParams())));
        result.put("taskModuleStats", safeDashboardRows("补丁任务明细统计",
            () -> dashboardMapper.selectPatchTaskModuleStats(scopeWithYear(year))));
        result.put("details", safeDashboardRows("补丁明细",
            () -> dashboardMapper.selectPatchDetails(buildScopeParams())));
        result.put("byManager", safeDashboardRows("补丁按人统计",
            () -> dashboardMapper.selectPatchByManager(buildScopeParams())));
        result.put("anomalyStats", safeDashboardRows("补丁异常统计",
            () -> dashboardMapper.selectPatchAnomalyStats(buildScopeParams())));
        result.put("anomalyDetails", safeDashboardRows("补丁异常明细",
            () -> dashboardMapper.selectPatchAnomalyDetails(buildScopeParams())));
        result.put("anomalyTrend", safeDashboardRows("补丁异常趋势",
            () -> dashboardMapper.selectPatchAnomalyTrend(scopeWithMonths(12))));
        return result;
    }

    @Override
    public Map<String, Object> getServiceStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("progressByManager", safeDashboardRows("客户服务人员进度",
            () -> dashboardMapper.selectServiceProgressByManager(scopeWithYear(year))));
        result.put("anomalyStats", safeDashboardRows("客户服务异常统计",
            () -> dashboardMapper.selectServiceAnomalyStats(buildScopeParams())));
        result.put("anomalyTrend", safeDashboardRows("客户服务异常趋势",
            () -> dashboardMapper.selectServiceAnomalyTrend(scopeWithMonths(12))));
        return result;
    }

    @Override
    public Map<String, Object> getHandoverStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("statusStats", safeDashboardRows("结项转售后状态统计",
            () -> dashboardMapper.selectHandoverStatusStats(buildScopeParams())));
        result.put("monthlyStats", safeDashboardRows("结项转售后月度统计",
            () -> dashboardMapper.selectHandoverMonthlyStats(scopeWithYear(year))));
        result.put("anomalyStats", safeDashboardRows("结项转售后异常统计",
            () -> dashboardMapper.selectHandoverAnomalyStats(buildScopeParams())));
        result.put("anomalyByManager", safeDashboardRows("结项转售后按人异常明细",
            () -> dashboardMapper.selectHandoverAnomalyByManager(buildScopeParams())));
        return result;
    }

    @Override
    public Map<String, Object> getMojiadiStats()
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("managerStats", safeDashboardRows("摸家底按人统计",
            () -> dashboardMapper.selectMojiadiManagerStats(buildScopeParams())));
        return result;
    }

    @Override
    public List<Map<String, Object>> getAnomalyTrend(String module, int months)
    {
        Map<String, Object> p = scopeWithMonths(months);
        switch (module)
        {
            case "contract": return safeDashboardRows("新签异常趋势", () -> dashboardMapper.selectContractAnomalyTrend(p));
            case "invoice": return safeDashboardRows("开票异常趋势", () -> dashboardMapper.selectInvoiceAnomalyTrend(p));
            case "payment": return safeDashboardRows("回款异常趋势", () -> dashboardMapper.selectPaymentAnomalyTrend(p));
            case "patch": return safeDashboardRows("补丁异常趋势", () -> dashboardMapper.selectPatchAnomalyTrend(p));
            case "service": return safeDashboardRows("客户服务异常趋势", () -> dashboardMapper.selectServiceAnomalyTrend(p));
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
            case "contract": rows = safeDashboardRows("新签异常统计卡片", () -> dashboardMapper.selectContractAnomalyDetailStats(p)); break;
            case "invoice":  rows = safeDashboardRows("开票异常统计卡片", () -> dashboardMapper.selectInvoiceAnomalyDetailStats(p)); break;
            case "payment":  rows = safeDashboardRows("回款异常统计卡片", () -> dashboardMapper.selectPaymentAnomalyDetailStats(p)); break;
            case "patch":    rows = safeDashboardRows("补丁异常统计卡片", () -> dashboardMapper.selectPatchAnomalyDetailStats(p)); break;
            case "issue":    rows = safeDashboardRows("售后问题异常统计卡片", () -> dashboardMapper.selectIssueSituationStats(p)); break;
            case "service":  rows = safeDashboardRows("客户服务异常统计卡片", () -> dashboardMapper.selectServiceAnomalyStats(p)); break;
            case "handover": rows = safeDashboardRows("结项转售后异常统计卡片", () -> dashboardMapper.selectHandoverAnomalyStats(p)); break;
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
        // 归一化：斜杠转横杠、去掉时间部分，与已完成分析口径一致，兼容 2025/03/05、2025-03-05 10:30:00 等格式
        String v = val.trim().replace("/", "-");
        if (v.contains(" ")) v = v.substring(0, v.indexOf(' '));
        try
        {
            return LocalDate.parse(v, DF);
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

    /** 双周：当前周之前两个完整自然周，如 2026-07-06 取 2026-06-22 至 2026-07-05。 */
    private boolean isInBiWeek(LocalDate date, LocalDate now)
    {
        LocalDate monday = now.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate start = monday.minusWeeks(2);
        LocalDate end = monday.minusDays(1);
        return !date.isBefore(start) && !date.isAfter(end);
    }

    private boolean isThisMonth(LocalDate date, LocalDate now)
    {
        return date.getYear() == now.getYear() && date.getMonthValue() == now.getMonthValue();
    }

    private boolean isThisYear(LocalDate date, LocalDate now)
    {
        return date.getYear() == now.getYear();
    }

    /** 已完成分析同期：去年年初至去年“上周五同月日”。 */
    private boolean isCompletedAnalysisLastYearSamePeriod(LocalDate date, LocalDate now)
    {
        LocalDate monday = now.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate lastFriday = monday.minusDays(3);
        int y = now.getYear() - 1;
        int day = Math.min(lastFriday.getDayOfMonth(), YearMonth.of(y, lastFriday.getMonth()).lengthOfMonth());
        LocalDate end = LocalDate.of(y, lastFriday.getMonth(), day);
        return date.getYear() == y && !date.isAfter(end);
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
