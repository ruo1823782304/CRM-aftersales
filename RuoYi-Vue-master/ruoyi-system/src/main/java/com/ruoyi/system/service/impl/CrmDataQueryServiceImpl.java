package com.ruoyi.system.service.impl;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.system.domain.vo.CrmDataQueryColumn;
import com.ruoyi.system.domain.vo.CrmDataQueryRequest;
import com.ruoyi.system.domain.vo.CrmDataQueryResult;
import com.ruoyi.system.domain.vo.CrmDataQueryTable;
import com.ruoyi.system.service.ICrmDataQueryService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * CRM 数据查询服务实现。
 */
@Service
public class CrmDataQueryServiceImpl implements ICrmDataQueryService
{
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 200;
    /** 导出硬上限：超过该行数只导出前 N 行，避免一次性把大表读进内存导致 OOM */
    private static final int MAX_EXPORT_ROWS = 50000;
    /** 元数据缓存有效期：表结构仅在部署时变更（会重启进程），10 分钟足够兜住临时 DDL */
    private static final long METADATA_TTL_MS = 10 * 60 * 1000L;
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("[A-Za-z0-9_]+");

    /** 元数据缓存（schema 级、与用户无关，可全局共享） */
    private volatile Map<String, TableMeta> metadataCache;
    private volatile long metadataCacheTime;

    private static final List<String> CUSTOMER_COLUMNS = Arrays.asList(
        "customer_name", "before_customer_name", "after_customer_name");

    private static final List<String> MANAGER_USER_ID_COLUMNS = Arrays.asList(
        "responsible_user_id", "service_manager_user_id", "customer_manager_user_id",
        "primary_responsible_user_id", "uploader_id", "user_id");

    private static final List<String> MANAGER_NAME_COLUMNS = Arrays.asList(
        "responsible", "service_manager", "customer_manager", "primary_responsible",
        "uploader_name", "user_name", "manager_name");

    private static final Map<String, String> TABLE_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> COLUMN_LABELS = new LinkedHashMap<>();
    private static final Map<String, JoinRule> JOIN_RULES = new HashMap<>();

    static
    {
        TABLE_LABELS.put("crm_customer", "客户管理");
        TABLE_LABELS.put("crm_contract", "合同新签");
        TABLE_LABELS.put("crm_contract_anomaly", "新签异常");
        TABLE_LABELS.put("crm_invoice", "开票信息");
        TABLE_LABELS.put("crm_invoice_anomaly", "开票异常");
        TABLE_LABELS.put("crm_invoice_change", "开票变更");
        TABLE_LABELS.put("crm_payment", "回款信息");
        TABLE_LABELS.put("crm_payment_anomaly", "回款异常");
        TABLE_LABELS.put("crm_payment_change", "回款变更");
        TABLE_LABELS.put("crm_patch", "补丁信息");
        TABLE_LABELS.put("crm_patch_anomaly", "补丁异常");
        TABLE_LABELS.put("crm_patch_task", "补丁任务");
        TABLE_LABELS.put("crm_patch_task_detail", "补丁任务明细");
        TABLE_LABELS.put("crm_issue", "售后问题");
        TABLE_LABELS.put("crm_customer_service", "客户服务");
        TABLE_LABELS.put("crm_customer_service_anomaly", "客户服务异常");
        TABLE_LABELS.put("crm_customer_service_done", "客户服务已完成");
        TABLE_LABELS.put("crm_project_handover", "结项转售后");
        TABLE_LABELS.put("crm_project_handover_anomaly", "结项转售后异常");
        TABLE_LABELS.put("crm_mojiadi", "摸家底");
        TABLE_LABELS.put("crm_visit", "回访管理");
        TABLE_LABELS.put("crm_inspection", "走访巡检");
        TABLE_LABELS.put("crm_other_service", "其他服务");
        TABLE_LABELS.put("crm_weekly_update_log", "周报更新记录");
        TABLE_LABELS.put("crm_weekly_snapshot", "周报快照");
        TABLE_LABELS.put("crm_weekly_trend", "周报趋势");
        TABLE_LABELS.put("crm_completed_upload", "已完成上传记录");
        TABLE_LABELS.put("crm_completed_data", "已完成数据明细");
        TABLE_LABELS.put("crm_pivot_config", "透视表配置");
        TABLE_LABELS.put("crm_forecast_upload", "月度预测上传记录");
        TABLE_LABELS.put("crm_forecast_data", "月度预测数据明细");
        TABLE_LABELS.put("crm_dispatch_contract", "任务下发新签源");
        TABLE_LABELS.put("crm_dispatch_task", "任务下发实例");
        TABLE_LABELS.put("crm_dispatch_alert_snooze", "任务提醒延后设置");

        COLUMN_LABELS.put("id", "主键");
        COLUMN_LABELS.put("customer_name", "客户名称");
        COLUMN_LABELS.put("before_customer_name", "变更前客户名称");
        COLUMN_LABELS.put("after_customer_name", "变更后客户名称");
        COLUMN_LABELS.put("customer_manager", "客户经理");
        COLUMN_LABELS.put("customer_manager_user_id", "客户经理用户ID");
        COLUMN_LABELS.put("responsible", "负责人");
        COLUMN_LABELS.put("responsible_user_id", "负责人用户ID");
        COLUMN_LABELS.put("service_manager", "客服经理");
        COLUMN_LABELS.put("service_manager_user_id", "客服经理用户ID");
        COLUMN_LABELS.put("primary_responsible", "主负责人");
        COLUMN_LABELS.put("primary_responsible_user_id", "主负责人用户ID");
        COLUMN_LABELS.put("uploader_id", "上传者用户ID");
        COLUMN_LABELS.put("uploader_name", "上传者姓名");
        COLUMN_LABELS.put("dept_id", "部门ID");
        COLUMN_LABELS.put("batch_no", "批次号");
        COLUMN_LABELS.put("file_name", "文件名");
        COLUMN_LABELS.put("row_index", "行号");
        COLUMN_LABELS.put("data_json", "行数据JSON");
        COLUMN_LABELS.put("create_time", "创建时间");
        COLUMN_LABELS.put("update_time", "更新时间");
        COLUMN_LABELS.put("remark", "备注");
        COLUMN_LABELS.put("status", "状态");
        COLUMN_LABELS.put("progress", "目前进度");
        COLUMN_LABELS.put("leader_note", "领导批注");
        COLUMN_LABELS.put("anomaly_category", "异常类别");
        COLUMN_LABELS.put("anomaly_detail", "异常明细");
        COLUMN_LABELS.put("contract_id", "关联合同ID");
        COLUMN_LABELS.put("invoice_id", "关联开票ID");
        COLUMN_LABELS.put("payment_id", "关联回款ID");
        COLUMN_LABELS.put("patch_id", "关联补丁ID");
        COLUMN_LABELS.put("service_id", "关联客户服务ID");
        COLUMN_LABELS.put("handover_id", "关联结项转售后ID");
        COLUMN_LABELS.put("product_mode", "产品模式");
        COLUMN_LABELS.put("product_module", "产品模块");
        COLUMN_LABELS.put("contract_no", "合同编号");
        COLUMN_LABELS.put("contract_name", "合同名称");
        COLUMN_LABELS.put("contract_amount", "合同金额");
        COLUMN_LABELS.put("payment_type", "款项类型");
        COLUMN_LABELS.put("payment_round", "回款笔次");
        COLUMN_LABELS.put("payment_condition", "支付条件");
        COLUMN_LABELS.put("amount", "金额");
        COLUMN_LABELS.put("income", "收入");
        COLUMN_LABELS.put("focus", "关注标识");
        COLUMN_LABELS.put("weekly_status", "周报状态");
        COLUMN_LABELS.put("sheet_type", "表类型");
        COLUMN_LABELS.put("forecast_month", "预测月份");
        COLUMN_LABELS.put("complete_status", "完成情况");
        COLUMN_LABELS.put("page_type", "页面类型");
        COLUMN_LABELS.put("module_type", "模块类型");
        COLUMN_LABELS.put("config_json", "配置JSON");

        JOIN_RULES.put("crm_contract_anomaly", new JoinRule("crm_contract", "contract_id", "id"));
        JOIN_RULES.put("crm_invoice_anomaly", new JoinRule("crm_invoice", "invoice_id", "id"));
        JOIN_RULES.put("crm_invoice_change", new JoinRule("crm_invoice", "invoice_id", "id"));
        JOIN_RULES.put("crm_payment_anomaly", new JoinRule("crm_payment", "payment_id", "id"));
        JOIN_RULES.put("crm_payment_change", new JoinRule("crm_payment", "payment_id", "id"));
        JOIN_RULES.put("crm_patch_anomaly", new JoinRule("crm_patch", "patch_id", "id"));
        JOIN_RULES.put("crm_customer_service_anomaly", new JoinRule("crm_customer_service", "service_id", "id"));
        JOIN_RULES.put("crm_project_handover_anomaly", new JoinRule("crm_project_handover", "handover_id", "id"));
    }

    @Autowired
    private NamedParameterJdbcTemplate jdbcTemplate;

    @Override
    public List<CrmDataQueryTable> listTables()
    {
        Map<String, TableMeta> tables = loadTableMetadata();
        // 受限用户（非超管 / 非全部数据权限）只能看到「可按责任人收敛」的表；
        // 无负责人/经理字段的表（配置、快照、聚合类）无法限定到本人及下属，故对其隐藏。
        boolean restricted = isRestrictedUser();
        return tables.values().stream()
            .filter(table -> !restricted || isTableScopable(table, tables))
            .map(table -> toTableVo(table, tables))
            .collect(Collectors.toList());
    }

    @Override
    public CrmDataQueryResult query(CrmDataQueryRequest request, boolean paged)
    {
        Map<String, TableMeta> tables = loadTableMetadata();
        TableMeta table = resolveTable(tables, request == null ? null : request.getTableKey());
        TableContext context = buildTableContext(table, tables);

        // 服务端硬校验：受限用户不得查询无法按责任人收敛的表（前端隐藏之外的兜底）
        boolean ownerless = context.managerUserIdColumn == null && context.managerNameColumns.isEmpty();
        if (ownerless && isRestrictedUser())
        {
            throw new IllegalArgumentException("无权查询该数据表");
        }

        int pageNum = normalizePageNum(request == null ? null : request.getPageNum());
        int pageSize = normalizePageSize(request == null ? null : request.getPageSize());
        QueryParts parts = buildQueryParts(context, request);
        String selectSql = buildSelectSql(table) + " from " + context.fromSql + parts.whereSql + buildOrderSql(table, request);

        long total = 0L;
        List<Map<String, Object>> rows;
        if (paged)
        {
            Long count = jdbcTemplate.queryForObject("select count(1) from " + context.fromSql + parts.whereSql, parts.params, Long.class);
            total = count == null ? 0L : count;
            parts.params.put("limit", pageSize);
            parts.params.put("offset", (pageNum - 1) * pageSize);
            rows = jdbcTemplate.queryForList(selectSql + " limit :limit offset :offset", parts.params);
        }
        else
        {
            // 导出/全量查询：加硬上限，避免一次性把大表读进内存
            parts.params.put("exportLimit", MAX_EXPORT_ROWS);
            rows = jdbcTemplate.queryForList(selectSql + " limit :exportLimit", parts.params);
            total = rows.size();
        }

        CrmDataQueryResult result = new CrmDataQueryResult();
        result.setTableKey(table.tableName);
        result.setTableLabel(table.tableLabel);
        result.setColumns(table.toColumns());
        result.setRows(rows);
        result.setTotal(total);
        result.setPageNum(pageNum);
        result.setPageSize(pageSize);
        return result;
    }

    @Override
    public void export(HttpServletResponse response, CrmDataQueryRequest request) throws IOException
    {
        CrmDataQueryResult result = query(request, false);
        String safeName = result.getTableLabel() == null ? "数据查询" : result.getTableLabel().replaceAll("[\\\\/:*?\"<>|]", "_");
        String fileName = "数据查询_" + safeName + ".xlsx";
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8.toString()).replace("+", "%20");

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);

        // SXSSF 流式写：内存中只保留 200 行窗口，其余落临时文件，避免大表 OOM
        SXSSFWorkbook workbook = new SXSSFWorkbook(200);
        try
        {
            Sheet sheet = workbook.createSheet("数据查询");
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.createDataFormat().getFormat("yyyy/m/d"));
            writeHeader(sheet, result.getColumns());
            writeRows(sheet, result.getColumns(), result.getRows(), dateStyle);
            for (int i = 0; i < result.getColumns().size(); i++)
            {
                sheet.setColumnWidth(i, Math.min(60, Math.max(12, result.getColumns().get(i).getColumnLabel().length() + 4)) * 256);
            }
            workbook.write(response.getOutputStream());
        }
        finally
        {
            // dispose() 释放底层临时文件，必须调用
            workbook.dispose();
        }
    }

    private Map<String, TableMeta> loadTableMetadata()
    {
        long now = System.currentTimeMillis();
        Map<String, TableMeta> cached = metadataCache;
        if (cached != null && now - metadataCacheTime < METADATA_TTL_MS)
        {
            return cached;
        }
        Map<String, TableMeta> fresh = loadTableMetadataUncached();
        metadataCache = fresh;
        metadataCacheTime = now;
        return fresh;
    }

    /** 当前登录用户是否受数据权限限制（true=非超管且非全部权限，需按责任人收敛） */
    private boolean isRestrictedUser()
    {
        return CrmDataScopeUtils.getOperableUserIds() != null;
    }

    /** 表是否可按责任人收敛（含责任人 user_id 列或责任人姓名列） */
    private boolean isTableScopable(TableMeta table, Map<String, TableMeta> tables)
    {
        TableContext context = buildTableContext(table, tables);
        return context.managerUserIdColumn != null || !context.managerNameColumns.isEmpty();
    }

    private Map<String, TableMeta> loadTableMetadataUncached()
    {
        String tableSql = "select TABLE_NAME as table_name, TABLE_COMMENT as table_comment " +
            "from information_schema.TABLES " +
            "where TABLE_SCHEMA = DATABASE() and TABLE_TYPE = 'BASE TABLE' and TABLE_NAME like 'crm!_%' escape '!' " +
            "order by TABLE_NAME";
        List<Map<String, Object>> tableRows = jdbcTemplate.queryForList(tableSql, Collections.emptyMap());
        if (tableRows.isEmpty())
        {
            return Collections.emptyMap();
        }

        Map<String, TableMeta> tables = new LinkedHashMap<>();
        for (Map<String, Object> row : tableRows)
        {
            String tableName = asString(value(row, "table_name"));
            if (isBlank(tableName) || !isSafeIdentifier(tableName))
            {
                continue;
            }
            String comment = asString(value(row, "table_comment"));
            TableMeta table = new TableMeta(tableName, labelOrFallback(TABLE_LABELS.get(tableName), comment, tableName));
            tables.put(tableName, table);
        }

        String columnSql = "select TABLE_NAME as table_name, COLUMN_NAME as column_name, DATA_TYPE as data_type, " +
            "COLUMN_TYPE as column_type, COLUMN_COMMENT as column_comment, ORDINAL_POSITION as ordinal_position " +
            "from information_schema.COLUMNS " +
            "where TABLE_SCHEMA = DATABASE() and TABLE_NAME in (:tableNames) " +
            "order by TABLE_NAME, ORDINAL_POSITION";
        Map<String, Object> params = new HashMap<>();
        params.put("tableNames", tables.keySet());
        List<Map<String, Object>> columnRows = jdbcTemplate.queryForList(columnSql, params);
        for (Map<String, Object> row : columnRows)
        {
            String tableName = asString(value(row, "table_name"));
            String columnName = asString(value(row, "column_name"));
            if (!tables.containsKey(tableName) || !isSafeIdentifier(columnName))
            {
                continue;
            }
            String dataType = asString(value(row, "data_type"));
            String columnComment = asString(value(row, "column_comment"));
            ColumnMeta column = new ColumnMeta(
                columnName,
                labelOrFallback(COLUMN_LABELS.get(columnName), columnComment, columnName),
                dataType,
                isDateType(dataType)
            );
            tables.get(tableName).addColumn(column);
        }
        return tables;
    }

    private CrmDataQueryTable toTableVo(TableMeta table, Map<String, TableMeta> tables)
    {
        TableContext context = buildTableContext(table, tables);
        CrmDataQueryTable vo = new CrmDataQueryTable();
        vo.setTableKey(table.tableName);
        vo.setTableName(table.tableName);
        vo.setTableLabel(table.tableLabel);
        vo.setColumns(table.toColumns());
        vo.setTimeColumns(table.columns.stream().filter(c -> c.dateColumn).map(ColumnMeta::toVo).collect(Collectors.toList()));
        vo.setDefaultTimeColumn(defaultTimeColumn(table));
        vo.setSupportsCustomerFilter(!context.customerColumns.isEmpty());
        vo.setSupportsManagerFilter(context.managerUserIdColumn != null || !context.managerNameColumns.isEmpty());
        return vo;
    }

    private TableMeta resolveTable(Map<String, TableMeta> tables, String tableKey)
    {
        if (isBlank(tableKey))
        {
            throw new IllegalArgumentException("请选择数据表");
        }
        TableMeta table = tables.get(tableKey.trim());
        if (table == null)
        {
            throw new IllegalArgumentException("数据表不存在或不可查询");
        }
        return table;
    }

    private TableContext buildTableContext(TableMeta table, Map<String, TableMeta> tables)
    {
        JoinRule rule = JOIN_RULES.get(table.tableName);
        TableMeta source = null;
        String fromSql = quote(table.tableName) + " t";
        if (rule != null && table.hasColumn(rule.localColumn))
        {
            source = tables.get(rule.sourceTable);
            if (source != null && source.hasColumn(rule.sourceColumn))
            {
                fromSql += " left join " + quote(source.tableName) + " s on t." + quote(rule.localColumn) +
                    " = s." + quote(rule.sourceColumn);
            }
            else
            {
                source = null;
            }
        }

        TableContext context = new TableContext(table, source, fromSql);
        collectColumnRefs(context.customerColumns, table, "t", CUSTOMER_COLUMNS);
        if (source != null)
        {
            collectColumnRefs(context.customerColumns, source, "s", CUSTOMER_COLUMNS);
        }
        context.managerUserIdColumn = firstColumnRef(table, "t", MANAGER_USER_ID_COLUMNS);
        if (context.managerUserIdColumn == null && source != null)
        {
            context.managerUserIdColumn = firstColumnRef(source, "s", MANAGER_USER_ID_COLUMNS);
        }
        collectColumnRefs(context.managerNameColumns, table, "t", MANAGER_NAME_COLUMNS);
        if (source != null)
        {
            collectColumnRefs(context.managerNameColumns, source, "s", MANAGER_NAME_COLUMNS);
        }
        return context;
    }

    private QueryParts buildQueryParts(TableContext context, CrmDataQueryRequest request)
    {
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();
        if (request == null)
        {
            addDataScopeFilter(context, null, where, params);
            return new QueryParts(where, params);
        }

        addCustomerFilter(context, request, where, params);
        addManagerFilter(context, request, where, params);
        addTimeFilter(context.table, request, where, params);
        addDataScopeFilter(context, request, where, params);
        return new QueryParts(where, params);
    }

    private void addCustomerFilter(TableContext context, CrmDataQueryRequest request, List<String> where, Map<String, Object> params)
    {
        if (isBlank(request.getCustomerName()) || context.customerColumns.isEmpty())
        {
            return;
        }
        params.put("customerName", "%" + request.getCustomerName().trim() + "%");
        where.add("(" + context.customerColumns.stream()
            .map(col -> col.sql() + " like :customerName")
            .collect(Collectors.joining(" or ")) + ")");
    }

    private void addManagerFilter(TableContext context, CrmDataQueryRequest request, List<String> where, Map<String, Object> params)
    {
        if (request.getManagerUserId() != null && context.managerUserIdColumn != null)
        {
            params.put("managerUserId", request.getManagerUserId());
            where.add(context.managerUserIdColumn.sql() + " = :managerUserId");
            return;
        }
        if (!isBlank(request.getManagerName()) && !context.managerNameColumns.isEmpty())
        {
            params.put("managerName", request.getManagerName().trim());
            where.add("(" + context.managerNameColumns.stream()
                .map(col -> col.sql() + " = :managerName")
                .collect(Collectors.joining(" or ")) + ")");
        }
    }

    private void addTimeFilter(TableMeta table, CrmDataQueryRequest request, List<String> where, Map<String, Object> params)
    {
        String timeColumn = resolveTimeColumn(table, request.getTimeColumn());
        if (timeColumn == null)
        {
            return;
        }
        if (!isBlank(request.getBeginTime()))
        {
            params.put("beginTime", normalizeBeginTime(request.getBeginTime()));
            where.add("t." + quote(timeColumn) + " >= :beginTime");
        }
        if (!isBlank(request.getEndTime()))
        {
            params.put("endTime", normalizeEndTime(request.getEndTime()));
            where.add("t." + quote(timeColumn) + " <= :endTime");
        }
    }

    private void addDataScopeFilter(TableContext context, CrmDataQueryRequest request, List<String> where, Map<String, Object> params)
    {
        BaseEntity scopeEntity = new BaseEntity();
        String dataScope = request == null ? null : request.getDataScope();
        if (isBlank(dataScope) && request != null && request.getParams().get("dataScope") != null)
        {
            dataScope = Objects.toString(request.getParams().get("dataScope"), "");
        }
        if (!isBlank(dataScope))
        {
            scopeEntity.getParams().put("dataScope", dataScope.trim());
        }

        CrmDataScopeUtils.setResponsibleScope(scopeEntity);
        Object userIdsObj = scopeEntity.getParams().get("responsibleUserIdScope");
        Object namesObj = scopeEntity.getParams().get("responsibleScope");
        List<Long> userIds = toLongList(userIdsObj);
        List<String> names = toStringList(namesObj);

        if (userIdsObj != null && context.managerUserIdColumn != null && !userIds.isEmpty())
        {
            params.put("scopeUserIds", userIds);
            String condition = context.managerUserIdColumn.sql() + " in (:scopeUserIds)";
            if (!names.isEmpty() && !context.managerNameColumns.isEmpty())
            {
                params.put("scopeNames", names);
                condition = "(" + condition + " or (" + context.managerUserIdColumn.sql() + " is null and " +
                    managerNameInCondition(context) + "))";
            }
            where.add(condition);
            return;
        }

        if (namesObj != null && !names.isEmpty() && !context.managerNameColumns.isEmpty())
        {
            params.put("scopeNames", names);
            where.add(managerNameInCondition(context));
        }
    }

    private String managerNameInCondition(TableContext context)
    {
        return "(" + context.managerNameColumns.stream()
            .map(col -> col.sql() + " in (:scopeNames)")
            .collect(Collectors.joining(" or ")) + ")";
    }

    private String buildSelectSql(TableMeta table)
    {
        String columns = table.columns.stream()
            .map(col -> "t." + quote(col.columnName) + " as " + quote(col.columnName))
            .collect(Collectors.joining(", "));
        return "select " + columns;
    }

    private String buildOrderSql(TableMeta table, CrmDataQueryRequest request)
    {
        String orderColumn = request == null ? null : resolveTimeColumn(table, request.getTimeColumn());
        if (orderColumn == null)
        {
            orderColumn = firstExistingColumn(table, Arrays.asList("id", "create_time", "update_time"));
        }
        return orderColumn == null ? "" : " order by t." + quote(orderColumn) + " desc";
    }

    private String resolveTimeColumn(TableMeta table, String requested)
    {
        if (!isBlank(requested))
        {
            ColumnMeta column = table.columnMap.get(requested.trim());
            if (column != null && column.dateColumn)
            {
                return column.columnName;
            }
        }
        return defaultTimeColumn(table);
    }

    private String defaultTimeColumn(TableMeta table)
    {
        String preferred = firstExistingDateColumn(table, Arrays.asList("create_time", "update_time"));
        if (preferred != null)
        {
            return preferred;
        }
        return table.columns.stream().filter(c -> c.dateColumn).map(c -> c.columnName).findFirst().orElse(null);
    }

    private String firstExistingDateColumn(TableMeta table, List<String> candidates)
    {
        for (String candidate : candidates)
        {
            ColumnMeta column = table.columnMap.get(candidate);
            if (column != null && column.dateColumn)
            {
                return column.columnName;
            }
        }
        return null;
    }

    private String firstExistingColumn(TableMeta table, List<String> candidates)
    {
        for (String candidate : candidates)
        {
            if (table.hasColumn(candidate))
            {
                return candidate;
            }
        }
        return null;
    }

    private int normalizePageNum(Integer pageNum)
    {
        return pageNum == null || pageNum < 1 ? 1 : pageNum;
    }

    private int normalizePageSize(Integer pageSize)
    {
        if (pageSize == null || pageSize < 1)
        {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    private void writeHeader(Sheet sheet, List<CrmDataQueryColumn> columns)
    {
        Row header = sheet.createRow(0);
        for (int i = 0; i < columns.size(); i++)
        {
            Cell cell = header.createCell(i);
            cell.setCellValue(columns.get(i).getColumnLabel());
        }
    }

    private void writeRows(Sheet sheet, List<CrmDataQueryColumn> columns, List<Map<String, Object>> rows, CellStyle dateStyle)
    {
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++)
        {
            Row row = sheet.createRow(rowIndex + 1);
            Map<String, Object> source = rows.get(rowIndex);
            for (int colIndex = 0; colIndex < columns.size(); colIndex++)
            {
                String columnName = columns.get(colIndex).getColumnName();
                Cell cell = row.createCell(colIndex);
                Object cellValue = value(source, columnName);
                if (columns.get(colIndex).isDateColumn() && cellValue instanceof Date)
                {
                    cell.setCellValue((Date) cellValue);
                    cell.setCellStyle(dateStyle);
                }
                else
                {
                    cell.setCellValue(formatCellValue(cellValue));
                }
            }
        }
    }

    private String formatCellValue(Object value)
    {
        if (value == null)
        {
            return "";
        }
        if (value instanceof byte[])
        {
            return new String((byte[]) value, StandardCharsets.UTF_8);
        }
        return String.valueOf(value);
    }

    private Object value(Map<String, Object> row, String key)
    {
        if (row.containsKey(key))
        {
            return row.get(key);
        }
        for (Map.Entry<String, Object> entry : row.entrySet())
        {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key))
            {
                return entry.getValue();
            }
        }
        return null;
    }

    private void collectColumnRefs(List<ColumnRef> refs, TableMeta table, String alias, List<String> candidates)
    {
        for (String candidate : candidates)
        {
            if (table.hasColumn(candidate))
            {
                ColumnRef ref = new ColumnRef(alias, candidate);
                if (!refs.contains(ref))
                {
                    refs.add(ref);
                }
            }
        }
    }

    private ColumnRef firstColumnRef(TableMeta table, String alias, List<String> candidates)
    {
        for (String candidate : candidates)
        {
            if (table.hasColumn(candidate))
            {
                return new ColumnRef(alias, candidate);
            }
        }
        return null;
    }

    private List<Long> toLongList(Object value)
    {
        if (value == null)
        {
            return Collections.emptyList();
        }
        Collection<?> values = value instanceof Collection ? (Collection<?>) value : Collections.singleton(value);
        List<Long> result = new ArrayList<>();
        for (Object item : values)
        {
            if (item instanceof Number)
            {
                result.add(((Number) item).longValue());
            }
            else if (item != null)
            {
                try
                {
                    result.add(Long.parseLong(item.toString()));
                }
                catch (NumberFormatException ignored)
                {
                    // 跳过无法解析的值
                }
            }
        }
        return result;
    }

    private List<String> toStringList(Object value)
    {
        if (value == null)
        {
            return Collections.emptyList();
        }
        Collection<?> values = value instanceof Collection ? (Collection<?>) value : Collections.singleton(value);
        return values.stream()
            .filter(Objects::nonNull)
            .map(Object::toString)
            .filter(s -> !isBlank(s))
            .collect(Collectors.toList());
    }

    private String normalizeBeginTime(String value)
    {
        String text = value.trim();
        return text.length() == 10 ? text + " 00:00:00" : text;
    }

    private String normalizeEndTime(String value)
    {
        String text = value.trim();
        return text.length() == 10 ? text + " 23:59:59" : text;
    }

    private static String labelOrFallback(String primary, String fallback, String key)
    {
        // 优先用内置中文映射，再退回数据库注释。注释会先做一次乱码自愈：
        // 本地库的注释是「UTF-8 字节被当成 GBK 误读后再存」的双重编码乱码，
        // 反向（按 GBK 取字节 -> 按 UTF-8 解码）即可还原原文；而正常中文做同样反向会产生 U+FFFD，
        // 因此该还原是自校验的——只在确实是乱码时生效，生产库的干净注释不受影响。
        String p = usableLabel(primary);
        if (p != null)
        {
            return p;
        }
        String f = usableLabel(fallback);
        if (f != null)
        {
            return f;
        }
        return key;
    }

    private static String usableLabel(String value)
    {
        if (isBlank(value))
        {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.indexOf('�') >= 0)
        {
            // 含替换符说明字节已不可逆损坏，无法还原
            return null;
        }
        String recovered = recoverMojibake(trimmed);
        return recovered != null ? recovered : trimmed;
    }

    /**
     * 尝试还原「UTF-8 被误当成 GBK」造成的双重编码乱码。
     * 仅当还原结果与原串不同、且不含替换符时才认为原串确实是乱码并采用还原值，
     * 对正常中文/英文一律返回 null（保持原值），保证生产环境不被误伤。
     */
    private static String recoverMojibake(String text)
    {
        try
        {
            String recovered = new String(text.getBytes("GBK"), StandardCharsets.UTF_8);
            if (!recovered.equals(text) && recovered.indexOf('�') < 0)
            {
                return recovered;
            }
        }
        catch (Exception ignored)
        {
            // GBK 不可用或转换异常时放弃还原
        }
        return null;
    }

    private static boolean isDateType(String dataType)
    {
        if (dataType == null)
        {
            return false;
        }
        String lower = dataType.toLowerCase();
        return lower.contains("date") || lower.contains("time") || lower.contains("year");
    }

    private static boolean isSafeIdentifier(String value)
    {
        return !isBlank(value) && SAFE_IDENTIFIER.matcher(value).matches();
    }

    private static String quote(String identifier)
    {
        if (!isSafeIdentifier(identifier))
        {
            throw new IllegalArgumentException("非法表或字段名");
        }
        return "`" + identifier + "`";
    }

    private static String asString(Object value)
    {
        return value == null ? "" : value.toString();
    }

    private static boolean isBlank(String value)
    {
        return value == null || value.trim().isEmpty();
    }

    private static class QueryParts
    {
        private final String whereSql;
        private final Map<String, Object> params;

        QueryParts(List<String> where, Map<String, Object> params)
        {
            this.whereSql = where.isEmpty() ? "" : " where " + String.join(" and ", where);
            this.params = params;
        }
    }

    private static class TableMeta
    {
        private final String tableName;
        private final String tableLabel;
        private final List<ColumnMeta> columns = new ArrayList<>();
        private final Map<String, ColumnMeta> columnMap = new LinkedHashMap<>();

        TableMeta(String tableName, String tableLabel)
        {
            this.tableName = tableName;
            this.tableLabel = tableLabel;
        }

        void addColumn(ColumnMeta column)
        {
            columns.add(column);
            columnMap.put(column.columnName, column);
        }

        boolean hasColumn(String columnName)
        {
            return columnMap.containsKey(columnName);
        }

        List<CrmDataQueryColumn> toColumns()
        {
            return columns.stream().map(ColumnMeta::toVo).collect(Collectors.toList());
        }
    }

    private static class ColumnMeta
    {
        private final String columnName;
        private final String columnLabel;
        private final String dataType;
        private final boolean dateColumn;

        ColumnMeta(String columnName, String columnLabel, String dataType, boolean dateColumn)
        {
            this.columnName = columnName;
            this.columnLabel = columnLabel;
            this.dataType = dataType;
            this.dateColumn = dateColumn;
        }

        CrmDataQueryColumn toVo()
        {
            return new CrmDataQueryColumn(columnName, columnLabel, dataType, dateColumn);
        }
    }

    private static class TableContext
    {
        private final TableMeta table;
        private final TableMeta source;
        private final String fromSql;
        private final List<ColumnRef> customerColumns = new ArrayList<>();
        private final List<ColumnRef> managerNameColumns = new ArrayList<>();
        private ColumnRef managerUserIdColumn;

        TableContext(TableMeta table, TableMeta source, String fromSql)
        {
            this.table = table;
            this.source = source;
            this.fromSql = fromSql;
        }
    }

    private static class ColumnRef
    {
        private final String alias;
        private final String columnName;

        ColumnRef(String alias, String columnName)
        {
            this.alias = alias;
            this.columnName = columnName;
        }

        String sql()
        {
            return alias + "." + quote(columnName);
        }

        @Override
        public boolean equals(Object o)
        {
            if (this == o) return true;
            if (!(o instanceof ColumnRef)) return false;
            ColumnRef columnRef = (ColumnRef) o;
            return Objects.equals(alias, columnRef.alias) && Objects.equals(columnName, columnRef.columnName);
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(alias, columnName);
        }
    }

    private static class JoinRule
    {
        private final String sourceTable;
        private final String localColumn;
        private final String sourceColumn;

        JoinRule(String sourceTable, String localColumn, String sourceColumn)
        {
            this.sourceTable = sourceTable;
            this.localColumn = localColumn;
            this.sourceColumn = sourceColumn;
        }
    }
}
