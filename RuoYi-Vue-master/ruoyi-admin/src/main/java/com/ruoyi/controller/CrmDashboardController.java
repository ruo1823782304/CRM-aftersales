package com.ruoyi.system.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.service.ICrmDashboardService;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmContractDashboardScope;
import com.ruoyi.system.utils.CrmDashboardQueryScope;

/**
 * 首页看板Controller
 */
@RestController
@RequestMapping("/crm/dashboard")
public class CrmDashboardController extends BaseController
{
    @Autowired
    private ICrmDashboardService dashboardService;

    @Autowired
    private com.ruoyi.system.service.ICrmDashboardDetailService dashboardDetailService;

    @Autowired private com.ruoyi.system.service.CrmMarketResearchService marketPromotionService;

    @Autowired private CrmContractMapper contractMapper;
    @Autowired private CrmInvoiceMapper invoiceMapper;
    @Autowired private CrmPaymentMapper paymentMapper;
    @Autowired private CrmIssueMapper issueMapper;
    @Autowired private CrmPatchMapper patchMapper;
    @Autowired private CrmCustomerServiceMapper customerServiceMapper;
    @Autowired private CrmProjectHandoverMapper handoverMapper;
    @Autowired private CrmMojiadiMapper mojiadiMapper;

    /** Card 1: 已完成统计（按数据中人员归属，根据角色dataScope控制可见范围） */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/completedStats")
    public AjaxResult completedStats()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (loginUser.getUser().isAdmin())
        {
            return success(completedWithContractScope(null, null, null));
        }
        String nickName = loginUser.getUser().getNickName();
        Long deptId = loginUser.getDeptId();
        // 取最大权限的dataScope（值越小权限越大）
        String dataScope = "5";
        for (SysRole role : loginUser.getUser().getRoles())
        {
            if (role.getDataScope() != null && role.getDataScope().compareTo(dataScope) < 0)
            {
                dataScope = role.getDataScope();
            }
        }
        return success(completedWithContractScope(dataScope, nickName, deptId));
    }

    private Map<String, Object> completedWithContractScope(String dataScope, String nickName, Long deptId)
    {
        Map<String, Object> result = new LinkedHashMap<>(dashboardService.getCompletedStats(dataScope, nickName, deptId));
        try (CrmContractDashboardScope ignored = new CrmContractDashboardScope(null))
        {
            Object contract = dashboardService.getCompletedStats(dataScope, nickName, deptId).get("xinqian");
            if (contract == null) result.remove("xinqian"); else result.put("xinqian", contract);
        }
        return result;
    }

    /** 新签统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/contractOptions")
    public AjaxResult contractOptions()
    {
        return success(CrmContractDashboardScope.options());
    }

    /** 同一请求范围内生成新签全部区块，防止汇总和已完成快照使用不同人员范围。 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/contractOverview")
    public AjaxResult contractOverview(@RequestParam Map<String, String> filters)
    {
        try (CrmContractDashboardScope ignored = new CrmContractDashboardScope(filters))
        {
            Map<String, Object> result = new LinkedHashMap<>(dashboardService.getContractStats(com.ruoyi.system.utils.CrmDashboardYearScope.year(), filters.get("focusRanges")));
            result.put("completed", dashboardService.getCompletedStats(null, null, null));
            result.put("selectedYear", com.ruoyi.system.utils.CrmDashboardYearScope.year());
            result.put("anomalies", dashboardService.getAnomalyStats("contract"));
            return success(result);
        }
    }

    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/contractClassification")
    public AjaxResult contractClassification(@RequestParam String metricKey, @RequestParam Map<String, String> filters)
    {
        String field = filters.getOrDefault("groupBy", metricKey.equals("contract_completed") || metricKey.equals("contract_category_period_forecast") ? "category" : "focus");
        if (!Set.of("category", "focus", "responsible", "customerName", "productModule", "productName").contains(field))
            throw new com.ruoyi.common.exception.ServiceException("分类字段无效");
        List<Map<String, Object>> rows = dashboardDetailService.getDetailRows("contract", metricKey, filters);
        Map<String, List<Map<String, Object>>> groups = rows.stream().collect(Collectors.groupingBy(row -> Objects.toString(row.get(field), ""), LinkedHashMap::new, Collectors.toList()));
        List<Map<String, Object>> classified = new ArrayList<>();
        groups.forEach((value, records) -> {
            Map<String, Object> group = contractClassificationTotal(records);
            group.put("value", value);
            group.put("label", value.isBlank() ? "未填写" : value);
            classified.add(group);
        });
        return success(Map.of("rows", classified, "total", contractClassificationTotal(rows), "groupBy", field));
    }

    static Map<String, Object> contractClassificationTotal(List<Map<String, Object>> rows)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("recordCount", rows.size());
        result.put("contractCount", rows.stream().map(row -> {
            String number = Objects.toString(row.get("contractNo"), "").trim();
            return !number.isEmpty() ? "NO:" + number : "FALLBACK:" + Objects.toString(row.get("customerName"), "")
                + "|" + Objects.toString(row.get("category"), "") + "|" + Objects.toString(row.get("date"), "");
        }).distinct().count());
        result.put("customerCount", rows.stream().map(row -> Objects.toString(row.get("customerName"), "").trim()).filter(value -> !value.isEmpty()).distinct().count());
        for (String key : List.of("amount", "estimatedAmount", "actualAmount", "diffAmount"))
            result.put(key, rows.stream().map(row -> new BigDecimal(Objects.toString(row.get(key), "0"))).reduce(BigDecimal.ZERO, BigDecimal::add));
        return result;
    }

    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/queryOptions")
    public AjaxResult queryOptions(@RequestParam String moduleType)
    {
        return success(CrmDashboardQueryScope.options(moduleType));
    }

    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/overview")
    public AjaxResult overview(@RequestParam String moduleType, @RequestParam Map<String, String> filters)
    {
        try (CrmDashboardQueryScope ignored = new CrmDashboardQueryScope(moduleType, filters))
        {
            int year = com.ruoyi.system.utils.CrmDashboardYearScope.year();
            Map<String, Object> result = new LinkedHashMap<>(switch (moduleType) {
                case "invoice" -> dashboardService.getInvoiceStats(year);
                case "payment" -> dashboardService.getPaymentStats(year);
                case "issue" -> dashboardService.getIssueStats();
                case "patch" -> dashboardService.getPatchStats(year);
                case "service" -> dashboardService.getServiceStats(year);
                case "handover" -> dashboardService.getHandoverStats(year);
                case "mojiadi" -> dashboardService.getMojiadiStats();
                case "business_lead" -> dashboardService.getBusinessLeadStats();
                case "bid_info" -> dashboardService.getBidInfoStats();
                case "business_promotion" -> dashboardService.getBusinessPromotionStats(true, filters.get("promotionType"));
                case "market_promotion" -> marketPromotionService.dashboardOverview();
                default -> throw new com.ruoyi.common.exception.ServiceException("看板模块无效");
            });
            result.put("selectedYear", year);
            if ("market_promotion".equals(moduleType) && "true".equals(filters.get("taskAnalysis"))) result.put("taskAnalysis", marketPromotionService.dashboardTaskAnalysis());
            if (Set.of("invoice", "payment").contains(moduleType)) result.put("completed", dashboardService.getCompletedStats(null, null, null));
            if (Set.of("invoice", "payment", "issue", "patch", "handover").contains(moduleType)) {
                Map<String, Object> anomalies = new LinkedHashMap<>(dashboardService.getAnomalyStats(moduleType));
                List<Map<String, Object>> records = dashboardDetailService.getDetailRows(moduleType, moduleType + "_anomaly", filters);
                Map<String, Object> total = classificationTotal(records);
                anomalies.put("totalCount", records.size());
                anomalies.put("totalCustomerCount", total.get("customerCount"));
                anomalies.put("totalAmount", total.get("amount"));
                result.put("anomalies", anomalies);
            }
            return success(result);
        }
    }

    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/marketResearchPivot/{id}")
    public AjaxResult marketResearchPivot(@PathVariable Long id, @RequestParam Map<String, String> filters)
    {
        try (CrmDashboardQueryScope ignored = new CrmDashboardQueryScope("market_promotion", filters))
        {
            return success(marketPromotionService.dashboardPivot(id, filters));
        }
    }

    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/classification")
    public AjaxResult classification(@RequestParam String moduleType, @RequestParam String metricKey, @RequestParam Map<String, String> filters)
    {
        if (!CrmDashboardQueryScope.supports(moduleType) || !metricKey.startsWith(("bid_info".equals(moduleType) ? "bid" : moduleType) + "_"))
            throw new com.ruoyi.common.exception.ServiceException("看板指标无效");
        String field = filters.getOrDefault("groupBy", switch (moduleType) {
            case "issue", "handover" -> "status"; case "patch" -> "productModule"; case "service" -> "serviceType";
            case "mojiadi" -> "maintainType"; case "business_lead" -> "statusCategory";
            case "bid_info" -> "customerName"; case "business_promotion" -> "publicationName"; case "market_promotion" -> "taskName"; default -> "category";
        });
        if (!CrmDashboardQueryScope.classificationFields(moduleType).contains(field)) throw new com.ruoyi.common.exception.ServiceException("分类字段无效");
        List<Map<String, Object>> rows = dashboardDetailService.getDetailRows(moduleType, metricKey, filters);
        return success(classifyRows(moduleType, field, rows));
    }

    static Map<String, Object> classifyRows(String moduleType, String field, List<Map<String, Object>> rows)
    {
        Map<String, List<Map<String, Object>>> groups = rows.stream().collect(Collectors.groupingBy(row -> Objects.toString(row.get(field), ""), LinkedHashMap::new, Collectors.toList()));
        List<Map<String, Object>> classified = new ArrayList<>();
        groups.forEach((value, records) -> {
            Map<String, Object> group = moduleClassificationTotal(moduleType, records);
            group.put("value", value); group.put("label", value.isBlank() ? "未填写" : value); classified.add(group);
        });
        return Map.of("rows", classified, "total", moduleClassificationTotal(moduleType, rows), "groupBy", field);
    }

    static Map<String, Object> moduleClassificationTotal(String module, List<Map<String, Object>> rows)
    {
        if ("market_promotion".equals(module)) return com.ruoyi.system.service.CrmMarketResearchService.summarize(rows);
        Map<String, Object> total = classificationTotal(rows);
        if ("bid_info".equals(module)) {
            total.put("recordCount", rows.stream().map(row -> Objects.toString(row.get("sourceKey"), Objects.toString(row.get("id")))).distinct().count());
            total.put("amount", rows.stream().map(row -> new BigDecimal(Objects.toString(row.get("amount"), Objects.toString(row.get("bidAmount"), "0")))).reduce(BigDecimal.ZERO, BigDecimal::add));
        }
        if ("business_promotion".equals(module)) {
            total.put("publicationCount", rows.stream().map(row -> Objects.toString(row.get("publicationName"), "").trim()).filter(value -> !value.isEmpty()).distinct().count());
            total.put("productCount", rows.stream().map(row -> Objects.toString(row.get("productModule"), "").trim()).filter(value -> !value.isEmpty()).distinct().count());
            total.put("amount", rows.stream().map(row -> new BigDecimal(Objects.toString(row.get("dealPrice"), "0"))).reduce(BigDecimal.ZERO, BigDecimal::add));
        }
        return total;
    }

    static Map<String, Object> classificationTotal(List<Map<String, Object>> rows)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("recordCount", rows.size());
        result.put("customerCount", rows.stream().map(row -> Objects.toString(row.get("customerName"), "").trim()).filter(value -> !value.isEmpty()).distinct().count());
        result.put("amount", rows.stream().map(row -> new BigDecimal(Objects.toString(row.get("amount"), "0"))).reduce(BigDecimal.ZERO, BigDecimal::add));
        return result;
    }

    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/contractStats")
    public AjaxResult contractStats(@RequestParam(required = false) Integer year,
                                   @RequestParam(required = false) String focusRanges)
    {
        int y = year != null ? year : com.ruoyi.system.utils.CrmDashboardYearScope.year();
        try (CrmContractDashboardScope ignored = new CrmContractDashboardScope(null))
        {
            return success(dashboardService.getContractStats(y, focusRanges));
        }
    }

    /** 开票统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/invoiceStats")
    public AjaxResult invoiceStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : com.ruoyi.system.utils.CrmDashboardYearScope.year();
        return success(dashboardService.getInvoiceStats(y));
    }

    /** 回款统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/paymentStats")
    public AjaxResult paymentStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : com.ruoyi.system.utils.CrmDashboardYearScope.year();
        return success(dashboardService.getPaymentStats(y));
    }

    /** 售后问题统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/issueStats")
    public AjaxResult issueStats()
    {
        return success(dashboardService.getIssueStats());
    }

    /** 补丁推送统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/patchStats")
    public AjaxResult patchStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : com.ruoyi.system.utils.CrmDashboardYearScope.year();
        return success(dashboardService.getPatchStats(y));
    }

    /** 客户服务统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/serviceStats")
    public AjaxResult serviceStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : com.ruoyi.system.utils.CrmDashboardYearScope.year();
        return success(dashboardService.getServiceStats(y));
    }

    /** 结项转售后统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/handoverStats")
    public AjaxResult handoverStats(@RequestParam(required = false) Integer year)
    {
        int y = year != null ? year : com.ruoyi.system.utils.CrmDashboardYearScope.year();
        return success(dashboardService.getHandoverStats(y));
    }

    /** 摸家底统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/mojiadiStats")
    public AjaxResult mojiadiStats()
    {
        return success(dashboardService.getMojiadiStats());
    }

    /** 线索跟进统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/businessLeadStats")
    public AjaxResult businessLeadStats()
    {
        return success(dashboardService.getBusinessLeadStats());
    }

    /** 中标信息统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/bidInfoStats")
    public AjaxResult bidInfoStats()
    {
        return success(dashboardService.getBidInfoStats());
    }

    /** 商务推广统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/businessPromotionStats")
    public AjaxResult businessPromotionStats(@RequestParam(defaultValue = "false") boolean byPublication,
                                          @RequestParam(required = false) String promotionType)
    {
        return success(dashboardService.getBusinessPromotionStats(byPublication, promotionType));
    }

    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/detail")
    public AjaxResult detail(@RequestParam(defaultValue = "contract") String moduleType,
                             @RequestParam(required = false) String metricKey,
                             @RequestParam(defaultValue = "false") boolean includeTotal,
                             @RequestParam Map<String, String> filters)
    {
        filters.remove("moduleType");
        filters.remove("metricKey");
        filters.remove("includeTotal");
        if (includeTotal) filters.put("includeTotal", "true");
        List<Map<String, Object>> rows = dashboardDetailService.getDetailRows(moduleType, metricKey, filters);
        Map<String, Object> result = new LinkedHashMap<>();
        if (includeTotal)
        {
            Object total = rows.isEmpty() ? null : rows.get(0).get("reportTotal");
            rows.forEach(row -> row.remove("reportTotal"));
            result.put("total", total == null ? rows.size() : total);
        }
        result.put("rows", rows);
        result.put("columns", dashboardDetailService.getDetailColumns(moduleType, metricKey, filters).entrySet().stream()
            .map(column -> Map.of("key", column.getKey(), "title", column.getValue())).toList());
        return success(result);
    }

    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/detail/export")
    public void exportDetail(@RequestParam(defaultValue = "contract") String moduleType,
                             @RequestParam(required = false) String metricKey,
                             @RequestParam Map<String, String> filters,
                             HttpServletResponse response) throws IOException
    {
        filters.remove("moduleType");
        filters.remove("metricKey");
        filters.remove("includeTotal");
        String keyword = filters.remove("keyword");
        List<Map<String, Object>> rows = dashboardDetailService.getDetailRows(moduleType, metricKey, filters);
        if (keyword != null && !keyword.isBlank())
        {
            List<String> terms = java.util.Arrays.stream(keyword.split(","))
                .map(term -> term.trim().toLowerCase(java.util.Locale.ROOT)).filter(term -> !term.isEmpty()).toList();
            rows = rows.stream().filter(row -> terms.stream().allMatch(term -> row.values().stream()
                .anyMatch(value -> value != null && (value instanceof java.util.Date date
                    ? com.ruoyi.common.utils.poi.CrmExcelDates.format(date)
                    : value instanceof LocalDateTime dateTime ? dateTime.toLocalDate().toString()
                    : value.toString()).toLowerCase(java.util.Locale.ROOT).contains(term)))).toList();
        }
        Map<String, String> columns = dashboardDetailService.getDetailColumns(moduleType, metricKey, filters);
        Set<String> dates = Set.of("closeTime", "submitTime", "expectedDate", "expectedSignDate", "invoiceDueDate", "paymentDueDate", "expectedInvoiceTime", "expectedPaymentTime", "expectedChangeTime", "maintainStart", "maintainEnd", "date", "patchNotifyTime", "patchPushTime", "suggestUpdateTime", "customerUpdateTime", "deadlineDate", "completionTime", "expectedCompletionTime", "flowArriveTime", "bidDate", "decisionMakerStakeDate", "competitorStakeDate", "higherPricePlanStakeDate", "winningPlanStakeDate", "influenceDecisionMakerStakeDate", "notificationDate", "lastActionDate", "nextContactDate", "dispatchedAt");
        com.ruoyi.common.utils.poi.ExcelUtil.exportTable(response, new ArrayList<>(columns.values()),
            columns.keySet().stream().map(key -> dates.contains(key) ? "date" : Set.of("createTime", "updateTime", "actionTime").contains(key) ? "datetime" : "auto").toList(),
            rows.stream().map(row -> columns.keySet().stream().map(row::get).toList()).toList());
    }

    /** 仅将客户端已可见的聚合表转成 xlsx，不查询或写入业务数据。 */
    @PostMapping("/table/export")
    @PreAuthorize("@ss.hasPermi('system:dashboard:list') or @ss.hasPermi('system:bidInfo:list')")
    public void exportTable(@RequestBody TableExport table, HttpServletResponse response) throws IOException
    {
        com.ruoyi.common.utils.poi.ExcelUtil.exportTable(response, table.headers(), table.types(), table.rows());
    }

    public record TableExport(List<String> headers, List<String> types, List<List<Object>> rows) {}

    /** 环比同比趋势数据 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/anomalyTrend")
    public AjaxResult anomalyTrend(
        @RequestParam String module,
        @RequestParam(required = false, defaultValue = "12") Integer months)
    {
        if ("contract".equals(module)) try (CrmContractDashboardScope ignored = new CrmContractDashboardScope(null))
        {
            return success(dashboardService.getAnomalyTrend(module, months));
        }
        return success(dashboardService.getAnomalyTrend(module, months));
    }

    /** 异常统计卡片：按 等级×具体分类 分组 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/anomalyStats")
    public AjaxResult anomalyStats(@RequestParam String module)
    {
        if ("contract".equals(module)) try (CrmContractDashboardScope ignored = new CrmContractDashboardScope(null))
        {
            return success(dashboardService.getAnomalyStats(module));
        }
        return success(dashboardService.getAnomalyStats(module));
    }

    /** Card 3: 开票变更统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/invoiceChangeStats")
    public AjaxResult invoiceChangeStats()
    {
        return success(dashboardService.getInvoiceChangeStats());
    }

    /** Card 3: 回款变更统计 */
    @PreAuthorize("@ss.hasPermi('system:dashboard:list')")
    @GetMapping("/paymentChangeStats")
    public AjaxResult paymentChangeStats()
    {
        return success(dashboardService.getPaymentChangeStats());
    }
}
