package com.ruoyi.agent;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.Statement;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import jakarta.annotation.PreDestroy;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import static com.ruoyi.agent.CrmDataCheckRules.*;

@Service
class CrmDataCheckService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx, read;
    private final CrmAgentService agent;
    private final CrmCustomerMapper customers;
    // ponytail: 单部署最多两个校验任务并行；多实例扩展时改用数据库租约领取和分布式工作队列。
    private final ExecutorService workers = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "crm-data-check"); t.setDaemon(true); return t; });
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean dispatching = new AtomicBoolean();

    CrmDataCheckService(DataSource source, PlatformTransactionManager manager, CrmAgentService agent,
                        CrmCustomerMapper customers) {
        jdbc = new JdbcTemplate(source); jdbc.setQueryTimeout(30);
        tx = new TransactionTemplate(manager);
        read = new TransactionTemplate(manager); read.setReadOnly(true);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.agent = agent; this.customers = customers;
    }
    private boolean allowed(CrmAgentData.Scope scope, String code) { return scope.full() || scope.restrictions().containsKey(table(code).table()); }
    JSONObject options() {
        var actor = agent.current(); var scope = agent.scope(actor);
        List<Table> tables = TABLES.stream().filter(t -> allowed(scope, t.code()) && RULES.stream().anyMatch(r -> r.source().equals(t.code()))).toList();
        return JSONObject.of("tables", tables.stream().map(t -> JSONObject.of("code", t.code(), "name", t.name())).toList(),
            "rules", RULES.stream().filter(r -> allowed(scope, r.source())).map(r -> definition(r, scope)).toList(), "version", VERSION);
    }
    static JSONObject definition(Rule rule, CrmAgentData.Scope scope) {
        return JSONObject.of("id", rule.id(), "name", rule.name(), "sourceCode", rule.source(), "source", name(rule.source()),
            "target", targetName(rule), "matching", rule.matching(), "fields", rule.fields(), "reason", rule.reason(), "description", rule.description());
    }
    record Input(List<String> tables, int year, int month, LocalDate asOf) {}
    static Input input(JSONObject json) {
        try {
            JSONArray codes = json.getJSONArray("tables"); Integer year = json.getInteger("year"), month = json.getInteger("month");
            LocalDate today = LocalDate.now(ZONE), asOf = LocalDate.parse(json.getString("asOf"));
            if (codes == null || codes.isEmpty() || codes.size() > TABLES.size() || year == null || year < 2000 || year > 2100
                || month == null || month < 0 || month > 12 || asOf.isAfter(today) || asOf.getYear() < 2000) throw new IllegalArgumentException();
            List<String> tables = codes.toJavaList(String.class).stream().distinct().toList();
            for (String code : tables) { table(code); if (RULES.stream().noneMatch(r -> r.source().equals(code))) throw new IllegalArgumentException(); }
            return new Input(tables, year, month, asOf);
        } catch (RuntimeException e) { throw new ServiceException("请选择有补充核查规则的业务表、2000—2100年、全部月份或1—12月，以及不晚于今天的核查截至日"); }
    }
    List<Long> submit(JSONObject json) {
        Input input = input(json); var actor = agent.current(); var scope = agent.scope(actor);
        for (String code : input.tables()) if (!allowed(scope, code)) throw new ServiceException("没有所选业务表读取权限");
        try {
            return tx.execute(status -> {
                List<Long> ids = new ArrayList<>();
                for (String code : input.tables()) {
                    var key = new GeneratedKeyHolder();
                    jdbc.update(connection -> {
                        var statement = connection.prepareStatement("""
                            INSERT INTO ai_agent_data_check(owner_id,scope_key,source_code,active_key,check_year,check_month,as_of,rule_version,status,rule_total)
                            VALUES (?,?,?,?,?,?,?,?,'queued',?)
                            """, Statement.RETURN_GENERATED_KEYS);
                        statement.setLong(1, actor.id()); statement.setString(2, scope.key()); statement.setString(3, code); statement.setString(4, code);
                        statement.setInt(5, input.year()); statement.setInt(6, input.month()); statement.setObject(7, input.asOf()); statement.setString(8, VERSION);
                        statement.setLong(9, RULES.stream().filter(r -> r.source().equals(code)).count()); return statement;
                    }, key);
                    ids.add(Objects.requireNonNull(key.getKey()).longValue());
                }
                discardSuperseded(actor.id());
                return ids;
            });
        } catch (DuplicateKeyException e) { throw new ServiceException("所选业务表已有排队或校验中的任务，请去掉正在校验的表后重试"); }
    }
    private void discardSuperseded(long owner) {
        jdbc.update("""
            DELETE older FROM ai_agent_data_check older JOIN ai_agent_data_check newer
              ON newer.owner_id=older.owner_id AND newer.source_code=older.source_code AND newer.id>older.id
            WHERE older.owner_id=? AND older.status NOT IN ('queued','running') AND older.active_key IS NULL
            """, owner);
    }
    JSONObject jobs() {
        var actor = agent.current(); var scope = agent.scope(actor);
        discardSuperseded(actor.id());
        List<Map<String,Object>> rows = jdbc.queryForList("""
            SELECT id,source_code,check_year,check_month,as_of,rule_version,status,rule_total,rule_done,checked_count,finding_count,
                   scope_key,error,created_at,started_at,finished_at FROM ai_agent_data_check
            WHERE owner_id=? AND id IN (SELECT MAX(id) FROM ai_agent_data_check WHERE owner_id=? GROUP BY source_code)
            ORDER BY id DESC
            """, actor.id(), actor.id());
        for (var row : rows) {
            String code = row.get("source_code").toString(); row.put("source", name(code));
            boolean readable = scope.key().equals(row.remove("scope_key")) && allowed(scope, code); row.put("readable", readable);
            if (!readable) { row.put("checked_count", null); row.put("finding_count", null); row.put("error", "权限范围已变化，请重新校验"); }
        }
        return JSONObject.of("jobs", rows, "busy", jdbc.queryForList("SELECT source_code FROM ai_agent_data_check WHERE active_key IS NOT NULL", String.class).stream().filter(code -> allowed(scope, code)).toList());
    }
    private Map<String,Object> job(long id, CrmAgentService.Actor actor, CrmAgentData.Scope scope) {
        var rows = jdbc.queryForList("""
            SELECT * FROM ai_agent_data_check WHERE id=? AND owner_id=?
            AND id=(SELECT MAX(latest.id) FROM ai_agent_data_check latest
                    WHERE latest.owner_id=? AND latest.source_code=ai_agent_data_check.source_code)
            """, id, actor.id(), actor.id());
        if (rows.isEmpty()) throw new ServiceException("校验任务不存在或无权查看");
        var row = rows.get(0);
        if (!scope.key().equals(row.get("scope_key")) || !allowed(scope, row.get("source_code").toString())) throw new ServiceException("读取权限范围已变化，请重新校验");
        return row;
    }
    JSONObject detail(long id) {
        var actor = agent.current(); var scope = agent.scope(actor);
        return read.execute(status -> {
            var row = job(id, actor, scope);
            JSONObject result = row.get("result_json") == null ? JSONObject.of("rules", List.of(), "findings", List.of()) : JSON.parseObject(row.get("result_json").toString());
            checkReferences(result, scope);
            describeSavedResult(result);
            result.remove("references"); result.put("id", id); result.put("status", row.get("status")); result.put("error", row.get("error"));
            result.put("year", row.get("check_year")); result.put("month", row.get("check_month")); result.put("asOf", row.get("as_of").toString());
            result.put("ruleVersion", row.get("rule_version"));
            result.put("source", name(row.get("source_code").toString())); result.put("createdAt", row.get("created_at").toString());
            return result;
        });
    }
    /** 旧结果仅补展示文案，依据保存时的规则定义，不用现行规则重判或覆盖历史。 */
    static void describeSavedResult(JSONObject result) {
        Map<String, String> descriptions = new HashMap<>();
        for (Object value : result.getJSONArray("rules")) {
            JSONObject rule = (JSONObject)value, definition = rule.getJSONObject("definition");
            if (definition == null) continue;
            String description = definition.getString("description", "匹配条件：" + definition.getString("matching", "")
                + "；核对内容：" + definition.getString("fields", "") + "；判定说明：" + definition.getString("reason", ""));
            definition.put("description", description); descriptions.put(rule.getString("ruleId"), description);
        }
        for (Object value : result.getJSONArray("findings")) {
            JSONObject finding = (JSONObject)value;
            finding.putIfAbsent("ruleDescription", descriptions.getOrDefault(finding.getString("ruleId"), finding.getString("basis", "")));
            if ("关联记录".equals(finding.getString("field"))) finding.put("field", "未找到对应的"
                + finding.getString("未匹配".equals(finding.getString("left")) ? "source" : "target", "业务") + "记录");
            if ("关联记录".equals(finding.getString("leftField"))) finding.put("leftField", "");
            if ("校验条件".equals(finding.getString("rightField"))) finding.put("rightField", "");
        }
    }
    private void checkReferences(JSONObject result, CrmAgentData.Scope scope) {
        JSONObject refs = result.getJSONObject("references"); if (refs == null) return;
        Map<String, Set<String>> byTable = new LinkedHashMap<>();
        for (String code : refs.keySet()) {
            if (!allowed(scope, code)) throw new ServiceException("关联业务表读取权限已变化，请重新校验");
            byTable.computeIfAbsent(table(code).table(), ignored -> new LinkedHashSet<>()).addAll(refs.getJSONArray(code).toJavaList(String.class));
        }
        for (var entry : byTable.entrySet()) {
            List<String> ids = new ArrayList<>(entry.getValue());
            for (int offset = 0; offset < ids.size(); offset += LIMIT) {
                List<String> group = ids.subList(offset, Math.min(offset + LIMIT, ids.size()));
                String sql = "SELECT COUNT(*) FROM " + entry.getKey() + " d WHERE " + sourceOwner(scope, entry.getKey(), "d")
                    + " AND id IN (" + String.join(",", Collections.nCopies(group.size(), "?")) + ")";
                Long count = jdbc.queryForObject(sql, Long.class, group.toArray());
                if (count == null || count != group.size()) throw new ServiceException("校验证据已删除或归属发生变化，请重新校验后查看或导出");
            }
        }
    }

    @Scheduled(fixedDelay = 3000)
    void dispatch() {
        if (!dispatching.compareAndSet(false, true)) return;
        try {
            // 心跳在每条规则前后刷新；查询有30秒超时，5分钟无心跳视为中断，不让旧任务永久占表。
            jdbc.update("UPDATE ai_agent_data_check SET status='failed',active_key=NULL,error='校验中断或服务重启，请重新校验',finished_at=NOW() WHERE status='running' AND heartbeat_at<DATE_SUB(NOW(), INTERVAL 5 MINUTE)");
            int slots = 2 - inFlight.size(); if (slots <= 0) return;
            for (Long id : jdbc.queryForList("SELECT id FROM ai_agent_data_check WHERE status='queued' ORDER BY id LIMIT ?", Long.class, slots)) {
                if (inFlight.add(id)) try { workers.execute(() -> { try { run(id); } finally { inFlight.remove(id); } }); }
                catch (RejectedExecutionException e) { inFlight.remove(id); }
            }
        } catch (org.springframework.dao.DataAccessException e) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("数据校验调度暂不可用，请检查标准迁移结构 ({})", e.getClass().getSimpleName());
        } finally { dispatching.set(false); }
    }
    private void run(long id) {
        String lease = UUID.randomUUID().toString();
        if (jdbc.update("UPDATE ai_agent_data_check SET status='running',lease_token=?,started_at=NOW(),heartbeat_at=NOW() WHERE id=? AND status='queued'", lease, id) == 0) return;
        try {
            var row = jdbc.queryForMap("SELECT * FROM ai_agent_data_check WHERE id=?", id);
            var actor = agent.actor(((Number)row.get("owner_id")).longValue()); actor.require(CrmAgentService.USE);
            var scope = agent.scope(actor);
            if (!scope.key().equals(row.get("scope_key"))) throw new ServiceException("权限范围已变化，请重新校验");
            if (!VERSION.equals(row.get("rule_version"))) throw new ServiceException("规则版本已变化，请重新发起校验");
            String code = row.get("source_code").toString();
            List<Rule> rules = RULES.stream().filter(r -> r.source().equals(code)).toList();
            if (rules.isEmpty()) throw new ServiceException("该业务表尚无适用校验规则，本次未校验");
            Set<String> dependencies = new LinkedHashSet<>();
            for (Rule rule : rules) if (rule.dependencies().stream().allMatch(c -> allowed(scope, c))) dependencies.addAll(rule.dependencies());
            JSONObject result = new JSONObject();
            List<JSONObject> ruleResults = new ArrayList<>(); Map<String, JSONObject> findings = new LinkedHashMap<>();
            result.put("rules", ruleResults); result.put("findings", List.of()); result.put("ruleVersion", VERSION);
            result.put("year", row.get("check_year")); result.put("month", row.get("check_month")); result.put("asOf", row.get("as_of").toString());
            Snapshot snapshot = read.execute(status -> load(dependencies, scope, ((Number)row.get("check_year")).intValue(), ((Number)row.get("check_month")).intValue(), LocalDate.parse(row.get("as_of").toString()), result));
            long checked = 0; boolean partial = false;
            for (Rule rule : rules) {
                heartbeat(id, lease);
                JSONObject found;
                try {
                    if (rule.dependencies().stream().anyMatch(c -> !allowed(scope, c)))
                        found = JSONObject.of("ruleId", rule.id(), "name", rule.name(), "status", "unavailable", "checked", 0, "error", "缺少关联业务表读取权限，本规则未校验");
                    else found = snapshot.run(rule);
                } catch (RuntimeException e) { found = JSONObject.of("ruleId", rule.id(), "name", rule.name(), "status", "failed", "checked", 0,
                    "error", e instanceof ServiceException ? e.getMessage() : "本规则字段读取或判定失败，请核对业务数据及规则配置"); }
                found.put("definition", definition(rule, scope));
                JSONArray details = found.getJSONArray("findings");
                if (details != null) for (Object value : details) { JSONObject item = (JSONObject)value; findings.putIfAbsent(item.getString("fingerprint"), item); }
                found.put("findingCount", details == null ? 0 : details.stream().filter(v -> !"正常状态".equals(((JSONObject)v).getString("kind"))).count());
                found.remove("findings");
                ruleResults.add(found); checked += found.getLongValue("checked");
                partial |= !"completed".equals(found.getString("status"));
                result.put("findings", new ArrayList<>(findings.values()));
                result.put("findingCount", findings.values().stream().filter(f -> !"正常状态".equals(f.getString("kind"))).count());
                String json = JSON.toJSONString(result);
                if (json.length() > 12_000_000) throw new ServiceException("本表结果超过安全容量，请按月份缩小范围；未将部分结果标为全量");
                if (jdbc.update("UPDATE ai_agent_data_check SET rule_done=?,checked_count=?,finding_count=?,result_json=?,heartbeat_at=NOW() WHERE id=? AND status='running' AND lease_token=?",
                    ruleResults.size(), checked, result.getLongValue("findingCount"), json, id, lease) == 0) throw new ServiceException("任务租约已失效");
            }
            jdbc.update("UPDATE ai_agent_data_check SET status=?,active_key=NULL,finished_at=NOW() WHERE id=? AND status='running' AND lease_token=?", partial ? "partial" : "succeeded", id, lease);
        } catch (RuntimeException e) {
            jdbc.update("UPDATE ai_agent_data_check SET status='failed',active_key=NULL,error=?,finished_at=NOW() WHERE id=? AND status='running' AND lease_token=?",
                e instanceof ServiceException ? e.getMessage() : "取数或执行失败，请核对迁移结构和业务字段后重试", id, lease);
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("数据校验任务 {} 失败 ({})", id, e.getClass().getSimpleName());
        }
    }
    private void heartbeat(long id, String lease) {
        if (jdbc.update("UPDATE ai_agent_data_check SET heartbeat_at=NOW() WHERE id=? AND status='running' AND lease_token=?", id, lease) == 0) throw new ServiceException("任务已中断");
    }
    private Snapshot load(Set<String> dependencies, CrmAgentData.Scope scope, int year, int month, LocalDate asOf, JSONObject result) {
        Map<String, List<JSONObject>> sources = new LinkedHashMap<>(), cache = new HashMap<>(); JSONObject refs = new JSONObject();
        result.put("readAt", LocalDateTime.now(ZONE).toString()); result.put("references", refs);
        for (String code : dependencies) {
            Table table = table(code); String db = table.table();
            List<JSONObject> all = cache.computeIfAbsent(db, ignored -> querySource(code, scope));
            List<JSONObject> rows = table.sheet().isEmpty() ? all : all.stream().filter(r -> table.sheet().equals(r.getString("sheet_type"))).toList();
            sources.put(code, rows); refs.put(code, rows.stream().map(r -> text(r.get("id"))).distinct().toList());
        }
        List<String> completedUploads = dependencies.stream().anyMatch(c -> c.startsWith("completed_")) ? jdbc.queryForList(
            "SELECT CAST(id AS CHAR) FROM crm_completed_upload WHERE status=? OR status IS NULL OR status NOT LIKE '历史导入-%' ORDER BY COALESCE(status=?,0) DESC,update_time DESC,create_time DESC,id DESC LIMIT 1", String.class, "历史导入-" + year, "历史导入-" + year) : List.of();
        boolean historical = !completedUploads.isEmpty() && jdbc.queryForObject("SELECT COUNT(*) FROM crm_completed_upload WHERE status=?", Long.class, "历史导入-" + year) > 0;
        List<String> forecastUploads = dependencies.stream().anyMatch(c -> c.startsWith("forecast_")) ? jdbc.queryForList(
            "SELECT CAST(id AS CHAR) FROM crm_forecast_upload WHERE forecast_month>=? AND forecast_month<=?", String.class,
            YearMonth.of(year, month == 0 ? 1 : month).toString(), YearMonth.of(year, month == 0 ? 12 : month).toString()) : List.of();
        result.put("batches", sources.entrySet().stream().filter(e -> e.getKey().startsWith("completed_") || e.getKey().startsWith("forecast_"))
            .map(e -> {
                List<String> uploads = e.getKey().startsWith("completed_") ? completedUploads : forecastUploads;
                return JSONObject.of("source", name(e.getKey()), "count", e.getValue().size(), "batches", e.getValue().isEmpty() ? uploads : e.getValue().stream().map(r -> first(r, "upload_id")).distinct().toList(),
                    "note", e.getValue().isEmpty() ? uploads.isEmpty() ? "没有所选范围可用的上传批次，不能按0判断通过" : "存在上传批次，本工作表在权限内没有记录，不代表缺失值都为0" : "按各规则指定期间及匹配条件检查");
            }).toList());
        var snapshot = new Snapshot(sources, year, month, asOf, historical);
        Map<String, List<String>> aliases = new HashMap<>();
        var bids = index(sources.getOrDefault("bid", List.of()), "lead_number");
        for (JSONObject lead : sources.getOrDefault("lead", List.of())) for (JSONObject bid : bids.getOrDefault(key(lead, "lead_number"), List.of())) {
            String left = first(lead, "customer_name"), right = first(bid, "customer_name");
            if (!normalize(left).equalsIgnoreCase(normalize(right))) {
                if (!left.isEmpty()) aliases.computeIfAbsent(left, customers::selectNamesByNameOrShortName);
                if (!right.isEmpty()) aliases.computeIfAbsent(right, customers::selectNamesByNameOrShortName);
            }
        }
        snapshot.customerNames = value -> aliases.getOrDefault(value, List.of(value));
        return snapshot;
    }
    private List<JSONObject> querySource(String code, CrmAgentData.Scope scope) {
        List<JSONObject> rows = jdbc.query(sourceSql(code, scope) + " LIMIT 20001", (rs, index) -> {
            JSONObject row = new JSONObject(); var metadata = rs.getMetaData();
            for (int i = 1; i <= metadata.getColumnCount(); i++) row.put(metadata.getColumnLabel(i), rs.getObject(i));
            return row;
        });
        // ponytail: 单任务每个关联来源最多20000行；达到上限时明确失败，规模增长后改为数据库分组及结果流式落盘。
        if (rows.size() > LIMIT) throw new ServiceException("关联来源超过当前单来源20000条上限，未执行不完整校验，请联系管理员调整取数或扩展容量");
        return rows;
    }
    static String sourceSql(String code, CrmAgentData.Scope scope) {
        String db = table(code).table(), owner = sourceOwner(scope, db, "d");
        return switch (db) {
            case "crm_completed_data" -> """
                WITH batches AS (SELECT id,status,ROW_NUMBER() OVER(PARTITION BY IF(status LIKE '历史导入-%',status,'当前') ORDER BY update_time DESC,create_time DESC,id DESC) AS n FROM crm_completed_upload)
                SELECT d.*,b.status AS batchStatus FROM crm_completed_data d JOIN batches b ON d.upload_id=b.id AND b.n=1 WHERE
                """ + owner;
            case "crm_forecast_data" -> "SELECT d.* FROM crm_forecast_data d JOIN crm_forecast_upload u ON d.upload_id=u.id AND d.forecast_month=u.forecast_month WHERE " + owner;
            case "crm_customer_service_done" -> "SELECT d.*,r.task_confirmed FROM crm_customer_service_done d LEFT JOIN crm_customer_service r ON r.id=d.service_requirement_id AND "
                + (scope.full() || scope.restrictions().containsKey("crm_customer_service") ? CrmAgentData.ownerSql(scope, "crm_customer_service", "r") : "1=0") + " WHERE " + owner;
            case "crm_market_research_record" -> "SELECT d.*,t.name AS task_name,t.status AS task_status,t.rules_json FROM crm_market_research_record d JOIN crm_market_research_task t ON d.task_id=t.id WHERE " + owner;
            default -> "SELECT d.* FROM " + db + " d WHERE " + owner;
        };
    }

    /** 正常业务数据源可核对用户归属；财务旧快照按实际责任人纠正，不能沿用冗余客户经理。 */
    static String sourceOwner(CrmAgentData.Scope scope, String table, String alias) {
        String ordinary = CrmAgentData.ownerSql(scope, table, alias);
        if (scope.full() || !table.equals("crm_completed_data")) return ordinary;
        String p = alias.isEmpty() ? "" : alias + ".";
        String person = "CAST(TRIM(CASE " + p + "sheet_type WHEN 'kaipiao' THEN JSON_UNQUOTE(JSON_EXTRACT(" + p + "data_json,'$.\"开票责任人\"')) ELSE JSON_UNQUOTE(JSON_EXTRACT(" + p + "data_json,'$.\"回款责任人\"')) END) AS BINARY)";
        String sameOwner = "CASE WHEN CAST(TRIM(" + p + "responsible) AS BINARY)=" + person
            + " AND EXISTS(SELECT 1 FROM sys_user check_owner WHERE check_owner.user_id=" + p + "responsible_user_id AND check_owner.del_flag='0' AND CAST(TRIM(check_owner.nick_name) AS BINARY)=" + person + ") THEN " + p + "responsible_user_id END";
        String uniqueOwner = "(SELECT MIN(check_unique.user_id) FROM sys_user check_unique WHERE check_unique.del_flag='0' AND CAST(TRIM(check_unique.nick_name) AS BINARY)=" + person + " HAVING COUNT(*)=1)";
        String ids = String.join(",", scope.restrictions().get(table).ids().stream().map(id -> Long.toString(Long.parseLong(id))).toList());
        if (ids.isEmpty()) ids = "-1";
        return "((" + p + "sheet_type NOT IN ('kaipiao','huikuan') AND " + ordinary + ") OR (" + p + "sheet_type IN ('kaipiao','huikuan') AND COALESCE(" + sameOwner + "," + uniqueOwner + ") IN (" + ids + ")))";
    }

    CrmAgentService.Download export(long id) {
        JSONObject result = detail(id);
        if (Set.of("queued", "running").contains(result.getString("status")) || result.getJSONArray("rules").isEmpty())
            throw new ServiceException("任务尚未结束或没有可导出的规则结果，请先查看执行进度");
        return workbook(id, result);
    }
    static CrmAgentService.Download workbook(long id, JSONObject result) {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            CellStyle heading = workbook.createCellStyle(); Font font = workbook.createFont(); font.setBold(true); heading.setFont(font);
            Sheet summary = workbook.createSheet("校验汇总");
            write(summary, heading, List.of("项目", "内容"), List.of(
                List.of("业务表", result.getString("source")), List.of("任务编号", Long.toString(id)), List.of("状态", statusName(result.getString("status"))),
                List.of("取数时间", result.getString("readAt", "尚未取数")), List.of("规则版本", result.getString("ruleVersion", VERSION)),
                List.of("未完成原因", result.getString("error", "")),
                List.of("范围", result.getString("year", "") + "年 / " + result.getString("month", "") + "月（0为全年）；截至" + result.getString("asOf", "")),
                List.of("说明", "业务数据可能已修改，本文件与页面使用同一次已保存结果；预测偏差不等于录入错误；正常状态不计问题。")));
            Sheet detail = workbook.createSheet("问题明细");
            List<String> keys = List.of("kind", "ruleDescription", "source", "target", "customer", "businessKey", "field", "leftField", "left", "rightField", "right", "difference", "basis", "suggestion", "reason");
            JSONArray findings = result.getJSONArray("findings");
            write(detail, heading, List.of("类型", "校验规则说明", "业务表", "关联业务表", "客户", "业务匹配键", "核对事项", "本表字段名", "本表原值", "关联表字段名", "关联表原值/规则值", "关联值减本表值", "规则依据", "建议", "为什么需要核对"),
                findings.stream().map(value -> { JSONObject row = (JSONObject)value; return keys.stream().map(k -> text(row.get(k))).toList(); }).toList());
            formatFindingValues(detail, findings, keys);
            Sheet rules = workbook.createSheet("规则说明");
            write(rules, heading, List.of("规则编号", "规则", "业务表", "关联业务表", "匹配条件", "比较字段", "为什么检查", "执行状态", "检查项数", "问题项数", "未完成原因", "校验规则详细说明"),
                result.getJSONArray("rules").stream().map(value -> {
                    JSONObject row = (JSONObject)value, d = row.getJSONObject("definition");
                    return List.of(row.getString("ruleId"), row.getString("name"), d.getString("source"), d.getString("target"), d.getString("matching"), d.getString("fields"), d.getString("reason"), statusName(row.getString("status")), row.getString("checked"), row.getString("findingCount", "0"), row.getString("error", ""),
                        d.getString("description", "匹配条件：" + d.getString("matching") + "；核对内容：" + d.getString("fields") + "；判定说明：" + d.getString("reason")));
                }).toList());
            workbook.write(output);
            return new CrmAgentService.Download("数据校验-" + id + ".xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        } catch (java.io.IOException e) { throw new ServiceException("校验结果导出失败"); }
    }
    private static void formatFindingValues(Sheet sheet, JSONArray findings, List<String> keys) {
        var workbook = sheet.getWorkbook();
        CellStyle number = workbook.createCellStyle(); number.setDataFormat(workbook.createDataFormat().getFormat("0.############################"));
        CellStyle dateStyle = workbook.createCellStyle(); dateStyle.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
        CellStyle timeStyle = workbook.createCellStyle(); timeStyle.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd hh:mm:ss"));
        CellStyle identifier = workbook.createCellStyle(); identifier.setDataFormat(workbook.createDataFormat().getFormat("@"));
        sheet.setDefaultColumnStyle(keys.indexOf("difference"), number);
        int index = 1;
        for (Object value : findings) {
            JSONObject finding = (JSONObject)value;
            for (String key : List.of("left", "right", "difference")) {
                String raw = finding.getString(key, ""), field = finding.getString(key + "Field", finding.getString("field", ""));
                Cell cell = sheet.getRow(index).getCell(keys.indexOf(key));
                if (!key.equals("difference") && "@".equals(com.ruoyi.common.utils.poi.ExcelUtil.textFormat(field))) cell.setCellStyle(identifier);
                else if (key.equals("difference") || field.matches(".*(金额|余额|净额|产出).*")) {
                    BigDecimal amount = amount(raw); cell.setCellStyle(number);
                    if (amount != null && amount.stripTrailingZeros().precision() <= 15 && Double.isFinite(amount.doubleValue())) cell.setCellValue(amount.doubleValue());
                } else if (field.matches(".*(日期|时间).*")) {
                    boolean timestamp = raw.matches("\\d{4}-\\d{2}-\\d{2}[ T].*");
                    cell.setCellStyle(timestamp ? timeStyle : dateStyle);
                    LocalDateTime time = moment(raw);
                    if (time != null && raw.matches("\\d{4}-\\d{2}-\\d{2}([ T].*)?")) cell.setCellValue(timestamp ? time : time.toLocalDate().atStartOfDay());
                }
            }
            index += keys.stream().mapToInt(key -> Math.max(1, (text(finding.get(key)).length() + 32766) / 32767)).max().orElse(1);
        }
    }
    private static String statusName(String status) {
        return switch (status) { case "queued" -> "等待中"; case "running" -> "校验中"; case "succeeded", "completed" -> "已完成"; case "partial" -> "部分完成"; case "empty" -> "无适用数据"; case "unavailable" -> "缺少关联表权限"; default -> "失败"; };
    }
    private static void write(Sheet sheet, CellStyle heading, List<String> headers, List<List<String>> rows) {
        Row first = sheet.createRow(0);
        for (int i = 0; i < headers.size(); i++) { Cell cell = first.createCell(i); cell.setCellValue(headers.get(i)); cell.setCellStyle(heading); sheet.setColumnWidth(i, 24 * 256); }
        boolean segmented = rows.stream().flatMap(Collection::stream).anyMatch(value -> value != null && value.length() > 32767);
        if (segmented) { Cell cell = first.createCell(headers.size()); cell.setCellValue("长内容分段（同一问题）"); cell.setCellStyle(heading); }
        int index = 1;
        for (List<String> row : rows) {
            int parts = row.stream().mapToInt(v -> v == null ? 1 : Math.max(1, (v.length() + 32766) / 32767)).max().orElse(1);
            for (int part = 0; part < parts; part++) {
                Row target = sheet.createRow(index++);
                for (int i = 0; i < row.size(); i++) {
                    String value = Objects.toString(row.get(i), "");
                    if (value.length() > 32767) value = value.substring(Math.min(value.length(), part * 32767), Math.min(value.length(), (part + 1) * 32767));
                    target.createCell(i, CellType.STRING).setCellValue(value);
                }
                if (segmented) target.createCell(headers.size(), CellType.STRING).setCellValue((part + 1) + "/" + parts);
            }
        }
        sheet.createFreezePane(0, 1); sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, Math.max(0, index - 1), 0, headers.size() - 1));
    }
    @PreDestroy void close() { workers.shutdownNow(); }
}
