package com.ruoyi.system.controller;

import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmPivotConfig;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmDashboardService;
import com.ruoyi.system.service.ICrmPivotConfigService;

/**
 * 已完成分析Controller
 */
@RestController
@RequestMapping("/crm/completedAnalysis")
public class CrmCompletedAnalysisController extends BaseController
{
    private static final String[] XINQIAN_SHEETS =
        {"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"};
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private ICrmCompletedService completedService;

    @Autowired
    private ICrmDashboardService dashboardService;

    @Autowired
    private ICrmPivotConfigService pivotConfigService;

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> ROW_TYPE =
        new TypeReference<Map<String, Object>>() {};

    /** 老板视图：结构对齐周报分析，已完成金额来自已完成快照 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/overview")
    public AjaxResult overview(@RequestParam(defaultValue = "contract") String moduleType,
                               @RequestParam(defaultValue = "year") String range,
                               @RequestParam(required = false) Integer year,
                               @RequestParam(required = false) String manager,
                               @RequestParam(required = false) String customerName)
    {
        int y = year != null ? year : LocalDate.now().getYear();
        Map<String, Object> sections = filterModuleData(getDashboardModuleData(moduleType, y), manager, customerName);
        CrmCompletedUpload upload = currentUpload();
        Map<String, Object> completed = buildCompletedStats(upload, manager, customerName);
        Map<String, Object> completedSection = pickCompletedSection(moduleType, completed);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("moduleType", moduleType);
        result.put("range", range);
        result.put("year", y);
        result.put("manager", safe(manager));
        result.put("customerName", safe(customerName));
        result.put("currentWeek", "已完成快照");
        result.put("lastUpdated", LocalDate.now().format(DF));
        result.put("summaryCards", buildSummaryCards(moduleType, completedSection, sections));
        result.put("sections", sections);
        result.put("completed", completedSection);
        result.put("completedSnapshot", buildUploadInfo(upload));
        result.put("hasLastYearData", completedSection != null && num(completedSection.get("totalLastYear")).compareTo(BigDecimal.ZERO) > 0);
        result.put("trend", Collections.emptyList());
        return success(result);
    }

    /** 已完成关键数字下钻 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/detail")
    public AjaxResult detail(@RequestParam(defaultValue = "contract") String moduleType,
                             @RequestParam(required = false) String metricKey,
                             @RequestParam(defaultValue = "year") String range,
                             @RequestParam(required = false) Integer year,
                             @RequestParam(required = false) String manager,
                             @RequestParam(required = false) String customerName)
    {
        List<Map<String, Object>> rows = buildCompletedRows(moduleType, metricKey, year, manager, customerName);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", rows.size());
        result.put("generatedAt", java.time.LocalDateTime.now().format(DTF));
        return success(result);
    }

    /** 导出已完成下钻明细 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/export")
    public void export(@RequestParam(defaultValue = "contract") String moduleType,
                       @RequestParam(required = false) String metricKey,
                       @RequestParam(defaultValue = "year") String range,
                       @RequestParam(required = false) Integer year,
                       @RequestParam(required = false) String manager,
                       @RequestParam(required = false) String customerName,
                       HttpServletResponse response) throws IOException
    {
        List<Map<String, Object>> rows = buildCompletedRows(moduleType, metricKey, year, manager, customerName);
        String fileName = URLEncoder.encode("已完成分析明细_" + moduleType + ".csv", StandardCharsets.UTF_8);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=" + fileName);
        try (PrintWriter writer = response.getWriter())
        {
            writer.write('\ufeff');
            writeCsv(rows, writer);
        }
    }

    /** 获取某sheet全部数据用于透视 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/pivotData/{sheetType}")
    public AjaxResult getPivotData(@PathVariable String sheetType)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        // 管理员查看全库最新上传（通常是已汇总数据），普通用户仅看自己的最新上传
        Long userId = loginUser.getUser().isAdmin() ? null : loginUser.getUserId();
        CrmCompletedUpload upload = completedService.getLatestUpload(userId);
        if (upload == null)
        {
            return success(Collections.emptyList());
        }
        List<CrmCompletedData> list = completedService.getSheetData(upload.getId(), sheetType);
        List<Map<String, Object>> rows = new ArrayList<>(list.size());
        for (CrmCompletedData d : list)
        {
            String json = d.getDataJson();
            if (json == null || json.isEmpty())
            {
                rows.add(new LinkedHashMap<>());
                continue;
            }
            try
            {
                rows.add(JSON_MAPPER.readValue(json, ROW_TYPE));
            }
            catch (Exception e)
            {
                rows.add(new LinkedHashMap<>());
            }
        }
        return success(rows);
    }

    /** 获取某sheet的字段列表 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/pivotFields/{sheetType}")
    public AjaxResult getPivotFields(@PathVariable String sheetType)
    {
        List<Map<String, String>> cols = completedService.getSheetColumns(sheetType);
        // 转为字段定义格式
        List<Map<String, String>> fields = new ArrayList<>();
        for (Map<String, String> col : cols)
        {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("field", col.get("title"));
            f.put("title", col.get("title"));
            f.put("type", "string");
            fields.add(f);
        }
        return success(fields);
    }

    /** 加载透视配置 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/pivotConfig/{sheetType}")
    public AjaxResult getPivotConfig(@PathVariable String sheetType)
    {
        Long userId = SecurityUtils.getUserId();
        CrmPivotConfig config = pivotConfigService.getConfig(userId, "completed_analysis", sheetType);
        return success(config);
    }

    /** 保存透视配置 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @PutMapping("/pivotConfig/{sheetType}")
    public AjaxResult savePivotConfig(@PathVariable String sheetType, @RequestBody Map<String, String> body)
    {
        Long userId = SecurityUtils.getUserId();
        pivotConfigService.saveConfig(userId, "completed_analysis", sheetType, body.get("configJson"));
        return success();
    }

    private Map<String, Object> getDashboardModuleData(String moduleType, int year)
    {
        switch (moduleType)
        {
            case "contract": return dashboardService.getContractStats(year);
            case "invoice": return dashboardService.getInvoiceStats(year);
            case "payment": return dashboardService.getPaymentStats(year);
            case "issue": return dashboardService.getIssueStats();
            case "patch": return dashboardService.getPatchStats(year);
            case "service":
            case "customer_service": return dashboardService.getServiceStats(year);
            case "handover": return dashboardService.getHandoverStats(year);
            default: return new LinkedHashMap<>();
        }
    }

    private Map<String, Object> buildCompletedStats(CrmCompletedUpload upload, String manager, String customerName)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        if (upload == null)
        {
            result.put("hasData", false);
            return result;
        }

        List<CrmCompletedData> currentRows = getUploadRows(upload, manager, customerName);
        List<CrmCompletedData> lastYearRows = getLastYearRows(manager, customerName);
        LocalDate now = LocalDate.now();

        result.put("hasData", !currentRows.isEmpty());
        result.put("xinqian", buildCompletedSection(currentRows, lastYearRows, now, XINQIAN_SHEETS));
        result.put("kaipiao", buildCompletedSection(currentRows, lastYearRows, now, new String[]{"kaipiao"}));
        result.put("huikuan", buildCompletedSection(currentRows, lastYearRows, now, new String[]{"huikuan"}));
        return result;
    }

    private List<CrmCompletedData> getUploadRows(CrmCompletedUpload upload, String manager, String customerName)
    {
        if (upload == null) return Collections.emptyList();
        List<CrmCompletedData> rows = new ArrayList<>();
        for (String sheetType : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce", "kaipiao", "huikuan"})
        {
            for (CrmCompletedData data : completedService.getSheetData(upload.getId(), sheetType))
            {
                Map<String, Object> json = parseRow(data.getDataJson());
                if (json.isEmpty()) continue;
                if (!matchText(personOf(sheetType, json), manager)) continue;
                if (!matchText(customerOf(sheetType, json), customerName)) continue;
                rows.add(data);
            }
        }
        return rows;
    }

    private List<CrmCompletedData> getLastYearRows(String manager, String customerName)
    {
        int lastYear = LocalDate.now().getYear() - 1;
        CrmCompletedUpload upload = historyUploadForYear(lastYear);
        if (upload == null) return Collections.emptyList();
        return getUploadRows(upload, manager, customerName);
    }

    private CrmCompletedUpload historyUploadForYear(int year)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long userId = loginUser.getUser().isAdmin() ? null : loginUser.getUserId();
        List<CrmCompletedUpload> uploads = completedService.getUploadList(userId, null);
        String status = "历史导入-" + year;
        for (CrmCompletedUpload upload : uploads)
        {
            if (status.equals(upload.getStatus())) return upload;
        }
        return null;
    }

    private Map<String, Object> buildCompletedSection(
        List<CrmCompletedData> currentRows, List<CrmCompletedData> lastYearRows,
        LocalDate now, String[] sheetTypes)
    {
        Map<String, Object> section = new LinkedHashMap<>();
        Set<String> typeSet = new HashSet<>(Arrays.asList(sheetTypes));
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>();

        for (CrmCompletedData row : currentRows)
        {
            if (!typeSet.contains(row.getSheetType())) continue;
            Map<String, Object> json = parseRow(row.getDataJson());
            if (json.isEmpty()) continue;
            String category = categoryOf(row.getSheetType(), json);
            BigDecimal amount = amountOf(row.getSheetType(), json);
            LocalDate date = dateOf(row.getSheetType(), json);
            if (category == null || category.isEmpty()) continue;

            BigDecimal[] vals = groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            if (date != null)
            {
                if (isThisWeek(date, now)) vals[0] = vals[0].add(amount);
                if (date.getYear() == now.getYear() && date.getMonthValue() == now.getMonthValue()) vals[1] = vals[1].add(amount);
                if (date.getYear() == now.getYear()) vals[2] = vals[2].add(amount);
            }
            else
            {
                vals[2] = vals[2].add(amount);
            }
        }

        LocalDate lastYearNow = now.minusYears(1);
        for (CrmCompletedData row : lastYearRows)
        {
            if (!typeSet.contains(row.getSheetType())) continue;
            Map<String, Object> json = parseRow(row.getDataJson());
            if (json.isEmpty()) continue;
            String category = categoryOf(row.getSheetType(), json);
            BigDecimal amount = amountOf(row.getSheetType(), json);
            LocalDate date = dateOf(row.getSheetType(), json);
            if (category == null || category.isEmpty() || date == null) continue;
            if (date.getYear() != lastYearNow.getYear()) continue;

            BigDecimal[] vals = groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            vals[3] = vals[3].add(amount);
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal[] totals = new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        for (Map.Entry<String, BigDecimal[]> entry : groups.entrySet())
        {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("category", entry.getKey());
            row.put("thisWeek", entry.getValue()[0]);
            row.put("thisMonth", entry.getValue()[1]);
            row.put("thisYear", entry.getValue()[2]);
            row.put("lastYearSamePeriod", entry.getValue()[3]);
            rows.add(row);
            for (int i = 0; i < 4; i++) totals[i] = totals[i].add(entry.getValue()[i]);
        }
        section.put("rows", rows);
        section.put("totalThisWeek", totals[0]);
        section.put("totalThisMonth", totals[1]);
        section.put("totalThisYear", totals[2]);
        section.put("totalLastYear", totals[3]);
        return section;
    }

    private boolean isThisWeek(LocalDate date, LocalDate now)
    {
        java.time.temporal.WeekFields wf = java.time.temporal.WeekFields.of(Locale.getDefault());
        return date.getYear() == now.getYear()
            && date.get(wf.weekOfYear()) == now.get(wf.weekOfYear());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> pickCompletedSection(String moduleType, Map<String, Object> completed)
    {
        if (completed == null) return null;
        if ("contract".equals(moduleType)) return (Map<String, Object>) completed.get("xinqian");
        if ("invoice".equals(moduleType)) return (Map<String, Object>) completed.get("kaipiao");
        if ("payment".equals(moduleType)) return (Map<String, Object>) completed.get("huikuan");
        return null;
    }

    private List<Map<String, Object>> buildSummaryCards(String moduleType, Map<String, Object> completedSection,
                                                        Map<String, Object> sections)
    {
        List<Map<String, Object>> cards = new ArrayList<>();
        if (completedSection != null)
        {
            cards.add(card(moduleType + "_completed_week", "本周已完成", completedSection.get("totalThisWeek"), "元", "normal", true));
            cards.add(card(moduleType + "_completed_month", "本月已完成", completedSection.get("totalThisMonth"), "元", "normal", true));
            cards.add(card(moduleType + "_completed_year", "本年已完成", completedSection.get("totalThisYear"), "元", "normal", true));
            cards.add(card(moduleType + "_completed_last_year", (LocalDate.now().getYear() - 1) + "年同期", completedSection.get("totalLastYear"), "元", "muted", false));
            return cards;
        }
        cards.add(card(moduleType + "_rows", "分析记录", totalRows(sections), "条", "normal", false));
        cards.add(card(moduleType + "_risk", "风险明细", riskRows(moduleType, sections), "条", "warning", false));
        return cards;
    }

    private List<Map<String, Object>> buildCompletedRows(String moduleType, String metricKey, Integer year, String manager, String customerName)
    {
        CrmCompletedUpload upload = currentUpload();
        if (upload == null) return Collections.emptyList();
        String[] sheets = sheetsForModule(moduleType);
        if (sheets.length == 0) return Collections.emptyList();
        Set<String> sheetSet = new HashSet<>(Arrays.asList(sheets));
        int y = year != null ? year : LocalDate.now().getYear();

        List<Map<String, Object>> rows = new ArrayList<>();
        for (String sheet : sheetSet)
        {
            for (CrmCompletedData data : completedService.getSheetData(upload.getId(), sheet))
            {
                Map<String, Object> json = parseRow(data.getDataJson());
                if (json.isEmpty()) continue;
                String person = personOf(sheet, json);
                String customer = customerOf(sheet, json);
                if (!matchText(person, manager) || !matchText(customer, customerName)) continue;
                LocalDate date = dateOf(sheet, json);
                if (!matchMetricDate(date, metricKey, y)) continue;

                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", data.getId());
                row.put("sheetType", sheet);
                row.put("category", categoryOf(sheet, json));
                row.put("responsible", person);
                row.put("customerName", customer);
                row.put("contractNo", value(json.get("合同编号")));
                row.put("contractName", value(json.get("合同名称")));
                row.put("productName", value(json.get("产品名称")));
                row.put("paymentRound", value(json.get("回款笔次")));
                row.put("amount", amountOf(sheet, json));
                row.put("date", date == null ? "" : date.format(DF));
                rows.add(row);
            }
        }
        return rows.size() > 5000 ? rows.subList(0, 5000) : rows;
    }

    private boolean matchMetricDate(LocalDate date, String metricKey, int year)
    {
        String key = metricKey == null ? "" : metricKey;
        LocalDate now = LocalDate.now();
        if (key.contains("_week"))
        {
            return date != null
                && date.getYear() == now.getYear()
                && date.get(java.time.temporal.WeekFields.of(Locale.getDefault()).weekOfYear())
                    == now.get(java.time.temporal.WeekFields.of(Locale.getDefault()).weekOfYear());
        }
        if (key.contains("_month"))
        {
            return date != null && date.getYear() == now.getYear() && date.getMonthValue() == now.getMonthValue();
        }
        return date == null || date.getYear() == year;
    }

    private String[] sheetsForModule(String moduleType)
    {
        if ("contract".equals(moduleType)) return XINQIAN_SHEETS;
        if ("invoice".equals(moduleType)) return new String[]{"kaipiao"};
        if ("payment".equals(moduleType)) return new String[]{"huikuan"};
        return new String[0];
    }

    private CrmCompletedUpload currentUpload()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long userId = loginUser.getUser().isAdmin() ? null : loginUser.getUserId();
        return completedService.getLatestUpload(userId);
    }

    private Map<String, Object> buildUploadInfo(CrmCompletedUpload upload)
    {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("hasSnapshot", upload != null);
        if (upload != null)
        {
            info.put("id", upload.getId());
            info.put("fileName", upload.getFileName());
            info.put("status", upload.getStatus());
            info.put("creatorName", upload.getUploaderName());
            info.put("createTime", upload.getCreateTime());
        }
        return info;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> filterModuleData(Map<String, Object> moduleData, String manager, String customerName)
    {
        if (moduleData == null) return new LinkedHashMap<>();
        if (trimToNull(manager) == null && trimToNull(customerName) == null) return moduleData;
        Map<String, Object> filtered = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : moduleData.entrySet())
        {
            Object value = entry.getValue();
            if (value instanceof List)
            {
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Object item : (List<?>) value)
                {
                    if (!(item instanceof Map)) continue;
                    Map<String, Object> row = new LinkedHashMap<>((Map<String, Object>) item);
                    boolean managerOk = matchText(firstText(row, "responsible", "manager", "serviceManager", "primaryResponsible"), manager);
                    boolean customerOk = matchText(firstText(row, "customerName"), customerName);
                    if (managerOk && customerOk) rows.add(row);
                }
                filtered.put(entry.getKey(), rows);
            }
            else
            {
                filtered.put(entry.getKey(), value);
            }
        }
        return filtered;
    }

    private Map<String, Object> parseRow(String json)
    {
        if (json == null || json.isEmpty()) return new LinkedHashMap<>();
        try { return JSON_MAPPER.readValue(json, ROW_TYPE); }
        catch (Exception e) { return new LinkedHashMap<>(); }
    }

    private String personOf(String sheetType, Map<String, Object> row)
    {
        if ("kaipiao".equals(sheetType)) return first(row, "开票责任人", "客户经理", "售前经理");
        if ("huikuan".equals(sheetType)) return first(row, "回款责任人", "客户经理", "售前经理");
        return first(row, "客服专员");
    }

    private String customerOf(String sheetType, Map<String, Object> row)
    {
        if ("xinqian_product".equals(sheetType) || "xinqian_commerce".equals(sheetType))
        {
            return first(row, "实际客户名称", "客户名称");
        }
        return first(row, "客户名称");
    }

    private String categoryOf(String sheetType, Map<String, Object> row)
    {
        switch (sheetType)
        {
            case "xinqian_standard": return "标准维护";
            case "xinqian_product": return "制度升级";
            case "xinqian_work_order":
            case "xinqian_commerce": return "非专职商务";
            case "kaipiao": return mapCategory(first(row, "开票大类"));
            case "huikuan": return mapCategory(first(row, "回款大类"));
            default: return "";
        }
    }

    private BigDecimal amountOf(String sheetType, Map<String, Object> row)
    {
        if ("xinqian_standard".equals(sheetType)) return num(row.get("维护金额"));
        if ("kaipiao".equals(sheetType)) return num(row.get("开票金额"));
        if ("huikuan".equals(sheetType)) return num(row.get("回款金额"));
        return num(row.get("售卖金额"));
    }

    private LocalDate dateOf(String sheetType, Map<String, Object> row)
    {
        if ("kaipiao".equals(sheetType)) return parseDate(first(row, "实开票时间"));
        if ("huikuan".equals(sheetType)) return parseDate(first(row, "实回款时间"));
        if ("xinqian_product".equals(sheetType) || "xinqian_commerce".equals(sheetType))
        {
            return parseDate(first(row, "合同签署时间", "签署时间"));
        }
        return parseDate(first(row, "签署时间"));
    }

    private LocalDate parseDate(String value)
    {
        if (value == null || value.trim().isEmpty()) return null;
        String v = value.trim().replace("/", "-");
        if (v.contains(" ")) v = v.substring(0, v.indexOf(' '));
        try { return LocalDate.parse(v, DF); }
        catch (Exception e) { return null; }
    }

    private String mapCategory(String raw)
    {
        return "商务款项".equals(raw) ? "非专职商务" : raw;
    }

    private String first(Map<String, Object> row, String... keys)
    {
        for (String key : keys)
        {
            String v = value(row.get(key));
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    private String firstText(Map<String, Object> row, String... keys)
    {
        return first(row, keys);
    }

    private boolean matchText(String value, String filter)
    {
        String f = trimToNull(filter);
        return f == null || (value != null && value.contains(f));
    }

    private BigDecimal totalRows(Map<String, Object> sections)
    {
        BigDecimal total = BigDecimal.ZERO;
        if (sections == null) return total;
        for (Object value : sections.values())
        {
            if (value instanceof Collection) total = total.add(BigDecimal.valueOf(((Collection<?>) value).size()));
        }
        return total;
    }

    private BigDecimal riskRows(String moduleType, Map<String, Object> sections)
    {
        if (sections == null) return BigDecimal.ZERO;
        Object source = sections.get("anomalyDetails");
        if ("handover".equals(moduleType)) source = sections.get("anomalyByManager");
        if (source instanceof Collection) return BigDecimal.valueOf(((Collection<?>) source).size());
        return BigDecimal.ZERO;
    }

    private Map<String, Object> card(String key, String label, Object value, String unit, String level, boolean drillable)
    {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("key", key);
        card.put("label", label);
        card.put("value", value == null ? BigDecimal.ZERO : value);
        card.put("unit", unit);
        card.put("level", level);
        card.put("drillable", drillable);
        return card;
    }

    private void writeCsv(List<Map<String, Object>> rows, PrintWriter writer)
    {
        LinkedHashSet<String> headers = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) headers.addAll(row.keySet());
        if (headers.isEmpty())
        {
            writer.println("暂无数据");
            return;
        }
        writer.println(String.join(",", headers));
        for (Map<String, Object> row : rows)
        {
            List<String> cells = new ArrayList<>();
            for (String header : headers) cells.add(csv(row.get(header)));
            writer.println(String.join(",", cells));
        }
    }

    private String csv(Object value)
    {
        String s = value == null ? "" : String.valueOf(value);
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private BigDecimal num(Object value)
    {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal) return (BigDecimal) value;
        if (value instanceof Number) return BigDecimal.valueOf(((Number) value).doubleValue());
        try { return new BigDecimal(String.valueOf(value).replace(",", "").trim()); }
        catch (Exception e) { return BigDecimal.ZERO; }
    }

    private String value(Object value)
    {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String trimToNull(String value)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String safe(String value)
    {
        return value == null ? "" : value;
    }
}
