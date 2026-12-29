package com.ruoyi.agent;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;

final class CrmAgentTradeAudit {
    private static final int SAMPLE_LIMIT = CrmAgentData.MAX_EVIDENCE_ROWS + 1;
    private static final String CTE = """
        WITH settings AS (SELECT CAST(? AS DATE) AS as_of),
        current_contracts AS (
          SELECT TRIM(customer_name) AS customer,TRIM(contract_no) AS contract_key,MIN(id) AS id,
                 IF(COUNT(*)=1,MAX(NULLIF(actual_amount,0)),NULL) AS single_amount
          FROM crm_contract WHERE focus='已完成' AND TRIM(customer_name)<>'' AND TRIM(contract_no)<>''
          GROUP BY TRIM(customer_name),TRIM(contract_no)
        ), uploads AS (
          SELECT id,ROW_NUMBER() OVER (
            PARTITION BY IF(status LIKE '历史导入-%',status,'当前')
            ORDER BY update_time DESC,create_time DESC,id DESC
          ) AS priority
          FROM crm_completed_upload
        ), completed_rows AS (
          SELECT TRIM(JSON_VALUE(d.data_json,'$."合同编号"')) AS contract_key,
                 COALESCE(NULLIF(TRIM(JSON_VALUE(d.data_json,'$."客户名称"')),''),
                          NULLIF(TRIM(JSON_VALUE(d.data_json,'$."实际客户名称"')),'')) AS customer,
                 CASE WHEN d.sheet_type IN ('xinqian_product','xinqian_commerce')
                     THEN JSON_VALUE(d.data_json,'$."合同签署时间"' RETURNING DATE)
                     ELSE JSON_VALUE(d.data_json,'$."签署时间"' RETURNING DATE) END AS signed_on
          FROM crm_completed_data d JOIN uploads u ON d.upload_id=u.id AND u.priority=1
          WHERE d.sheet_type IN ('xinqian_standard','xinqian_work_order','xinqian_product','xinqian_commerce')
        ), completed_signs AS (
          SELECT customer,contract_key,
                 IF(COUNT(DISTINCT signed_on)=1 AND COUNT(signed_on)=COUNT(*),MIN(signed_on),NULL) AS signed_on,
                 COUNT(DISTINCT signed_on)<>1 OR COUNT(signed_on)<>COUNT(*) AS date_uncertain
          FROM completed_rows WHERE customer<>'' AND contract_key<>''
          GROUP BY customer,contract_key
        ), signed_keys AS (
          SELECT customer,contract_key FROM current_contracts
          UNION
          SELECT customer,contract_key FROM completed_signs
        ), ledger_contracts AS (
          SELECT '开票管理' AS source,id,TRIM(customer_name) AS customer,TRIM(contract_no) AS contract_key,contract_amount
          FROM crm_invoice
          UNION ALL
          SELECT '回款管理',id,TRIM(customer_name),TRIM(contract_no),contract_amount FROM crm_payment
        ), ledger_totals AS (
          SELECT customer,contract_key,MIN(CASE WHEN source='开票管理' THEN id END) AS invoice_id,
                 MIN(CASE WHEN source='回款管理' THEN id END) AS payment_id,
                 MIN(CASE WHEN contract_amount>0 THEN contract_amount END) AS min_amount,
                 MAX(CASE WHEN contract_amount>0 THEN contract_amount END) AS max_amount
          FROM ledger_contracts WHERE customer<>'' AND contract_key<>''
          GROUP BY customer,contract_key
        ), contract_keys AS (
          SELECT customer,contract_key FROM signed_keys
          UNION
          SELECT customer,contract_key FROM ledger_totals
        ), contracts AS (
          SELECT k.customer,k.contract_key,c.id,t.invoice_id,t.payment_id,
                 CASE WHEN t.min_amount<>t.max_amount THEN NULL
                      ELSE COALESCE(t.max_amount,c.single_amount) END AS contract_amount,
                 COALESCE(t.min_amount<>t.max_amount,0) AS amount_conflict
          FROM contract_keys k LEFT JOIN current_contracts c USING(customer,contract_key)
          LEFT JOIN ledger_totals t USING(customer,contract_key)
        ), invoices AS (
          SELECT id,TRIM(customer_name) AS customer,TRIM(contract_no) AS contract_key,TRIM(payment_round) AS round_key,
                 invoice_amount AS amount,invoice_date AS actual_date
          FROM crm_invoice CROSS JOIN settings WHERE invoice_date<=as_of AND invoice_amount<>0
        ), payments AS (
          SELECT id,TRIM(customer_name) AS customer,TRIM(contract_no) AS contract_key,TRIM(payment_round) AS round_key,
                 paid_amount AS amount,payment_date AS actual_date
          FROM crm_payment CROSS JOIN settings WHERE payment_date<=as_of AND paid_amount<>0
        ), invoice_by_contract AS (
          SELECT customer,contract_key,SUM(amount) AS total,MAX(actual_date) AS last_date
          FROM invoices GROUP BY customer,contract_key
        ), payment_by_contract AS (
          SELECT TRIM(customer_name) AS customer,TRIM(contract_no) AS contract_key,
                 SUM(CASE WHEN payment_date<=as_of THEN COALESCE(paid_amount,0) ELSE 0 END) AS total,
                 MAX(CASE WHEN payment_date<=as_of THEN payment_date END) AS last_date,
                 MAX(CASE WHEN payment_date IS NULL AND paid_amount<>0 THEN 1 ELSE 0 END) AS undated
          FROM crm_payment CROSS JOIN settings GROUP BY TRIM(customer_name),TRIM(contract_no)
        ), wins AS (
          SELECT '商务线索' AS source,l.id,l.customer_name,l.lead_number,
                 IF(l.current_stage='投果-中标',l.stake_date,NULL) AS stake_date,b.bid_date,
                 COALESCE(l.current_stage='投果-中标',0) AS compare_bid_date,
                 (COALESCE(l.contract_signed,'')='是' OR COALESCE(b.contract_signed,'')='是' OR c.contract_key IS NOT NULL) AS signed_flag,
                 CASE WHEN c.date_uncertain=1 OR c.signed_on IS NOT NULL AND b.contract_sign_date IS NOT NULL AND c.signed_on<>b.contract_sign_date
                      THEN NULL ELSE COALESCE(c.signed_on,b.contract_sign_date) END AS signed_on
          FROM crm_business_lead l
          LEFT JOIN crm_bid_info b ON b.lead_number=l.lead_number
          LEFT JOIN completed_signs c ON c.contract_key=TRIM(l.contract_no)
            AND c.customer=TRIM(l.customer_name)
          WHERE (l.current_stage='投果-中标' OR l.lead_status='中标' OR b.id IS NOT NULL)
            AND COALESCE(l.current_stage,'')<>'投果-败标' AND COALESCE(l.lead_status,'')<>'放弃'
          UNION ALL
          SELECT '中标信息',b.id,b.customer_name,b.lead_number,NULL,b.bid_date,0,COALESCE(b.contract_signed,'')='是',b.contract_sign_date
          FROM crm_bid_info b LEFT JOIN crm_business_lead l ON l.lead_number=b.lead_number
          WHERE l.id IS NULL AND b.bid_time_type='本周中标'
        ), candidates(source,row_id,customer,business_key,observed_amount,reference_amount,event_date,reason,alert) AS (
        """;

    static JSONObject run(CrmAgentData data, CrmAgentData.Scope scope, String rule, LocalDate today, boolean masked) {
        boolean settlement = "payment_over_contract".equals(rule);
        String sql = CTE + candidates(rule) + """
            ), stats AS (
              SELECT COUNT(*) AS checked_count,COALESCE(SUM(alert),0) AS alert_count,
                     COUNT(CASE WHEN alert=0 AND observed_amount=reference_amount THEN 1 END) AS settled_count,
                     COUNT(CASE WHEN alert=0 AND observed_amount<reference_amount THEN 1 END) AS outstanding_count
              FROM candidates
            ), samples AS (
              SELECT * FROM candidates WHERE alert=1 OR (? AND alert=0 AND observed_amount<reference_amount)
              ORDER BY alert DESC,source,row_id,business_key LIMIT ?
            )
            SELECT stats.*,samples.* FROM stats LEFT JOIN samples ON TRUE
            """;
        sql = CrmAgentData.scopedAuditSql(scope, sql);
        var samples = new ArrayList<JSONObject>();
        try (var connection = data.connection(); var statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setObject(1, today);
            statement.setBoolean(2, settlement);
            statement.setInt(3, SAMPLE_LIMIT);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) throw new ServiceException("台账核查未返回统计结果");
                long checked = rows.getLong("checked_count"), alerts = rows.getLong("alert_count");
                long settled = rows.getLong("settled_count"), outstanding = rows.getLong("outstanding_count");
                do {
                    if (rows.getObject("row_id") == null) continue;
                    if (samples.size() >= CrmAgentData.MAX_EVIDENCE_ROWS) throw new ServiceException("命中超过 20000 条，请缩小核查范围，未将样本作为全量结果");
                    samples.add(JSONObject.of("来源", rows.getString("source"), "记录 ID", rows.getLong("row_id"),
                        "客户", display(rows.getString("customer"), masked), "业务编号", display(rows.getString("business_key"), masked),
                        "台账金额（元）", rows.getBigDecimal("observed_amount"), "对照金额（元）", rows.getBigDecimal("reference_amount"),
                        "业务日期", rows.getString("event_date"), "核查说明", rows.getString("reason")));
                } while (rows.next());
                var result = JSONObject.of("rule", rule, "as_of", today, "checked_count", checked,
                    "alert_count", alerts, "samples", samples,
                    "complete", true, "samples_truncated", false);
                var reasons = new java.util.TreeMap<String, Long>();
                samples.forEach(sample -> reasons.merge(sample.getString("核查说明"), 1L, Long::sum));
                result.put("差异分类", reasons);
                if (settlement) {
                    result.put("settled_count", settled);
                    result.put("outstanding_count", outstanding);
                }
                return result;
            }
        } catch (SQLException ex) {
            throw new ServiceException("台账核查失败或超时，请检查只读表授权及数据结构");
        }
    }

    private static String display(String value, boolean masked) {
        return value == null || value.isBlank() || !masked ? value : "标识-" + CrmAgentData.sha256(value).substring(0, 12);
    }

    private static String candidates(String rule) {
        return switch (rule) {
            case "invoice_over_contract" -> """
                SELECT IF(c.id IS NOT NULL,'合同新签','开票管理'),COALESCE(c.id,c.invoice_id),
                    c.customer,c.contract_key,i.total,c.contract_amount,i.last_date,
                    '累计实开票净额超过合同金额',i.total>c.contract_amount
                FROM contracts c JOIN invoice_by_contract i USING(customer,contract_key)
                WHERE c.contract_amount>0
                """;
            case "payment_over_contract" -> """
                SELECT CASE WHEN c.payment_id IS NOT NULL THEN '回款管理' WHEN c.id IS NOT NULL THEN '合同新签' ELSE '开票管理' END,
                    COALESCE(c.payment_id,c.id,c.invoice_id),c.customer,c.contract_key,COALESCE(p.total,0),c.contract_amount,p.last_date,
                    CASE WHEN c.amount_conflict=1 THEN '开票或回款笔次填写的合同金额不一致'
                         WHEN COALESCE(c.contract_amount,0)<=0 THEN '缺少可核验的合同金额'
                         WHEN p.undated=1 THEN '回款有金额但缺少实际回款日期'
                         WHEN p.total>c.contract_amount THEN '累计实回款净额超过合同金额'
                         WHEN p.total=c.contract_amount THEN '合同已终结'
                         ELSE '未终结' END,
                    COALESCE(c.contract_amount,0)<=0 OR COALESCE(p.undated,0)=1 OR COALESCE(p.total,0)>c.contract_amount
                FROM contracts c LEFT JOIN payment_by_contract p USING(customer,contract_key)
                WHERE COALESCE(c.payment_id,c.id,c.invoice_id) IS NOT NULL
                """;
            case "bid_date_consistency" -> """
                SELECT source,id,customer_name,lead_number,NULL,NULL,COALESCE(stake_date,bid_date),
                    CONCAT('中标打桩日 ',COALESCE(CAST(stake_date AS CHAR),'缺失'),
                           '；中标信息日期 ',COALESCE(CAST(bid_date AS CHAR),'缺失')),
                    stake_date IS NULL OR bid_date IS NULL OR stake_date<>bid_date
                FROM wins
                WHERE compare_bid_date=1
                """;
            case "won_without_contract" -> """
                SELECT source,id,customer_name,lead_number,NULL,NULL,DATE_ADD(COALESCE(stake_date,bid_date),INTERVAL 42 DAY),
                    CASE WHEN signed_on<=as_of THEN CONCAT('逾期后已签，实际签署日 ',signed_on)
                         ELSE '超过中标后 42 个自然日，仍无签署记录' END,
                    COALESCE(signed_on<=as_of AND DATEDIFF(signed_on,COALESCE(stake_date,bid_date))>42,0)
                      OR (signed_flag=0 AND (signed_on IS NULL OR signed_on>as_of)
                          AND DATEDIFF(as_of,COALESCE(stake_date,bid_date))>42)
                FROM wins CROSS JOIN settings
                WHERE COALESCE(stake_date,bid_date)<=as_of
                  AND (stake_date IS NULL OR bid_date IS NULL OR stake_date=bid_date)
                  AND (signed_flag=0 OR signed_on<=as_of)
                """;
            case "lead_without_contract" -> """
                SELECT '商务线索',l.id,l.customer_name,l.lead_number,NULL,NULL,c.signed_on,
                    CASE WHEN COALESCE(TRIM(l.contract_no),'')='' OR COALESCE(TRIM(l.customer_name),'')=''
                               THEN '已签署线索缺少合同编号或客户名称'
                         WHEN c.contract_key IS NULL THEN '按合同编号和客户名称找不到已完成-新签记录'
                         ELSE '已找到对应的已完成-新签记录；线索没有实际签署日期，不比较日期' END,
                    c.contract_key IS NULL
                FROM crm_business_lead l LEFT JOIN completed_signs c ON c.contract_key=TRIM(l.contract_no)
                  AND c.customer=TRIM(l.customer_name)
                WHERE l.contract_signed='是'
                """;
            case "lead_outcome_conflict" -> """
                SELECT '商务线索',l.id,l.customer_name,l.lead_number,NULL,NULL,b.bid_date,
                    '线索已败标或放弃，同时存在中标节点、中标状态、中标记录或签署记录',
                    COALESCE(l.current_stage,'')='投果-中标' OR COALESCE(l.lead_status,'')='中标' OR b.id IS NOT NULL
                        OR COALESCE(l.contract_signed,'')='是' OR COALESCE(TRIM(l.contract_no),'')<>''
                FROM crm_business_lead l LEFT JOIN crm_bid_info b ON b.lead_number=l.lead_number
                WHERE l.current_stage='投果-败标' OR l.lead_status='放弃'
                """;
            case "bid_without_lead" -> """
                SELECT '中标信息',b.id,b.customer_name,b.lead_number,b.bid_amount,NULL,b.bid_date,
                    IF(l.id IS NULL,'本周中标记录找不到对应线索','中标与线索的客户名称不一致或缺失'),
                    l.id IS NULL OR COALESCE(TRIM(b.customer_name),'')=''
                      OR COALESCE(TRIM(l.customer_name),'')='' OR TRIM(l.customer_name)<>TRIM(b.customer_name)
                FROM crm_bid_info b LEFT JOIN crm_business_lead l ON l.lead_number=b.lead_number
                WHERE b.bid_time_type='本周中标' OR l.id IS NOT NULL
                """;
            case "overdue_invoice" -> """
                SELECT '开票管理',i.id,i.customer_name,i.payment_round,
                    IF(i.invoice_date<=as_of,i.invoice_amount,NULL),i.amount,i.invoice_due_date,
                    CASE WHEN i.focus='已完成' THEN '开票标为已完成，实际日期或金额需核对'
                         ELSE '当前应开票日已过，尚无实开记录或金额未开足' END,
                    i.invoice_date IS NULL OR i.invoice_date>as_of OR COALESCE(i.invoice_amount,0)=0
                      OR (i.amount>0 AND i.invoice_amount<i.amount)
                FROM crm_invoice i CROSS JOIN settings
                WHERE i.invoiced='是' AND (i.invoice_due_date<as_of OR i.focus='已完成')
                """;
            case "overdue_payment" -> """
                SELECT '回款管理',p.id,p.customer_name,p.payment_round,
                    IF(p.payment_date<=as_of,p.paid_amount,NULL),p.amount,p.payment_due_date,
                    CASE WHEN p.focus='已完成' THEN '回款标为已完成，实际日期或金额需核对'
                         ELSE '当前应回款日已过，尚无实回记录或金额未收足' END,
                    p.payment_date IS NULL OR p.payment_date>as_of OR COALESCE(p.paid_amount,0)=0
                      OR (p.amount>0 AND p.paid_amount<p.amount)
                FROM crm_payment p CROSS JOIN settings
                WHERE p.paid='是' AND (p.payment_due_date<as_of OR p.focus='已完成')
                """;
            case "ledger_without_contract" -> """
                SELECT '开票管理',i.id,i.customer,i.contract_key,i.amount,NULL,i.actual_date,
                    '实开记录找不到已签合同，核对客户和合同编号',c.contract_key IS NULL
                FROM invoices i LEFT JOIN signed_keys c USING(customer,contract_key)
                UNION ALL
                SELECT '回款管理',p.id,p.customer,p.contract_key,p.amount,NULL,p.actual_date,
                    '实回记录找不到已签合同，核对客户和合同编号',c.contract_key IS NULL
                FROM payments p LEFT JOIN signed_keys c USING(customer,contract_key)
                """;
            case "service_task_overdue" -> """
                SELECT '客户服务已完成',d.id,d.customer_name,d.service_type,NULL,NULL,d.deadline_date,
                    IF(d.focus IN ('本周新增','历史完成'),'服务任务已标完成，完成日期缺失或晚于核查日','已下发服务任务超期未完成'),
                    CASE WHEN d.focus IN ('本周新增','历史完成') THEN d.completion_time IS NULL OR d.completion_time>as_of
                         ELSE COALESCE(d.deadline_date<as_of,0) END
                FROM crm_customer_service_done d JOIN crm_customer_service r ON r.id=d.service_requirement_id
                CROSS JOIN settings
                WHERE r.task_confirmed=1 AND
                    (d.activated_at IS NOT NULL OR d.dispatch_date<=as_of OR d.focus IN ('本周新增','历史完成'))
                """;
            case "issue_date_conflict" -> """
                SELECT '售后问题',id,customer_name,issue_no,NULL,NULL,submit_time,
                    '售后问题的解决时间或关闭时间早于提出时间',
                    COALESCE(resolve_time<submit_time,0) OR COALESCE(close_time<submit_time,0)
                FROM crm_issue WHERE submit_time IS NOT NULL AND (resolve_time IS NOT NULL OR close_time IS NOT NULL)
                """;
            default -> throw new ServiceException("未找到该预置核查规则");
        };
    }
}
