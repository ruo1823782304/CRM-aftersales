package com.ruoyi.agent;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;

final class CrmAgentCompletedLedger {
    private static final String SQL = """
        WITH snapshot AS (
          SELECT id,create_time FROM crm_completed_upload
          WHERE status=? OR status IS NULL OR status NOT LIKE '历史导入-%'
          ORDER BY COALESCE(status=?,0) DESC,update_time DESC,create_time DESC,id DESC LIMIT 1
        ), completed_rows AS (
          SELECT TRIM(COALESCE(NULLIF(JSON_VALUE(d.data_json,'$."实际客户名称"'),''),JSON_VALUE(d.data_json,'$."客户名称"'))) AS customer,
                 TRIM(JSON_VALUE(d.data_json,'$."合同编号"')) AS contract_no,
                 TRIM(/*item*/) AS item, /*date*/ AS event_date, /*amount*/ AS amount_text
          FROM crm_completed_data d JOIN snapshot s ON s.id=d.upload_id
          WHERE /*sheet*/
        ), filtered AS (
          SELECT * FROM completed_rows WHERE (?='' OR customer=?)
        ), period_rows AS (
          SELECT *,CASE WHEN TRIM(amount_text) REGEXP '^[+-]?([0-9]+|[0-9]{1,3}(,[0-9]{3})+)([.][0-9]+)?$'
                        THEN CAST(REPLACE(amount_text,',','') AS DECIMAL(24,6)) END AS amount
          FROM filtered WHERE event_date>=? AND event_date<?
        ), completed AS (
          SELECT customer,contract_no,item,COUNT(*) AS rows_count,COUNT(amount) AS amount_count,
                 SUM(amount) AS amount,MIN(event_date) AS first_date,MAX(event_date) AS last_date
          FROM period_rows WHERE customer<>'' AND contract_no<>'' AND item<>''
          GROUP BY customer,contract_no,item
        ), ledger AS (
          SELECT TRIM(customer_name) AS customer,TRIM(contract_no) AS contract_no,TRIM(/*ledger_item*/) AS item,
                 COUNT(*) AS copies,MIN(/*ledger_amount*/) AS amount,MIN(/*ledger_date*/) AS event_date
          FROM /*ledger_table*/ WHERE /*ledger_condition*/
          GROUP BY TRIM(customer_name),TRIM(contract_no),TRIM(/*ledger_item*/)
        ), checks AS (
          SELECT c.customer,c.contract_no,c.item,IF(c.amount_count=c.rows_count,c.amount,NULL) AS completed_amount,
                 IF(l.copies=1,l.amount,NULL) AS ledger_amount,c.last_date AS completed_date,
                 IF(l.copies=1,l.event_date,NULL) AS ledger_date,
                 CASE WHEN l.copies IS NULL THEN '台账中找不到对应记录'
                      WHEN l.copies>1 THEN '台账有多条同编号和业务项记录'
                      WHEN c.amount_count<>c.rows_count OR l.amount IS NULL THEN '金额缺失或无效'
                      WHEN c.amount<>l.amount THEN '金额不一致'
                      WHEN c.first_date=c.last_date AND NOT (c.last_date <=> l.event_date) THEN '日期不一致或台账缺日期'
                      ELSE '一致' END AS finding
          FROM completed c LEFT JOIN ledger l USING(customer,contract_no,item)
          UNION ALL
          SELECT l.customer,l.contract_no,l.item,NULL,l.amount,NULL,l.event_date,'仅台账存在，已完成填报未匹配'
          FROM ledger l LEFT JOIN completed c USING(customer,contract_no,item)
          WHERE c.contract_no IS NULL AND l.event_date>=? AND l.event_date<? AND (?='' OR l.customer=?)
        ), stats AS (
          SELECT COUNT(*) AS checked_count, COUNT(CASE WHEN finding<>'一致' THEN 1 END) AS alert_count,
                 COUNT(CASE WHEN finding='一致' THEN 1 END) AS matching_count
          FROM checks
        )
        SELECT stats.*,p.row_count,p.missing_key_count,u.undated_count,s.create_time AS uploaded_at,samples.*
        FROM stats
        CROSS JOIN (SELECT COUNT(*) AS row_count,COUNT(CASE WHEN COALESCE(customer,'')='' OR
          COALESCE(contract_no,'')='' OR COALESCE(item,'')='' THEN 1 END) AS missing_key_count FROM period_rows) p
        CROSS JOIN (SELECT COUNT(*) AS undated_count FROM filtered WHERE event_date IS NULL) u
        LEFT JOIN snapshot s ON TRUE
        LEFT JOIN (SELECT * FROM checks ORDER BY customer,contract_no,item LIMIT 20001) samples ON TRUE
        """;

    static JSONObject compare(CrmAgentData data, CrmAgentData.Scope scope, String metric, LocalDate from,
                              LocalDate until, String customer, boolean masked) {
        if (from.getYear() != until.minusDays(1).getYear()) throw new ServiceException("请按单个自然年内的期间核对已完成填报");
        boolean sign = "sign".equals(metric);
        boolean invoice = "invoice".equals(metric);
        if (!sign && !invoice && !"payment".equals(metric)) throw new ServiceException("请选择新签、开票或回款");
        String category = sign ? "新签" : invoice ? "开票" : "回款";
        String sheet = sign ? "d.sheet_type IN ('xinqian_standard','xinqian_product','xinqian_work_order','xinqian_commerce')"
            : invoice ? "d.sheet_type='kaipiao'" : "d.sheet_type='huikuan'";
        String actualDate = sign ? """
            COALESCE(JSON_VALUE(d.data_json,'$."合同签署时间"' RETURNING DATE),
                     JSON_VALUE(d.data_json,'$."签署时间"' RETURNING DATE),
                     JSON_VALUE(d.data_json,'$."合同签署日期"' RETURNING DATE))
            """ : jsonValue(invoice ? "实开票时间" : "实回款时间").replace("')", "' RETURNING DATE)");
        String actualAmount = sign ? "IF(d.sheet_type='xinqian_standard'," + jsonValue("维护金额") + "," + jsonValue("售卖金额") + ")"
            : jsonValue(invoice ? "开票金额" : "回款金额");
        String sql = SQL.replace("/*sheet*/", sheet).replace("/*item*/", jsonValue(sign ? "产品名称" : "回款笔次"))
            .replace("/*date*/", actualDate).replace("/*amount*/", actualAmount)
            .replace("/*ledger_table*/", sign ? "crm_contract" : invoice ? "crm_invoice" : "crm_payment")
            .replace("/*ledger_item*/", sign ? "product_mode" : "payment_round")
            .replace("/*ledger_amount*/", sign ? "actual_amount" : invoice ? "invoice_amount" : "paid_amount")
            .replace("/*ledger_date*/", sign ? "sign_date" : invoice ? "invoice_date" : "payment_date")
            .replace("/*ledger_condition*/", sign ? "focus='已完成' AND contract_no<>''" : invoice ? "invoice_date IS NOT NULL" : "payment_date IS NOT NULL");
        sql = sql.replace("WHERE " + sheet, "WHERE " + CrmAgentData.ownerSql(scope, "crm_completed_data", "d") + " AND " + sheet);
        String ledgerTable = sign ? "crm_contract" : invoice ? "crm_invoice" : "crm_payment";
        sql = sql.replace("FROM " + ledgerTable + " WHERE", "FROM " + ledgerTable + " WHERE "
            + CrmAgentData.ownerSql(scope, ledgerTable, "") + " AND");
        try (var connection = data.connection(); var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setString(1, "历史导入-" + from.getYear());
            statement.setString(2, "历史导入-" + from.getYear());
            statement.setString(3, customer);
            statement.setString(4, customer);
            statement.setObject(5, from);
            statement.setObject(6, until);
            statement.setObject(7, from);
            statement.setObject(8, until);
            statement.setString(9, customer);
            statement.setString(10, customer);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) throw new ServiceException("已完成与台账对账未返回统计");
                var result = JSONObject.of("业务类型", category, "填报批次上传时间", rows.getString("uploaded_at"),
                    "期间内已完成填报条数", rows.getLong("row_count"), "缺少匹配字段的填报条数", rows.getLong("missing_key_count"),
                    "填报日期待核对条数", rows.getLong("undated_count"),
                    "按业务项核查数", rows.getLong("checked_count"), "一致数", rows.getLong("matching_count"),
                    "需核对数", rows.getLong("alert_count"));
                var samples = new ArrayList<JSONObject>();
                do {
                    if (rows.getString("finding") == null) continue;
                    if (samples.size() >= CrmAgentData.MAX_EVIDENCE_ROWS) throw new ServiceException("对账超过 20000 项，请缩小范围后完整核查");
                    var completed = rows.getBigDecimal("completed_amount");
                    var ledger = rows.getBigDecimal("ledger_amount");
                    samples.add(JSONObject.of("客户名称", shown(rows.getString("customer"), masked),
                        "合同编号", shown(rows.getString("contract_no"), masked), sign ? "产品名称" : "回款笔次", shown(rows.getString("item"), masked),
                        "已完成填报金额（元）", completed, "台账金额（元）", ledger,
                        "差额（台账减填报，元）", completed == null || ledger == null ? null : ledger.subtract(completed),
                        "填报业务日期", rows.getString("completed_date"), "台账登记日期", rows.getString("ledger_date"),
                        "核查说明", rows.getString("finding")));
                } while (rows.next());
                result.put("rows", samples);
                result.put("complete", true);
                result.put("另有待核对样本", false);
                var reasons = new java.util.TreeMap<String, Long>();
                samples.forEach(sample -> reasons.merge(sample.getString("核查说明"), 1L, Long::sum));
                result.put("差异分类", reasons);
                return result;
            }
        } catch (SQLException ex) {
            throw new ServiceException("已完成与台账对账失败或超时");
        }
    }

    private static String jsonValue(String key) {
        return "JSON_VALUE(d.data_json,'$.\"" + key + "\"')";
    }

    private static String shown(String value, boolean masked) {
        return !masked || value == null ? value : "标识-" + CrmAgentData.sha256(value).substring(0, 12);
    }
}
