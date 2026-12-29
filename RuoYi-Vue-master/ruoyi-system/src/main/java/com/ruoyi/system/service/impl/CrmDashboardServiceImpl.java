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
import com.ruoyi.system.domain.CrmBusinessLead;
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
import com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils;
import com.ruoyi.system.utils.CrmBusinessPromotionPermissionUtils;
import com.ruoyi.system.utils.CrmCompletedCategoryUtils;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmContractDashboardScope;
import com.ruoyi.system.utils.CrmDashboardQueryScope;
import com.ruoyi.system.utils.CrmDashboardYearScope;
import com.ruoyi.system.utils.CrmForecastOverviewUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;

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

    @Autowired
    private com.ruoyi.system.service.ICrmForecastService forecastService;

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String HISTORY_STATUS_PREFIX = "历史导入-";

    // ===== Card 1: 已完成统计 =====

    @Override
    public Map<String, Object> getCompletedStats(String dataScope, String nickName, Long deptId)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("generatedAt", generatedAtNow());

        // 首页顶部“已完成”三表复用「已完成分析」口径：当前快照、历史快照和历史权限过滤都走 ICrmCompletedService。
        CrmCompletedUpload currentUpload = currentCompletedUpload();
        LocalDate now = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        int year = CrmDashboardYearScope.year();
        Set<String> visibleNames = visibleNamesByUserScope();
        List<CrmCompletedData> allData = filterByVisibleNames(completedRows(currentUpload), visibleNames);
        List<CrmCompletedData> annualData = filterByVisibleNames(completedService.getYearData(year, null), visibleNames);
        result.put("selectedYear", year);
        if (currentUpload != null) result.put("uploadedAt", formatGeneratedAt(currentUpload.getUpdateTime() != null
            ? currentUpload.getUpdateTime() : currentUpload.getCreateTime()));
        result.put("hasData", !allData.isEmpty() || !annualData.isEmpty());
        List<CrmCompletedData> lastYearData = Collections.emptyList();
        CrmCompletedUpload lastYearUpload = historyUploadForYear(year - 1);
        if (lastYearUpload != null) lastYearData = filterByVisibleNames(completedRows(lastYearUpload), visibleNames);
        else if (currentUpload != null && com.ruoyi.system.utils.CrmCompletedTemplateConfig.snapshotYear(currentUpload) == year - 1)
            lastYearData = filterByVisibleNames(completedService.getYearData(year - 1, null), visibleNames);

        Map<String, Object> xinqian = buildCompletedSection(allData, annualData, lastYearData, now,
            new String[]{"xinqian_standard", "xinqian_work_order", "xinqian_product", "xinqian_commerce"}, true);
        result.put("xinqian", xinqian);

        // 已完成开票
        Map<String, Object> kaipiao = buildCompletedSection(allData, annualData, lastYearData, now,
            new String[]{"kaipiao"}, false);
        result.put("kaipiao", kaipiao);

        // 已完成回款
        Map<String, Object> huikuan = buildCompletedSection(allData, annualData, lastYearData, now,
            new String[]{"huikuan"}, false);
        result.put("huikuan", huikuan);
        return result;
    }

    private CrmCompletedUpload currentCompletedUpload()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Set<String> visibleNames = visibleNamesByUserScope();
        Long userId = !loginUser.getUser().isAdmin() && visibleNames != null && visibleNames.size() <= 1
            ? loginUser.getUserId() : null;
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
     * 匹配字段复用导入配置：新签→客服专员，开票→开票责任人，回款→回款责任人。
     */
    private List<CrmCompletedData> filterByVisibleNames(List<CrmCompletedData> data, Set<String> visibleNames)
    {
        if (visibleNames == null && !CrmContractDashboardScope.active() && !CrmDashboardQueryScope.active()) return data;
        List<CrmCompletedData> filtered = new ArrayList<>();
        for (CrmCompletedData row : data)
        {
            Map<String, String> json = parseJson(row.getDataJson());
            if (json == null) continue;
            if (!CrmDashboardQueryScope.matchesCompleted(row.getResponsibleUserId(), json,
                com.ruoyi.system.utils.CrmCompletedTemplateConfig.responsibleField(row.getSheetType()))) continue;
            if (row.getSheetType().startsWith("xinqian_") && !CrmContractDashboardScope.matches(
                com.ruoyi.system.utils.CrmCompletedTemplateConfig.customerName(json), json.get("合同编号"),
                com.ruoyi.system.utils.CrmCompletedTemplateConfig.product(json))) continue;
            if (CrmContractDashboardScope.active() && row.getResponsibleUserId() != null)
            {
                Set<Long> ids = CrmContractDashboardScope.userIds();
                if (ids == null || ids.contains(row.getResponsibleUserId())) filtered.add(row);
                continue;
            }
            if (visibleNames == null) { filtered.add(row); continue; }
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
        addIfPresent(names, json.get(com.ruoyi.system.utils.CrmCompletedTemplateConfig.responsibleField(sheetType)));
        return names;
    }

    private void addIfPresent(Set<String> set, String value)
    {
        if (value != null && !value.trim().isEmpty()) set.add(value.trim());
    }

    private Map<String, Object> buildCompletedSection(
        List<CrmCompletedData> currentData, List<CrmCompletedData> annualData, List<CrmCompletedData> lastYearData,
        LocalDate now, String[] sheetTypes, boolean compareYearOverYear)
    {
        Map<String, Object> section = new LinkedHashMap<>();
        section.put("selectedYear", CrmDashboardYearScope.year());
        Set<String> typeSet = new HashSet<>(Arrays.asList(sheetTypes));

        // 按大类分组聚合
        // category -> [本周, 双周, 本月, 本年, 去年同期, 月同比差值, 年同比差值]
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>();
        BigDecimal[] zeroAmounts = new BigDecimal[7];
        Arrays.fill(zeroAmounts, BigDecimal.ZERO);
        LocalDate annualToday = now.withYear(CrmDashboardYearScope.year());
        LocalDate lastYearToday = annualToday.minusYears(1);
        // 沿用已完成分析的年度同期截止日：上周五及去年同月日。
        LocalDate yearCutoff = annualToday.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusDays(3);
        LocalDate lastYearCutoff = yearCutoff.withYear(lastYearToday.getYear());
        boolean hasYearComparisonPeriod = yearCutoff.getYear() == annualToday.getYear();
        boolean hasComparisonHistory = false;
        Map<String, BigDecimal> completedAmounts = new LinkedHashMap<>();
        Map<String, Set<String>> completedCustomers = new LinkedHashMap<>();
        Map<String, Set<String>> completedRecords = new LinkedHashMap<>();
        Map<String, BigDecimal> majorAmounts = new LinkedHashMap<>();
        Map<String, Set<String>> majorCustomers = new LinkedHashMap<>();
        Map<String, Set<String>> majorRecords = new LinkedHashMap<>();
        Set<String> totalCustomers = new HashSet<>();
        Set<String> totalRecords = new HashSet<>();

        for (CrmCompletedData row : currentData)
        {
            if (!typeSet.contains(row.getSheetType())) continue;
            Map<String, String> json = parseJson(row.getDataJson());
            if (json == null) continue;

            String category = getCategory(row.getSheetType(), json);
            BigDecimal amount = getAmount(row.getSheetType(), json);
            LocalDate date = getDate(row.getSheetType(), json);

            if (category == null || amount == null) continue;

            BigDecimal[] vals = groups.computeIfAbsent(category, k -> zeroAmounts.clone());

            if ((!row.getParams().containsKey("businessYear") || Objects.equals(row.getParams().get("businessYear"), now.getYear()))
                && isThisWeekByNature(row.getSheetType(), json)) vals[0] = vals[0].add(amount);
            if (date != null)
            {
                if (isInBiWeek(date, now)) vals[1] = vals[1].add(amount);
                if (isThisMonth(date, now))
                {
                    vals[2] = vals[2].add(amount);
                    if (compareYearOverYear && annualToday.getYear() == now.getYear() && !date.isAfter(now)) vals[5] = vals[5].add(amount);
                }
            }
        }

        for (CrmCompletedData row : annualData)
        {
            if (!typeSet.contains(row.getSheetType())) continue;
            Map<String, String> json = parseJson(row.getDataJson());
            if (json == null) continue;
            String category = getCategory(row.getSheetType(), json);
            BigDecimal amount = getAmount(row.getSheetType(), json);
            LocalDate date = getDate(row.getSheetType(), json);
            if (category == null || amount == null) continue;
            BigDecimal[] vals = groups.computeIfAbsent(category, k -> zeroAmounts.clone());
            vals[3] = vals[3].add(amount);
            if (compareYearOverYear && date != null && !date.isAfter(yearCutoff)) vals[6] = vals[6].add(amount);
            if (compareYearOverYear && annualToday.getYear() != now.getYear() && date != null
                && isThisMonth(date, annualToday) && !date.isAfter(annualToday)) vals[5] = vals[5].add(amount);
            {
                String majorCategory = category;
                String key = majorCategory + "\t" + category;
                String customer = getCompletedCustomerName(row.getSheetType(), json);
                String recordKey = getCompletedRecordKey(row, json, customer, category, date);
                completedAmounts.merge(key, amount, BigDecimal::add);
                majorAmounts.merge(majorCategory, amount, BigDecimal::add);
                if (customer != null && !customer.isEmpty())
                {
                    completedCustomers.computeIfAbsent(key, k -> new HashSet<>()).add(customer);
                    majorCustomers.computeIfAbsent(majorCategory, k -> new HashSet<>()).add(customer);
                    totalCustomers.add(customer);
                }
                completedRecords.computeIfAbsent(key, k -> new HashSet<>()).add(recordKey);
                majorRecords.computeIfAbsent(majorCategory, k -> new HashSet<>()).add(recordKey);
                totalRecords.add(recordKey);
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

            BigDecimal[] vals = groups.computeIfAbsent(category, k -> zeroAmounts.clone());

            if (date != null && isThisYear(date, lastYearToday))
            {
                if (!date.isAfter(lastYearCutoff))
                {
                    vals[4] = vals[4].add(amount);
                    if (compareYearOverYear && hasYearComparisonPeriod) vals[6] = vals[6].subtract(amount);
                }
                if (compareYearOverYear)
                {
                    hasComparisonHistory = true;
                    if (isThisMonth(date, lastYearToday) && !date.isAfter(lastYearToday)) vals[5] = vals[5].subtract(amount);
                }
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal[] totals = zeroAmounts.clone();

        for (Map.Entry<String, BigDecimal[]> entry : groups.entrySet())
        {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("category", entry.getKey());
            r.put("thisWeek", entry.getValue()[0]);
            r.put("biWeek", entry.getValue()[1]);
            r.put("thisMonth", entry.getValue()[2]);
            r.put("thisYear", entry.getValue()[3]);
            r.put("lastYearSamePeriod", entry.getValue()[4]);
            if (hasComparisonHistory) r.put("monthYearOverYearDiff", entry.getValue()[5]);
            if (hasComparisonHistory && hasYearComparisonPeriod) r.put("yearOverYearDiff", entry.getValue()[6]);
            rows.add(r);

            for (int i = 0; i < totals.length; i++) totals[i] = totals[i].add(entry.getValue()[i]);
        }

        section.put("rows", rows);
        section.put("totalThisWeek", totals[0]);
        section.put("totalBiWeek", totals[1]);
        section.put("totalThisMonth", totals[2]);
        section.put("totalThisYear", totals[3]);
        section.put("totalLastYear", totals[4]);
        if (hasComparisonHistory) section.put("totalMonthYearOverYearDiff", totals[5]);
        if (hasComparisonHistory && hasYearComparisonPeriod) section.put("totalYearOverYearDiff", totals[6]);

        List<Map<String, Object>> classificationRows = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> entry : completedAmounts.entrySet())
        {
            String[] parts = entry.getKey().split("\t", 2);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("majorCategory", parts[0]);
            row.put("category", parts[1]);
            row.put("amount", entry.getValue());
            row.put("customerCount", completedCustomers.getOrDefault(entry.getKey(), Collections.emptySet()).size());
            row.put("recordCount", completedRecords.getOrDefault(entry.getKey(), Collections.emptySet()).size());
            classificationRows.add(row);
        }
        section.put("classificationRows", classificationRows);
        List<Map<String, Object>> classificationMajorRows = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> entry : majorAmounts.entrySet())
        {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("majorCategory", entry.getKey());
            row.put("amount", entry.getValue());
            row.put("customerCount", majorCustomers.getOrDefault(entry.getKey(), Collections.emptySet()).size());
            row.put("recordCount", majorRecords.getOrDefault(entry.getKey(), Collections.emptySet()).size());
            classificationMajorRows.add(row);
        }
        section.put("classificationMajorRows", classificationMajorRows);
        section.put("totalCustomerCount", totalCustomers.size());
        section.put("totalRecordCount", totalRecords.size());

        return section;
    }

    private String getCompletedCustomerName(String sheetType, Map<String, String> json)
    {
        return com.ruoyi.system.utils.CrmCompletedTemplateConfig.customerName(json);
    }

    private String getCompletedRecordKey(CrmCompletedData row, Map<String, String> json,
        String customer, String category, LocalDate date)
    {
        if ("kaipiao".equals(row.getSheetType()) || "huikuan".equals(row.getSheetType())) return "ROW:" + row.getId();
        String businessNo = json.get("合同编号");
        if (businessNo != null && !businessNo.trim().isEmpty()) return "NO:" + businessNo.trim();
        if (row.getSheetType().startsWith("xinqian"))
        {
            return "FALLBACK:" + customer + "|" + category + "|" + (date == null ? "" : date);
        }
        return "ROW:" + row.getId();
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
                return CrmCompletedCategoryUtils.displayCategory(json.get("开票大类"));
            case "huikuan":
                return CrmCompletedCategoryUtils.displayCategory(json.get("回款大类"));
            default:
                return null;
        }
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
        return buildScopeParams(null);
    }

    private Map<String, Object> buildScopeParams(String module)
    {
        Map<String, Object> params = new LinkedHashMap<>();
        if (CrmContractDashboardScope.active()) params.put("dashboardTerms", CrmContractDashboardScope.terms());
        CrmContract tmp = new CrmContract();
        CrmDataScopeUtils.setResponsibleScope(tmp);
        if (module != null)
        {
            CrmNamedDataExemption.applyReadScope(module, tmp, true);
        }
        Object userIds = tmp.getParams().get("responsibleUserIdScope");
        Object names = tmp.getParams().get("responsibleScope");
        if (userIds != null) params.put("userIds", userIds);
        if (names != null) params.put("names", names);
        CrmDashboardQueryScope.apply(params);
        return params;
    }

    /** 线索跟进按其专用角色范围计算，并叠加颜悦→张瑶瑶实名豁免。 */
    private Map<String, Object> buildBusinessLeadScopeParams()
    {
        Map<String, Object> params = new LinkedHashMap<>();
        CrmBusinessLead tmp = new CrmBusinessLead();
        CrmBusinessLeadPermissionUtils.applyReadScope(tmp);
        Object userIds = tmp.getParams().get("responsibleUserIdScope");
        Object names = tmp.getParams().get("responsibleScope");
        if (userIds != null) params.put("userIds", userIds);
        if (names != null) params.put("names", names);
        CrmDashboardQueryScope.apply(params);
        return params;
    }

    /** 商务推广组长只看本人及本组成员，不叠加同部其它组管理人员。 */
    private Map<String, Object> buildBusinessPromotionScopeParams()
    {
        Map<String, Object> params = new LinkedHashMap<>();
        CrmContract tmp = new CrmContract();
        if (!CrmContractDashboardScope.apply(tmp)) CrmBusinessPromotionPermissionUtils.applyReadScope(tmp);
        Object userIds = tmp.getParams().get("responsibleUserIdScope");
        Object names = tmp.getParams().get("responsibleScope");
        if (userIds != null) params.put("userIds", userIds);
        if (names != null) params.put("names", names);
        CrmDashboardQueryScope.apply(params);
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
            if (CrmContractDashboardScope.active() || CrmDashboardQueryScope.active() || com.ruoyi.system.utils.CrmDepartmentReportScope.active())
                throw new com.ruoyi.common.exception.ServiceException(label + "读取失败，不能生成完整汇报");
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

    /** 未传及清空沿用六区间，旧调用保持兼容；SQL 只接收已校验的集合。 */
    public static List<String> contractForecastFocusRanges(String raw)
    {
        List<String> allowed = List.of("2周", "4周", "6周", "已超期", "60天内", "90天内");
        if (raw == null || raw.isBlank()) return allowed;
        List<String> ranges = Arrays.stream(raw.split(",", -1)).map(String::trim).distinct().toList();
        if (!allowed.containsAll(ranges))
            throw new com.ruoyi.common.exception.ServiceException("关注区间仅支持：" + String.join("、", allowed));
        return ranges;
    }

    @Override
    public List<Map<String, Object>> getSigningForecastRows(String kind, Map<String, String> filters)
    {
        if ("sign".equals(kind) && filters != null && "month".equals(filters.get("period")))
            return getMonthlyForecastRows("contract", filters);
        List<Map<String, Object>> rows = new ArrayList<>();
        if (!"bid".equals(kind)) {
            Map<String, Object> params = buildScopeParams();
            params.put("moduleType", "contract");
            rows.addAll(dashboardMapper.selectSigningForecastRows(params));
            Map<String, Object> promotionScope = buildBusinessPromotionScopeParams();
            promotionScope.put("moduleType", "business_promotion");
            rows.addAll(dashboardMapper.selectSigningForecastRows(promotionScope));
        }
        Map<String, Object> leadScope = buildBusinessLeadScopeParams();
        leadScope.put("moduleType", "business_lead"); leadScope.put("forecastKind", kind);
        rows.addAll(dashboardMapper.selectSigningForecastRows(leadScope));
        // 严格复用编码＋名称组合；没有合同关联的预测记录保留，不按客户/名称猜测合并。
        Set<List<String>> completed = new HashSet<>();
        for (CrmCompletedData record : currentVisibleData()) {
            if (!record.getSheetType().startsWith("xinqian_")) continue;
            Map<String, String> values = parseJson(record.getDataJson());
            String contract = Objects.toString(values.get("合同编号"), "").trim();
            if (!contract.isEmpty()) completed.add(List.of(contract,
                com.ruoyi.system.utils.CrmCompletedTemplateConfig.customerName(values),
                com.ruoyi.system.utils.CrmCompletedTemplateConfig.product(values)));
        }
        Map<String, Map<String, Object>> unique = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String contract = Objects.toString(row.get("contractNo"), "").trim();
            if (!contract.isEmpty() && completed.contains(List.of(contract,
                Objects.toString(row.get("customerName"), "").trim(), Objects.toString(row.get("productName"), "").trim()))) continue;
            unique.put(Objects.toString(row.get("sourceKey")), row);
        }
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        return unique.values().stream().filter(row -> CrmContractDashboardScope.matches(row.get("customerName"), row.get("contractNo"), row.get("productName")))
            .filter(row -> forecastMatches(row, kind, filters, today)).toList();
    }

    public static boolean forecastMatches(Map<String, Object> row, String kind, Map<String, String> filters, LocalDate today)
    {
        Map<String, String> query = filters == null ? Collections.emptyMap() : filters;
        for (String key : List.of("category", "customerName", "productName", "currentStage"))
            if (query.get(key) != null && !query.get(key).isBlank() && !query.get(key).equals(Objects.toString(row.get(key), ""))) return false;
        Object raw = row.get("expectedDate");
        if (raw == null || raw.toString().isBlank()) return false;
        LocalDate date = LocalDate.parse(raw.toString());
        String period = query.get("period");
        LocalDate friday = "sign".equals(kind) ? contractNextWeekStart(today) : today.minusDays((today.getDayOfWeek().getValue() + 2) % 7);
        LocalDate monday = today.with(java.time.DayOfWeek.MONDAY);
        boolean nextWeek = !date.isBefore(friday) && date.isBefore(friday.plusWeeks(1));
        boolean month = date.getYear() == today.getYear() && date.getMonth() == today.getMonth();
        return switch (Objects.toString(period, "")) {
            case "nextWeek" -> nextWeek;
            case "month" -> month;
            case "week" -> !date.isBefore(monday) && date.isBefore(monday.plusWeeks(1));
            case "year" -> date.getYear() == today.getYear();
            default -> "bid".equals(kind) ? date.getYear() == today.getYear() : nextWeek || month;
        };
    }

    public static Map<String, Object> forecastTotal(List<Map<String, Object>> rows)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("amount", rows.stream().map(row -> new BigDecimal(row.get("amount").toString())).reduce(BigDecimal.ZERO, BigDecimal::add));
        result.put("customerCount", rows.stream().map(row -> Objects.toString(row.get("customerName"), "").trim()).filter(value -> !value.isEmpty()).distinct().count());
        result.put("productCount", rows.size());
        return result;
    }

    @Override
    public List<Map<String, Object>> getMonthlyForecastRows(String module, Map<String, String> filters)
    {
        List<String> sheets = switch (module) {
            case "contract" -> List.of("xinqian");
            case "invoice" -> List.of("kaipiao_stock", "xinqian");
            case "payment" -> List.of("huikuan_stock");
            default -> throw new IllegalArgumentException("本月预测模块无效");
        };
        Map<String, String> query = filters == null ? Map.of() : filters;
        String completionGroup = query.getOrDefault("completionGroup", "");
        if (!Set.of("", "done", "remaining").contains(completionGroup))
            throw new com.ruoyi.common.exception.ServiceException("预测完成分组无效");
        Map<String, Object> scope = buildScopeParams(CrmNamedDataExemption.MODULE_FORECAST);
        List<Long> owners = scope.get("userIds") instanceof Collection<?> ids
            ? ids.stream().map(id -> ((Number) id).longValue()).toList() : null;
        if (owners != null && owners.isEmpty()) return List.of();
        String month = YearMonth.now(ZoneId.of("Asia/Shanghai")).toString();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String sheet : sheets)
        {
            boolean signing = "xinqian".equals(sheet);
            String amountField = "contract".equals(module) ? "预测维护金额" : signing ? "预计开票金额" : "应付金额";
            String typeField = signing ? "合同类型" : "款项类型";
            for (var record : forecastService.getSheetData(SecurityUtils.getUserId(), month, sheet, owners, null))
            {
                if (!month.equals(record.getForecastMonth()) || !sheet.equals(record.getSheetType())) continue;
                Map<String, String> data = parseJson(record.getDataJson());
                if (data == null) throw new com.ruoyi.common.exception.ServiceException("预测填报数据无法读取，记录ID：" + record.getId());
                if (!CrmDashboardQueryScope.matchesCompleted(record.getResponsibleUserId(), data, "客户经理")
                    || !CrmContractDashboardScope.matches(record.getCustomerName(), record.getContractNo(), record.getProductModule())) continue;
                String rawType = Objects.toString(data.get(typeField), "").trim();
                String category = "contract".equals(module) ? CrmForecastOverviewUtils.normalizeCategory(sheet, rawType)
                    : signing ? CrmForecastOverviewUtils.normalizeNewInvoiceForecastCategory(rawType)
                    : CrmForecastOverviewUtils.normalizeCategory(sheet, rawType);
                if ("商务款项".equals(category)) category = "商务款";
                if (Set.of("其他", "工单").contains(category)) category = "异常分类：" + (rawType.isEmpty() ? "未填写" : rawType);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", sheet + "/" + record.getId()); row.put("sourceKey", sheet + "/" + record.getId());
                row.put("source", signing ? "新签预测" : "存量预测"); row.put("forecastSource", signing ? "newSign" : "stock");
                row.put("forecastMonth", month); row.put("category", category); row.put("rawCategory", rawType);
                row.put("customerName", record.getCustomerName()); row.put("productName", record.getProductModule());
                row.put("productModule", record.getProductModule()); row.put("contractNo", record.getContractNo());
                row.put("paymentRound", record.getPaymentRound()); row.put("responsible", record.getResponsible());
                row.put("completeStatus", record.getCompleteStatus()); row.put("reportingTime", data.get("预测填报时间"));
                row.put("expectedDate", data.get(signing ? "预计签署时间" : "invoice".equals(module) ? "预计开票时间" : "预计回款时间"));
                String rawAmount = Objects.toString(data.get(amountField), "").trim().replace(",", "").replace("，", "");
                if (rawAmount.isEmpty()) throw new com.ruoyi.common.exception.ServiceException("预测填报「" + amountField + "」未填写，记录ID：" + record.getId());
                try { row.put("amount", new BigDecimal(rawAmount)); }
                catch (NumberFormatException error) { throw new com.ruoyi.common.exception.ServiceException("预测填报「" + amountField + "」金额无效，记录ID：" + record.getId()); }
                rows.add(row);
            }
        }
        if ("invoice".equals(module) && !completionGroup.isEmpty())
        {
            List<Map<String, Object>> actual = monthlyInvoiceActualRows(rows);
            if ("done".equals(completionGroup)) rows = actual;
            else
            {
                rows.removeIf(row -> "stock".equals(row.get("forecastSource")) && "已完成".equals(row.get("completeStatus")));
                for (Map<String, Object> row : actual)
                {
                    if ("stock".equals(row.get("forecastSource"))) continue;
                    Map<String, Object> deduction = new LinkedHashMap<>(row);
                    deduction.put("id", "deduct/" + row.get("id"));
                    deduction.put("sourceKey", "deduct/" + row.get("sourceKey"));
                    deduction.put("source", "减：" + row.get("source"));
                    deduction.put("amount", ((BigDecimal) row.get("amount")).negate());
                    rows.add(deduction);
                }
            }
        }
        else if (!completionGroup.isEmpty()) rows.removeIf(row -> "done".equals(completionGroup) != "已完成".equals(row.get("completeStatus")));
        List<Map<String, Object>> selected = rows.stream().filter(row -> {
            for (String field : List.of("category", "customerName", "productName", "responsible", "forecastSource", "paymentRound"))
                if (query.get(field) != null && !query.get(field).isBlank() && !query.get(field).equals(Objects.toString(row.get(field), ""))) return false;
            return true;
        }).toList();
        return "invoice".equals(module) && "remaining".equals(completionGroup) ? monthlyInvoiceRemainingRows(selected) : selected;
    }

    /** 合同内按分类计算余额；不向产品分摊实际开票，保留构成供展开及离线汇报查看。 */
    private List<Map<String, Object>> monthlyInvoiceRemainingRows(List<Map<String, Object>> rows)
    {
        List<Map<String, Object>> remaining = new ArrayList<>();
        Map<List<String>, List<Map<String, Object>>> contracts = new LinkedHashMap<>();
        for (Map<String, Object> row : rows)
        {
            if ("stock".equals(row.get("forecastSource"))) { remaining.add(row); continue; }
            String contract = Objects.toString(row.get("contractNo"), "").trim();
            List<String> key = List.of(contract.isEmpty() ? "row" : "contract", contract.isEmpty()
                ? row.get("sourceKey").toString() : contract, row.get("category").toString());
            contracts.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
        }
        for (List<Map<String, Object>> members : contracts.values())
        {
            BigDecimal amount = (BigDecimal) forecastTotal(members).get("amount");
            if (amount.signum() == 0) continue;
            Map<String, Object> balance = new LinkedHashMap<>(members.get(0));
            for (String field : List.of("rawCategory", "customerName", "productName", "productModule", "responsible", "completeStatus", "reportingTime", "expectedDate"))
                if (members.stream().map(row -> row.get(field)).distinct().count() > 1) balance.put(field, "多项，展开查看");
            balance.put("id", "remaining/" + balance.get("id")); balance.put("sourceKey", balance.get("id"));
            balance.put("source", "新签预测余额（合同汇总）"); balance.put("paymentRound", null);
            balance.put("contractNo", Objects.toString(balance.get("contractNo"), "").trim());
            balance.put("amount", amount); balance.put("balanceDetails", members);
            remaining.add(balance);
        }
        return remaining;
    }

    /** 新签只按合同匹配当前权限内开票，每条开票仅计一次，不按预测产品行重复累计。 */
    private List<Map<String, Object>> monthlyInvoiceActualRows(List<Map<String, Object>> forecastRows)
    {
        List<Map<String, Object>> actual = new ArrayList<>();
        Map<String, Map<String, Object>> contracts = new LinkedHashMap<>();
        for (Map<String, Object> row : forecastRows)
        {
            if ("stock".equals(row.get("forecastSource")))
            {
                if ("已完成".equals(row.get("completeStatus"))) actual.add(row);
                continue;
            }
            String contract = Objects.toString(row.get("contractNo"), "").trim();
            if (contract.isEmpty()) continue;
            contracts.putIfAbsent(contract, row);
        }
        if (contracts.isEmpty()) return actual;
        CrmCompletedUpload upload = completedService.getLatestCurrentUpload();
        if (upload == null) return actual;
        for (CrmCompletedData invoice : completedService.getSheetData(upload.getId(), "kaipiao"))
        {
            Map<String, String> data = parseJson(invoice.getDataJson());
            if (data == null) throw new com.ruoyi.common.exception.ServiceException("已完成开票数据无法读取，记录ID：" + invoice.getId());
            Map<String, Object> forecast = contracts.get(Objects.toString(data.get("合同编号"), "").trim());
            if (forecast == null || !CrmDashboardQueryScope.matchesCompleted(invoice.getResponsibleUserId(), data, "开票责任人")) continue;
            String payable = Objects.toString(data.get("应付金额"), "").trim().replace(",", "").replace("，", "");
            if (payable.isEmpty()) throw new com.ruoyi.common.exception.ServiceException("已完成开票「应付金额」未填写，记录ID：" + invoice.getId());
            Map<String, Object> row = new LinkedHashMap<>(forecast);
            String rawType = Objects.toString(data.get("开票类型"), "").trim();
            String category = CrmForecastOverviewUtils.normalizeStockInvoiceCompletedCategory(rawType);
            if ("商务款项".equals(category)) category = "商务款";
            if ("其他".equals(category)) category = CrmCompletedCategoryUtils.displayCategory(data.get("开票大类"));
            row.put("category", category); row.put("rawCategory", rawType.isEmpty() ? data.get("开票大类") : rawType);
            try { row.put("amount", new BigDecimal(payable)); }
            catch (NumberFormatException error) { throw new com.ruoyi.common.exception.ServiceException("已完成开票「应付金额」无效，记录ID：" + invoice.getId()); }
            row.put("id", "completed-invoice/" + invoice.getId()); row.put("sourceKey", row.get("id"));
            row.put("source", "已完成填报-开票（匹配新签合同）"); row.put("completeStatus", "已完成");
            row.put("customerName", com.ruoyi.system.utils.CrmCompletedTemplateConfig.customerName(data));
            row.put("contractNo", Objects.toString(data.get("合同编号"), "").trim());
            row.put("paymentRound", data.get("回款笔次")); row.put("responsible", data.get("开票责任人"));
            row.put("productName", ""); row.put("productModule", "");
            row.put("reportingTime", null); row.put("expectedDate", null);
            actual.add(row);
        }
        return actual;
    }

    private List<Map<String, Object>> monthlyForecastTotals(String module)
    {
        List<Map<String, Object>> rows = getMonthlyForecastRows(module, null);
        List<Map<String, Object>> actualRows = "invoice".equals(module) ? monthlyInvoiceActualRows(rows)
            : rows.stream().filter(row -> "已完成".equals(row.get("completeStatus"))).toList();
        Set<String> categories = new LinkedHashSet<>("contract".equals(module)
            ? List.of("维护", "制度包", "商务") : List.of("标准维护", "制度升级", "商务款", "项目尾款"));
        rows.forEach(row -> categories.add(Objects.toString(row.get("category"))));
        actualRows.forEach(row -> categories.add(Objects.toString(row.get("category"))));
        categories.add("合计");
        List<Map<String, Object>> totals = new ArrayList<>();
        for (String category : categories)
        {
            List<Map<String, Object>> selected = rows.stream().filter(row -> "合计".equals(category) || category.equals(row.get("category"))).toList();
            Map<String, Object> total = forecastTotal(selected);
            total.put("productCount", selected.stream().filter(row -> !Objects.toString(row.get("productName"), "").isBlank())
                .map(row -> List.of(Objects.toString(row.get("customerName"), ""), Objects.toString(row.get("productName"), ""))).distinct().count());
            total.put("roundCount", selected.size()); total.put("category", category); total.put("period", "month"); total.put("focus", "本月");
            total.put("stockAmount", forecastTotal(selected.stream().filter(row -> "stock".equals(row.get("forecastSource"))).toList()).get("amount"));
            total.put("newSignAmount", forecastTotal(selected.stream().filter(row -> "newSign".equals(row.get("forecastSource"))).toList()).get("amount"));
            if (!"contract".equals(module))
            {
                BigDecimal actual = (BigDecimal) forecastTotal(actualRows.stream().filter(row -> "合计".equals(category) || category.equals(row.get("category"))).toList()).get("amount");
                total.put("actualAmount", actual);
                total.put("remainingAmount", ((BigDecimal) total.get("amount")).subtract(actual));
            }
            totals.add(total);
        }
        return totals;
    }

    private List<Map<String, Object>> cashCategoryPeriodForecast(Map<String, Object> scope, String module)
    {
        List<Map<String, Object>> rows = new ArrayList<>(dashboardMapper.selectCashCategoryPeriodForecast(scope).stream()
            .filter(row -> "下周".equals(row.get("focus"))).toList());
        rows.addAll(monthlyForecastTotals(module));
        return rows;
    }

    /** 新签下周按最近周五起，至下周四止；统计、说明和下钻共用。 */
    public static LocalDate contractNextWeekStart(LocalDate today)
    {
        return today.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
    }

    @Override
    public Map<String, Object> getContractStats(int year, String focusRanges)
    {
        Map<String, Object> forecastScope = buildScopeParams();
        List<String> ranges = contractForecastFocusRanges(focusRanges);
        forecastScope.put("focusRanges", ranges);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("focusRanges", ranges);
        List<Map<String, Object>> monthly = safeDashboardRows("新签月度应完成统计",
            () -> dashboardMapper.selectContractMonthlyStats(scopeWithYear(year)));
        Map<String, BigDecimal> actuals = safeMonthlyActuals("新签已完成月度统计", year,
            new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", dashboardMapper.selectContractForecast(forecastScope));
        result.put("periodForecast", safeDashboardRows("新签下周本月预测",
            () -> dashboardMapper.selectContractPeriodForecast(buildScopeParams())));
        result.put("keyMetrics", safeDashboardMap("新签关键指标",
            () -> dashboardMapper.selectContractKeyMetrics(buildScopeParams())));
        result.put("nextWeekByCustomer", safeDashboardRows("下周预计签署客户统计",
            () -> dashboardMapper.selectContractNextWeekByCustomer(buildScopeParams())));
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
        List<Map<String, Object>> signingRows = getSigningForecastRows("sign", null);
        List<Map<String, Object>> categories = new ArrayList<>();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        for (String period : List.of("nextWeek")) {
            List<Map<String, Object>> periodRows = signingRows.stream().filter(row -> forecastMatches(row, "sign", Map.of("period", period), today)).toList();
            for (String category : List.of("维护", "制度包", "商务", "合计")) {
                List<Map<String, Object>> selected = periodRows.stream().filter(row -> "合计".equals(category) || category.equals(row.get("category"))).toList();
                Map<String, Object> total = forecastTotal(selected);
                total.put("category", category); total.put("period", period);
                categories.add(total);
            }
        }
        categories.addAll(monthlyForecastTotals("contract"));
        result.put("categoryPeriodForecast", categories);
        Map<String, String> dateLabels = new LinkedHashMap<>();
        int previous = 0;
        for (int days : List.of(14, 28, 42, 60, 90)) {
            dateLabels.put(switch(days) { case 14 -> "2周"; case 28 -> "4周"; case 42 -> "6周"; case 60 -> "60天内"; default -> "90天内"; },
                today.plusDays(previous).toString() + " ~ " + today.plusDays(days));
            previous = days + 1;
        }
        dateLabels.put("已超期", "早于 " + today);
        result.put("focusDateLabels", dateLabels);
        result.put("within90Range", today + " ~ " + today.plusDays(90));
        LocalDate friday = contractNextWeekStart(today);
        result.put("periodDateLabels", Map.of("nextWeek", friday + " ~ " + friday.plusDays(6),
            "month", today.withDayOfMonth(1) + " ~ " + today.withDayOfMonth(today.lengthOfMonth())));

        result.put("generatedAt", generatedAtNow());
        return result;
    }

    @Override
    public Map<String, Object> getInvoiceStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> scope = buildScopeParams(CrmNamedDataExemption.MODULE_INVOICE);
        scope.put("asOf", LocalDate.now(ZoneId.of("Asia/Shanghai")));
        scope.put("moduleType", "invoice");
        List<Map<String, Object>> monthly = safeDashboardRows("开票月度应开票统计",
            () -> {
                Map<String, Object> params = new LinkedHashMap<>(scope);
                params.put("year", year);
                return dashboardMapper.selectInvoiceMonthlyStats(params);
            });
        Map<String, BigDecimal> actuals = safeMonthlyActuals("开票已完成月度统计", year, new String[]{"kaipiao"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", safeDashboardRows("开票预测统计",
            () -> dashboardMapper.selectInvoiceForecast(scope)));
        result.put("periodForecast", safeDashboardRows("开票下周本月预测",
            () -> dashboardMapper.selectCashPeriodForecast(scope)));
        result.put("keyMetrics", safeDashboardMap("开票关键指标",
            () -> dashboardMapper.selectInvoiceKeyMetrics(scope)));
        result.put("nextWeekByCustomer", safeDashboardRows("下周预计开票客户统计",
            () -> dashboardMapper.selectInvoiceNextWeekByCustomer(scope)));
        result.put("pendingChanges", safeDashboardRows("开票变更待审批统计",
            () -> dashboardMapper.selectInvoicePendingChangeDetails(scope)));
        result.put("yearSummary", safeDashboardMap("开票年度汇总",
            () -> dashboardMapper.selectInvoiceYearSummary(scopeWithYear(year))));
        result.put("anomalyStats", safeDashboardRows("开票异常统计",
            () -> dashboardMapper.selectInvoiceAnomalyStats6Weeks(scope)));
        result.put("anomalyDetails", safeDashboardRows("开票异常明细",
            () -> dashboardMapper.selectInvoiceAnomalyDetails(scope)));
        result.put("anomalyTrend", safeDashboardRows("开票异常趋势",
            () -> dashboardMapper.selectInvoiceAnomalyTrend(scopeWithMonths(12))));
        result.put("generatedAt", generatedAtNow());
        result.put("categoryPeriodForecast", cashCategoryPeriodForecast(scope, "invoice"));
        LocalDate today = (LocalDate) scope.get("asOf");
        LocalDate friday = contractNextWeekStart(today);
        result.put("periodDateLabels", Map.of("nextWeek", friday + " ~ " + friday.plusDays(6),
            "month", today.withDayOfMonth(1) + " ~ " + today.withDayOfMonth(today.lengthOfMonth())));
        return result;
    }

    @Override
    public Map<String, Object> getPaymentStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> scope = buildScopeParams(CrmNamedDataExemption.MODULE_PAYMENT);
        scope.put("asOf", LocalDate.now(ZoneId.of("Asia/Shanghai")));
        scope.put("moduleType", "payment");
        List<Map<String, Object>> monthly = safeDashboardRows("回款月度应回款统计",
            () -> {
                Map<String, Object> params = new LinkedHashMap<>(scope);
                params.put("year", year);
                return dashboardMapper.selectPaymentMonthlyStats(params);
            });
        Map<String, BigDecimal> actuals = safeMonthlyActuals("回款已完成月度统计", year, new String[]{"huikuan"});
        result.put("monthlyStats", mergeMonthlyActuals(monthly, actuals));
        result.put("forecast", safeDashboardRows("回款预测统计",
            () -> dashboardMapper.selectPaymentForecast(scope)));
        result.put("periodForecast", safeDashboardRows("回款下周本月预测",
            () -> dashboardMapper.selectCashPeriodForecast(scope)));
        result.put("keyMetrics", safeDashboardMap("回款关键指标",
            () -> dashboardMapper.selectPaymentKeyMetrics(scope)));
        result.put("nextWeekByCustomer", safeDashboardRows("下周预计回款客户统计",
            () -> dashboardMapper.selectPaymentNextWeekByCustomer(scope)));
        result.put("pendingChanges", safeDashboardRows("回款变更待审批统计",
            () -> dashboardMapper.selectPaymentPendingChangeDetails(scope)));
        result.put("yearSummary", safeDashboardMap("回款年度汇总",
            () -> dashboardMapper.selectPaymentYearSummary(scopeWithYear(year))));
        result.put("anomalyStats", safeDashboardRows("回款异常统计",
            () -> dashboardMapper.selectPaymentAnomalyStats6Weeks(scope)));
        result.put("anomalyDetails", safeDashboardRows("回款异常明细",
            () -> dashboardMapper.selectPaymentAnomalyDetails(scope)));
        result.put("anomalyTrend", safeDashboardRows("回款异常趋势",
            () -> dashboardMapper.selectPaymentAnomalyTrend(scopeWithMonths(12))));
        result.put("generatedAt", generatedAtNow());
        result.put("categoryPeriodForecast", cashCategoryPeriodForecast(scope, "payment"));
        LocalDate today = (LocalDate) scope.get("asOf");
        LocalDate friday = contractNextWeekStart(today);
        result.put("periodDateLabels", Map.of("nextWeek", friday + " ~ " + friday.plusDays(6),
            "month", today.withDayOfMonth(1) + " ~ " + today.withDayOfMonth(today.lengthOfMonth())));
        return result;
    }

    /**
     * 计算每月"已完成"金额（按 sheet 中的时间字段月份分组）。
     * 数据源：当前最新已完成 upload，按当前用户数据权限过滤。
     */
    private Map<String, BigDecimal> computeMonthlyActuals(int year, String[] sheetTypes)
    {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        List<CrmCompletedData> rows = filterByVisibleNames(completedService.getYearData(year, null), visibleNamesByUserScope());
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
        CrmNamedDataExemption.applyReadScope(CrmNamedDataExemption.MODULE_COMPLETED, tmp, true);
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
        result.put("statusSummary", dashboardMapper.selectIssueStatusSummary(buildScopeParams()));
        result.put("byManager", dashboardMapper.selectIssueByManager(buildScopeParams()));
        result.put("keyMetrics", dashboardMapper.selectIssueKeyMetrics(buildScopeParams()));
        result.put("generatedAt", generatedAtNow());
        return result;
    }

    @Override
    public Map<String, Object> getPatchStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("monthlyStats", safeDashboardRows("补丁月度统计",
            () -> dashboardMapper.selectPatchMonthlyStats(scopeWithYear(year))));
        result.put("overallStats", dashboardMapper.selectPatchOverallStats(buildScopeParams()));
        result.put("moduleStats", safeDashboardRows("补丁模块统计",
            () -> dashboardMapper.selectPatchModuleStats(buildScopeParams())));
        result.put("versionStats", dashboardMapper.selectPatchVersionStats(buildScopeParams()));
        // 本批新增统计失败时保留接口错误，避免将读取失败显示为零。
        for (String dimension : List.of("version", "module", "customer", "total"))
        {
            Map<String, Object> params = buildScopeParams();
            params.put("dimension", dimension);
            List<Map<String, Object>> rows = dashboardMapper.selectPatchVersionStats(params);
            result.put(switch (dimension) {
                case "version" -> "customerVersionStats";
                case "module" -> "patchModuleStats";
                case "customer" -> "customerStats";
                default -> "periodTotals";
            }, "total".equals(dimension) ? rows.get(0) : rows);
        }
        LocalDate patchToday = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        LocalDate patchWeekStart = contractNextWeekStart(patchToday).minusWeeks(1);
        result.put("periodRanges", Map.of(
            "week", patchWeekStart + " ~ " + patchWeekStart.plusDays(6),
            "month", patchToday.withDayOfMonth(1) + " ~ " + patchToday.withDayOfMonth(1).plusMonths(1).minusDays(1),
            "year", LocalDate.of(year, 1, 1) + " ~ " + LocalDate.of(year, 12, 31)));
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
        result.put("generatedAt", generatedAtNow());
        return result;
    }

    @Override
    public Map<String, Object> getServiceStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("weekSubmissionCount", dashboardMapper.selectServiceWeekSubmissionCount(buildScopeParams()));
        result.put("progressByManager", safeDashboardRows("客户服务人员进度",
            () -> dashboardMapper.selectServiceProgressByManager(scopeWithYear(CrmDashboardYearScope.today().getYear()))));
        result.put("keyMetrics", dashboardMapper.selectServiceKeyMetrics(buildScopeParams()));
        result.put("moduleStats", dashboardMapper.selectServiceModuleStats(buildScopeParams()));
        Map<String, Object> periods = new LinkedHashMap<>();
        for (String period : List.of("week", "month", "quarter", "year"))
        {
            Map<String, Object> params = buildScopeParams();
            params.put("period", period);
            periods.put(period, dashboardMapper.selectServiceModuleStats(params));
        }
        result.put("periodStats", periods);
        result.put("anomalyStats", safeDashboardRows("客户服务异常统计",
            () -> dashboardMapper.selectServiceAnomalyStats(buildScopeParams())));
        result.put("anomalyTrend", safeDashboardRows("客户服务异常趋势",
            () -> dashboardMapper.selectServiceAnomalyTrend(scopeWithMonths(12))));
        result.put("generatedAt", generatedAtNow());
        return result;
    }

    @Override
    public Map<String, Object> getHandoverStats(int year)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("statusStats", safeDashboardRows("结项转售后状态统计",
            () -> dashboardMapper.selectHandoverStatusStats(buildScopeParams())));
        result.put("keyMetrics", safeDashboardMap("结项转售后关键指标",
            () -> dashboardMapper.selectHandoverKeyMetrics(buildScopeParams())));
        result.put("monthlyStats", safeDashboardRows("结项转售后月度统计",
            () -> dashboardMapper.selectHandoverMonthlyStats(scopeWithYear(year))));
        result.put("anomalyStats", safeDashboardRows("结项转售后异常统计",
            () -> dashboardMapper.selectHandoverAnomalyStats(buildScopeParams())));
        result.put("anomalyByManager", safeDashboardRows("结项转售后按人异常明细",
            () -> dashboardMapper.selectHandoverAnomalyByManager(buildScopeParams())));
        Map<String, Object> periods = new LinkedHashMap<>();
        for (String period : List.of("week", "month", "year")) {
            Map<String, Object> params = buildScopeParams();
            params.put("period", period);
            periods.put(period, dashboardMapper.selectHandoverPeriodStats(params));
        }
        result.put("periodStats", periods);
        result.put("generatedAt", generatedAtNow());
        return result;
    }

    @Override
    public Map<String, Object> getMojiadiStats()
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("managerStats", dashboardMapper.selectMojiadiManagerStats(buildScopeParams()));
        result.put("keyMetrics", dashboardMapper.selectMojiadiKeyMetrics(buildScopeParams()));
        result.put("adjustmentStats", safeDashboardRows("摸家底按调整类型统计",
            () -> getMojiadiAdjustmentStats(null, null)));
        result.put("generatedAt", generatedAtNow());
        return result;
    }

    @Override
    public List<Map<String, Object>> getMojiadiAdjustmentStats(String manager, String customerName)
    {
        Map<String, Object> params = buildScopeParams();
        params.put("manager", manager);
        params.put("customerName", customerName);
        return dashboardMapper.selectMojiadiAdjustmentStats(params);
    }

    @Override
    public Map<String, Object> getBusinessLeadStats()
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("overview", dashboardMapper.selectBusinessLeadOverview(buildBusinessLeadScopeParams()));
        result.put("stakeWeekStats", dashboardMapper.selectBusinessLeadStakeWeekStats(buildBusinessLeadScopeParams()));
        result.put("analysisStats", dashboardMapper.selectBusinessLeadAnalysisStats(buildBusinessLeadScopeParams()));
        result.put("statusCategoryStats", dashboardMapper.selectBusinessLeadStatusCategoryStats(buildBusinessLeadScopeParams()));
        result.put("dimensionStats", safeDashboardRows("线索维度统计",
            () -> dashboardMapper.selectBusinessLeadDimensionStats(buildBusinessLeadScopeParams())));
        result.put("conditionStats", dashboardMapper.selectBusinessLeadConditionStats(buildBusinessLeadScopeParams()));
        result.put("generatedAt", generatedAtNow());
        return result;
    }

    @Override
    public Map<String, Object> getBidInfoStats()
    {
        Map<String, Object> result = safeDashboardMap("中标信息统计",
            () -> dashboardMapper.selectBidInfoStats(buildScopeParams()));
        Map<String, Object> dimensions = new LinkedHashMap<>();
        for (String dimension : List.of("customer", "product", "phase"))
        {
            Map<String, Object> params = new LinkedHashMap<>(buildScopeParams());
            params.put("dimension", dimension);
            dimensions.put(dimension, safeDashboardRows("中标情况-" + dimension,
                () -> dashboardMapper.selectBidInfoByDimension(params)));
        }
        result.put("dimensionStats", dimensions);
        Map<String, Object> live = result;
        if (CrmDashboardYearScope.year() != CrmDashboardYearScope.today().getYear())
        {
            Map<String, Object> params = buildScopeParams();
            params.put("dashboardYear", CrmDashboardYearScope.today().getYear());
            params.put("dashboardComparisonDate", CrmDashboardYearScope.today());
            live = dashboardMapper.selectBidInfoStats(params);
        }
        result.put("liveYearAmount", live.get("yearAmount"));
        List<Map<String, Object>> forecast = getSigningForecastRows("bid", Map.of("period", "year"));
        result.put("forecastRows", forecast);
        result.put("forecastTotal", forecastTotal(forecast));
        result.put("generatedAt", generatedAtNow());
        result.put("currentYear", CrmDashboardYearScope.year());
        result.put("comparisonYear", CrmDashboardYearScope.year() - 1);
        return result;
    }

    @Override
    public Map<String, Object> getBusinessPromotionStats(boolean byPublication, String promotionType)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> params = buildBusinessPromotionScopeParams();
        if (promotionType != null && !Set.of("制度升级", "市场推广").contains(promotionType))
            throw new com.ruoyi.common.exception.ServiceException("请选择有效的推广类型");
        params.put("promotionType", promotionType);
        params.put("asOf", LocalDate.now(ZoneId.of("Asia/Shanghai")));
        result.put("periodStats", dashboardMapper.selectBusinessPromotionPeriodStats(params));
        result.put("periodAnalysis", dashboardMapper.selectBusinessPromotionPeriodAnalysis(params));
        result.put("keyMetrics", dashboardMapper.selectBusinessPromotionKeyMetrics(params));
        if (byPublication)
        {
            params.put("byPublication", true);
            result.put("summary", dashboardMapper.selectBusinessPromotionSummary(params));
        }
        else
        {
            result.put("summary", dashboardMapper.selectBusinessPromotionSummary(params));
        }
        result.put("generatedAt", generatedAtNow());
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
        Map<String, Object> p = buildScopeParams(Set.of("invoice", "payment").contains(module) ? module : null);
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows;
        // 汇总与下钻共用源记录，不能依赖异常处理记录是否已经生成。
        if (Set.of("contract", "invoice", "payment", "handover").contains(module)) {
            p.put("moduleType", module);
            p.put("metricKey", module + "_anomaly");
            p.put("reportComplete", true);
            List<Map<String, Object>> records = safeDashboardRows("异常统计", () -> dashboardMapper.selectDashboardDetailRows(p));
            Map<List<String>, List<Map<String, Object>>> groups = new LinkedHashMap<>();
            for (Map<String, Object> row : records) {
                List<String> key = "handover".equals(module) ? List.of("超期未处理")
                    : List.of(Objects.toString(row.get("anomalyCategory"), "未分类"), Objects.toString(row.get("anomalyDetail"), "未分类"));
                groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
            }
            long totalCustomers = records.stream().map(row -> Objects.toString(row.get("customerName"), "").trim()).filter(value -> !value.isEmpty()).distinct().count();
            rows = new ArrayList<>();
            groups.forEach((key, members) -> {
                Map<String, Object> row = new LinkedHashMap<>();
                if ("handover".equals(module)) row.put("situation", key.get(0));
                else { row.put("category", key.get(0)); row.put("detail", key.get(1)); }
                row.put("contract".equals(module) ? "productCount" : "count", members.size());
                row.put("customerCount", members.stream().map(item -> Objects.toString(item.get("customerName"), "").trim()).filter(value -> !value.isEmpty()).distinct().count());
                row.put("totalCustomerCount", totalCustomers);
                row.put("amount", members.stream().map(item -> toBig(item.get("contract".equals(module) ? "estimatedAmount" : "amount"))).reduce(BigDecimal.ZERO, BigDecimal::add));
                rows.add(row);
            });
            result.put("rows", rows);
            return result;
        }
        switch (module)
        {
            case "patch":    rows = safeDashboardRows("补丁异常统计卡片", () -> dashboardMapper.selectPatchAnomalyDetailStats(p)); break;
            case "issue":    rows = safeDashboardRows("售后问题异常统计卡片", () -> dashboardMapper.selectIssueSituationStats(p)); break;
            case "service":  rows = safeDashboardRows("客户服务异常统计卡片", () -> dashboardMapper.selectServiceAnomalyStats(p)); break;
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

    /** 首页双周：最近周五之前14天，如 2026-12-14 取 2026-11-27 至 2026-12-10。 */
    private boolean isInBiWeek(LocalDate date, LocalDate now)
    {
        LocalDate friday = contractNextWeekStart(now);
        return !date.isBefore(friday.minusWeeks(2)) && date.isBefore(friday);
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

    private String generatedAtNow()
    {
        return LocalDateTime.now(ZoneId.of("Asia/Shanghai")).format(DTF);
    }

    private String formatGeneratedAt(Date date)
    {
        if (date == null) return null;
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.of("Asia/Shanghai")).toLocalDateTime().format(DTF);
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
