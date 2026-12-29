package com.ruoyi.system.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.alibaba.fastjson2.JSON;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.exception.CrmFieldValidationException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.*;
import com.ruoyi.system.utils.CrmFieldRuleValidator;
import com.ruoyi.system.utils.CrmFieldWriteValidator;

/** 配置为空时不转换、不补齐、不验证业务字段。目录和关联均由服务端固定发布。 */
@Service
public class CrmFieldMaintenanceService
{
    private static final String LOCK_KEY = "__revision__";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final CrmFieldDeployment deployment;
    private final List<Table> tables;
    private final Map<String, Field> fieldsByRule = new LinkedHashMap<>();
    private final Set<String> guardedTables = new HashSet<>();
    private volatile boolean installed;

    public CrmFieldMaintenanceService(DataSource dataSource, PlatformTransactionManager manager,
                                     CrmFieldDeployment deployment) throws IOException
    {
        this.jdbc = new JdbcTemplate(dataSource);
        this.transaction = new TransactionTemplate(manager);
        this.deployment = deployment;
        try (var input = new ClassPathResource("crm/field-maintenance-catalog.json").getInputStream())
        {
            tables = JSON.parseArray(new String(input.readAllBytes(), StandardCharsets.UTF_8), Table.class);
        }
        for (Table table : tables)
        {
            quote(table.table);
            guardedTables.add(table.table);
            for (Field field : table.fields)
            {
                quote(field.column);
                if (!field.editable && !"ENUM".equals(field.type)) continue;
                fieldsByRule.putIfAbsent(field.ruleKey, field);
                for (Target target : field.targets)
                {
                    quote(target.table);
                    quote(target.column);
                    guardedTables.add(target.table);
                }
            }
        }
        installed = schemaInstalled();
        if (!installed)
        {
            // 首装和目录升级均只补齐禁用占位；INSERT IGNORE 保留已有规则、协调版本及业务数据。
            var schema = new ResourceDatabasePopulator(new ClassPathResource("crm/field-maintenance-schema.sql"));
            schema.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
            schema.execute(dataSource);
            installed = schemaInstalled();
            if (!installed) throw new ServiceException("字段配置初始化未完成，请检查服务日志后重试");
        }
        if (installed) loadRules();
        if (deployment.needsRecovery()) synchronizeDeployment();
    }

    public static String quote(String identifier)
    {
        if (identifier == null || !identifier.matches("[a-z][a-z0-9_]*")) throw new IllegalArgumentException("字段目录标识不合法");
        return "`" + identifier + "`";
    }

    private boolean schemaInstalled()
    {
        Integer ruleTable = jdbc.queryForObject("select count(*) from information_schema.TABLES where TABLE_SCHEMA=DATABASE() and TABLE_NAME='crm_field_rule'", Integer.class);
        if (ruleTable == null || ruleTable == 0) return false;
        Integer enabled = jdbc.queryForObject("select count(*) from crm_field_rule where enabled=1", Integer.class);
        List<String> expectedKeys = new ArrayList<>(fieldsByRule.entrySet().stream().filter(e -> e.getValue().editable).map(Map.Entry::getKey).toList());
        expectedKeys.add(LOCK_KEY);
        guardedTables.forEach(physical -> expectedKeys.add("__table__:" + physical));
        Integer placeholders = jdbc.queryForObject("select count(*) from crm_field_rule where rule_key in ("
            + String.join(",", java.util.Collections.nCopies(expectedKeys.size(), "?")) + ")", Integer.class, expectedKeys.toArray());
        boolean complete = placeholders != null && placeholders == expectedKeys.size();
        // 新目录缺少占位是正常升级；已有规则却丢失协调版本属于损坏，不能用版本零掩盖。
        if (!complete && enabled != null && enabled > 0
            && jdbc.queryForObject("select count(*) from crm_field_rule where rule_key=?", Integer.class, LOCK_KEY) == 0)
            throw new ServiceException("已有启用规则但协调版本记录丢失，请先恢复 __revision__ 配置，禁止重置有效规则版本");
        return complete;
    }

    public boolean installed() { return installed; }
    public boolean guards(String physicalTable) { return guardedTables.contains(physicalTable); }

    private void requireInstalled()
    {
        if (!installed) installed = schemaInstalled();
        if (!installed) throw new ServiceException("字段配置暂不可用，请重新进入表头及下拉设置页面；若仍失败请联系管理员");
    }

    public Table table(String key)
    {
        return tables.stream().filter(table -> table.key.equals(key)).findFirst()
            .orElseThrow(() -> new ServiceException("业务表不在表头及下拉设置目录中"));
    }

    public Table apiTable(String path)
    {
        if (path == null) return null;
        return tables.stream().filter(table -> path.equals(table.api) || path.startsWith(table.api + "/"))
            .findFirst().orElse(null);
    }

    public Table physicalTable(String physical)
    {
        return tables.stream().filter(table -> table.table.equals(physical)).findFirst().orElse(null);
    }

    public Map<String, Object> effective(String tableKey)
    {
        Table table = table(tableKey);
        Map<String, StoredRule> stored = loadRules();
        List<Field> result = new ArrayList<>();
        Map<String, List<String>> filterOptions = new LinkedHashMap<>();
        Map<String, String> labels = headerLabels(table.key);
        for (Field field : table.fields)
        {
            StoredRule rule = stored.get(field.ruleKey);
            Rule effectiveRule = rule == null ? baseline(field) : rule.rule;
            if ("ENUM".equals(effectiveRule.type) && !effectiveRule.options.isEmpty())
                filterOptions.put(field.key, effectiveRule.options.stream().map(option -> option.value).toList());
            Field copy = JSON.parseObject(JSON.toJSONString(field), Field.class);
            copy.label = labels.getOrDefault(field.key, field.label);
            copy.configured = rule == null ? null : copyRule(rule.rule, field.key);
            result.add(copy);
        }
        return Map.of("tableKey", table.key, "version", version(table, stored), "fields", result, "installed", installed,
            "filterOptions", filterOptions, "writeVersion", ruleVersion(table, stored));
    }

    /** 导出沿用页面默认枚举；表头及下拉设置的有效规则优先，不改变前端增量配置接口。 */
    @SuppressWarnings("unchecked")
    public List<Field> workbookFields(String tableKey)
    {
        List<Field> result = (List<Field>) effective(tableKey).get("fields");
        for (Field field : result)
            if (field.configured == null && "ENUM".equals(field.type)) field.configured = baseline(field);
        return result;
    }

    /** 相关分析工作簿只接入已登记的 JSON 列，按原服务的工作表名称匹配范围。 */
    public List<Field> relatedWorkbookFields(String path)
    {
        String physical = path.startsWith("/crm/forecast/") ? "crm_forecast_data"
            : path.startsWith("/crm/completed/") ? "crm_completed_data" : null;
        if (physical == null) return List.of();
        List<Field> result = new ArrayList<>();
        for (var entry : loadRules().entrySet())
            for (Target target : fieldsByRule.get(entry.getKey()).targets)
            {
                if (!target.table.equals(physical) || target.jsonKey == null) continue;
                Field copy = JSON.parseObject(JSON.toJSONString(fieldsByRule.get(entry.getKey())), Field.class);
                copy.label = target.jsonKey;
                copy.excelLabels = List.of(target.jsonKey);
                copy.sheetNames = List.of(switch (target.sheetType)
                {
                    case "xinqian" -> "新签";
                    case "kaipiao_stock" -> "存量开票";
                    case "huikuan_stock" -> "存量回款";
                    case "kaipiao" -> "开票";
                    case "huikuan" -> "回款";
                    default -> throw new ServiceException("工作表关联尚未登记");
                });
                copy.configured = copyRule(entry.getValue().rule, copy.key);
                result.add(copy);
            }
        return result;
    }

    private void refreshStorage(Table table, Field field)
    {
        List<Map<String, Object>> metadata = jdbc.queryForList("select DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, NUMERIC_PRECISION, NUMERIC_SCALE "
            + "from information_schema.COLUMNS where TABLE_SCHEMA=DATABASE() and TABLE_NAME=? and COLUMN_NAME=?", table.table, field.column);
        if (metadata.isEmpty())
        {
            field.editable = false;
            field.reason = "当前数据库没有该字段，请核对部署版本；本次不会自动修改业务表结构";
            return;
        }
        Map<String, Object> column = metadata.get(0);
        if (column.get("CHARACTER_MAXIMUM_LENGTH") instanceof Number value) field.length = (int) Math.min(Integer.MAX_VALUE, value.longValue());
        if (column.get("NUMERIC_PRECISION") instanceof Number value) field.precision = value.intValue();
        if (column.get("NUMERIC_SCALE") instanceof Number value) field.scale = value.intValue();
        for (Target target : field.targets)
        {
            if (target.jsonKey != null || target.table.equals(table.table) && target.column.equals(field.column)) continue;
            List<Map<String, Object>> linked = jdbc.queryForList("select CHARACTER_MAXIMUM_LENGTH from information_schema.COLUMNS "
                + "where TABLE_SCHEMA=DATABASE() and TABLE_NAME=? and COLUMN_NAME=?", target.table, target.column);
            if (!linked.isEmpty() && linked.get(0).get("CHARACTER_MAXIMUM_LENGTH") instanceof Number value)
                field.length = field.length > 0 ? (int) Math.min(field.length, value.longValue()) : (int) Math.min(Integer.MAX_VALUE, value.longValue());
        }
    }

    private Map<String, StoredRule> loadRules()
    {
        return loadRules(false);
    }

    private Map<String, StoredRule> loadRules(boolean current)
    {
        return loadRules(current, null);
    }

    private Map<String, StoredRule> loadRules(boolean current, String physical)
    {
        Map<String, StoredRule> result = new LinkedHashMap<>();
        if (!installed) return result;
        List<String> relevant = physical == null ? List.of() : fieldsByRule.entrySet().stream()
            .filter(entry -> entry.getValue().targets.stream().anyMatch(target -> target.table.equals(physical)))
            .map(Map.Entry::getKey).toList();
        if (physical != null && relevant.isEmpty()) return result;
        String filter = physical == null ? " where enabled=1" : " force index (primary) where rule_key in (" + String.join(",", java.util.Collections.nCopies(relevant.size(), "?")) + ")";
        jdbc.query("select rule_key, rule_json, version, enabled from crm_field_rule" + filter + " order by rule_key" + (current ? " for share" : ""), (RowCallbackHandler) rs -> {
            if (rs.getInt("enabled") != 1) return;
            String key = rs.getString("rule_key");
            if (key.startsWith("__headers__:")) return;
            if (Set.of("crm_customer_service_done:visit_email_feedback_time", "crm_business_lead:expected_output_amount").contains(key)) return; // 兼容已部署的停用字段规则。
            if (!fieldsByRule.containsKey(key)) throw new ServiceException("已有字段规则与当前代码目录不匹配，请核对部署版本");
            result.put(key, new StoredRule(JSON.parseObject(rs.getString("rule_json"), Rule.class), rs.getLong("version")));
        }, relevant.toArray());
        return result;
    }

    private long version(Table table, Map<String, StoredRule> stored)
    {
        long headers = jdbc.queryForObject("select coalesce(max(version),0) from crm_field_rule where rule_key=?", Long.class, "__headers__:" + table.key);
        return Math.max(headers, ruleVersion(table, stored));
    }

    private long ruleVersion(Table table, Map<String, StoredRule> stored)
    {
        return stored.entrySet().stream().filter(entry -> table.fields.stream().anyMatch(field -> field.ruleKey.equals(entry.getKey()))
            || fieldsByRule.get(entry.getKey()).targets.stream().anyMatch(target -> target.table.equals(table.table)))
            .mapToLong(entry -> entry.getValue().version).max().orElse(0L);
    }

    private Rule baseline(Field field)
    {
        Rule rule = new Rule();
        rule.fieldKey = field.key;
        rule.type = field.type;
        rule.required = field.required;
        rule.options = JSON.parseArray(JSON.toJSONString(field.options), Option.class);
        return rule;
    }

    private Field currentField(String ruleKey)
    {
        Field source = fieldsByRule.get(ruleKey);
        Field copy = JSON.parseObject(JSON.toJSONString(source), Field.class);
        Table owner = tables.stream().filter(table -> table.fields.contains(source)).findFirst().orElseThrow();
        refreshStorage(owner, copy);
        if (!copy.editable && !"ENUM".equals(copy.type)) throw new CrmFieldValidationException(copy.reason);
        return copy;
    }

    private Field constraintForTarget(Field field, Target target)
    {
        if (target.jsonKey == null) return field;
        Field copy = JSON.parseObject(JSON.toJSONString(field), Field.class);
        // JSON 存储不继承其他表的 VARCHAR 长度；选项定义仍须容纳于全部真实标量列。
        copy.length = 0;
        return copy;
    }

    private static Rule copyRule(Rule source, String fieldKey)
    {
        Rule result = JSON.parseObject(JSON.toJSONString(source), Rule.class);
        result.fieldKey = fieldKey;
        return result;
    }

    private Map<String, String> headerLabels(String tableKey)
    {
        List<String> rows = jdbc.queryForList("select rule_json from crm_field_rule where rule_key=?", String.class, "__headers__:" + tableKey);
        if (rows.isEmpty()) return Map.of();
        return JSON.parseObject(rows.get(0), new com.alibaba.fastjson2.TypeReference<Map<String, String>>() {});
    }

    public Map<String, Object> settings(String tableKey, long expectedVersion, List<Field> proposed)
    {
        if (!"admin".equals(SecurityUtils.getUsername())
            && !com.ruoyi.system.utils.CrmRoleLevelUtils.isDataEntry(com.ruoyi.system.utils.CrmRoleLevelUtils.getCurrentResolvedUser()))
            throw new ServiceException("只有管理员可以修改表头及下拉设置", 403);
        requireInstalled();
        deployment.checkFiles();
        Table selected = table(tableKey);
        if (proposed == null || proposed.size() != selected.fields.size()) throw new ServiceException("不允许增删字段");
        return transaction.execute(status -> {
            long revision = jdbc.queryForObject("select version from crm_field_rule where rule_key=? for update", Long.class, LOCK_KEY);
            // ponytail: 配置保存使用全局锁；配置写入成为瓶颈时再按业务表拆锁。
            for (String physical : guardedTables.stream().sorted().toList())
                jdbc.queryForObject("select version from crm_field_rule where rule_key=? for update", Long.class, "__table__:" + physical);
            Map<String, StoredRule> stored = loadRules(true);
            if (expectedVersion != version(selected, stored)) throw new ServiceException("设置已变化，请刷新后重试");
            Map<String, String> labels = new LinkedHashMap<>();
            Set<String> unique = new HashSet<>();
            for (int i = 0; i < selected.fields.size(); i++)
            {
                Field original = selected.fields.get(i), input = proposed.get(i);
                if (input == null || !original.key.equals(input.key) || !original.type.equals(input.type))
                    throw new ServiceException("不允许修改字段标识、类型或主键");
                String label = input.label == null ? "" : input.label.strip();
                String header = "第" + (i + 1) + "列（" + original.key + "）表头";
                if (label.isEmpty()) throw new ServiceException(header + "不能为空");
                if (label.length() > 100) throw new ServiceException(header + "不能超过100字");
                if (label.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r'))
                    throw new ServiceException(header + "包含非法控制字符");
                if (!unique.add(label.replaceAll("\\s+", ""))) throw new ServiceException(header + "与其他列表头重复");
                if (selected.fields.stream().anyMatch(f -> !f.key.equals(original.key) && f.excelLabels.stream().anyMatch(alias -> alias.replaceAll("\\s+", "").equals(label.replaceAll("\\s+", "")))))
                    throw new ServiceException("表头与其他字段原名冲突，请使用不同名称");
                labels.put(original.key, label);
                Rule current = stored.containsKey(original.ruleKey) ? stored.get(original.ruleKey).rule : baseline(original);
                if (!"ENUM".equals(current.type)) continue;
                Rule next = copyRule(current, original.key);
                next.options = input.configured == null ? input.options : input.configured.options;
                Field constraint = JSON.parseObject(JSON.toJSONString(original), Field.class);
                constraint.editable = true;
                refreshStorage(selected, constraint);
                String error = CrmFieldRuleValidator.definition(constraint, next);
                if (error != null) throw new ServiceException(error);
                if (JSON.toJSONString(current.options).equals(JSON.toJSONString(next.options))) continue;
                // 历史值和系统状态仍被使用时禁止删除；只更新配置，不改写业务记录。
                if (!original.editable && !next.options.stream().map(o -> o.value).toList().containsAll(original.options.stream().map(o -> o.value).toList()))
                    throw new ServiceException(original.label + "包含系统状态选项，请保留原值，可追加选项");
                jdbc.update("insert into crm_field_rule(rule_key,rule_json,version,enabled,update_by) values(?,?,?,1,?) on duplicate key update rule_json=values(rule_json),version=values(version),enabled=1,update_by=values(update_by)",
                    original.ruleKey, JSON.toJSONString(next), revision + 1, SecurityUtils.getUsername());
            }
            Map<String, StoredRule> finalRules = loadRules(true);
            Set<String> checked = new HashSet<>();
            for (Field field : selected.fields)
                if (finalRules.containsKey(field.ruleKey))
                    for (Target target : field.targets)
                        if (checked.add(target.table)) validateTable(target.table, finalRules);
            jdbc.update("insert into crm_field_rule(rule_key,rule_json,version,enabled,update_by) values(?,?,?,1,?) on duplicate key update rule_json=values(rule_json),version=values(version),enabled=1,update_by=values(update_by)",
                "__headers__:" + tableKey, JSON.toJSONString(labels), revision + 1, SecurityUtils.getUsername());
            jdbc.update("update crm_field_rule set version=? where rule_key=?", revision + 1, LOCK_KEY);
            deployment.synchronize(jdbc);
            return Map.<String, Object>of("version", revision + 1);
        });
    }

    public Map<String, Object> synchronizeDeployment()
    {
        requireInstalled();
        transaction.executeWithoutResult(status -> {
            jdbc.queryForObject("select version from crm_field_rule where rule_key=? for update", Long.class, LOCK_KEY);
            deployment.synchronize(jdbc);
        });
        return Map.of("synced", true);
    }

    private Field findField(Table table, String key)
    {
        return table.fields.stream().filter(field -> field.key.equals(key)).findFirst()
            .orElseThrow(() -> new ServiceException("字段不在当前业务表目录中"));
    }

    private boolean targetExists(Target target)
    {
        Integer count = jdbc.queryForObject("select count(*) from information_schema.COLUMNS where TABLE_SCHEMA=DATABASE() and TABLE_NAME=? and COLUMN_NAME=?", Integer.class, target.table, target.column);
        if (count != null && count > 0) return true;
        if (target.required) throw new ServiceException("已登记的业务字段缺失，请先核对部署版本：" + target.label);
        return false;
    }

    private static final Object ABSENT = new Object();
    private Object readValue(Target target, Object container)
    {
        if (target.jsonKey == null) return container;
        if (container == null) return ABSENT;
        try
        {
            var data = JSON.parseObject(String.valueOf(container));
            return data.containsKey(target.jsonKey) ? data.get(target.jsonKey) : ABSENT;
        }
        catch (RuntimeException e) { throw new ServiceException(target.label + "包含无法解析的历史明细，请先修正；本次未保存"); }
    }

    /** 只做 SELECT 的唯一键模拟；预览绝不通过执行 UPDATE 再回滚来探测。 */
    public void validateTable(String physical, Map<String, StoredRule> rules)
    {
        Set<String> checked = new HashSet<>();
        for (var entry : rules.entrySet())
        {
            Field field = currentField(entry.getKey());
            for (Target target : field.targets)
            {
                if (!target.table.equals(physical) || !targetExists(target)
                    || !checked.add(entry.getKey() + ":" + target.column + ":" + target.jsonKey + ":" + target.sheetType)) continue;
                String sql = "select id," + quote(target.column) + " as field_value from " + quote(physical)
                    + (target.sheetType == null ? "" : " where sheet_type=?");
                Object[] parameters = target.sheetType == null ? new Object[0] : new Object[]{target.sheetType};
                Field targetField = constraintForTarget(field, target);
                // 保存配置时独占协调锁，在事务内流式检查最终历史数据；普通写入只检查实际命中记录。
                jdbc.query(sql, (RowCallbackHandler) rs -> {
                    Object value = readValue(target, rs.getObject("field_value"));
                    if (value == ABSENT) return;
                    String error = CrmFieldRuleValidator.validate(targetField, entry.getValue().rule, value);
                    if (error != null) throw new ServiceException("「" + target.label + "」记录" + rs.getLong("id") + "：" + error);
                }, parameters);
            }
        }
    }

    @FunctionalInterface
    public interface Write { Object execute() throws Throwable; }

    public Object guardedWrite(String physical, String sql, List<Object> parameters, Write write) throws Throwable
    {
        if (!installed || !guards(physical)) return write.execute();
        try
        {
            return transaction.execute(status -> {
                // 普通写入只锁本表；配置保存仅独占已确认的关联表。按表隔离首次启用和多实例竞态。
                jdbc.queryForObject("select version from crm_field_rule where rule_key=? for share", Long.class, "__table__:" + physical);
                Map<String, StoredRule> rules = loadRules(true, physical);
                try
                {
                    List<CrmFieldWriteValidator.Check> checks = new ArrayList<>();
                    for (var entry : rules.entrySet())
                    {
                        Field field = currentField(entry.getKey());
                        for (Target target : field.targets)
                            if (target.table.equals(physical)) checks.add(new CrmFieldWriteValidator.Check(constraintForTarget(field, target), entry.getValue().rule, target));
                    }
                    CrmFieldWriteValidator.validate(jdbc, sql, parameters, checks, () -> checkFormVersion(physical, rules));
                    return write.execute();
                }
                catch (RuntimeException e) { throw e; }
                catch (Error e) { throw e; }
                catch (Throwable e) { throw new WriteFailure(e); }
            });
        }
        catch (WriteFailure failure) { throw failure.getCause(); }
    }

    private void checkFormVersion(String physical, Map<String, StoredRule> rules)
    {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes context)) return;
        var request = context.getRequest();
        String path = request.getServletPath();
        if (path.endsWith("/importData")) return;
        Table table = apiTable(path);
        // 只约束此请求实际写入的已配置字段；星标、审批和累计历史等其他字段不因规则版本被拦截。
        if (table == null || !table.table.equals(physical)) return;
        if (!String.valueOf(ruleVersion(table, rules)).equals(request.getHeader("X-Crm-Field-Version")))
            throw new CrmFieldValidationException("字段规则已变化，请刷新页面后再提交；本次未保存", 409);
    }

    /** 原模块的硬编码普通选项校验仅在该字段配置后让位；没有配置时返回 false。 */
    public boolean validateConfigured(String tableKey, String fieldKey, Object value)
    {
        Table table = table(tableKey);
        Field field = findField(table, fieldKey);
        StoredRule stored = requestRules().get(field.ruleKey);
        if (stored == null) return false;
        field = currentField(field.ruleKey);
        String error = CrmFieldRuleValidator.validate(field, stored.rule, value);
        if (error != null) throw new CrmFieldValidationException(error);
        return true;
    }

    private Map<String, StoredRule> requestRules()
    {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes context)) return loadRules();
        String key = CrmFieldMaintenanceService.class.getName() + ".rules";
        Object existing = context.getRequest().getAttribute(key);
        if (existing instanceof Map<?, ?>)
        {
            @SuppressWarnings("unchecked") Map<String, StoredRule> cached = (Map<String, StoredRule>) existing;
            return cached;
        }
        Map<String, StoredRule> rules = loadRules();
        context.getRequest().setAttribute(key, rules);
        return rules;
    }

    public boolean validateConfiguredLabel(String tableKey, String label, Object value)
    {
        for (Field field : table(tableKey).fields)
            if ((field.label.equals(label) || field.excelLabels.contains(label)) && (field.editable || "ENUM".equals(field.type))) return validateConfigured(tableKey, field.key, value);
        return false;
    }

    public record StoredRule(Rule rule, long version) {}
    private static class WriteFailure extends RuntimeException { WriteFailure(Throwable cause) { super(cause); } }
}
