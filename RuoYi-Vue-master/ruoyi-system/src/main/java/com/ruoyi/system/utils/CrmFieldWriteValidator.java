package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import com.alibaba.fastjson2.JSON;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.exception.CrmFieldValidationException;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance.*;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.ExpressionVisitorAdapter;
import net.sf.jsqlparser.expression.JdbcParameter;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.update.Update;
import com.ruoyi.system.service.CrmFieldMaintenanceService;

/** 复用项目已有的 JSqlParser。仅检查原写入实际命中的记录，不解析客户端 SQL。 */
public final class CrmFieldWriteValidator
{
    private CrmFieldWriteValidator() {}
    public record Check(Field field, Rule rule, Target target) {}

    public static void validate(JdbcTemplate jdbc, String sql, List<Object> parameters, List<Check> checks)
    {
        validate(jdbc, sql, parameters, checks, () -> {});
    }

    public static void validate(JdbcTemplate jdbc, String sql, List<Object> parameters, List<Check> checks, Runnable versionCheck)
    {
        if (checks.isEmpty() || sql.stripLeading().toLowerCase(java.util.Locale.ROOT).startsWith("delete")) return;
        try
        {
            var statement = CCJSqlParserUtil.parse(sql);
            if (statement instanceof Update update) validateUpdate(jdbc, update, parameters, checks, versionCheck);
            else if (statement instanceof Insert insert) validateInsert(jdbc, insert, parameters, checks, versionCheck);
            else throw new CrmFieldValidationException("该写入形式尚未登记字段校验，请联系管理员；本次未写入");
        }
        catch (net.sf.jsqlparser.JSQLParserException e)
        {
            throw new CrmFieldValidationException("无法安全确认字段写入范围，请联系管理员核对；本次未写入");
        }
    }

    private static void validateUpdate(JdbcTemplate jdbc, Update update, List<Object> parameters, List<Check> checks, Runnable versionCheck)
    {
        if (update.getFromItem() != null || update.getJoins() != null && !update.getJoins().isEmpty()
            || update.getStartJoins() != null && !update.getStartJoins().isEmpty()
            || update.getLimit() != null || update.getOrderByElements() != null && !update.getOrderByElements().isEmpty())
            throw new CrmFieldValidationException("该关联更新形式尚未登记字段校验；本次未写入");
        Map<String, Expression> assignments = new LinkedHashMap<>();
        for (var set : update.getUpdateSets())
            for (int i = 0; i < set.getColumns().size(); i++) assignments.put(unquote(set.getColumn(i).getColumnName()), set.getValue(i));
        if (checks.stream().anyMatch(check -> assignments.containsKey(check.target.column))) versionCheck.run();
        String alias = update.getTable().getAlias() == null ? "" : update.getTable().getAlias().getName() + ".";
        List<String> selections = new ArrayList<>();
        List<Object> arguments = new ArrayList<>();
        selections.add(alias + "id as record_id");
        boolean json = checks.stream().anyMatch(check -> check.target.jsonKey != null);
        if (json) selections.add(alias + "sheet_type as record_sheet");
        for (int i = 0; i < checks.size(); i++)
        {
            String column = checks.get(i).target.column;
            Expression expression = assignments.get(column);
            selections.add((expression == null ? alias + CrmFieldMaintenanceService.quote(column) : sql(expression, parameters, arguments)) + " as checked_" + i);
        }
        String where = update.getWhere() == null ? "" : " where " + sql(update.getWhere(), parameters, arguments);
        // 锁定读取得到当前记录并覆盖部分更新；锁范围与原 UPDATE 相同，不依赖事务旧快照。
        jdbc.query("select " + String.join(",", selections) + " from " + update.getTable() + where + " for update",
            (RowCallbackHandler) rs -> {
                for (int i = 0; i < checks.size(); i++)
                    check(checks.get(i), rs.getObject("checked_" + i), json ? rs.getString("record_sheet") : null,
                        "记录" + rs.getLong("record_id"));
            }, arguments.toArray());
    }

    private static void validateInsert(JdbcTemplate jdbc, Insert insert, List<Object> parameters, List<Check> checks, Runnable versionCheck)
    {
        if (insert.getValues() == null || insert.getColumns() == null)
            throw new CrmFieldValidationException("该插入形式尚未登记字段校验；本次未写入");
        ExpressionList<?> values = insert.getValues().getExpressions();
        List<ExpressionList<?>> rows = new ArrayList<>();
        if (!values.isEmpty() && values.get(0) instanceof ExpressionList<?>)
            for (Object row : values) rows.add((ExpressionList<?>) row);
        else rows.add(values);
        List<String> columns = insert.getColumns().stream().map(column -> unquote(column.getColumnName())).toList();
        if (checks.stream().anyMatch(check -> columns.contains(check.target.column))) versionCheck.run();
        int rowNumber = 0;
        for (ExpressionList<?> row : rows)
        {
            rowNumber++;
            List<Object> arguments = new ArrayList<>();
            List<String> select = new ArrayList<>();
            for (int i = 0; i < checks.size(); i++)
            {
                String column = checks.get(i).target.column;
                int index = columns.indexOf(column);
                select.add((index >= 0 ? sql((Expression) row.get(index), parameters, arguments)
                    : defaultValue(jdbc, insert.getTable().getName(), column, arguments)) + " as checked_" + i);
            }
            int sheetIndex = columns.indexOf("sheet_type");
            if (sheetIndex >= 0) select.add(sql((Expression) row.get(sheetIndex), parameters, arguments) + " as record_sheet");
            Map<String, Object> candidate = jdbc.queryForMap("select " + String.join(",", select), arguments.toArray());
            for (int i = 0; i < checks.size(); i++)
                check(checks.get(i), candidate.get("checked_" + i), (String) candidate.get("record_sheet"), "本批第" + rowNumber + "条");
        }
        if (insert.getDuplicateUpdateSets() != null)
            for (var set : insert.getDuplicateUpdateSets())
                for (int i = 0; i < set.getColumns().size(); i++)
                {
                    String column = unquote(set.getColumn(i).getColumnName());
                    if (checks.stream().noneMatch(check -> check.target.column.equals(column))) continue;
                    if (!set.getValue(i).toString().replace("`", "").replaceAll("\\s+", "").equalsIgnoreCase("values(" + column + ")"))
                        throw new CrmFieldValidationException("该覆盖表达式尚未登记字段校验；本次未写入");
                }
    }

    private static String defaultValue(JdbcTemplate jdbc, String table, String column, List<Object> arguments)
    {
        Object value = jdbc.queryForObject("select COLUMN_DEFAULT from information_schema.COLUMNS where TABLE_SCHEMA=DATABASE() and TABLE_NAME=? and COLUMN_NAME=?",
            Object.class, unquote(table), column);
        arguments.add(value);
        return "?";
    }

    /** JSqlParser 保留原 JDBC 参数序号，重组 SELECT 后按表达式遍历顺序绑定。 */
    private static String sql(Expression expression, List<Object> parameters, List<Object> arguments)
    {
        expression.accept(new ExpressionVisitorAdapter()
        {
            @Override public void visit(JdbcParameter parameter)
            {
                int index = parameter.getIndex() - 1;
                if (index < 0 || index >= parameters.size()) throw new CrmFieldValidationException("字段写入参数不完整；本次未写入");
                arguments.add(parameters.get(index));
            }
        });
        return expression.toString();
    }

    private static void check(Check check, Object raw, String sheetType, String record)
    {
        Target target = check.target;
        if (target.sheetType != null && !target.sheetType.equals(sheetType)) return;
        if (target.jsonKey != null)
        {
            if (raw == null) return;
            var data = JSON.parseObject(String.valueOf(raw));
            if (!data.containsKey(target.jsonKey)) return;
            raw = data.get(target.jsonKey);
        }
        String error = CrmFieldRuleValidator.validate(check.field, check.rule, raw);
        if (error != null) throw new CrmFieldValidationException("「" + target.label + "」" + record + "：" + error);
    }

    private static String unquote(String identifier) { return identifier.replace("`", ""); }
}
