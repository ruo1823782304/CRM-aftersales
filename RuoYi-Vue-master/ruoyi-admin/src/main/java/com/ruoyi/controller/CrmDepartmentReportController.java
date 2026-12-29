package com.ruoyi.system.controller;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;
import com.ruoyi.system.utils.*;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** 当前生成只读业务接口；历史接口只读成品，绝不重新查询业务数据。 */
@RestController
@RequestMapping("/crm/departmentReport")
public class CrmDepartmentReportController
{
    private static final Logger log = LoggerFactory.getLogger(CrmDepartmentReportController.class);
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final String PREFIX = "crm:department-report:";
    private static final Set<Long> DEPARTMENTS = Set.of(200L, 201L);
    @Autowired private CrmDepartmentReportMapper archives;
    @Autowired private SysDeptMapper depts;
    @Autowired private SysUserMapper users;
    @Autowired private ICrmDashboardService dashboard;
    @Autowired private CrmDashboardController homepage;
    @Autowired private ICrmDashboardDetailService details;
    @Autowired private ICrmCompletedService completed;
    @Autowired private ICrmForecastService forecast;
    @Autowired private RedisCache redis;
    // MyBatis Map 中的 DATETIME 可能是 LocalDateTime；缓存与 HTTP 均输出可显示的日期字符串。
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        .setTimeZone(TimeZone.getTimeZone(SHANGHAI));

    @GetMapping("/departments")
    public AjaxResult departments()
    {
        SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Long id : new TreeSet<>(DEPARTMENTS))
            if (canAccess(user, id)) result.add(Map.of("id", id, "name", depts.selectDeptById(id).getDeptName(),
                "canArchive", canArchive(user, id)));
        return AjaxResult.success(result);
    }

    @PostMapping("/generate")
    public AjaxResult generate(@RequestBody Map<String, String> body)
    {
        Long deptId = Long.valueOf(body.get("deptId"));
        SysUser user = checkDepartment(deptId);
        if (!SecurityUtils.hasPermi("system:dashboard:list") && !SecurityUtils.hasPermi("system:completed:list")
            && !SecurityUtils.hasPermi("system:forecast:list")) throw denied();
        Map<String, Object> generation = new LinkedHashMap<>();
        String id = UUID.randomUUID().toString();
        generation.put("id", id);
        generation.put("deptId", deptId);
        generation.put("department", depts.selectDeptById(deptId).getDeptName());
        generation.put("userId", user.getUserId());
        generation.put("date", LocalDate.now(SHANGHAI).toString());
        generation.put("generatedAt", Instant.now().toString());
        Set<Long> scope = departmentUsers(deptId);
        Set<Long> readable = CrmDataScopeUtils.getReadableUserIds(user);
        if (readable != null) scope.retainAll(readable);
        generation.put("scope", scope);
        Set<Long> contractScope = CrmContractDashboardScope.maximum(user);
        contractScope.retainAll(scope);
        generation.put("contractScope", contractScope);
        generation.put("contractPeriod", "current-week-friday");
        redis.setCacheObject(PREFIX + id, json.valueToTree(generation).toString(), 2, TimeUnit.HOURS);
        return AjaxResult.success(generation);
    }

    /** 只路由本汇报需要的读取端点。范围来自服务端生成令牌，不能由查询参数覆盖。 */
    @PostMapping("/read/{id}")
    public AjaxResult read(@PathVariable String id, @RequestBody Map<String, Object> body) throws Exception
    {
        JsonNode generation = generation(id);
        Long deptId = generation.path("deptId").asLong();
        SysUser user = checkDepartment(deptId);
        Set<Long> scope = departmentUsers(deptId);
        Set<Long> readable = CrmDataScopeUtils.getReadableUserIds(user);
        if (readable != null) scope.retainAll(readable);
        Set<Long> original = new HashSet<>();
        generation.path("scope").forEach(value -> original.add(value.asLong()));
        if (!scope.equals(original)) throw new ServiceException("部门人员或权限已变化，请重新生成");
        String url = Objects.toString(body.get("url"), "");
        Map<String, String> p = new LinkedHashMap<>();
        if (body.get("params") instanceof Map<?, ?> params)
            params.forEach((key, value) -> { if (value != null) p.put(key.toString(), value.toString()); });
        String key = url + json.writeValueAsString(new TreeMap<>(p));
        String cacheKey = PREFIX + id + ":reads";
        String perm = url.startsWith("/crm/dashboard/") ? "system:dashboard:list"
            : url.startsWith("/crm/completed/") ? "system:completed:list" : "system:forecast:list";
        if (!SecurityUtils.hasPermi(perm)) throw denied();
        String cached = redis.getCacheMapValue(cacheKey, key);
        // HTTP 使用 Jackson 3，返回普通对象，避免把 Jackson 2 JsonNode 当成 Bean 序列化。
        if (cached != null) return AjaxResult.success(json.readValue(cached, Object.class));
        long started = System.nanoTime();
        String module = p.get("moduleType"), metric = p.get("metricKey");
        try (CrmDepartmentReportScope ignored = new CrmDepartmentReportScope(scope))
        {
            int year = LocalDate.parse(generation.path("date").asText()).getYear();
            String month = generation.path("date").asText().substring(0, 7);
            Object data = switch (url)
            {
                case "/crm/dashboard/contractOverview" -> homepage.contractOverview(Map.of("focusRanges", "2周,4周,6周,已超期")).get("data");
                case "/crm/dashboard/overview" -> homepage.overview(p.get("moduleType"),
                    Map.of("promotionType", "制度升级")).get("data");
                case "/crm/dashboard/contractStats" -> contractStats(year);
                case "/crm/dashboard/invoiceStats" -> dashboard.getInvoiceStats(year);
                case "/crm/dashboard/paymentStats" -> dashboard.getPaymentStats(year);
                case "/crm/dashboard/issueStats" -> dashboard.getIssueStats();
                case "/crm/dashboard/handoverStats" -> dashboard.getHandoverStats(year);
                case "/crm/dashboard/mojiadiStats" -> dashboard.getMojiadiStats();
                case "/crm/dashboard/patchStats" -> dashboard.getPatchStats(year);
                case "/crm/dashboard/businessLeadStats" -> dashboard.getBusinessLeadStats();
                case "/crm/dashboard/anomalyStats" -> dashboard.getAnomalyStats("issue");
                case "/crm/dashboard/businessPromotionStats" -> dashboard.getBusinessPromotionStats(true, p.get("promotionType"));
                case "/crm/dashboard/detail" -> detail(p);
                case "/crm/completed/analysisDetail" -> {
                    if (!"true".equals(p.get("completedAnalysis")) || !Set.of("contract", "invoice", "payment").contains(p.getOrDefault("moduleType", ""))
                        || !(p.get("moduleType") + "_completed").equals(p.get("metricKey"))) throw denied();
                    yield detail(p);
                }
                case "/crm/completed/latest" -> completed.getLatestUpload(null);
                case "/crm/completed/uploads" -> completed.getUploadList(null, null);
                case "/crm/completed/sheetData" -> completed.getSheetData(Long.valueOf(p.get("uploadId")), p.get("sheetType"));
                case "/crm/forecast/filterOptions" -> Map.of("currentMonth", month);
                case "/crm/forecast/analysis/diff" -> forecast.getDiff(null, month, new ArrayList<>(scope.isEmpty() ? Set.of(-1L) : scope), null);
                case "/crm/forecast/analysis/diff/detail" -> forecastDiffDetails(cacheKey, month, p, scope);
                default -> throw new ServiceException("不支持的汇报数据来源");
            };
            JsonNode value = json.valueToTree(data);
            redis.setCacheMapValue(cacheKey, key, value.toString());
            redis.expire(cacheKey, 7200);
            return AjaxResult.success(json.convertValue(value, Object.class));
        }
        catch (Exception error)
        {
            redis.setCacheObject(PREFIX + id + ":failed", true, 2, TimeUnit.HOURS);
            throw error;
        }
        finally
        {
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            if (elapsed >= 1000) log.info("部门汇报慢读取 id={} source={} module={} metric={} elapsedMs={}",
                id, url, module, metric, elapsed);
        }
    }

    private JsonNode forecastDiffDetails(String cacheKey, String month, Map<String, String> p, Set<Long> scope) throws Exception
    {
        String category = Objects.toString(p.get("category"), "").trim();
        if (!category.isEmpty() && !CrmForecastDiffUtils.emptyCategories().containsKey(category))
            throw new ServiceException("同期差异下钻类别不正确");
        String metric = Objects.toString(p.get("metricKey"), "");
        String sourceKey = "/crm/forecast/analysis/diff/detail" + json.writeValueAsString(new TreeMap<>(Map.of("month", month, "metricKey", metric)));
        String cached = redis.getCacheMapValue(cacheKey, sourceKey);
        JsonNode rows;
        if (cached == null)
        {
            // ponytail: 并发首次未命中最多随4个读取线程重复计算；若仍慢再按生成令牌＋指标合并等待。
            rows = json.valueToTree(forecast.getDiffDetails(null, month, null, metric,
                new ArrayList<>(scope.isEmpty() ? Set.of(-1L) : scope), null));
            redis.setCacheMapValue(cacheKey, sourceKey, rows.toString());
            redis.expire(cacheKey, 7200);
        }
        else rows = json.readTree(cached);
        if (category.isEmpty()) return rows;
        var selected = json.createArrayNode();
        for (JsonNode row : rows) if (category.equals(row.path("category").asText())) selected.add(row);
        return selected;
    }

    private Object detail(Map<String, String> p)
    {
        String module = p.remove("moduleType"), metric = p.remove("metricKey");
        boolean classification = "true".equals(p.remove("classification"));
        // 禁止客户端注入数据权限、完整读取开关和 SQL 内部参数。
        if (p.keySet().stream().anyMatch(Set.of("userIds", "names", "asOf", "reportComplete", "dataScope")::contains)) throw denied();
        p.put("includeTotal", "true");
        List<Map<String, Object>> rows = details.getDetailRows(module, metric, p);
        long total = rows.isEmpty() ? 0 : Long.parseLong(Objects.toString(rows.get(0).getOrDefault("reportTotal", rows.size())));
        if (rows.size() != total) throw new ServiceException("明细未收齐，不能生成完整汇报");
        rows.forEach(row -> row.remove("reportTotal"));
        Map<String, Object> result = new LinkedHashMap<>(Map.of("rows", rows, "total", total, "columns", details.getDetailColumns(module, metric, p).entrySet().stream()
            .map(column -> Map.of("key", column.getKey(), "title", column.getValue())).toList()));
        if (classification)
        {
            Map<String, Object> classified = new TreeMap<>(), values = new TreeMap<>();
            // 同一份完整明细只读取一次；各维度复用首页聚合，客户按各范围独立去重。
            for (String field : CrmDashboardQueryScope.classificationFields(module))
            {
                classified.put(field, CrmDashboardController.classifyRows(module, field, rows));
                values.put(field, rows.stream().map(row -> Objects.toString(row.get(field), "")).toList());
            }
            if (classified.isEmpty()) throw new ServiceException("汇报分类维度无效");
            result.put("classifications", classified);
            result.put("classificationValues", values);
        }
        return result;
    }

    private Object contractStats(int year)
    {
        try (CrmContractDashboardScope ignored = new CrmContractDashboardScope(null))
        {
            return dashboard.getContractStats(year, "");
        }
    }

    @PreAuthorize("@ss.hasPermi('system:departmentReport:view')")
    @GetMapping("/history")
    public AjaxResult history(@RequestParam Long deptId)
    {
        checkDepartment(deptId);
        return AjaxResult.success(archives.list(deptId));
    }

    @PreAuthorize("@ss.hasPermi('system:departmentReport:view')")
    @GetMapping("/content")
    public AjaxResult content(@RequestParam Long deptId, @RequestParam String date)
    {
        checkDepartment(deptId);
        return AjaxResult.success(Map.of("html", archive(deptId, date)));
    }

    @PreAuthorize("@ss.hasPermi('system:departmentReport:export')")
    @GetMapping("/download")
    public void download(@RequestParam Long deptId, @RequestParam String date, HttpServletResponse response) throws Exception
    {
        checkDepartment(deptId);
        String html = archive(deptId, date);
        response.setContentType("text/html;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=department-report-" + LocalDate.parse(date) + ".html");
        response.getOutputStream().write(html.getBytes(StandardCharsets.UTF_8));
    }

    @PreAuthorize("@ss.hasPermi('system:departmentReport:archive')")
    @PostMapping("/archive/{id}")
    public AjaxResult save(@PathVariable String id, @RequestBody Map<String, String> body) throws Exception
    {
        JsonNode generation = generation(id);
        Long deptId = generation.path("deptId").asLong();
        SysUser user = checkDepartment(deptId);
        if (!canArchive(user, deptId)) throw new ServiceException("仅经理及以上且拥有完整部门数据权限的账号可留档", 403);
        Set<Long> originalScope = new HashSet<>();
        generation.path("scope").forEach(value -> originalScope.add(value.asLong()));
        if (!originalScope.equals(departmentUsers(deptId))) throw new ServiceException("本次生成不是完整部门材料，请重新生成后留档");
        if (Boolean.TRUE.equals(redis.getCacheObject(PREFIX + id + ":failed"))) throw new ServiceException("本次生成存在数据读取失败，请重新生成后留档");
        String html = body.get("html");
        JsonNode payload = validateDocument(html, generation);
        Map<String, String> reads = redis.getCacheMap(PREFIX + id + ":reads");
        for (String source : List.of("contractOverview", "overview", "analysis/diff"))
            if (reads.keySet().stream().noneMatch(key -> key.contains("/" + source + "{"))) throw new ServiceException("汇报数据未收齐，请重新生成");
        for (String module : List.of("invoice", "payment", "issue", "handover", "mojiadi", "business_lead", "business_promotion", "market_promotion"))
        {
            Map<String, String> params = new TreeMap<>(Map.of("moduleType", module));
            if ("business_promotion".equals(module)) params.put("promotionType", "制度升级");
            if (!reads.containsKey("/crm/dashboard/overview" + json.writeValueAsString(params)))
                throw new ServiceException("汇报数据未收齐，请重新生成");
        }
        validateSourceDetails(payload, generation, reads);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("deptId", deptId);
        row.put("date", generation.path("date").asText());
        row.put("generatedAt", LocalDateTime.ofInstant(Instant.parse(generation.path("generatedAt").asText()), SHANGHAI));
        row.put("archivedAt", LocalDateTime.now(SHANGHAI));
        row.put("operatorId", user.getUserId());
        row.put("operatorName", user.getNickName());
        row.put("html", html);
        archives.save(row);
        return AjaxResult.success("部门汇报已留档");
    }

    JsonNode validateDocument(String html, JsonNode generation) throws Exception
    {
        if (html == null || !html.contains("connect-src 'none'")) throw new ServiceException("缺少安全汇报成品");
        var matcher = Pattern.compile("<script type=\"application/json\" id=\"report-data\">([\\s\\S]*?)</script>").matcher(html);
        if (!matcher.find()) throw new ServiceException("汇报成品格式无效");
        JsonNode payload = json.readTree(matcher.group(1)), report = payload.path("report"), detail = payload.path("details");
        if (!report.path("readOnly").asBoolean() || report.path("sections").size() != 4
            || !report.path("generatedAt").equals(generation.path("generatedAt")) || !report.path("date").equals(generation.path("date"))
            || !report.path("department").equals(generation.path("department")) || !detail.isObject()) throw new ServiceException("汇报生成范围不一致");
        validateDrills(report, detail);
        for (JsonNode item : detail)
            if (item.hasNonNull("error") || !item.path("rows").isArray() || item.path("rows").size() != item.path("total").asInt(-1))
                throw new ServiceException("明细未收齐，原有档案保持不变");
        return payload;
    }

    private void validateSourceDetails(JsonNode payload, JsonNode generation, Map<String, String> reads) throws Exception
    {
        Set<String> tables = new HashSet<>();
        for (JsonNode section : payload.path("report").path("sections"))
            for (JsonNode group : section.path("groups")) for (JsonNode table : group.path("tables"))
            {
                String tableId = table.path("id").asText();
                tables.add(tableId);
                Integer metricCount = Map.of("issue/status", 7, "handover/status", 3, "mojiadi/metrics", 3, "lead/status", 4,
                    "promotion-period/制度升级", 3, "market/analysis", 4).get(tableId);
                if (metricCount != null && table.path("metrics").size() != metricCount)
                    throw new ServiceException("汇报指标卡片未收齐");
                if (Set.of("handover/status", "mojiadi/metrics", "lead/status").contains(tableId) && table.path("views").size() != 3)
                    throw new ServiceException("汇报期间或分类统计未收齐");
                if (Set.of("forecast/contract", "forecast/invoice", "forecast/payment").contains(tableId)
                    && (table.path("views").size() != 3 || !"本月预测".equals(table.path("views").path(1).path("label").asText())
                        || !"下周预测".equals(table.path("views").path(2).path("label").asText())))
                    throw new ServiceException("汇报缺少下周及本月预测");
                if (Set.of("issue/summary", "issue/managers").contains(tableId) && table.path("views").size() != 4)
                    throw new ServiceException("汇报问题来源统计未收齐");
                if ((tableId.startsWith("promotion/") || tableId.startsWith("promotion-period/"))
                    && table.path("views").size() != 3)
                    throw new ServiceException("汇报缺少制度升级期间统计");
                if ("market/analysis".equals(tableId) && table.path("views").size() != 4)
                    throw new ServiceException("汇报缺少市场调研推广期间统计");
            }
        Set<String> required = new HashSet<>(Set.of("completed/xinqian", "completed/kaipiao", "completed/huikuan", "forecast/monthly", "forecast/contract", "forecast/invoice", "forecast/payment", "issue/status", "issue/anomaly", "issue/summary", "issue/managers", "handover/status", "mojiadi/metrics", "lead/status", "market/analysis"));
        required.add("promotion-period/制度升级");
        String promotionReceipt = reads.get("/crm/dashboard/overview" + json.writeValueAsString(new TreeMap<>(Map.of("moduleType", "business_promotion", "promotionType", "制度升级"))));
        if (promotionReceipt == null) throw new ServiceException("缺少发文统计凭据");
        if (!tables.equals(required))
            throw new ServiceException("汇报统计表未收齐");
        // 浏览器JSON往返会把100.00变成100；数值须精确相等，不比较整数/小数节点类型。
        Comparator<JsonNode> sameValue = (left, right) -> left.isNumber() && right.isNumber()
            ? left.decimalValue().compareTo(right.decimalValue()) : left.equals(right) ? 0 : 1;
        for (var field : payload.path("details").properties())
        {
            String id = field.getKey();
            TreeMap<String, String> p = new TreeMap<>();
            String url;
            if (id.startsWith("monthly/"))
            {
                JsonNode keys = json.readTree(id.substring("monthly/".length()));
                url = "/crm/forecast/analysis/diff/detail";
                p.put("month", generation.path("date").asText().substring(0, 7));
                p.put("metricKey", keys.get(1).asText());
                if (!keys.get(0).isNull()) p.put("category", keys.get(0).asText());
            }
            else
            {
                String[] parts = id.split("/", 3);
                if (parts.length != 3) throw new ServiceException("下钻来源无效");
                url = "/crm/dashboard/detail";
                p.put("moduleType", parts[0]); p.put("metricKey", parts[1]); p.put("includeTotal", "true");
                json.readTree(parts[2]).properties().forEach(entry -> p.put(entry.getKey(), entry.getValue().asText()));
                if ("true".equals(p.get("completedAnalysis"))) url = "/crm/completed/analysisDetail";
            }
            String receipt = reads.get(url + json.writeValueAsString(p));
            if (receipt == null) throw new ServiceException("缺少本次生成的完整明细凭据");
            JsonNode raw = json.readTree(receipt);
            int count = raw.isArray() ? raw.size() : raw.path("rows").size();
            if (count != field.getValue().path("rows").size()) throw new ServiceException("明细数量与本次读取不一致");
            if ("true".equals(p.get("classification"))
                && (!raw.path("classifications").equals(sameValue, field.getValue().path("classifications"))
                    || !raw.path("classificationValues").equals(field.getValue().path("classificationValues"))))
                throw new ServiceException("分类图表与本次读取不一致");
        }
    }

    private void validateDrills(JsonNode node, JsonNode details)
    {
        if (node.hasNonNull("drill") && !details.has(node.path("drill").asText())) throw new ServiceException("汇报缺少下钻明细");
        if (node.isContainerNode()) for (JsonNode child : node) validateDrills(child, details);
    }

    private String archive(Long deptId, String date)
    {
        String html = archives.content(deptId, LocalDate.parse(date).toString());
        if (html == null) throw new ServiceException("该日暂无留档");
        return html;
    }

    private JsonNode generation(String id) throws Exception
    {
        if (id == null || !id.matches("[a-f0-9-]{36}")) throw denied();
        String value = redis.getCacheObject(PREFIX + id);
        if (value == null) throw new ServiceException("本次生成已过期，请重新生成后留档");
        JsonNode result = json.readTree(value);
        if (result.path("userId").asLong() != CrmRoleLevelUtils.getCurrentResolvedUser().getUserId()) throw denied();
        if (!LocalDate.now(SHANGHAI).toString().equals(result.path("date").asText())) throw new ServiceException("日期已变化，请重新生成当天材料");
        Set<Long> original = new HashSet<>(), contract = CrmContractDashboardScope.maximum(CrmRoleLevelUtils.getCurrentResolvedUser());
        result.path("scope").forEach(member -> original.add(member.asLong()));
        contract.retainAll(original);
        Set<Long> previous = new HashSet<>();
        result.path("contractScope").forEach(member -> previous.add(member.asLong()));
        if (!result.has("contractScope") || !previous.equals(contract))
            throw new ServiceException("新签人员范围已变化，请重新生成当天材料");
        if (!"current-week-friday".equals(result.path("contractPeriod").asText()))
            throw new ServiceException("新签下周口径已更新，请重新生成当天材料");
        return result;
    }

    private SysUser checkDepartment(Long id)
    {
        SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (!canAccess(user, id)) throw denied();
        return user;
    }

    private boolean canAccess(SysUser user, Long id)
    {
        return user != null && DEPARTMENTS.contains(id) && (CrmDataScopeUtils.hasGlobalDataAccess(user)
            || id.equals(CrmDataScopeUtils.businessUnitDeptId(user.getDeptId())));
    }

    private Set<Long> departmentUsers(Long id) { return new HashSet<>(users.selectUserIdsByDeptIdAndChildren(id)); }

    private boolean canArchive(SysUser user, Long id)
    {
        String level = user.isAdmin() ? "admin" : CrmRoleLevelUtils.getRoleLevel(user);
        Set<Long> readable = CrmDataScopeUtils.getReadableUserIds(user);
        return Set.of("admin", "sysadmin", "director", "manager", "data_entry").contains(level)
            && (readable == null || readable.containsAll(departmentUsers(id)))
            && SecurityUtils.hasPermi("system:departmentReport:archive")
            && SecurityUtils.hasPermi("system:dashboard:list") && SecurityUtils.hasPermi("system:completed:list") && SecurityUtils.hasPermi("system:forecast:list");
    }

    private ServiceException denied() { return new ServiceException("无权访问该部门汇报", 403); }
}
