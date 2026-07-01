package com.ruoyi.system.controller;

import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.ICrmDashboardService;
import com.ruoyi.system.service.ICrmPivotConfigService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 周报分析Controller
 */
@RestController
@RequestMapping("/crm/weeklyAnalysis")
public class CrmWeeklyAnalysisController extends BaseController
{
    private static final String[] FOCUS_ORDER = {"2周", "4周", "6周", "已超期"};
    private static final String[] CONTRACT_FORECAST_ORDER = {"2周", "4周", "6周", "60天内", "90天内", "已超期"};
    private static final String[] CHANGE_FORECAST_ORDER = {"2周", "4周", "6周", "已超期"};
    private static final String NEED_CHANGE_YES = "需要变更";
    private static final String NEED_CHANGE_NO = "无需变更";
    private static final String UNCLASSIFIED = "未分类";
    // DateTimeFormatter 线程安全，替代非线程安全的 SimpleDateFormat（静态字段在并发请求下会日期错乱）
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    private ICrmPivotConfigService pivotConfigService;

    @Autowired
    private ICrmDashboardService dashboardService;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private CrmContractMapper contractMapper;

    @Autowired
    private CrmInvoiceMapper invoiceMapper;

    @Autowired
    private CrmPaymentMapper paymentMapper;

    @Autowired
    private CrmIssueMapper issueMapper;

    @Autowired
    private CrmPatchMapper patchMapper;

    @Autowired
    private CrmCustomerServiceMapper customerServiceMapper;

    @Autowired
    private CrmCustomerServiceDoneMapper customerServiceDoneMapper;

    @Autowired
    private CrmProjectHandoverMapper projectHandoverMapper;

    @Autowired
    private CrmMojiadiMapper mojiadiMapper;

    @Autowired
    private CrmWeeklySnapshotMapper weeklySnapshotMapper;

    /** 老板周会视角：聚合当前模块的结论、卡片、风险和趋势 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/overview")
    public AjaxResult overview(@RequestParam(defaultValue = "contract") String moduleType,
                               @RequestParam(defaultValue = "year") String range,
                               @RequestParam(required = false) Integer year,
                               @RequestParam(required = false) String manager,
                               @RequestParam(required = false) String customerName)
    {
        int y = year != null ? year : LocalDate.now().getYear();
        Map<String, Object> completed = getCompletedStatsForCurrentUser();
        // 是否可展示周报分析：以"本周本模块在管辖范围内是否有人显式提交"为准。
        // 不能再用"提交人业务数据是否非空"判断——当提交人（如管理员/上级）本身不在 responsible 名单时，
        // 即便已提交并汇总，过滤后的业务数据也会为空，导致提交+汇总后仍被误判为"无周报数据"。
        boolean hasWeeklyData = !getSubmittedNames(moduleType).isEmpty();
        Map<String, Object> submittedModuleData = buildSubmittedModuleData(moduleType, manager, customerName);
        Map<String, Object> moduleData = hasWeeklyData
            ? enrich246AnalysisData(moduleType, submittedModuleData, manager, customerName)
            : new LinkedHashMap<>();
        if (hasWeeklyData)
        {
            List<Map<String, Object>> weeklyAnomalyStats = buildWeeklyAnomalyStats(moduleType, manager, customerName);
            if (!weeklyAnomalyStats.isEmpty())
            {
                moduleData.put("weeklyAnomalyStats", weeklyAnomalyStats);
            }
        }
        List<CrmWeeklyTrend> trend = weeklyReportService.getTrend(12);
        CrmWeeklySnapshot snapshot = getCurrentSnapshot();
        Map<String, Object> snapshotSummary = parseSnapshotSummary(snapshot);
        List<Map<String, Object>> summaryCards = buildSummaryCards(moduleType, completed, moduleData);
        appendSnapshotCard(summaryCards, moduleType, snapshotSummary);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("moduleType", moduleType);
        result.put("range", range);
        result.put("year", y);
        result.put("manager", safe(manager));
        result.put("customerName", safe(customerName));
        result.put("currentWeek", weeklyReportService.getCurrentWeekKey());
        result.put("lastUpdated", LocalDateTime.now().format(DATE_TIME_FMT));
        result.put("hasWeeklyData", hasWeeklyData);
        result.put("summaryCards", summaryCards);
        result.put("sections", moduleData);
        result.put("completed", pickCompletedSection(moduleType, completed));
        result.put("weeklySnapshot", buildSnapshotInfo(snapshot, snapshotSummary));
        result.put("riskRanking", buildRiskRanking(moduleType, moduleData));
        result.put("trend", trend);
        result.put("drillableMetrics", buildDrillableMetrics(summaryCards));
        return success(result);
    }

    /** 关键数字下钻明细 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/detail")
    public AjaxResult detail(@RequestParam(defaultValue = "contract") String moduleType,
                             @RequestParam(required = false) String metricKey,
                             @RequestParam(defaultValue = "year") String range,
                             @RequestParam(required = false) Integer year,
                             @RequestParam(required = false) String manager,
                             @RequestParam(required = false) String customerName,
                             @RequestParam(required = false) String status,
                             @RequestParam(required = false) String focus,
                             @RequestParam(required = false) String needChange,
                             @RequestParam(required = false) String anomalyCategory,
                             @RequestParam(required = false) String anomalyDetail,
                             @RequestParam(required = false) String anomalySituation,
                             @RequestParam(required = false) String serviceType)
    {
        List<Map<String, Object>> rows = buildDetailRows(moduleType, metricKey, range, year, manager, customerName,
            status, focus, needChange, anomalyCategory, anomalyDetail, anomalySituation, serviceType);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", rows.size());
        result.put("generatedAt", LocalDateTime.now().format(DATE_TIME_FMT));
        return success(result);
    }

    /** 导出当前下钻明细 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/export")
    public void export(@RequestParam(defaultValue = "contract") String moduleType,
                       @RequestParam(required = false) String metricKey,
                       @RequestParam(defaultValue = "year") String range,
                       @RequestParam(required = false) Integer year,
                       @RequestParam(required = false) String manager,
                       @RequestParam(required = false) String customerName,
                       @RequestParam(required = false) String status,
                       @RequestParam(required = false) String focus,
                       @RequestParam(required = false) String needChange,
                       @RequestParam(required = false) String anomalyCategory,
                       @RequestParam(required = false) String anomalyDetail,
                       @RequestParam(required = false) String anomalySituation,
                       @RequestParam(required = false) String serviceType,
                       HttpServletResponse response) throws IOException
    {
        List<Map<String, Object>> rows = buildDetailRows(moduleType, metricKey, range, year, manager, customerName,
            status, focus, needChange, anomalyCategory, anomalyDetail, anomalySituation, serviceType);
        String fileName = URLEncoder.encode("周报分析明细_" + moduleType + ".csv", StandardCharsets.UTF_8);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=" + fileName);
        try (PrintWriter writer = response.getWriter())
        {
            writer.write('\ufeff');
            writeCsv(rows, writer);
        }
    }

    /** 获取模块原始数据（供前端做透视计算） */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/pivotData/{moduleType}")
    public AjaxResult getPivotData(@PathVariable String moduleType)
    {
        Object data;
        switch (moduleType)
        {
            case "contract":
                CrmContract contract = new CrmContract();
                CrmDataScopeUtils.setResponsibleScope(contract);
                data = contractMapper.selectCrmContractList(contract);
                break;
            case "invoice":
                CrmInvoice invoice = new CrmInvoice();
                CrmDataScopeUtils.setResponsibleScope(invoice);
                data = invoiceMapper.selectCrmInvoiceList(invoice);
                break;
            case "payment":
                CrmPayment payment = new CrmPayment();
                CrmDataScopeUtils.setResponsibleScope(payment);
                data = paymentMapper.selectCrmPaymentList(payment);
                break;
            case "issue":
                CrmIssue issue = new CrmIssue();
                CrmDataScopeUtils.setResponsibleScope(issue);
                data = issueMapper.selectIssueList(issue);
                break;
            case "patch":
                CrmPatch patch = new CrmPatch();
                CrmDataScopeUtils.setResponsibleScope(patch);
                data = patchMapper.selectCrmPatchList(patch);
                break;
            case "service":
            case "customer_service":
                CrmCustomerService service = new CrmCustomerService();
                CrmDataScopeUtils.setResponsibleScope(service);
                data = customerServiceMapper.selectList(service);
                break;
            case "handover":
                CrmProjectHandover handover = new CrmProjectHandover();
                CrmDataScopeUtils.setResponsibleScope(handover);
                data = projectHandoverMapper.selectList(handover);
                break;
            case "mojiadi":
                CrmMojiadi mojiadi = new CrmMojiadi();
                CrmDataScopeUtils.setResponsibleScope(mojiadi);
                data = mojiadiMapper.selectList(mojiadi);
                break;
            default:
                data = Collections.emptyList();
        }
        return success(data);
    }

    /** 获取模块可用字段列表 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/pivotFields/{moduleType}")
    public AjaxResult getPivotFields(@PathVariable String moduleType)
    {
        List<Map<String, String>> fields = new ArrayList<>();
        String[][] fieldDefs;
        switch (moduleType)
        {
            case "contract":
                fieldDefs = new String[][]{
                    {"responsible","负责人","string"},{"customerName","客户名称","string"},
                    {"productMode","产品模块","string"},{"contractNo","合同编号","string"},
                    {"focus","关注标识","string"},{"currentStatus","当前状态","string"},
                    {"estimatedAmount","预计金额","number"},{"actualAmount","实际金额","number"},
                    {"diffAmount","差异金额","number"},{"signDate","签署日期","date"},
                    {"maintainStart","维护开始","date"},{"maintainEnd","维护结束","date"}
                };
                break;
            case "invoice":
                fieldDefs = new String[][]{
                    {"responsible","负责人","string"},{"customerName","客户名称","string"},
                    {"contractNo","合同编号","string"},{"invoiceAmount","开票金额","number"},
                    {"invoiced","已开票","string"},{"invoiceDate","开票日期","date"},
                    {"focus","关注标识","string"},{"paymentType","款项类型","string"}
                };
                break;
            case "payment":
                fieldDefs = new String[][]{
                    {"responsible","负责人","string"},{"customerName","客户名称","string"},
                    {"contractNo","合同编号","string"},{"amount","回款金额","number"},
                    {"paymentDate","回款日期","date"},{"paymentRound","回款笔次","string"},
                    {"focus","关注标识","string"},{"paymentType","款项类型","string"}
                };
                break;
            case "issue":
                fieldDefs = new String[][]{
                    {"primaryResponsible","首要责任人","string"},{"customerName","客户名称","string"},
                    {"issueStatus","问题状态","string"},{"anomalySituation","异常情况","string"},
                    {"issueCategory","问题类型","string"},{"followResponsibility","跟进责任","string"},
                    {"retainDays","留存天数","number"},{"issueNo","问题编号","string"},
                    {"title","标题","string"},{"submitTime","提出时间","date"}
                };
                break;
            case "patch":
                fieldDefs = new String[][]{
                    {"serviceManager","客服经理","string"},{"customerName","客户名称","string"},
                    {"productModule","产品模块","string"},{"version","版本","string"},
                    {"patchVersion","补丁版本","string"},{"receiver","接收人","string"},
                    {"receiverConfirmed","是否确认","string"},{"updated","是否已更新","string"}
                };
                break;
            case "service":
            case "customer_service":
                fieldDefs = new String[][]{
                    {"responsible","客户经理","string"},{"customerName","客户名称","string"},
                    {"customerGrade","客户等级","string"},{"visitFreq","回访应完成","number"},
                    {"visitDoneCount","回访已完成","number"},{"inspectionFreq","巡检应完成","number"},
                    {"inspectionDoneCount","巡检已完成","number"},{"issueTrackingFreq","问题追踪应完成","number"},
                    {"issueTrackingDoneCount","问题追踪已完成","number"},{"serviceReportFreq","服务报告应完成","number"},
                    {"serviceReportDoneCount","服务报告已完成","number"}
                };
                break;
            case "handover":
                fieldDefs = new String[][]{
                    {"serviceManager","客服经理","string"},{"customerName","客户名称","string"},
                    {"projectNo","项目编号","string"},{"projectName","项目名称","string"},
                    {"projectManager","项目经理","string"},{"flowStatus","流程状态","string"},
                    {"flowArriveTime","流程到达时间","date"},{"flowHandleTime","流程处理时间","date"}
                };
                break;
            case "mojiadi":
                fieldDefs = new String[][]{
                    {"serviceManager","客服经理","string"},{"focusType","关注类型","string"},
                    {"maintainType","维护类型","string"},{"adjustContent","调整内容","string"},
                    {"beforeCustomerName","调整前客户","string"},{"afterCustomerName","调整后客户","string"},
                    {"beforeProductName","调整前产品","string"},{"afterProductName","调整后产品","string"},
                    {"beforeUsageStatus","调整前在用状态","string"},{"afterUsageStatus","调整后在用状态","string"}
                };
                break;
            default:
                fieldDefs = new String[0][];
        }
        for (String[] fd : fieldDefs)
        {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("field", fd[0]);
            f.put("title", fd[1]);
            f.put("type", fd[2]);
            fields.add(f);
        }
        return success(fields);
    }

    /** 加载透视配置 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @GetMapping("/pivotConfig/{moduleType}")
    public AjaxResult getPivotConfig(@PathVariable String moduleType)
    {
        Long userId = SecurityUtils.getUserId();
        CrmPivotConfig config = pivotConfigService.getConfig(userId, "weekly_analysis", moduleType);
        return success(config);
    }

    /** 保存透视配置 */
    @PreAuthorize("@ss.hasPermi('system:weekly:list')")
    @PutMapping("/pivotConfig/{moduleType}")
    public AjaxResult savePivotConfig(@PathVariable String moduleType, @RequestBody Map<String, String> body)
    {
        Long userId = SecurityUtils.getUserId();
        pivotConfigService.saveConfig(userId, "weekly_analysis", moduleType, body.get("configJson"));
        return success();
    }

    private Map<String, Object> getCompletedStatsForCurrentUser()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (loginUser.getUser().isAdmin())
        {
            return dashboardService.getCompletedStats(null, null, null);
        }
        String dataScope = "5";
        if (loginUser.getUser().getRoles() != null)
        {
            for (SysRole role : loginUser.getUser().getRoles())
            {
                if (role.getDataScope() != null && role.getDataScope().compareTo(dataScope) < 0)
                {
                    dataScope = role.getDataScope();
                }
            }
        }
        return dashboardService.getCompletedStats(dataScope, loginUser.getUser().getNickName(), loginUser.getDeptId());
    }

    @SuppressWarnings("unchecked")
    private Object pickCompletedSection(String moduleType, Map<String, Object> completed)
    {
        if (completed == null) return null;
        if ("contract".equals(moduleType)) return completed.get("xinqian");
        if ("invoice".equals(moduleType)) return completed.get("kaipiao");
        if ("payment".equals(moduleType)) return completed.get("huikuan");
        return null;
    }

    private Map<String, Object> buildSubmittedModuleData(String moduleType, String manager, String customerName)
    {
        String module = normalizeModule(moduleType);
        Set<String> submitters = getSubmittedNames(module);
        if (submitters.isEmpty()) return new LinkedHashMap<>();

        switch (module)
        {
            case "contract":
                return buildSubmittedContractData(submitters, manager, customerName);
            case "invoice":
                return buildSubmittedInvoiceData(submitters, manager, customerName);
            case "payment":
                return buildSubmittedPaymentData(submitters, manager, customerName);
            case "issue":
                return buildSubmittedIssueData(submitters, manager, customerName);
            case "handover":
                return buildSubmittedHandoverData(submitters, manager, customerName);
            case "service":
                return buildSubmittedServiceData(submitters, manager, customerName);
            case "patch":
                return buildSubmittedPatchData(submitters, manager, customerName);
            case "mojiadi":
                return buildSubmittedMojiadiData(submitters, manager, customerName);
            default:
                return new LinkedHashMap<>();
        }
    }

    private Map<String, Object> enrich246AnalysisData(String moduleType, Map<String, Object> moduleData, String manager, String customerName)
    {
        Map<String, Object> data = moduleData == null ? new LinkedHashMap<>() : new LinkedHashMap<>(moduleData);
        String module = normalizeModule(moduleType);
        if ("contract".equals(module))
        {
            List<CrmContract> rows = queryContractAnalysisRows(manager, customerName);
            data.put("forecastByFocus", buildContractForecastByFocus(rows));
        }
        else if ("invoice".equals(module))
        {
            List<CrmInvoice> rows = queryInvoiceAnalysisRows(manager, customerName);
            data.put("forecast", buildInvoiceForecast(rows));
            data.put("changeForecast", buildInvoiceChangeForecast(rows));
            data.put("needChangeCount", countInvoiceNeedChange(rows));
        }
        else if ("payment".equals(module))
        {
            List<CrmPayment> rows = queryPaymentAnalysisRows(manager, customerName);
            data.put("forecast", buildPaymentForecast(rows));
            data.put("changeForecast", buildPaymentChangeForecast(rows));
            data.put("needChangeCount", countPaymentNeedChange(rows));
        }
        return data;
    }

    private List<Map<String, Object>> buildWeeklyAnomalyStats(String moduleType, String manager, String customerName)
    {
        String module = normalizeModule(moduleType);
        if ("issue".equals(module)) return buildWeeklyIssueSituationStats(manager, customerName);
        if ("handover".equals(module)) return buildWeeklyHandoverSituationStats(manager, customerName);
        return Collections.emptyList();
    }

    private List<Map<String, Object>> buildWeeklyIssueSituationStats(String manager, String customerName)
    {
        CrmIssue q = new CrmIssue();
        q.setPrimaryResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        CrmDataScopeUtils.setResponsibleScope(q);

        Set<String> submitters = getSubmittedNames("issue");
        if (submitters.isEmpty()) return Collections.emptyList();
        List<CrmIssue> submittedRows = new ArrayList<>();
        for (CrmIssue issue : issueMapper.selectIssueList(q))
        {
            if (matchesSubmitted(submitters, issue.getPrimaryResponsible())) submittedRows.add(issue);
        }

        Map<String, Map<String, Object>> stats = new LinkedHashMap<>();
        for (CrmIssue issue : submittedRows)
        {
            String situation = classificationValue(issue.getAnomalySituation());
            Map<String, Object> row = stats.computeIfAbsent(situation, k -> statRow("situation", k));
            addCount(row, "count", 1);
        }
        return new ArrayList<>(stats.values());
    }

    private List<Map<String, Object>> buildWeeklyHandoverSituationStats(String manager, String customerName)
    {
        CrmProjectHandover q = new CrmProjectHandover();
        q.setServiceManager(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        CrmDataScopeUtils.setResponsibleScope(q);

        Set<String> submitters = getSubmittedNames("handover");
        if (submitters.isEmpty()) return Collections.emptyList();
        List<CrmProjectHandover> submittedRows = new ArrayList<>();
        for (CrmProjectHandover handover : projectHandoverMapper.selectList(q))
        {
            if (matchesSubmitted(submitters, handover.getServiceManager())) submittedRows.add(handover);
        }

        Map<String, Map<String, Object>> stats = new LinkedHashMap<>();
        for (CrmProjectHandover handover : submittedRows)
        {
            String situation = handoverAnomalySituation(handover);
            if (isBlank(situation)) continue;
            Map<String, Object> row = stats.computeIfAbsent(situation, k -> statRow("situation", k));
            addCount(row, "count", 1);
        }
        return new ArrayList<>(stats.values());
    }

    private List<CrmContract> queryContractAnalysisRows(String manager, String customerName)
    {
        CrmContract q = new CrmContract();
        q.setResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        CrmDataScopeUtils.setResponsibleScope(q);
        Set<String> submitters = getSubmittedNames("contract");
        if (submitters.isEmpty()) return Collections.emptyList();
        List<CrmContract> submittedRows = new ArrayList<>();
        for (CrmContract c : contractMapper.selectCrmContractList(q))
        {
            if (matchesSubmitted(submitters, c.getResponsible())) submittedRows.add(c);
        }
        return submittedRows;
    }

    private List<CrmInvoice> queryInvoiceAnalysisRows(String manager, String customerName)
    {
        CrmInvoice q = new CrmInvoice();
        q.setResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        CrmDataScopeUtils.setResponsibleScope(q);
        Set<String> submitters = getSubmittedNames("invoice");
        if (submitters.isEmpty()) return Collections.emptyList();
        List<CrmInvoice> submittedRows = new ArrayList<>();
        for (CrmInvoice inv : invoiceMapper.selectCrmInvoiceList(q))
        {
            if (!inOrder(CHANGE_FORECAST_ORDER, inv.getFocus())) continue;
            if (matchesSubmitted(submitters, inv.getResponsible())) submittedRows.add(inv);
        }
        return submittedRows;
    }

    private List<CrmPayment> queryPaymentAnalysisRows(String manager, String customerName)
    {
        CrmPayment q = new CrmPayment();
        q.setResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        CrmDataScopeUtils.setResponsibleScope(q);
        Set<String> submitters = getSubmittedNames("payment");
        if (submitters.isEmpty()) return Collections.emptyList();
        List<CrmPayment> submittedRows = new ArrayList<>();
        for (CrmPayment pay : paymentMapper.selectCrmPaymentList(q))
        {
            if (!inOrder(CHANGE_FORECAST_ORDER, pay.getFocus())) continue;
            if (matchesSubmitted(submitters, pay.getResponsible())) submittedRows.add(pay);
        }
        return submittedRows;
    }

    private List<Map<String, Object>> buildContractForecastByFocus(List<CrmContract> contracts)
    {
        Map<String, Map<String, Object>> forecast = new LinkedHashMap<>();
        for (String focus : CONTRACT_FORECAST_ORDER)
        {
            Map<String, Object> row = statRow("focus", focus);
            row.put("estimatedAmount", BigDecimal.ZERO);
            row.put("productCount", BigDecimal.ZERO);
            forecast.put(focus, row);
        }
        for (CrmContract c : contracts)
        {
            String focus = normalizeFocus(c.getFocus());
            if (!forecast.containsKey(focus)) continue;
            addAmountStat(forecast.get(focus), "productCount", "estimatedAmount", c.getEstimatedAmount(), BigDecimal.ONE);
        }
        return new ArrayList<>(forecast.values());
    }

    private List<Map<String, Object>> buildInvoiceForecast(List<CrmInvoice> invoices)
    {
        Map<String, Map<String, Object>> forecast = initFocusStats();
        for (CrmInvoice inv : invoices)
        {
            addForecastStat(forecast, normalizeFocus(inv.getFocus()), inv.getAmount(), inv.getPaymentRound());
        }
        return new ArrayList<>(forecast.values());
    }

    private List<Map<String, Object>> buildPaymentForecast(List<CrmPayment> payments)
    {
        Map<String, Map<String, Object>> forecast = initFocusStats();
        for (CrmPayment pay : payments)
        {
            addForecastStat(forecast, normalizeFocus(pay.getFocus()), pay.getAmount(), pay.getPaymentRound());
        }
        return new ArrayList<>(forecast.values());
    }

    private List<Map<String, Object>> buildInvoiceChangeForecast(List<CrmInvoice> invoices)
    {
        List<Map<String, Object>> groups = initChangeForecastGroups();
        Map<String, Map<String, Object>> byKey = flattenChangeForecast(groups);
        for (CrmInvoice inv : invoices)
        {
            addChangeForecastRow(byKey, changeGroup(inv.getNeedChange()), inv.getFocus(), inv.getAmount(), inv.getPaymentRound());
        }
        return groups;
    }

    private List<Map<String, Object>> buildPaymentChangeForecast(List<CrmPayment> payments)
    {
        List<Map<String, Object>> groups = initChangeForecastGroups();
        Map<String, Map<String, Object>> byKey = flattenChangeForecast(groups);
        for (CrmPayment pay : payments)
        {
            addChangeForecastRow(byKey, changeGroup(pay.getNeedChange()), pay.getFocus(), pay.getAmount(), pay.getPaymentRound());
        }
        return groups;
    }

    private List<Map<String, Object>> initChangeForecastGroups()
    {
        List<Map<String, Object>> groups = new ArrayList<>();
        for (String groupName : new String[]{NEED_CHANGE_NO, NEED_CHANGE_YES})
        {
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("key", groupName);
            group.put("rowType", "group");
            group.put("needChange", groupName);
            group.put("amount", BigDecimal.ZERO);
            group.put("roundCount", BigDecimal.ZERO);
            List<Map<String, Object>> children = new ArrayList<>();
            for (String focus : CHANGE_FORECAST_ORDER)
            {
                Map<String, Object> child = new LinkedHashMap<>();
                child.put("key", groupName + "_" + focus);
                child.put("rowType", "focus");
                child.put("needChange", groupName);
                child.put("focus", focus);
                child.put("amount", BigDecimal.ZERO);
                child.put("roundCount", BigDecimal.ZERO);
                children.add(child);
            }
            group.put("children", children);
            groups.add(group);
        }
        return groups;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Map<String, Object>> flattenChangeForecast(List<Map<String, Object>> groups)
    {
        Map<String, Map<String, Object>> byKey = new HashMap<>();
        for (Map<String, Object> group : groups)
        {
            byKey.put(String.valueOf(group.get("needChange")), group);
            for (Map<String, Object> child : (List<Map<String, Object>>) group.get("children"))
            {
                byKey.put(child.get("needChange") + "|" + child.get("focus"), child);
            }
        }
        return byKey;
    }

    private void addChangeForecastRow(Map<String, Map<String, Object>> byKey, String groupName, String focus, BigDecimal amount, String round)
    {
        focus = normalizeFocus(focus);
        if (!inOrder(CHANGE_FORECAST_ORDER, focus)) return;
        Map<String, Object> group = byKey.get(groupName);
        Map<String, Object> child = byKey.get(groupName + "|" + focus);
        if (group == null || child == null) return;
        group.put("amount", num(group, "amount").add(nz(amount)));
        group.put("roundCount", num(group, "roundCount").add(BigDecimal.ONE));
        child.put("amount", num(child, "amount").add(nz(amount)));
        child.put("roundCount", num(child, "roundCount").add(BigDecimal.ONE));
        if (!isBlank(round)) child.put("lastRound", round);
    }

    private BigDecimal countInvoiceNeedChange(List<CrmInvoice> rows)
    {
        BigDecimal total = BigDecimal.ZERO;
        for (CrmInvoice row : rows)
        {
            if (isNeedChangeYes(row.getNeedChange())) total = total.add(BigDecimal.ONE);
        }
        return total;
    }

    private BigDecimal countPaymentNeedChange(List<CrmPayment> rows)
    {
        BigDecimal total = BigDecimal.ZERO;
        for (CrmPayment row : rows)
        {
            if (isNeedChangeYes(row.getNeedChange())) total = total.add(BigDecimal.ONE);
        }
        return total;
    }

    private Map<String, Object> buildSubmittedContractData(Set<String> submitters, String manager, String customerName)
    {
        Map<String, Map<String, Object>> progress = new LinkedHashMap<>();
        String[] statuses = {"已完成", "待完成", "超期待完成", "正常待完成", "不能完成"};
        for (String status : statuses) progress.put(status, statRow("status", status));
        Map<String, Map<String, Object>> growth = new LinkedHashMap<>();
        List<Map<String, Object>> anomalies = new ArrayList<>();

        for (CrmContract c : contractMapper.selectCrmContractList(new CrmContract()))
        {
            if (!matchesSubmitted(submitters, c.getResponsible()) || !matchesText(c.getResponsible(), manager) || !matchesText(c.getCustomerName(), customerName)) continue;
            String status = contractProgressStatus(c);
            addAmountStat(progress.computeIfAbsent(status, k -> statRow("status", k)), "productCount", "estimatedAmount", c.getEstimatedAmount(), BigDecimal.ONE);
            String direction = isBlank(c.getAmountChangeDirection()) ? "持平" : c.getAmountChangeDirection();
            Map<String, Object> growthRow = growth.computeIfAbsent(direction, k -> statRow("growthType", k));
            addAmountStat(growthRow, "productCount", "estimatedAmount", c.getEstimatedAmount(), BigDecimal.ONE);
            growthRow.put("actualAmount", num(growthRow, "actualAmount").add(nz(c.getActualAmount())));
            growthRow.put("diffAmount", num(growthRow, "diffAmount").add(nz(c.getDiffAmount())));
            String focus = normalizeFocus(c.getFocus());
            if ("已超期".equals(focus) || "否".equals(c.getCanSign()) || nz(c.getDiffAmount()).compareTo(BigDecimal.ZERO) != 0)
            {
                Map<String, Object> row = basicRow(c.getResponsible(), c.getCustomerName(), status);
                row.put("productName", c.getProductMode());
                row.put("contractNo", c.getContractNo());
                row.put("focus", focus);
                row.put("situation", "已超期".equals(focus) ? "已超期" : c.getAmountChangeDirection());
                row.put("reason", c.getAmountChangeReason());
                anomalies.add(row);
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("forecastProgress", new ArrayList<>(progress.values()));
        data.put("growthStats", new ArrayList<>(growth.values()));
        data.put("anomalyDetails", anomalies);
        return data;
    }

    private Map<String, Object> buildSubmittedInvoiceData(Set<String> submitters, String manager, String customerName)
    {
        Map<String, Map<String, Object>> forecast = initFocusStats();
        List<Map<String, Object>> pendingChanges = new ArrayList<>();
        List<Map<String, Object>> anomalies = new ArrayList<>();
        for (CrmInvoice inv : invoiceMapper.selectCrmInvoiceList(new CrmInvoice()))
        {
            if (!matchesSubmitted(submitters, inv.getResponsible()) || !matchesText(inv.getResponsible(), manager) || !matchesText(inv.getCustomerName(), customerName)) continue;
            addForecastStat(forecast, inv.getFocus(), inv.getAmount(), inv.getPaymentRound());
            if ("是".equals(inv.getNeedChange()))
            {
                Map<String, Object> row = basicRow(inv.getResponsible(), inv.getCustomerName(), inv.getFocus());
                row.put("changeRound", inv.getPaymentRound());
                row.put("changeCount", inv.getChangeCount());
                row.put("afterTime", fmt(inv.getExpectedChangeTime()));
                row.put("reason", inv.getChangeReason());
                pendingChanges.add(row);
            }
            String focus = normalizeFocus(inv.getFocus());
            if ("已超期".equals(focus) || "是".equals(inv.getNeedChange()))
            {
                anomalies.add(invoicePaymentRiskRow(inv.getResponsible(), inv.getCustomerName(), inv.getContractNo(), inv.getPaymentRound(), focus, inv.getAmount(), inv.getChangeReason()));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("forecast", new ArrayList<>(forecast.values()));
        data.put("pendingChanges", pendingChanges);
        data.put("anomalyDetails", anomalies);
        return data;
    }

    private Map<String, Object> buildSubmittedPaymentData(Set<String> submitters, String manager, String customerName)
    {
        Map<String, Map<String, Object>> forecast = initFocusStats();
        List<Map<String, Object>> pendingChanges = new ArrayList<>();
        List<Map<String, Object>> anomalies = new ArrayList<>();
        for (CrmPayment pay : paymentMapper.selectCrmPaymentList(new CrmPayment()))
        {
            if (!matchesSubmitted(submitters, pay.getResponsible()) || !matchesText(pay.getResponsible(), manager) || !matchesText(pay.getCustomerName(), customerName)) continue;
            addForecastStat(forecast, pay.getFocus(), pay.getAmount(), pay.getPaymentRound());
            if ("是".equals(pay.getNeedChange()))
            {
                Map<String, Object> row = basicRow(pay.getResponsible(), pay.getCustomerName(), pay.getFocus());
                row.put("changeRound", pay.getPaymentRound());
                row.put("changeCount", pay.getChangeCount());
                row.put("afterTime", fmt(pay.getExpectedChangeTime()));
                row.put("reason", pay.getChangeReason());
                pendingChanges.add(row);
            }
            String focus = normalizeFocus(pay.getFocus());
            if ("已超期".equals(focus) || "是".equals(pay.getNeedChange()))
            {
                anomalies.add(invoicePaymentRiskRow(pay.getResponsible(), pay.getCustomerName(), pay.getContractNo(), pay.getPaymentRound(), focus, pay.getAmount(), pay.getChangeReason()));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("forecast", new ArrayList<>(forecast.values()));
        data.put("pendingChanges", pendingChanges);
        data.put("anomalyDetails", anomalies);
        return data;
    }

    private Map<String, Object> buildSubmittedIssueData(Set<String> submitters, String manager, String customerName)
    {
        Map<String, Map<String, Object>> statusSummary = new LinkedHashMap<>();
        Map<String, Map<String, Object>> byManager = new LinkedHashMap<>();
        List<Map<String, Object>> anomalies = new ArrayList<>();
        for (CrmIssue issue : issueMapper.selectIssueList(new CrmIssue()))
        {
            if (!submitters.contains(issue.getPrimaryResponsible()) || !matchesText(issue.getPrimaryResponsible(), manager) || !matchesText(issue.getCustomerName(), customerName)) continue;
            String status = safeValue(issue.getIssueStatus(), "未填状态");
            addCount(statusSummary.computeIfAbsent(status, k -> statRow("status", k)), "count", 1);
            Map<String, Object> managerRow = byManager.computeIfAbsent(safeValue(issue.getPrimaryResponsible(), "未分配"), k -> {
                Map<String, Object> row = statRow("manager", k);
                row.put("techSupport", BigDecimal.ZERO);
                row.put("customerVerify", BigDecimal.ZERO);
                row.put("rdProcessing", BigDecimal.ZERO);
                row.put("serviceComm", BigDecimal.ZERO);
                row.put("resolved", BigDecimal.ZERO);
                row.put("total", BigDecimal.ZERO);
                return row;
            });
            addCount(managerRow, "total", 1);
            if ("技术支持处理中".equals(status)) addCount(managerRow, "techSupport", 1);
            if ("客户验证中".equals(status)) addCount(managerRow, "customerVerify", 1);
            if ("研发处理中".equals(status)) addCount(managerRow, "rdProcessing", 1);
            if ("客服沟通中".equals(status)) addCount(managerRow, "serviceComm", 1);
            if ("已解决".equals(status)) addCount(managerRow, "resolved", 1);
            if (!isBlank(issue.getAnomalySituation()) || "挂起".equals(status) || ("已解决".equals(status) ? false : nz(issue.getRetainDays()).compareTo(BigDecimal.valueOf(30)) >= 0))
            {
                Map<String, Object> row = basicRow(issue.getPrimaryResponsible(), issue.getCustomerName(), status);
                row.put("issueNo", issue.getIssueNo());
                row.put("title", issue.getTitle());
                row.put("situation", issue.getAnomalySituation());
                row.put("reason", issue.getCause());
                row.put("date", fmt(issue.getSubmitTime()));
                anomalies.add(row);
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("statusSummary", new ArrayList<>(statusSummary.values()));
        data.put("byManager", new ArrayList<>(byManager.values()));
        data.put("anomalyDetails", anomalies);
        return data;
    }

    private Map<String, Object> buildSubmittedHandoverData(Set<String> submitters, String manager, String customerName)
    {
        Map<String, Map<String, Object>> statusStats = new LinkedHashMap<>();
        List<Map<String, Object>> anomalies = new ArrayList<>();
        for (CrmProjectHandover h : projectHandoverMapper.selectList(new CrmProjectHandover()))
        {
            if (!submitters.contains(h.getServiceManager()) || !matchesText(h.getServiceManager(), manager) || !matchesText(h.getCustomerName(), customerName)) continue;
            String status = safeValue(h.getFlowStatus(), "未填状态");
            addCount(statusStats.computeIfAbsent(status, k -> statRow("status", k)), "count", 1);
            String situation = handoverAnomalySituation(h);
            if (!isBlank(situation))
            {
                Map<String, Object> row = basicRow(h.getServiceManager(), h.getCustomerName(), status);
                row.put("projectNo", h.getProjectNo());
                row.put("projectName", h.getProjectName());
                row.put("projectManager", h.getProjectManager());
                row.put("situation", situation);
                row.put("reason", h.getLegacyIssueSolution());
                anomalies.add(row);
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("statusStats", new ArrayList<>(statusStats.values()));
        data.put("anomalyByManager", anomalies);
        return data;
    }

    private Map<String, Object> buildSubmittedServiceData(Set<String> submitters, String manager, String customerName)
    {
        Map<String, Map<String, Object>> byManager = new LinkedHashMap<>();
        for (CrmCustomerServiceDone done : customerServiceDoneMapper.selectList(new CrmCustomerServiceDone()))
        {
            if (!submitters.contains(done.getResponsible()) || !matchesText(done.getResponsible(), manager) || !matchesText(done.getCustomerName(), customerName)) continue;
            Map<String, Object> row = byManager.computeIfAbsent(safeValue(done.getResponsible(), "未分配"), k -> {
                Map<String, Object> r = statRow("responsible", k);
                r.put("customerCount", BigDecimal.ZERO);
                r.put("visitExpected", BigDecimal.ZERO);
                r.put("visitDone", BigDecimal.ZERO);
                r.put("inspectionExpected", BigDecimal.ZERO);
                r.put("inspectionDone", BigDecimal.ZERO);
                r.put("issueTrackingExpected", BigDecimal.ZERO);
                r.put("issueTrackingDone", BigDecimal.ZERO);
                r.put("serviceReportExpected", BigDecimal.ZERO);
                r.put("serviceReportDone", BigDecimal.ZERO);
                r.put("overduePending", BigDecimal.ZERO);
                return r;
            });
            addCount(row, "customerCount", 1);
            String type = safeValue(done.getServiceType(), "");
            if (type.contains("回访"))
            {
                addCount(row, "visitExpected", 1);
                addCount(row, "visitDone", 1);
            }
            else if (type.contains("巡检"))
            {
                addCount(row, "inspectionExpected", 1);
                addCount(row, "inspectionDone", 1);
            }
            else if (type.contains("问题"))
            {
                addCount(row, "issueTrackingExpected", 1);
                addCount(row, "issueTrackingDone", 1);
            }
            else
            {
                addCount(row, "serviceReportExpected", 1);
                addCount(row, "serviceReportDone", 1);
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("progressByManager", new ArrayList<>(byManager.values()));
        return data;
    }

    private Map<String, Object> buildSubmittedPatchData(Set<String> submitters, String manager, String customerName)
    {
        Set<String> versions = new HashSet<>();
        Set<String> customers = new HashSet<>();
        List<Map<String, Object>> details = new ArrayList<>();
        int pushed = 0;
        int confirmed = 0;
        int notUpdated = 0;
        for (CrmPatch p : patchMapper.selectCrmPatchList(new CrmPatch()))
        {
            if (!submitters.contains(p.getServiceManager()) || !matchesText(p.getServiceManager(), manager) || !matchesText(p.getCustomerName(), customerName)) continue;
            if (!isBlank(p.getPatchVersion())) versions.add(p.getPatchVersion());
            if (!isBlank(p.getCustomerName())) customers.add(p.getCustomerName());
            if (p.getPatchPushTime() != null) pushed++;
            if ("是".equals(p.getReceiverConfirmed())) confirmed++;
            if (!"是".equals(p.getUpdated())) notUpdated++;
            Map<String, Object> row = basicRow(p.getServiceManager(), p.getCustomerName(), p.getUpdated());
            row.put("serviceManager", p.getServiceManager());
            row.put("productModule", p.getProductModule());
            row.put("version", p.getVersion());
            row.put("patchVersion", p.getPatchVersion());
            row.put("receiverConfirmed", p.getReceiverConfirmed());
            row.put("updated", p.getUpdated());
            row.put("situation", !"是".equals(p.getUpdated()) ? "未更新" : "");
            details.add(row);
        }
        Map<String, Object> overall = new LinkedHashMap<>();
        overall.put("patchVersionCount", versions.size());
        overall.put("customerCount", customers.size());
        overall.put("shouldPushCustomerCount", details.size());
        overall.put("pushedCustomerCount", pushed);
        overall.put("confirmedReceived", confirmed);
        overall.put("notUpdatedCount", notUpdated);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("overallStats", overall);
        data.put("details", details);
        return data;
    }

    private Map<String, Object> buildSubmittedMojiadiData(Set<String> submitters, String manager, String customerName)
    {
        LocalDate now = LocalDate.now();
        LocalDate weekStart = now.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate weekEnd = weekStart.plusDays(7);
        LocalDate monthStart = now.withDayOfMonth(1);
        LocalDate monthEnd = monthStart.plusMonths(1);
        LocalDate yearStart = now.withDayOfYear(1);
        LocalDate yearEnd = yearStart.plusYears(1);
        Map<String, Map<String, Object>> statusStats = new LinkedHashMap<>();
        Map<String, Map<String, Object>> managerStats = new LinkedHashMap<>();
        List<Map<String, Object>> details = new ArrayList<>();
        for (CrmMojiadi m : mojiadiMapper.selectList(new CrmMojiadi()))
        {
            String rowCustomer = !isBlank(m.getAfterCustomerName()) ? m.getAfterCustomerName() : m.getBeforeCustomerName();
            if (!submitters.contains(m.getServiceManager()) || !matchesText(m.getServiceManager(), manager) || !matchesText(rowCustomer, customerName)) continue;
            LocalDate modifiedDate = toLocalDate(mojiadiModifiedTime(m));
            if (modifiedDate == null) continue;
            String serviceManager = safeValue(m.getServiceManager(), "未填写");
            Map<String, Object> managerRow = managerStats.computeIfAbsent(serviceManager, key -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("serviceManager", key);
                row.put("thisWeek", BigDecimal.ZERO);
                row.put("thisMonth", BigDecimal.ZERO);
                row.put("thisYear", BigDecimal.ZERO);
                return row;
            });
            if (!modifiedDate.isBefore(weekStart) && modifiedDate.isBefore(weekEnd))
            {
                managerRow.put("thisWeek", num(managerRow, "thisWeek").add(BigDecimal.ONE));
            }
            if (!modifiedDate.isBefore(monthStart) && modifiedDate.isBefore(monthEnd))
            {
                managerRow.put("thisMonth", num(managerRow, "thisMonth").add(BigDecimal.ONE));
            }
            if (!modifiedDate.isBefore(yearStart) && modifiedDate.isBefore(yearEnd))
            {
                managerRow.put("thisYear", num(managerRow, "thisYear").add(BigDecimal.ONE));
            }
            String type = safeValue(m.getMaintainType(), "未填类型");
            addCount(statusStats.computeIfAbsent(type, k -> statRow("status", k)), "count", 1);
            Map<String, Object> row = basicRow(m.getServiceManager(), rowCustomer, type);
            row.put("serviceManager", m.getServiceManager());
            row.put("productName", !isBlank(m.getAfterProductName()) ? m.getAfterProductName() : m.getBeforeProductName());
            row.put("situation", m.getAdjustContent());
            row.put("reason", m.getAfterRemark());
            row.put("date", fmt(mojiadiModifiedTime(m)));
            details.add(row);
        }
        List<Map<String, Object>> managerRows = new ArrayList<>(managerStats.values());
        managerRows.removeIf(row -> num(row, "thisWeek").compareTo(BigDecimal.ZERO) == 0
            && num(row, "thisMonth").compareTo(BigDecimal.ZERO) == 0
            && num(row, "thisYear").compareTo(BigDecimal.ZERO) == 0);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("managerStats", managerRows);
        data.put("statusStats", new ArrayList<>(statusStats.values()));
        data.put("details", details);
        data.put("anomalyDetails", details);
        return data;
    }

    private Set<String> getSubmittedNames(String moduleType)
    {
        try
        {
            LoginUser loginUser = SecurityUtils.getLoginUser();
            // admin 不受"本周已提交人"约束：周报分析直接展示其数据权限范围内的全部数据。
            // 把"提交人集合"视为范围内全部用户姓名，使后续 responsible 交集不再剔除任何记录，
            // 从而 admin 始终能看到全部数据，且无需任何人先点提交。
            if (loginUser != null && loginUser.getUser() != null && loginUser.getUser().isAdmin())
            {
                return normalizeSubmittedNames(weeklyReportService.getSubordinateNames(null));
            }
            String weeklyModule = "service".equals(moduleType) ? "customer_service" : moduleType;
            Map<String, Set<String>> submitted = weeklyReportService.getSubmittedNamesByModule(weeklyReportService.getCurrentWeekKey(), currentWeeklyDeptId(loginUser));
            return normalizeSubmittedNames(submitted.getOrDefault(weeklyModule, Collections.emptySet()));
        }
        catch (Exception e)
        {
            logger.warn("读取周报提交人范围失败", e);
            return Collections.emptySet();
        }
    }

    private Set<String> normalizeSubmittedNames(Set<String> names)
    {
        if (names == null || names.isEmpty()) return Collections.emptySet();
        Set<String> normalized = new LinkedHashSet<>();
        for (String name : names)
        {
            String value = trimToNull(name);
            if (value != null) normalized.add(value);
        }
        return normalized;
    }

    private String normalizeModule(String moduleType)
    {
        return "customer_service".equals(moduleType) ? "service" : safe(moduleType);
    }

    private Map<String, Object> statRow(String key, String value)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(key, value);
        return row;
    }

    private Map<String, Object> basicRow(String responsible, String customerName, String status)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("responsible", responsible);
        row.put("manager", responsible);
        row.put("customerName", customerName);
        row.put("status", status);
        return row;
    }

    private Map<String, Map<String, Object>> initFocusStats()
    {
        Map<String, Map<String, Object>> forecast = new LinkedHashMap<>();
        for (String focus : FOCUS_ORDER)
        {
            Map<String, Object> row = statRow("focus", focus);
            row.put("amount", BigDecimal.ZERO);
            row.put("roundCount", BigDecimal.ZERO);
            forecast.put(focus, row);
        }
        return forecast;
    }

    private void addForecastStat(Map<String, Map<String, Object>> forecast, String focus, BigDecimal amount, String round)
    {
        focus = normalizeFocus(focus);
        if (!forecast.containsKey(focus)) return;
        Map<String, Object> row = forecast.get(focus);
        row.put("amount", num(row, "amount").add(nz(amount)));
        row.put("roundCount", num(row, "roundCount").add(BigDecimal.ONE));
        if (!isBlank(round)) row.put("lastRound", round);
    }

    private void addAmountStat(Map<String, Object> row, String countKey, String amountKey, BigDecimal amount, BigDecimal count)
    {
        row.put(countKey, num(row, countKey).add(count));
        row.put(amountKey, num(row, amountKey).add(nz(amount)));
    }

    private void addCount(Map<String, Object> row, String key, int count)
    {
        row.put(key, num(row, key).add(BigDecimal.valueOf(count)));
    }

    private Map<String, Object> invoicePaymentRiskRow(String responsible, String customerName, String contractNo, String round, String focus, BigDecimal amount, String reason)
    {
        Map<String, Object> row = basicRow(responsible, customerName, focus);
        row.put("contractNo", contractNo);
        row.put("paymentRound", round);
        row.put("focus", focus);
        row.put("amount", amount);
        row.put("situation", "已超期".equals(focus) ? "已超期" : "需要变更");
        row.put("reason", reason);
        return row;
    }

    private String contractProgressStatus(CrmContract c)
    {
        if ("已超期".equals(c.getFocus())) return "超期待完成";
        if ("否".equals(c.getCanSign())) return "不能完成";
        if (nz(c.getActualAmount()).compareTo(BigDecimal.ZERO) > 0 || "已完成".equals(c.getCurrentStatus())) return "已完成";
        if (Arrays.asList(FOCUS_ORDER).contains(c.getFocus())) return "待完成";
        return "正常待完成";
    }

    private boolean matchesText(String value, String keyword)
    {
        String filter = trimToNull(keyword);
        return filter == null || (value != null && value.contains(filter));
    }

    private String classificationValue(String value)
    {
        String text = trimToNull(value);
        return text == null ? UNCLASSIFIED : text;
    }

    private boolean matchesClassification(String value, String filter)
    {
        String expected = trimToNull(filter);
        if (expected == null) return true;
        return expected.equals(classificationValue(value));
    }

    private String handoverAnomalySituation(CrmProjectHandover handover)
    {
        if (handover == null) return "";
        if ("已打回".equals(handover.getFlowStatus())) return "已打回";
        if ("待处理".equals(handover.getFlowStatus()) && isHandoverOverdue(handover.getFlowArriveTime())) return "超期未处理";
        return "";
    }

    private boolean isHandoverOverdue(Date flowArriveTime)
    {
        if (flowArriveTime == null) return false;
        LocalDate arriveDate = flowArriveTime.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        return !arriveDate.isAfter(LocalDate.now().minusDays(7));
    }

    private String safeValue(String value, String fallback)
    {
        return isBlank(value) ? fallback : value;
    }

    private BigDecimal nz(BigDecimal value)
    {
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal nz(Number value)
    {
        return value == null ? BigDecimal.ZERO : BigDecimal.valueOf(value.doubleValue());
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> buildSummaryCards(String moduleType, Map<String, Object> completed, Map<String, Object> moduleData)
    {
        List<Map<String, Object>> cards = new ArrayList<>();
        Map<String, Object> section = (Map<String, Object>) pickCompletedSection(moduleType, completed);

        if ("contract".equals(moduleType))
        {
            // 本年已完成只统计「标准维护」大类（新签维护口径），不含制度升级、非专职商务
            BigDecimal completedYear = completedCategoryThisYear(section, "标准维护");
            Map<String, BigDecimal> progress = sumForecastProgress((List<Map<String, Object>>) moduleData.get("forecastProgress"));
            cards.add(card("contract_completed_year", "本年已完成", completedYear, "元", "normal", true));
            cards.add(card("contract_pending", "90天内到期应签金额", progress.get("待完成"), "元", "warning", true));
            cards.add(card("contract_overdue", "已超期未签金额", progress.get("超期待完成"), "元", "danger", true));
            cards.add(card("contract_anomaly", "异常数量", sizeOf(moduleData.get("anomalyDetails")), "个", "danger", true));
        }
        else if ("invoice".equals(moduleType) || "payment".equals(moduleType))
        {
            String prefix = "invoice".equals(moduleType) ? "invoice" : "payment";
            BigDecimal completedYear = num(section, "totalThisYear");
            List<Map<String, Object>> forecast = (List<Map<String, Object>>) moduleData.get("forecast");
            BigDecimal forecastAmount = sumForecastAmount(forecast);
            BigDecimal overdueAmount = sumForecastAmountByFocus(forecast, "已超期");
            BigDecimal needChangeCount = num(moduleData, "needChangeCount");
            cards.add(card(prefix + "_completed_year", "本年已完成", completedYear, "元", "normal", true));
            cards.add(card(prefix + "_forecast", "246预测金额", forecastAmount, "元", "warning", true));
            cards.add(card(prefix + "_overdue", "已超期金额", overdueAmount, "元", "danger", true));
            cards.add(card(prefix + "_need_change", "需要变更", needChangeCount, "笔", "danger", true));
        }
        else if ("issue".equals(moduleType))
        {
            BigDecimal total = sumList((List<Map<String, Object>>) moduleData.get("statusSummary"), "count");
            BigDecimal resolved = sumByValue((List<Map<String, Object>>) moduleData.get("statusSummary"), "status", "已解决", "count");
            cards.add(card("issue_total", "问题总数", total, "个", "normal", true));
            cards.add(card("issue_open", "待处理问题", total.subtract(resolved), "个", "warning", true));
            cards.add(card("issue_anomaly", "异常数量", sizeOf(moduleData.get("anomalyDetails")), "个", "danger", true));
        }
        else if ("handover".equals(moduleType))
        {
            BigDecimal total = sumList((List<Map<String, Object>>) moduleData.get("statusStats"), "count");
            cards.add(card("handover_total", "结项总数", total, "个", "normal", true));
            cards.add(card("handover_anomaly", "异常数量", sizeOf(moduleData.get("anomalyByManager")), "个", "danger", true));
        }
        else if ("mojiadi".equals(moduleType))
        {
            List<Map<String, Object>> managerStats = (List<Map<String, Object>>) moduleData.get("managerStats");
            cards.add(card("mojiadi_this_week", "本周修改", sumList(managerStats, "thisWeek"), "条", "normal", true));
            cards.add(card("mojiadi_this_month", "本月修改", sumList(managerStats, "thisMonth"), "条", "normal", true));
            cards.add(card("mojiadi_this_year", "本年修改", sumList(managerStats, "thisYear"), "条", "normal", true));
        }
        else if ("service".equals(moduleType) || "customer_service".equals(moduleType))
        {
            List<Map<String, Object>> progress = (List<Map<String, Object>>) moduleData.get("progressByManager");
            BigDecimal expected = BigDecimal.ZERO;
            BigDecimal done = BigDecimal.ZERO;
            BigDecimal overdue = BigDecimal.ZERO;
            if (progress != null)
            {
                for (Map<String, Object> row : progress)
                {
                    expected = expected.add(num(row, "visitExpected")).add(num(row, "inspectionExpected"))
                        .add(num(row, "issueTrackingExpected")).add(num(row, "serviceReportExpected"));
                    done = done.add(num(row, "visitDone")).add(num(row, "inspectionDone"))
                        .add(num(row, "issueTrackingDone")).add(num(row, "serviceReportDone"));
                    overdue = overdue.add(num(row, "overduePending"));
                }
            }
            cards.add(card("service_expected", "应完成任务", expected, "个", "normal", true));
            cards.add(card("service_pending", "待完成任务", expected.subtract(done).max(BigDecimal.ZERO), "个", "warning", true));
            cards.add(card("service_overdue", "超期待完成", overdue, "个", "danger", true));
        }
        else if ("patch".equals(moduleType))
        {
            Map<String, Object> overall = (Map<String, Object>) moduleData.get("overallStats");
            cards.add(card("patch_versions", "补丁版本", num(overall, "patchVersionCount"), "个", "normal", true));
            cards.add(card("patch_should_push", "应推客户", num(overall, "shouldPushCustomerCount"), "个", "normal", true));
            cards.add(card("patch_pushed", "已推客户", num(overall, "pushedCustomerCount"), "个", "normal", true));
            cards.add(card("patch_not_updated", "未更新客户", num(overall, "notUpdatedCount"), "个", "danger", true));
        }
        return cards;
    }

    private List<Map<String, Object>> buildDetailRows(String moduleType, String metricKey, String range, Integer year,
                                                       String manager, String customerName, String status, String focus,
                                                       String needChange, String anomalyCategory, String anomalyDetail,
                                                       String anomalySituation, String serviceType)
    {
        String module = "customer_service".equals(moduleType) ? "service" : safe(moduleType);
        List<Map<String, Object>> rows;
        if ("contract".equals(module)) rows = contractRows(metricKey, manager, customerName, status, focus);
        else if ("invoice".equals(module)) rows = invoiceRows(metricKey, manager, customerName, status, focus, needChange);
        else if ("payment".equals(module)) rows = paymentRows(metricKey, manager, customerName, status, focus, needChange);
        else if ("issue".equals(module)) rows = issueRows(metricKey, manager, customerName, status, anomalySituation);
        else if ("handover".equals(module)) rows = handoverRows(metricKey, manager, customerName, status, anomalySituation);
        else if ("service".equals(module)) rows = serviceRows(metricKey, manager, customerName, year);
        else if ("patch".equals(module)) rows = patchRows(metricKey, manager, customerName, status);
        else if ("mojiadi".equals(module)) rows = mojiadiRows(metricKey, range, manager, customerName, status);
        else rows = Collections.emptyList();
        return limit(filterRowsBySubmitted(module, rows));
    }

    private List<Map<String, Object>> filterRowsBySubmitted(String moduleType, List<Map<String, Object>> rows)
    {
        Set<String> submitters = getSubmittedNames(moduleType);
        if (submitters.isEmpty()) return Collections.emptyList();
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> row : rows)
        {
            String responsible = responsibleOf(row);
            if (matchesSubmitted(submitters, responsible)) filtered.add(row);
        }
        return filtered;
    }

    private String responsibleOf(Map<String, Object> row)
    {
        Object value = row.get("responsible");
        if (value == null) value = row.get("manager");
        if (value == null) value = row.get("serviceManager");
        return value == null ? null : trimToNull(String.valueOf(value));
    }

    private boolean matchesSubmitted(Set<String> submitters, String responsible)
    {
        String value = trimToNull(responsible);
        return value != null && submitters != null && submitters.contains(value);
    }

    private List<Map<String, Object>> mojiadiRows(String metricKey, String range, String manager, String customerName, String status)
    {
        LocalDate now = LocalDate.now();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CrmMojiadi m : mojiadiMapper.selectList(new CrmMojiadi()))
        {
            String rowCustomer = !isBlank(m.getAfterCustomerName()) ? m.getAfterCustomerName() : m.getBeforeCustomerName();
            if (!matchesText(m.getServiceManager(), manager) || !matchesText(rowCustomer, customerName)) continue;
            if (trimToNull(status) != null && !status.equals(m.getMaintainType())) continue;
            if (!matchesMojiadiRange(mojiadiModifiedTime(m), metricKey, range, now)) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", m.getId());
            row.put("responsible", m.getServiceManager());
            row.put("serviceManager", m.getServiceManager());
            row.put("customerName", rowCustomer);
            row.put("productName", !isBlank(m.getAfterProductName()) ? m.getAfterProductName() : m.getBeforeProductName());
            row.put("status", m.getMaintainType());
            row.put("situation", m.getAdjustContent());
            row.put("reason", m.getAfterRemark());
            row.put("date", fmt(mojiadiModifiedTime(m)));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> contractRows(String metricKey, String manager, String customerName, String status, String focus)
    {
        CrmContract q = new CrmContract();
        q.setResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        String normalizedFocus = normalizeFocus(focus);
        if (trimToNull(normalizedFocus) != null) q.setFocus(normalizedFocus);
        CrmDataScopeUtils.setResponsibleScope(q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CrmContract c : contractMapper.selectCrmContractList(q))
        {
            if (!matchContractMetric(c, metricKey, status, focus)) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("responsible", c.getResponsible());
            row.put("customerName", c.getCustomerName());
            row.put("productName", c.getProductMode());
            row.put("contractNo", c.getContractNo());
            row.put("focus", normalizeFocus(c.getFocus()));
            row.put("canSign", c.getCanSign());
            row.put("status", c.getCurrentStatus());
            row.put("estimatedAmount", c.getEstimatedAmount());
            row.put("actualAmount", c.getActualAmount());
            row.put("diffAmount", c.getDiffAmount());
            row.put("amountChangeDirection", c.getAmountChangeDirection());
            row.put("reason", c.getAmountChangeReason());
            row.put("date", fmt(c.getSignDate()));
            rows.add(row);
        }
        return limit(rows);
    }

    private List<Map<String, Object>> invoiceRows(String metricKey, String manager, String customerName, String status, String focus, String needChange)
    {
        if (contains(metricKey, "pending_change"))
        {
            return filterMapRows(mapRows(dashboardService.getInvoiceStats(LocalDate.now().getYear()).get("pendingChanges")), manager, customerName);
        }
        String needChangeFilter = detailNeedChangeFilter(metricKey, needChange);
        CrmInvoice q = new CrmInvoice();
        q.setResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        q.setFocus(trimToNull(normalizeFocus(focus)));
        if (NEED_CHANGE_YES.equals(needChangeFilter)) q.setNeedChange("是");
        CrmDataScopeUtils.setResponsibleScope(q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CrmInvoice inv : invoiceMapper.selectCrmInvoiceList(q))
        {
            if (!matchFocusMetric(inv.getFocus(), metricKey, focus)) continue;
            if (!matchesNeedChange(inv.getNeedChange(), needChangeFilter)) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", inv.getId());
            row.put("responsible", inv.getResponsible());
            row.put("customerName", inv.getCustomerName());
            row.put("paymentType", inv.getPaymentType());
            row.put("contractNo", inv.getContractNo());
            row.put("contractName", inv.getContractName());
            row.put("contractAmount", inv.getContractAmount());
            row.put("paymentRound", inv.getPaymentRound());
            row.put("paymentCondition", inv.getPaymentCondition());
            row.put("focus", normalizeFocus(inv.getFocus()));
            row.put("amount", inv.getAmount());
            row.put("needChange", changeGroup(inv.getNeedChange()));
            row.put("changeCount", inv.getChangeCount());
            row.put("expectedChangeTime", fmt(inv.getExpectedChangeTime()));
            row.put("reason", inv.getChangeReason());
            row.put("invoiceDueDate", fmt(inv.getInvoiceDueDate()));
            row.put("date", fmt(inv.getInvoiceDueDate()));
            rows.add(row);
        }
        return limit(rows);
    }

    private List<Map<String, Object>> paymentRows(String metricKey, String manager, String customerName, String status, String focus, String needChange)
    {
        if (contains(metricKey, "pending_change"))
        {
            return filterMapRows(mapRows(dashboardService.getPaymentStats(LocalDate.now().getYear()).get("pendingChanges")), manager, customerName);
        }
        String needChangeFilter = detailNeedChangeFilter(metricKey, needChange);
        CrmPayment q = new CrmPayment();
        q.setResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        q.setFocus(trimToNull(normalizeFocus(focus)));
        if (NEED_CHANGE_YES.equals(needChangeFilter)) q.setNeedChange("是");
        CrmDataScopeUtils.setResponsibleScope(q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CrmPayment pay : paymentMapper.selectCrmPaymentList(q))
        {
            if (!matchFocusMetric(pay.getFocus(), metricKey, focus)) continue;
            if (!matchesNeedChange(pay.getNeedChange(), needChangeFilter)) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", pay.getId());
            row.put("responsible", pay.getResponsible());
            row.put("customerName", pay.getCustomerName());
            row.put("paymentType", pay.getPaymentType());
            row.put("contractNo", pay.getContractNo());
            row.put("contractName", pay.getContractName());
            row.put("contractAmount", pay.getContractAmount());
            row.put("paymentRound", pay.getPaymentRound());
            row.put("paymentCondition", pay.getPaymentCondition());
            row.put("focus", normalizeFocus(pay.getFocus()));
            row.put("amount", pay.getAmount());
            row.put("needChange", changeGroup(pay.getNeedChange()));
            row.put("changeCount", pay.getChangeCount());
            row.put("expectedChangeTime", fmt(pay.getExpectedChangeTime()));
            row.put("reason", pay.getChangeReason());
            row.put("paymentDueDate", fmt(pay.getPaymentDueDate()));
            row.put("date", fmt(pay.getPaymentDueDate()));
            rows.add(row);
        }
        return limit(rows);
    }

    private List<Map<String, Object>> issueRows(String metricKey, String manager, String customerName, String status, String anomalySituation)
    {
        String situationFilter = trimToNull(anomalySituation);
        CrmIssue q = new CrmIssue();
        q.setPrimaryResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        q.setIssueStatus(trimToNull(status));
        if (situationFilter != null && !UNCLASSIFIED.equals(situationFilter))
        {
            q.setAnomalySituation(situationFilter);
        }
        CrmDataScopeUtils.setResponsibleScope(q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CrmIssue issue : issueMapper.selectIssueList(q))
        {
            if (!matchesClassification(issue.getAnomalySituation(), situationFilter)) continue;
            if (contains(metricKey, "anomaly") && situationFilter == null && isBlank(issue.getAnomalySituation())) continue;
            if (contains(metricKey, "open") && "已解决".equals(issue.getIssueStatus())) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", issue.getId());
            row.put("responsible", issue.getPrimaryResponsible());
            row.put("customerName", issue.getCustomerName());
            row.put("issueNo", issue.getIssueNo());
            row.put("title", issue.getTitle());
            row.put("status", issue.getIssueStatus());
            row.put("situation", issue.getAnomalySituation());
            row.put("reason", issue.getCause());
            row.put("date", fmt(issue.getSubmitTime()));
            rows.add(row);
        }
        return limit(rows);
    }

    private List<Map<String, Object>> handoverRows(String metricKey, String manager, String customerName, String status, String anomalySituation)
    {
        String situationFilter = trimToNull(anomalySituation);
        CrmProjectHandover q = new CrmProjectHandover();
        q.setServiceManager(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        String flowStatus = trimToNull(status);
        if (flowStatus == null && "已打回".equals(situationFilter)) flowStatus = "已打回";
        if (flowStatus == null && "超期未处理".equals(situationFilter)) flowStatus = "待处理";
        q.setFlowStatus(flowStatus);
        CrmDataScopeUtils.setResponsibleScope(q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CrmProjectHandover h : projectHandoverMapper.selectList(q))
        {
            String situation = handoverAnomalySituation(h);
            if (contains(metricKey, "anomaly") && isBlank(situation)) continue;
            if (!matchesClassification(situation, situationFilter)) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", h.getId());
            row.put("responsible", h.getServiceManager());
            row.put("customerName", h.getCustomerName());
            row.put("projectNo", h.getProjectNo());
            row.put("projectName", h.getProjectName());
            row.put("projectManager", h.getProjectManager());
            row.put("status", h.getFlowStatus());
            row.put("situation", situation);
            row.put("date", fmt(h.getFlowArriveTime()));
            rows.add(row);
        }
        return limit(rows);
    }

    private List<Map<String, Object>> serviceRows(String metricKey, String manager, String customerName, Integer year)
    {
        CrmCustomerService q = new CrmCustomerService();
        q.setResponsible(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        q.setServiceYear(year != null ? year : LocalDate.now().getYear());
        CrmDataScopeUtils.setResponsibleScope(q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CrmCustomerService s : customerServiceMapper.selectList(q))
        {
            int expected = n(s.getVisitFreq()) + n(s.getInspectionFreq()) + n(s.getIssueTrackingFreq()) + n(s.getServiceReportFreq());
            int done = n(s.getVisitDoneCount()) + n(s.getInspectionDoneCount()) + n(s.getIssueTrackingDoneCount()) + n(s.getServiceReportDoneCount());
            if (contains(metricKey, "pending") && expected <= done) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", s.getId());
            row.put("responsible", s.getResponsible());
            row.put("customerName", s.getCustomerName());
            row.put("customerGrade", s.getCustomerGrade());
            row.put("expected", expected);
            row.put("done", done);
            row.put("pending", Math.max(expected - done, 0));
            row.put("visit", n(s.getVisitDoneCount()) + "/" + n(s.getVisitFreq()));
            row.put("inspection", n(s.getInspectionDoneCount()) + "/" + n(s.getInspectionFreq()));
            row.put("issueTracking", n(s.getIssueTrackingDoneCount()) + "/" + n(s.getIssueTrackingFreq()));
            row.put("serviceReport", n(s.getServiceReportDoneCount()) + "/" + n(s.getServiceReportFreq()));
            rows.add(row);
        }
        return limit(rows);
    }

    private List<Map<String, Object>> patchRows(String metricKey, String manager, String customerName, String status)
    {
        CrmPatch q = new CrmPatch();
        q.setServiceManager(trimToNull(manager));
        q.setCustomerName(trimToNull(customerName));
        if (trimToNull(status) != null) q.setUpdated(status);
        CrmDataScopeUtils.setResponsibleScope(q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CrmPatch p : patchMapper.selectCrmPatchList(q))
        {
            if (contains(metricKey, "not_updated") && "是".equals(p.getUpdated())) continue;
            if (contains(metricKey, "pushed") && p.getPatchPushTime() == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", p.getId());
            row.put("responsible", p.getServiceManager());
            row.put("customerName", p.getCustomerName());
            row.put("productModule", p.getProductModule());
            row.put("version", p.getVersion());
            row.put("patchVersion", p.getPatchVersion());
            row.put("receiver", p.getReceiver());
            row.put("receiverConfirmed", p.getReceiverConfirmed());
            row.put("updated", p.getUpdated());
            row.put("date", fmt(p.getSuggestUpdateTime()));
            rows.add(row);
        }
        return limit(rows);
    }

    private boolean matchContractMetric(CrmContract c, String metricKey, String status, String focus)
    {
        String rowFocus = normalizeFocus(c.getFocus());
        String expectedFocus = normalizeFocus(focus);
        if (trimToNull(status) != null && !status.equals(c.getCurrentStatus())) return false;
        if (trimToNull(expectedFocus) != null && !expectedFocus.equals(rowFocus)) return false;
        boolean completed = "已完成".equals(rowFocus) || (c.getActualAmount() != null && c.getActualAmount().compareTo(BigDecimal.ZERO) > 0);
        if (contains(metricKey, "completed")) return completed;
        if (contains(metricKey, "forecast")) return inOrder(CONTRACT_FORECAST_ORDER, rowFocus);
        if (contains(metricKey, "pending")) return !completed;
        if (contains(metricKey, "overdue")) return "已超期".equals(rowFocus);
        if (contains(metricKey, "anomaly")) return "已超期".equals(rowFocus) || "否".equals(c.getCanSign()) || (c.getDiffAmount() != null && c.getDiffAmount().compareTo(BigDecimal.ZERO) != 0);
        return true;
    }

    private boolean matchFocusMetric(String rowFocus, String metricKey, String focus)
    {
        String normalizedRowFocus = normalizeFocus(rowFocus);
        String expectedFocus = normalizeFocus(focus);
        if (trimToNull(expectedFocus) != null && !expectedFocus.equals(normalizedRowFocus)) return false;
        if (contains(metricKey, "overdue")) return "已超期".equals(normalizedRowFocus);
        if (contains(metricKey, "forecast")) return inOrder(CHANGE_FORECAST_ORDER, normalizedRowFocus);
        return true;
    }

    private String detailNeedChangeFilter(String metricKey, String needChange)
    {
        String filter = trimToNull(needChange);
        if (filter != null) return normalizeNeedChangeFilter(filter);
        if (contains(metricKey, "need_change")) return NEED_CHANGE_YES;
        return null;
    }

    private String normalizeNeedChangeFilter(String value)
    {
        if ("是".equals(value) || NEED_CHANGE_YES.equals(value)) return NEED_CHANGE_YES;
        if ("否".equals(value) || NEED_CHANGE_NO.equals(value)) return NEED_CHANGE_NO;
        return value;
    }

    private boolean matchesNeedChange(String rowNeedChange, String filter)
    {
        if (trimToNull(filter) == null) return true;
        String normalized = normalizeNeedChangeFilter(filter);
        if (NEED_CHANGE_YES.equals(normalized)) return isNeedChangeYes(rowNeedChange);
        if (NEED_CHANGE_NO.equals(normalized)) return !isNeedChangeYes(rowNeedChange);
        return normalized.equals(rowNeedChange);
    }

    private String changeGroup(String value)
    {
        return isNeedChangeYes(value) ? NEED_CHANGE_YES : NEED_CHANGE_NO;
    }

    private boolean isNeedChangeYes(String value)
    {
        return "是".equals(value) || NEED_CHANGE_YES.equals(value);
    }

    private boolean inOrder(String[] order, String value)
    {
        value = normalizeFocus(value);
        if (value == null) return false;
        for (String item : order)
        {
            if (item.equals(value)) return true;
        }
        return false;
    }

    private String normalizeFocus(String value)
    {
        return trimToNull(value);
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

    private List<Map<String, Object>> buildRiskRanking(String moduleType, Map<String, Object> moduleData)
    {
        Object source = moduleData.get("anomalyDetails");
        if ("handover".equals(moduleType)) source = moduleData.get("anomalyByManager");
        if ("service".equals(moduleType) || "customer_service".equals(moduleType)) source = moduleData.get("progressByManager");
        if ("patch".equals(moduleType)) source = moduleData.get("details");
        if ("mojiadi".equals(moduleType)) source = moduleData.get("details");
        List<Map<String, Object>> rows = mapRows(source);
        return rows.size() > 8 ? rows.subList(0, 8) : rows;
    }

    // 直接复用 overview 已构建好的 summaryCards 提取可下钻指标，避免重复全量构建模块数据
    private List<Map<String, Object>> buildDrillableMetrics(List<Map<String, Object>> summaryCards)
    {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> card : summaryCards)
        {
            if (Boolean.TRUE.equals(card.get("drillable")))
            {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("metricKey", card.get("key"));
                row.put("label", card.get("label"));
                rows.add(row);
            }
        }
        return rows;
    }

    private CrmWeeklySnapshot getCurrentSnapshot()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        String weekKey = weeklyReportService.getCurrentWeekKey();
        List<CrmWeeklySnapshot> existing = weeklySnapshotMapper.selectByCreatorAndWeek(loginUser.getUserId(), weekKey);
        return existing != null && !existing.isEmpty() ? existing.get(0) : null;
    }

    private Long currentWeeklyDeptId(LoginUser loginUser)
    {
        return loginUser != null && loginUser.getUser() != null && loginUser.getUser().isAdmin()
            ? null
            : loginUser.getDeptId();
    }

    private Map<String, Object> parseSnapshotSummary(CrmWeeklySnapshot snapshot)
    {
        if (snapshot == null || isBlank(snapshot.getSummaryJson())) return Collections.emptyMap();
        try
        {
            return OBJECT_MAPPER.readValue(snapshot.getSummaryJson(), new TypeReference<Map<String, Object>>() {});
        }
        catch (Exception e)
        {
            return Collections.emptyMap();
        }
    }

    private Map<String, Object> buildSnapshotInfo(CrmWeeklySnapshot snapshot, Map<String, Object> summary)
    {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("hasSnapshot", snapshot != null);
        if (snapshot != null)
        {
            info.put("id", snapshot.getId());
            info.put("weekKey", snapshot.getWeekKey());
            info.put("status", snapshot.getStatus());
            info.put("creatorName", snapshot.getCreatorName());
            info.put("createTime", snapshot.getCreateTime());
        }
        info.put("summary", summary == null ? Collections.emptyMap() : summary);
        return info;
    }

    private void appendSnapshotCard(List<Map<String, Object>> cards, String moduleType, Map<String, Object> summary)
    {
        String key = snapshotSummaryKey(moduleType);
        if (key == null || summary == null || !summary.containsKey(key)) return;
        BigDecimal count = num(summary, key);
        cards.add(card("weekly_snapshot_count", "本周快照汇总", count, "条", count.compareTo(BigDecimal.ZERO) > 0 ? "normal" : "muted", false));
    }

    private String snapshotSummaryKey(String moduleType)
    {
        switch (moduleType)
        {
            case "contract": return "contract_count";
            case "invoice": return "invoice_count";
            case "payment": return "payment_count";
            case "issue": return "issue_count";
            case "patch": return "patch_count";
            case "service":
            case "customer_service": return "customer_service_count";
            case "handover": return "handover_count";
            case "mojiadi": return "mojiadi_count";
            default: return null;
        }
    }

    private List<Map<String, Object>> filterMapRows(List<Map<String, Object>> rows, String manager, String customerName)
    {
        String managerFilter = trimToNull(manager);
        String customerFilter = trimToNull(customerName);
        if (managerFilter == null && customerFilter == null) return rows;

        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> row : rows)
        {
            boolean managerOk = managerFilter == null || containsAnyText(row, managerFilter,
                "responsible", "manager", "serviceManager", "primaryResponsible");
            boolean customerOk = customerFilter == null || containsAnyText(row, customerFilter, "customerName");
            if (managerOk && customerOk) filtered.add(row);
        }
        return filtered;
    }

    private boolean containsAnyText(Map<String, Object> row, String keyword, String... keys)
    {
        if (row == null || keyword == null) return false;
        for (String key : keys)
        {
            Object value = row.get(key);
            if (value != null && String.valueOf(value).contains(keyword)) return true;
        }
        return false;
    }

    /** 取「已完成」区段中指定大类的本年金额（如新签的「标准维护」），缺失时返回 0 */
    @SuppressWarnings("unchecked")
    private BigDecimal completedCategoryThisYear(Map<String, Object> section, String category)
    {
        if (section == null) return BigDecimal.ZERO;
        Object rowsObj = section.get("rows");
        if (!(rowsObj instanceof List)) return BigDecimal.ZERO;
        for (Object o : (List<?>) rowsObj)
        {
            if (o instanceof Map && category.equals(((Map<?, ?>) o).get("category")))
            {
                return num((Map<String, Object>) o, "thisYear");
            }
        }
        return BigDecimal.ZERO;
    }

    private Map<String, BigDecimal> sumForecastProgress(List<Map<String, Object>> rows)
    {
        Map<String, BigDecimal> result = new HashMap<>();
        result.put("待完成", BigDecimal.ZERO);
        result.put("超期待完成", BigDecimal.ZERO);
        if (rows == null) return result;
        for (Map<String, Object> row : rows)
        {
            String status = String.valueOf(row.get("status"));
            if (result.containsKey(status))
            {
                result.put(status, result.get(status).add(num(row, "estimatedAmount")));
            }
        }
        return result;
    }

    private BigDecimal sumForecastAmount(List<Map<String, Object>> rows)
    {
        BigDecimal total = BigDecimal.ZERO;
        if (rows == null) return total;
        for (Map<String, Object> row : rows) total = total.add(num(row, "amount"));
        return total;
    }

    private BigDecimal sumForecastAmountByFocus(List<Map<String, Object>> rows, String focus)
    {
        BigDecimal total = BigDecimal.ZERO;
        if (rows == null) return total;
        for (Map<String, Object> row : rows)
        {
            if (focus.equals(String.valueOf(row.get("focus")))) total = total.add(num(row, "amount"));
        }
        return total;
    }

    private BigDecimal sumList(List<Map<String, Object>> rows, String field)
    {
        BigDecimal total = BigDecimal.ZERO;
        if (rows == null) return total;
        for (Map<String, Object> row : rows) total = total.add(num(row, field));
        return total;
    }

    private BigDecimal sumByValue(List<Map<String, Object>> rows, String field, String value, String amountField)
    {
        BigDecimal total = BigDecimal.ZERO;
        if (rows == null) return total;
        for (Map<String, Object> row : rows)
        {
            if (value.equals(String.valueOf(row.get(field)))) total = total.add(num(row, amountField));
        }
        return total;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> mapRows(Object source)
    {
        if (source instanceof List)
        {
            List<?> list = (List<?>) source;
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Object item : list)
            {
                if (item instanceof Map) rows.add(new LinkedHashMap<>((Map<String, Object>) item));
            }
            return rows;
        }
        return Collections.emptyList();
    }

    private List<Map<String, Object>> limit(List<Map<String, Object>> rows)
    {
        return rows.size() > 5000 ? rows.subList(0, 5000) : rows;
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
            for (String header : headers)
            {
                cells.add(csv(row.get(header)));
            }
            writer.println(String.join(",", cells));
        }
    }

    private String csv(Object value)
    {
        String s = value == null ? "" : String.valueOf(value);
        s = s.replace("\"", "\"\"");
        return "\"" + s + "\"";
    }

    private BigDecimal sizeOf(Object source)
    {
        if (source instanceof Collection) return BigDecimal.valueOf(((Collection<?>) source).size());
        return BigDecimal.ZERO;
    }

    private BigDecimal numericValue(Object value)
    {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal) return (BigDecimal) value;
        if (value instanceof Number) return BigDecimal.valueOf(((Number) value).doubleValue());
        try { return new BigDecimal(String.valueOf(value)); }
        catch (Exception e) { return BigDecimal.ZERO; }
    }

    private BigDecimal num(Map<String, Object> row, String key)
    {
        if (row == null || row.get(key) == null) return BigDecimal.ZERO;
        return numericValue(row.get(key));
    }

    private int n(Integer value)
    {
        return value == null ? 0 : value;
    }

    private boolean contains(String value, String pattern)
    {
        return value != null && pattern != null && value.contains(pattern);
    }

    private boolean isBlank(String value)
    {
        return value == null || value.trim().isEmpty() || "无".equals(value.trim());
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

    private String fmt(Date date)
    {
        return date == null ? "" : date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().format(DATE_FMT);
    }

    private Date mojiadiModifiedTime(CrmMojiadi mojiadi)
    {
        if (mojiadi == null) return null;
        return mojiadi.getUpdateTime() != null ? mojiadi.getUpdateTime() : mojiadi.getCreateTime();
    }

    private LocalDate toLocalDate(Date date)
    {
        return date == null ? null : date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private boolean matchesMojiadiRange(Date modifiedTime, String metricKey, String range, LocalDate now)
    {
        LocalDate modifiedDate = toLocalDate(modifiedTime);
        if (modifiedDate == null) return false;
        String selectedRange = "year";
        if (contains(metricKey, "this_week")) selectedRange = "week";
        else if (contains(metricKey, "this_month")) selectedRange = "month";
        else if (contains(metricKey, "this_year")) selectedRange = "year";
        else if (!isBlank(range)) selectedRange = range;

        if ("week".equals(selectedRange))
        {
            LocalDate start = now.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            return !modifiedDate.isBefore(start) && modifiedDate.isBefore(start.plusDays(7));
        }
        if ("month".equals(selectedRange))
        {
            LocalDate start = now.withDayOfMonth(1);
            return !modifiedDate.isBefore(start) && modifiedDate.isBefore(start.plusMonths(1));
        }
        LocalDate start = now.withDayOfYear(1);
        return !modifiedDate.isBefore(start) && modifiedDate.isBefore(start.plusYears(1));
    }
}
