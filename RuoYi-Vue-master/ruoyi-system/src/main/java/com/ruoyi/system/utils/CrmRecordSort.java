package com.ruoyi.system.utils;

import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.BoundSqlInterceptor;
import com.github.pagehelper.util.MetaObjectUtil;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.schema.Column;
import com.ruoyi.common.core.page.PageDomain;
import com.ruoyi.common.core.page.TableSupport;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.StringUtils;

/** Opt-in ordering for record lists. All SQL expressions below are server-owned. */
public final class CrmRecordSort
{
    private static final Map<String, Map<String, String>> COLUMNS = new HashMap<>();
    private static final Map<String, String> UNIQUE_KEYS = new HashMap<>();

    static
    {
        register("contract", "`id` asc", "",
            "id customerName productMode contractNo signDate estimatedAmount actualAmount diffAmount annualInvoiceAmount maintainStart maintainEnd task90d task60d task30d task0d currentStatus responsible responsibleUserId focus canSign specialAnomalyConfirm presaleSigned presaleExpireDate amountChangeDirection amountChangeReason createTime updateTime");
        register("signForecast", "`id` desc", "", "", "difference", "`estimatedAmount` - `signedAmount`");
        for (String field : ("customerName serviceManager productName originalUsage originalRemark usageStatus signedLastYear signedAmount "
            + "historyStart historyEnd forecastStatus maintainType estimatedAmount maintainStart maintainEnd signMonth invoiceMonth "
            + "firstInvoiceAmount annualInvoiceAmount annualPaymentAmount differenceReason remark").split(" "))
            COLUMNS.get("signForecast").put(field, "`" + field + "`");
        register("contractAnomaly", "`a`.`id` asc", "c.",
            "focus responsible customerName productMode signDate estimatedAmount actualAmount diffAmount maintainStart maintainEnd presaleSigned presaleExpireDate",
            "id", "`a`.`id`",
            "contractId", "`a`.`contract_id`",
            "anomalyCategory", "`a`.`anomaly_category`",
            "anomalyDetail", "`a`.`anomaly_detail`",
            "progress", "`a`.`progress`",
            "leaderNote", "`a`.`leader_note`",
            "status", "`a`.`status`",
            "createTime", "`a`.`create_time`",
            "updateTime", "`a`.`update_time`");
        register("invoice", "`i`.`id` asc", "i.",
            "id customerName paymentType paymentRound amount invoiceAmount invoiced invoiceDate responsible responsibleUserId weeklyStatus needChange generateChange expectedChangeTime changeReason changeCount",
            "latestChangeStatus", "(SELECT cx.status FROM crm_invoice_change cx WHERE cx.invoice_id = i.id ORDER BY cx.change_count DESC, cx.id DESC LIMIT 1)",
            "changeRevocable", "CASE WHEN EXISTS (SELECT 1 FROM crm_invoice_change cx WHERE cx.invoice_id = i.id AND cx.status IN ('待提交', '待审批')) THEN 0 ELSE 1 END",
            "cumulativeChangeTime", "`cumulative_change_time`",
            "focus", "`focus`",
            "expectedInvoiceTime", "`expected_invoice_time`",
            "invoiceDueDate", "`invoice_due_date`",
            "contractNo", "`contract_no`",
            "contractName", "`contract_name`",
            "contractAmount", "`contract_amount`",
            "paymentCondition", "`payment_condition`",
            "firstInvoiceTime", "`first_invoice_time`",
            "remark", "`remark`",
            "createTime", "`create_time`",
            "updateTime", "`update_time`");
        register("invoiceAnomaly", "`a`.`id` asc", "i.",
            "paymentType focus invoiceDueDate customerName contractNo contractName contractAmount paymentRound paymentCondition amount responsible responsibleUserId changeCount",
            "id", "`a`.`id`",
            "invoiceId", "`a`.`invoice_id`",
            "anomalyCategory", "`a`.`anomaly_category`",
            "anomalyDetail", "`a`.`anomaly_detail`",
            "progress", "`a`.`progress`",
            "leaderNote", "`a`.`leader_note`",
            "status", "`a`.`status`",
            "createTime", "`a`.`create_time`",
            "updateTime", "`a`.`update_time`");
        register("invoiceChange", "`c`.`id` asc", "c.",
            "id invoiceId changeRound changeAmount changeCount firstInvoiceTime changedTime cumulativeChangeTime changeReason approvalTime approvalResult approverUserId approverName approvalMethod approvalOperatorUserId approvalOperatorName approvalConclusion status createTime updateTime",
            "currentTime", "c.`current_time`",
            "responsible", "COALESCE(NULLIF(c.responsible,''), i.responsible)",
            "responsibleUserId", "`i`.`responsible_user_id`",
            "customerName", "COALESCE(NULLIF(c.customer_name,''), i.customer_name)",
            "contractName", "COALESCE(NULLIF(c.contract_name,''), i.contract_name)");
        register("payment", "`p`.`id` asc", "p.",
            "id customerName paymentType paymentRound amount paidAmount paid paymentDate responsible responsibleUserId weeklyStatus needChange generateChange expectedChangeTime changeReason changeCount",
            "latestChangeStatus", "(SELECT cx.status FROM crm_payment_change cx WHERE cx.payment_id = p.id ORDER BY cx.change_count DESC, cx.id DESC LIMIT 1)",
            "changeRevocable", "CASE WHEN EXISTS (SELECT 1 FROM crm_payment_change cx WHERE cx.payment_id = p.id AND cx.status IN ('待提交', '待审批')) THEN 0 ELSE 1 END",
            "cumulativeChangeTime", "`cumulative_change_time`",
            "focus", "`focus`",
            "expectedPaymentTime", "`expected_payment_time`",
            "paymentDueDate", "`payment_due_date`",
            "contractNo", "`contract_no`",
            "contractName", "`contract_name`",
            "contractAmount", "`contract_amount`",
            "paymentCondition", "`payment_condition`",
            "invoiceTime", "`invoice_time`",
            "firstPaymentTime", "`first_payment_time`",
            "remark", "`remark`",
            "createTime", "`create_time`",
            "updateTime", "`update_time`");
        register("paymentAnomaly", "`a`.`id` asc", "p.",
            "focus paymentDueDate customerName contractNo contractName contractAmount invoiceTime paymentRound paymentCondition amount responsible responsibleUserId changeCount",
            "id", "`a`.`id`",
            "paymentId", "`a`.`payment_id`",
            "anomalyCategory", "`a`.`anomaly_category`",
            "anomalyDetail", "`a`.`anomaly_detail`",
            "progress", "`a`.`progress`",
            "leaderNote", "`a`.`leader_note`",
            "status", "`a`.`status`",
            "createTime", "`a`.`create_time`",
            "updateTime", "`a`.`update_time`");
        register("signingChange", "`c`.`id` asc", "c.",
            "id leadId leadNumber changeType changeAmount changeCount firstSigningTime changedTime cumulativeChangeTime changeReason approvalTime approvalResult approverUserId approverName approvalMethod approvalOperatorUserId approvalOperatorName approvalConclusion status createTime updateTime responsible customerName leadName",
            "currentTime", "c.`current_time`");
        register("paymentChange", "`c`.`id` asc", "c.",
            "id paymentId changeRound changeAmount changeCount firstPaymentTime changedTime cumulativeChangeTime changeReason approvalTime approvalResult approverUserId approverName approvalMethod approvalOperatorUserId approvalOperatorName approvalConclusion status createTime updateTime",
            "currentTime", "c.`current_time`",
            "responsible", "COALESCE(NULLIF(c.responsible,''), p.responsible)",
            "responsibleUserId", "`p`.`responsible_user_id`",
            "customerName", "COALESCE(NULLIF(c.customer_name,''), p.customer_name)",
            "contractName", "COALESCE(NULLIF(c.contract_name,''), p.contract_name)");
        register("issue", "`id` asc", "",
            "id anomalySituation cause followUpPlan issueCategory followResponsibility retainDays retainNature issueStatus currentProgress primaryResponsible primaryResponsibleUserId issueNo title submitTime description assigner customerName productSolution contractName issueType currentStatus submitter assignerSolution registerTime closeTime resolveTime estimatedHours registrant registrantUserId leaderNote submitStatus createTime updateTime",
            "starred", "`is_starred`");
        register("patch", "`id` asc", "",
            "id serviceManager serviceManagerUserId customerName productModule version patchVersion patchNotifyTime patchPushTime receiver receiverConfirmed suggestUpdateTime customerUpdateTime updated remark createTime updateTime");
        register("patchAnomaly", "`a`.`id` asc", "p.",
            "serviceManager customerName productModule version patchVersion patchPushTime receiver receiverConfirmed customerUpdateTime",
            "id", "`a`.`id`",
            "patchId", "`a`.`patch_id`",
            "anomalyCategory", "`a`.`anomaly_category`",
            "anomalyDetail", "`a`.`anomaly_detail`",
            "progress", "`a`.`progress`",
            "leaderNote", "`a`.`leader_note`",
            "status", "`a`.`status`",
            "createTime", "`a`.`create_time`",
            "updateTime", "`a`.`update_time`");
        register("customerService", "`s`.`id` asc", "s.",
            "id responsible responsibleUserId customerName customerGrade visitFreq inspectionFreq issueTrackingFreq serviceReportFreq remark serviceYear taskConfirmedTime taskConfirmedBy taskConfirmedName createTime updateTime",
            "taskConfirmed", "case s.task_confirmed when 1 then '已正式确认' else '待正式生成' end",
            "visitDoneCount", "(SELECT COUNT(*) FROM crm_customer_service_done d WHERE d.service_requirement_id = s.id AND d.service_type = '回访' AND d.plan_year = s.service_year AND d.focus IN ('本周新增', '历史完成'))",
            "inspectionDoneCount", "(SELECT COUNT(*) FROM crm_customer_service_done d WHERE d.service_requirement_id = s.id AND d.service_type = '巡检' AND d.plan_year = s.service_year AND d.focus IN ('本周新增', '历史完成'))",
            "issueTrackingDoneCount", "(SELECT COUNT(*) FROM crm_customer_service_done d WHERE d.service_requirement_id = s.id AND d.service_type = '问题追踪记录表' AND d.plan_year = s.service_year AND d.focus IN ('本周新增', '历史完成'))",
            "serviceReportDoneCount", "(SELECT COUNT(*) FROM crm_customer_service_done d WHERE d.service_requirement_id = s.id AND d.service_type = '服务报告' AND d.plan_year = s.service_year AND d.focus IN ('本周新增', '历史完成'))");
        register("customerServiceAnomaly", "`a`.`id` asc", "a.",
            "id serviceId serviceType anomalyCategory anomalyDetail progress leaderNote status deadlineDate expectedCount actualCount createTime updateTime",
            "responsible", "`s`.`responsible`",
            "customerName", "`s`.`customer_name`",
            "customerGrade", "`s`.`customer_grade`",
            "frequency", "CASE a.service_type WHEN '回访' THEN s.visit_freq WHEN '巡检' THEN s.inspection_freq WHEN '问题追踪记录表' THEN s.issue_tracking_freq WHEN '服务报告' THEN s.service_report_freq END",
            "doneCount", "(SELECT COUNT(*) FROM crm_customer_service_done d WHERE d.service_requirement_id = s.id AND d.service_type = a.service_type AND d.plan_year = s.service_year AND d.focus IN ('本周新增', '历史完成'))");
        register("customerServiceDone", "`id` asc", "",
            "id responsible responsibleUserId customerName serviceType completionMethod completionTime contact visitEmailFeedbackTime visitContactPerson visitContactLevel visitContactDepartment visitContactMethod remainingIssues focus serviceRequirementId planYear planMonth expectedCompletionTime planSequence dispatchDate deadlineDate activatedAt systemTaskKey createTime updateTime",
            "taskStatus", "case when coalesce(focus, '') in ('本周新增', '历史完成') then '已完成' when not (activated_at is not null or coalesce(focus, '') in ('本周新增', '历史完成') or dispatch_date is null or dispatch_date <= date(utc_timestamp() + interval 8 hour)) then '未激活' when deadline_date < date(utc_timestamp() + interval 8 hour) then '已超期' else '待完成' end");
        register("handover", "`id` asc", "",
            "id serviceManager responsibleUserId customerName projectNo projectName projectManager flowArriveTime flowHandleTime flowStatus hasLegacyIssue legacyIssueSolution adjustType createTime updateTime");
        register("handoverAnomaly", "`a`.`id` asc", "h.",
            "serviceManager customerName projectNo projectName projectManager flowArriveTime flowHandleTime flowStatus",
            "id", "`a`.`id`",
            "handoverId", "`a`.`handover_id`",
            "anomalySituation", "'超期未处理'",
            "progress", "`a`.`progress`",
            "leaderNote", "`a`.`leader_note`",
            "status", "`a`.`status`",
            "createTime", "`a`.`create_time`",
            "updateTime", "`a`.`update_time`");
        register("mojiadi", "`id` asc", "",
            "id focusType maintainType adjustContent serviceManager responsibleUserId beforeCustomerName beforeProductName beforeMajorVersion beforeMinorVersion beforeUsageStatus beforeConfirmDate beforeOurConfirmer beforeCustomerConfirmer beforeRemark afterCustomerName afterProductName afterMajorVersion afterMinorVersion afterUsageStatus afterConfirmDate afterOurConfirmer afterCustomerConfirmer afterRemark maintainStartTime maintainEndTime createTime updateTime");
        register("businessLead", "`id` asc", "",
            "id customerNature promotionProduct expectedSignDate expectedBidResultDate expectedCompletionDate cycleDays needChange changeType generateChange currentStage stakeDate groupChatReturned returnDate decisionMakerStakeDate competitorStakeDate higherPricePlanStakeDate winningPlanStakeDate influenceDecisionMakerStakeDate customerHasBudget ourCompanyIsIntendedVendor projectHasHandshake statusCategory followUpDescription customerName leadName registrationDate leadConfirmationDate businessOwner customerRelationOwner responsibleUserId responsibleUserIds leadNumber createBy createTime updateBy updateTime");
        register("businessPromotion", "`id` asc", "",
            "id publicationName serviceManager responsibleUserId customerName productName notificationDate followStatus isBusinessCustomer quotation dealPrice isPresaleSigned isContractSigned expectedSignDate progress createBy createTime updateBy updateTime");
        register("marketPromotion", "`id` desc", "",
            "id promotionProduct institutionName institutionNature serviceManager contactDepartment departmentHead headPhone contactPerson contactPhone hasContact followDates followProgress hasSystem systemVendor customerIntention painPoints nextPlan communicationCount leadNumber responsibleUserId createTime updateTime");
        register("bidInfo", "`id` asc", "",
            "id bidTimeType bidDate customerName leadNumber leadName customerRelationOwner responsibleUserId bidAmount contractSigned contractNo contractSignDate productName phaseStatus importYear createBy createTime updateBy updateTime");
        register("projectForecast", "`id` asc", "",
            "id completeStatus clueName customerName forecastAction plannedActionDate actionMethod customerContact actualCompleteDate customerManager customerManagerUserId customerManagerDeptId createBy createTime updateBy updateTime");
        register("customer", "`id` asc", "",
            "id customerName customerShortName customerType customerManager customerLevel customerArea productModule version isPaidModule currentPatch maintainStart maintainEnd maintainAmount status remark createTime updateTime");
        register("patchTask", "`id` asc", "",
            "id productModule patchVersion version suggestUpdateTime customerTypeList status createBy createTime updateTime");
        register("patchTaskDetail", "`id` asc", "",
            "id taskId serviceManager customerName productModule version patchVersion suggestUpdateTime status confirmTime discardReason createTime updateTime");
        register("promotionTask", "`t`.`id` asc", "t.",
            "id publicationName productModule versionList customerTypeList status createBy createTime updateTime",
            "totalCount", "(select count(*) from crm_business_promotion_task_detail d where d.task_id=t.id)",
            "dispatchedCount", "(select count(*) from crm_business_promotion_task_detail d where d.task_id=t.id and d.status='已下发')",
            "pendingCount", "(select count(*) from crm_business_promotion_task_detail d where d.task_id=t.id and d.status='未下发')",
            "discardedCount", "(select count(*) from crm_business_promotion_task_detail d where d.task_id=t.id and d.status='废弃')");
        register("promotionTaskDetail", "`id` asc", "",
            "id taskId publicationName serviceManager responsibleUserId customerName productName version customerType status dispatchTime discardReason createTime updateTime");
        register("dispatchTask", "`id` asc", "",
            "id source refId refKey taskName node customerName productMode responsible responsibleUserId taskDesc amountOrFreq dispatchTime windowStart windowEnd dueDate status processTime processDesc submitPath taskYear createTime updateTime",
            "businessStatus", "case when status = '已处理' then '已完成' when status = '待下发' then '未触发' when status = '待处理' and window_end is not null and window_end < curdate() then '已超期' when status = '待处理' and window_end is not null and window_end <= date_add(curdate(), interval 7 day) then '即将到期' else '待处理' end");
        register("operationLog", "l.oper_id asc", "l.",
            "operId operTime",
            "user", "coalesce(nullif(u.nick_name, ''), l.oper_name)",
            "operationContent", "concat_ws(' - ', nullif(l.title, ''), case l.business_type when 1 then '新增' when 2 then '修改' when 3 then '删除' when 4 then '授权' when 5 then '导出' when 6 then '导入' when 7 then '强退' when 8 then '生成代码' when 9 then '清空数据' else '其它' end )");
        register("user", "u.user_id asc", "u.",
            "userId userName nickName email phonenumber sex avatar delFlag loginIp loginDate createBy createTime remark",
            "deptId", "`d`.`dept_id`",
            "status", "case u.status when '0' then '有效' when '1' then '无效' else u.status end",
            "deptName", "case when (select parent_id from sys_dept where dept_id=d.parent_id) > 0 then (select dept_name from sys_dept where dept_id=d.parent_id) else d.dept_name end",
            "groupName", "case when (select parent_id from sys_dept where dept_id=d.parent_id) > 0 then d.dept_name else null end",
            "roles", "(select group_concat(r.role_name order by r.role_sort, r.role_id separator '、') from sys_role r join sys_user_role ur on r.role_id=ur.role_id where ur.user_id=u.user_id and r.del_flag='0')");
        register("role", "r.role_id asc", "r.",
            "roleId roleName roleKey roleSort menuCheckStrictly deptCheckStrictly delFlag createTime remark",
            "dataScope", "case r.data_scope when '1' then '全部数据' when '2' then '自定义' when '3' then '本部门' when '4' then '本部门及下属' when '5' then '仅本人' else r.data_scope end",
            "status", "case r.status when '0' then '正常' when '1' then '停用' else r.status end");
        register("todo", "t.sourceType asc, t.id asc", "t.",
            "id category responsible",
            "subType", "`t`.`subType`",
            "sourceType", "`t`.`sourceType`",
            "todoStatus", "`t`.`todoStatus`",
            "customerName", "`t`.`customerName`",
            "createTime", "`t`.`createTime`");

        COLUMNS.get("contractAnomaly").put("presale",
            "case when c.focus='已超期' then concat(nullif(c.presale_signed, ''), coalesce(concat('（到期', date_format(c.presale_expire_date, '%Y-%m-%d'), '）'), '')) else null end");
        COLUMNS.get("contract").put("specialAnomalyConfirm", "coalesce(nullif(special_anomaly_confirm, ''), '无需确认')");
        COLUMNS.get("bidInfo").put("bidTimeType", "case bid_time_type when '本周新增' then '本周中标' else bid_time_type end");
        COLUMNS.get("patchAnomaly").put("patchNotifyTime", "p.patch_notify_time");
        COLUMNS.get("patchAnomaly").put("remark", "p.remark");
        COLUMNS.get("patchTask").put("versions", "replace(version, ',', '、')");
        COLUMNS.get("patchTask").put("customerTypes", "replace(customer_type_list, ',', '、')");
        String patchDone = "(select count(*) from crm_patch_task_detail d where d.task_id=crm_patch_task.id and d.status='已下发')";
        String patchTotal = "(select count(*) from crm_patch_task_detail d where d.task_id=crm_patch_task.id and d.status in ('已下发', '未下发'))";
        COLUMNS.get("patchTask").put("progress", patchDone + " / nullif(" + patchTotal + ", 0)");
        COLUMNS.get("promotionTask").put("versions", "replace(t.version_list, ',', '、')");
        COLUMNS.get("promotionTask").put("customerTypes", "replace(t.customer_type_list, ',', '、')");
        COLUMNS.get("promotionTask").put("progress", COLUMNS.get("promotionTask").get("dispatchedCount")
            + " / nullif(" + COLUMNS.get("promotionTask").get("totalCount") + ", 0)");
        COLUMNS.get("businessLead").put("followUpStatus", "case when lead_status = '放弃' then '线索放弃' when lead_status = '中标' and contract_signed = '是' then '中标已签署合同' when lead_status = '中标' then '中标未签署合同' else '跟进中' end");
        COLUMNS.get("bidInfo").put("bidYear", "year(bid_date)");
        COLUMNS.get("patch").put("patchPushStatus", "case when push_status = '已推送' then 'pushed' when push_status = '确认不推送' then 'noPush' else 'notPushed' end");
        COLUMNS.get("mojiadi").put("customerName", "concat_ws(' ', before_customer_name, after_customer_name)");
        COLUMNS.get("mojiadi").put("productName", "concat_ws(' ', before_product_name, after_product_name)");
        COLUMNS.get("dispatchTask").put("keyword", "concat_ws(' ', customer_name, responsible, task_name, product_mode)");
    }

    private CrmRecordSort() {}

    private static void register(String list, String uniqueKey, String prefix, String fields, String... overrides)
    {
        Map<String, String> columns = new HashMap<>();
        for (String field : fields.split(" "))
        {
            if (!field.isEmpty()) columns.put(field, prefix + "`" + StringUtils.toUnderScoreCase(field) + "`");
        }
        for (int i = 0; i < overrides.length; i += 2) columns.put(overrides[i], overrides[i + 1]);
        COLUMNS.put(list, columns);
        UNIQUE_KEYS.put(list, uniqueKey);
    }

    public static void startPage(String list)
    {
        startPage(list, java.util.Collections.emptyMap());
    }

    /** Per-request, server-owned expressions for labels that depend on the viewer's visible tree. */
    public static void startPage(String list, Map<String, String> expressions)
    {
        PageDomain page = TableSupport.buildPageRequest();
        String order = orderBy(list, ServletUtils.getParameter("orderByColumn"), ServletUtils.getParameter("isAsc"), expressions);
        Map<String, List<String>> filters = columnFilters(list, ServletUtils.getParameter("columnFilters"));
        Map<String, List<String>> listFilters = columnFilters(list, ServletUtils.getParameter("listFilters"));
        Map<String, List<String>> textSearch = columnFilters(list, ServletUtils.getParameter("textSearch"));
        String focusField = switch (list) {
            case "contract", "contractAnomaly", "invoice", "invoiceAnomaly", "payment", "paymentAnomaly", "customerServiceDone" -> "focus";
            case "handover" -> "adjustType";
            case "mojiadi" -> "focusType";
            default -> null;
        };
        boolean hideCompleted = focusField != null && StringUtils.isBlank(ServletUtils.getParameter(focusField))
            && !filters.containsKey(focusField) && !listFilters.containsKey(focusField) && !textSearch.containsKey(focusField)
            && !("contract".equals(list) && StringUtils.isNotBlank(ServletUtils.getParameter("forecastStatus")));
        // Only server-owned, whitelisted expressions reach here; PageHelper's heuristic rejects the null-last functions.
        PageHelper.startPage(page.getPageNum(), page.getPageSize()).setUnsafeOrderBy(order).setReasonable(page.getReasonable())
            .boundSqlInterceptor((type, bound, cacheKey, chain) -> {
                if (type == BoundSqlInterceptor.Type.ORIGINAL)
                {
                    String sql = filters.isEmpty() ? bound.getSql() : filterSql(list, bound.getSql(), filters, expressions);
                    if (!listFilters.isEmpty() || !textSearch.isEmpty() || hideCompleted)
                        sql = filterSql(list, sql, listFilters, expressions, textSearch, hideCompleted ? focusField : null);
                    MetaObjectUtil.forObject(bound).setValue("sql", sql);
                }
                return chain.doBoundSql(type, bound, cacheKey);
            });
    }

    /** Same filters and data scope as the list, without a page-size limit on export. */
    public static void startExport(String list)
    {
        startPage(list);
        PageHelper.getLocalPage().setPageNum(1).setPageSize(0).setPageSizeZero(true).setCount(false);
    }

    /** Mapper defaults must not override an explicit top/header column filter. */
    public static boolean hasColumnFilter(String list, String field)
    {
        var attributes = ServletUtils.getRequestAttributes();
        return attributes != null && (columnFilters(list, attributes.getRequest().getParameter("listFilters")).containsKey(field)
            || columnFilters(list, attributes.getRequest().getParameter("columnFilters")).containsKey(field));
    }

    static Map<String, List<String>> columnFilters(String list, String raw)
    {
        return columnFilters(COLUMNS.get(list).keySet(), raw);
    }

    public static Map<String, List<String>> columnFilters(Set<String> allowedFields, String raw)
    {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return result;
        if (raw.length() > 16384) throw new ServiceException("列筛选条件过长");
        try
        {
            JSONObject filters = JSON.parseObject(raw);
            if (filters == null || filters.size() > 32) throw new IllegalArgumentException();
            for (String field : filters.keySet())
            {
                if (!allowedFields.contains(field)) throw new IllegalArgumentException();
                if (!(filters.get(field) instanceof JSONArray values) || values.isEmpty() || values.size() > 100)
                    throw new IllegalArgumentException();
                for (Object value : values)
                    if (!(value instanceof String text) || text.length() > 1000) throw new IllegalArgumentException();
                result.put(field, values.toJavaList(String.class));
            }
            return result;
        }
        catch (RuntimeException error) { throw new ServiceException("列筛选条件无效"); }
    }

    /** Filter before PageHelper builds the count and page queries, preserving the existing data scope. */
    static String filterSql(String list, String sql, Map<String, List<String>> filters, Map<String, String> expressions)
    {
        return filterSql(list, sql, filters, expressions, java.util.Collections.emptyMap());
    }

    static String filterSql(String list, String sql, Map<String, List<String>> filters, Map<String, String> expressions,
                            Map<String, List<String>> textSearch)
    {
        return filterSql(list, sql, filters, expressions, textSearch, null);
    }

    private static String filterSql(String list, String sql, Map<String, List<String>> filters, Map<String, String> expressions,
                                    Map<String, List<String>> textSearch, String defaultFocusField)
    {
        try
        {
            var select = ((Select) CCJSqlParserUtil.parse(sql)).getPlainSelect();
            Map<String, List<String>> conditions = new LinkedHashMap<>(filters);
            textSearch.forEach((field, values) -> conditions.put("text:" + field, values));
            for (var filter : conditions.entrySet())
            {
                boolean text = filter.getKey().startsWith("text:");
                String field = text ? filter.getKey().substring(5) : filter.getKey();
                String expression = expressions.getOrDefault(field, COLUMNS.get(list).get(field));
                // Resolve SELECT aliases (including calculated status columns) before adding a WHERE condition.
                if (CCJSqlParserUtil.parseExpression(expression) instanceof Column column && column.getTable() == null)
                    for (var item : select.getSelectItems())
                        if (item.getAlias() != null && item.getAlias().getName().replace("`", "").equals(column.getColumnName().replace("`", "")))
                            expression = item.getExpression().toString();
                // MySQL hex text literals keep all user bytes out of SQL syntax, independent of SQL escape mode.
                String values = filter.getValue().stream().map(value -> "CONVERT(X'"
                    + HexFormat.of().formatHex(value.getBytes(StandardCharsets.UTF_8)) + "' USING utf8mb4)")
                    .collect(java.util.stream.Collectors.joining(","));
                if (!text && filter.getValue().contains("未分类")) expression = "coalesce(nullif(" + expression + ", ''), '未分类')";
                String condition = text ? "instr(coalesce(cast((" + expression + ") as char), ''), "
                    + "CONVERT(X'" + HexFormat.of().formatHex(filter.getValue().get(0).getBytes(StandardCharsets.UTF_8)) + "' USING utf8mb4)) > 0"
                    : "(" + expression + ") IN (" + values + ")";
                select.setWhere(CCJSqlParserUtil.parseCondExpression(select.getWhere() == null ? condition
                    : "(" + select.getWhere() + ") AND " + condition));
            }
            if (defaultFocusField != null)
            {
                String condition = "coalesce(" + COLUMNS.get(list).get(defaultFocusField) + ", '') NOT IN ('已完成', '历史完成')";
                select.setWhere(CCJSqlParserUtil.parseCondExpression(select.getWhere() == null ? condition
                    : "(" + select.getWhere() + ") AND " + condition));
            }
            return select.toString();
        }
        catch (Exception error) { throw new ServiceException("无法应用列筛选条件"); }
    }

    public static String orderBy(String list, String field, String direction)
    {
        return orderBy(list, field, direction, java.util.Collections.emptyMap());
    }

    public static String orderBy(String list, String field, String direction, Map<String, String> expressions)
    {
        Map<String, String> columns = COLUMNS.get(list);
        if (columns == null) throw new IllegalArgumentException("Unknown record list: " + list);
        if ((field == null || field.isEmpty()) && (direction == null || direction.isEmpty())) return null;
        String expression = columns.get(field);
        if (expression == null) throw new ServiceException("排序字段不存在或不允许排序");
        expression = expressions.getOrDefault(field, expression);
        return orderExpression(expression, direction, UNIQUE_KEYS.get(list));
    }

    /** expression and uniqueKey must come from a server whitelist, never request text. */
    public static String orderExpression(String expression, String direction, String uniqueKey)
    {
        if (!"asc".equals(direction) && !"desc".equals(direction)) throw new ServiceException("排序方向必须为 asc 或 desc");
        // Casting only the emptiness check preserves numeric/date ordering and keeps zero nonempty.
        return "nullif(cast((" + expression + ") as char), '') is null asc, (" + expression + ") " + direction
            + (uniqueKey == null || uniqueKey.isEmpty() ? "" : ", " + uniqueKey);
    }
}
