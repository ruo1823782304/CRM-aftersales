package com.ruoyi.system.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draft rule preview only; no database, HTTP server, persistence or submission. */
public class CrmWeeklyRequiredFieldsTest
{
    public static void main(String[] args)
    {
        var issue = new HashMap<String, Object>(); issue.put("anomalySituation", "无问题");
        var fields = CrmFieldMaintenanceController.weeklyRequiredFields("issue", issue);
        check(fields.contains("currentProgress") && !fields.contains("cause"), "Issue normal condition");
        issue.put("anomalySituation", "异常");
        check(CrmFieldMaintenanceController.weeklyRequiredFields("issue", issue).containsAll(List.of("cause", "followUpPlan")), "Issue abnormal condition");
        for (String table : List.of("invoice", "payment", "patch", "customerServiceDone", "projectHandover", "mojiadi", "businessPromotion", "businessLead", "bidInfo"))
            check(!CrmFieldMaintenanceController.weeklyRequiredFields(table, Map.of()).isEmpty(), "Missing module: " + table);
        check(CrmFieldMaintenanceController.weeklyRequiredFields("contract", Map.of()).isEmpty(), "Empty focus has no weekly hints");
        for (String focus : List.of("", "  ", "已完成", "不能签署", "60天内", "90天内", "大于90天", "未知标识"))
            check(CrmFieldMaintenanceController.weeklyRequiredFields("contract", Map.of("focus", focus, "actualAmount", 1, "amountChangeDirection", "增加")).isEmpty(),
                "Skipped contract focus has no weekly hints: " + focus);
        for (String focus : List.of("已超期", "2周", "4周", "6周"))
            check(CrmFieldMaintenanceController.weeklyRequiredFields("contract", Map.of("focus", focus, "actualAmount", 1, "amountChangeDirection", "增加"))
                .containsAll(List.of("canSign", "signDate", "estimatedAmount", "maintainStart", "maintainEnd", "annualInvoiceAmount", "amountChangeReason")),
                "Urgent contract focus retains weekly hints: " + focus);
        var lead = Map.<String, Object>of("followUpStatus", "中标未签署合同", "currentStage", "投果-中标", "stakeDate", "2026-01-01");
        fields = CrmFieldMaintenanceController.weeklyRequiredFields("businessLead", lead);
        check(fields.containsAll(List.of("expectedSignDate", "needChange", "generateChange")), "Lead status adapter and deadline condition");
        check(CrmFieldMaintenanceController.weeklyRequiredFields("customer", Map.of()).isEmpty(), "Do not invent weekly requirements for other tables");
        for (String focus : List.of("本周新增", "历史完成", "预计下周完成", ""))
            for (String type : List.of("回访", "巡检", "服务报告", "问题追踪记录表"))
                check(CrmFieldMaintenanceController.weeklyRequiredFields("customerServiceDone", Map.of("focus", focus, "serviceType", type))
                    .contains("visitEmailFeedbackTime") == ("本周新增".equals(focus) && "回访".equals(type)),
                    "Recording upload hint follows focus and service type: " + focus + "/" + type);
        check(CrmFieldMaintenanceController.weeklyRequiredFields("contract", Map.of("actualAmount", "尚在输入")) == null,
            "Incomplete numeric draft keeps the previous hint instead of producing new errors");
        System.out.println("PASS: weekly requirement preview matches supported modules and dynamic issue/lead conditions; draft maps unchanged.");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
