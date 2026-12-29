package com.ruoyi.system.utils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.domain.CrmBusinessPromotion;
import com.ruoyi.system.domain.CrmBidInfo;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.domain.CrmIssue;
import com.ruoyi.system.domain.CrmMojiadi;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.domain.CrmProjectHandover;

/**
 * 各业务模块提交本周数据前的完整性与关联逻辑校验。
 */
public final class CrmWeeklyDataValidator
{
    private static final Set<String> CONTRACT_WEEKLY_FOCUSES = Set.of("已超期", "2周", "4周", "6周");
    private CrmWeeklyDataValidator()
    {
    }

    public static List<String> validate(String moduleType, List<?> records)
    {
        List<String> errors = new ArrayList<>();
        if (records == null || records.isEmpty())
        {
            return errors;
        }
        for (Object record : records)
        {
            String error = validateRecord(moduleType, record, null);
            if (error != null)
            {
                errors.add(error);
            }
        }
        return errors;
    }

    /** 和真正周提交执行同一组条件，只输出字段键；不会触发保存校验或写库。 */
    public static Set<String> requiredFields(String moduleType, Object record)
    {
        Set<String> fields = new LinkedHashSet<>();
        validateRecord(moduleType, record, fields);
        return fields;
    }

    private static final class Issues extends LinkedHashSet<String>
    {
        private final Set<String> requiredFields;
        private Issues(Set<String> requiredFields) { this.requiredFields = requiredFields; }
    }

    private static void markRequired(Issues issues, String key)
    {
        if (issues.requiredFields != null) issues.requiredFields.add(key);
    }

    public static String formatMessage(List<String> errors)
    {
        if (errors == null || errors.isEmpty())
        {
            return "";
        }
        StringBuilder message = new StringBuilder("本周数据存在")
            .append(errors.size()).append("条错误，无法提交：");
        for (int i = 0; i < errors.size(); i++)
        {
            message.append('\n');
            message.append(i + 1).append(".").append(errors.get(i).replace('\r', ' ').replace('\n', ' '));
        }
        return message.toString();
    }

    private static String validateRecord(String moduleType, Object record, Set<String> requiredFields)
    {
        switch (moduleType)
        {
            case "contract":
                return validateContract((CrmContract) record, requiredFields);
            case "invoice":
                return validateInvoice((CrmInvoice) record, requiredFields);
            case "payment":
                return validatePayment((CrmPayment) record, requiredFields);
            case "issue":
                return validateIssue((CrmIssue) record, requiredFields);
            case "patch":
                return validatePatch((CrmPatch) record, requiredFields);
            case "customer_service":
                return validateCustomerServiceDone((CrmCustomerServiceDone) record, requiredFields);
            case "handover":
                return validateHandover((CrmProjectHandover) record, requiredFields);
            case "mojiadi":
                return validateMojiadi((CrmMojiadi) record, requiredFields);
            case "business_promotion":
                return validateBusinessPromotion((CrmBusinessPromotion) record, requiredFields);
            case "business_lead":
                return validateBusinessLead((CrmBusinessLead) record, requiredFields);
            case "bid_info":
                return validateBidInfo((CrmBidInfo) record, requiredFields);
            default:
                return null;
        }
    }

    private static String validateContract(CrmContract row, Set<String> requiredFields)
    {
        if (!CONTRACT_WEEKLY_FOCUSES.contains(trim(row.getFocus()))) return null;
        Issues issues = new Issues(requiredFields);
        missing(issues, "canSign", "是否能正常签署", row.getCanSign());
        missing(issues, "signDate", "预计签署时间", row.getSignDate());
        missing(issues, "estimatedAmount", "预测维护金额", row.getEstimatedAmount());
        if (row.getActualAmount() != null && row.getActualAmount().signum() != 0)
        {
            missing(issues, "annualInvoiceAmount", "本年预计开票金额（必填）", row.getAnnualInvoiceAmount());
        }
        if ("增加".equals(trim(row.getAmountChangeDirection())) || "减少".equals(trim(row.getAmountChangeDirection())))
        {
            missing(issues, "amountChangeReason", "签署金额变更原因", row.getAmountChangeReason());
        }
        missing(issues, "maintainStart", "维护开始时间", row.getMaintainStart());
        missing(issues, "maintainEnd", "预计结束时间", row.getMaintainEnd());
        if (!isBlank(row.getContractNo()))
        {
            issues.add("合同编号有值时关注标识必须为已完成");
            missing(issues, "actualAmount", "预计/实际签署金额", row.getActualAmount());
        }
        return result(label("新签", row.getCustomerName(), row.getProductMode()), issues);
    }

    private static String validateInvoice(CrmInvoice row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "expectedInvoiceTime", "预计开票时间", row.getExpectedInvoiceTime());
        validateChangeFields(issues, row.getPaymentType(), row.getNeedChange(),
            row.getExpectedChangeTime(), row.getChangeReason(), row.getChangeCount(),
            row.getFirstInvoiceTime(), "第一次应开票时间", "firstInvoiceTime");
        return result(label("开票", row.getCustomerName(), row.getPaymentRound()), issues);
    }

    private static String validatePayment(CrmPayment row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "expectedPaymentTime", "预计回款时间", row.getExpectedPaymentTime());
        validateChangeFields(issues, row.getPaymentType(), row.getNeedChange(),
            row.getExpectedChangeTime(), row.getChangeReason(), row.getChangeCount(),
            row.getFirstPaymentTime(), "第一次应回款时间", "firstPaymentTime");
        return result(label("回款", row.getCustomerName(), row.getPaymentRound()), issues);
    }

    private static void validateChangeFields(Issues issues, String paymentType, String needChange,
                                             Object expectedChangeTime, String changeReason,
                                             Integer changeCount, Object firstDueTime,
                                             String firstDueTimeLabel, String firstDueTimeKey)
    {
        missing(issues, "paymentType", "款项类型", paymentType);
        missing(issues, "needChange", "是否需要变更", needChange);
        if ("是".equals(trim(needChange)))
        {
            missing(issues, "expectedChangeTime", "预计变更时间", expectedChangeTime);
            missing(issues, "changeReason", "变更原因", changeReason);
            missing(issues, "changeCount", "本次变更次数", changeCount);
            missing(issues, firstDueTimeKey, firstDueTimeLabel, firstDueTime);
        }
    }

    private static String validateIssue(CrmIssue row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "anomalySituation", "异常情况", row.getAnomalySituation());
        missing(issues, "issueCategory", "问题类型", row.getIssueCategory());
        missing(issues, "followResponsibility", "跟进责任", row.getFollowResponsibility());
        missing(issues, "issueStatus", "问题状态", row.getIssueStatus());
        missing(issues, "currentProgress", "目前进度", row.getCurrentProgress());
        if (!isBlank(row.getAnomalySituation()) && !"无问题".equals(trim(row.getAnomalySituation())))
        {
            missing(issues, "cause", "原因", row.getCause());
            missing(issues, "followUpPlan", "后续计划", row.getFollowUpPlan());
        }
        return result(label("问题", row.getIssueNo(), row.getCustomerName()), issues);
    }

    private static String validatePatch(CrmPatch row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "customerName", "客户名称", row.getCustomerName());
        missing(issues, "patchVersion", "补丁版本编号", row.getPatchVersion());
        issues.addAll(patchPushIssues(row, requiredFields));
        if ("是".equals(trim(row.getUpdated())))
        {
            missing(issues, "customerUpdateTime", "客户更新时间", row.getCustomerUpdateTime());
        }
        if (row.getCustomerUpdateTime() != null && !"是".equals(trim(row.getUpdated())))
        {
            issues.add("填写客户更新时间时是否已更新必须为是");
        }
        return result(label("补丁", row.getCustomerName(), row.getPatchVersion()), issues);
    }

    public static Set<String> patchPushIssues(CrmPatch row)
    {
        return patchPushIssues(row, null);
    }

    private static Set<String> patchPushIssues(CrmPatch row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        String status = trim(row.getPushStatusLabel());
        markRequired(issues, "pushStatusLabel");
        if (status.isEmpty())
        {
            missing(issues, "pushStatusLabel", "推送状态", status);
        }
        else if (!CrmPatch.PUSH_STATUSES.contains(status))
        {
            issues.add("推送状态须选择已推送、未推送或确认不推送");
        }
        else if (CrmPatch.NO_PUSH.equals(status))
        {
            missing(issues, "noPushReason", "不推送原因", row.getNoPushReason());
            if (row.getNoPushReason() != null && row.getNoPushReason().length() > 500)
                issues.add("不推送原因最多500字");
        }
        else if (CrmPatch.PUSHED.equals(status))
        {
            missing(issues, "receiver", "接收人", row.getReceiver());
            String confirmed = trim(row.getReceiverConfirmed());
            markRequired(issues, "receiverConfirmed");
            if (!"是".equals(confirmed) && !"否".equals(confirmed))
                issues.add("接收人是否确认须选择是或否");
        }
        return issues;
    }

    private static String validateCustomerServiceDone(CrmCustomerServiceDone row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        String focus = trim(row.getFocus());
        missing(issues, "focus", "关注标识", focus);
        missing(issues, "customerName", "客户名称", row.getCustomerName());
        missing(issues, "responsible", "客户经理", row.getResponsible());
        missing(issues, "serviceType", "服务类型", row.getServiceType());
        boolean completedFocus = CrmCustomerServiceTaskPlanner.isCompletedFocus(focus);
        if (row.getCompletionTime() == null && !focus.isEmpty()
                && !CrmCustomerServiceTaskPlanner.isPlannedFocus(focus))
        {
            issues.add("无完成时间时，关注标识须选择预计完成项");
        }
        if (row.getCompletionTime() != null && !focus.isEmpty() && !completedFocus)
        {
            issues.add("有完成时间时，关注标识须选择本周新增或历史完成");
        }
        if (!completedFocus)
        {
            java.util.Date expected = row.getExpectedCompletionTime();
            LocalDate expectedDay = expected == null ? null : Instant.ofEpochMilli(expected.getTime()).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
            missing(issues, "expectedCompletionTime", "预计完成时间", expectedDay != null && !expectedDay.isBefore(LocalDate.now(ZoneId.of("Asia/Shanghai"))) ? expected : null);
        }
        if (completedFocus || row.getCompletionTime() != null)
        {
            missing(issues, "completionTime", "完成时间", row.getCompletionTime());
            missing(issues, "contact", "客户对接人", row.getContact());
            missing(issues, "planYear", "计划年份", row.getPlanYear());
            missing(issues, "planSequence", "服务次数", row.getPlanSequence());
            if ("回访".equals(row.getServiceType()))
            {
                if ("本周新增".equals(focus))
                    missing(issues, "visitEmailFeedbackTime", "回访录音上传时间", row.getVisitEmailFeedbackTime());
                missing(issues, "visitContactLevel", "级别", row.getVisitContactLevel());
                missing(issues, "visitContactDepartment", "部门", row.getVisitContactDepartment());
                missing(issues, "visitContactMethod", "接触形式", row.getVisitContactMethod());
                missing(issues, "visitEmailContent", "回访内容", row.getVisitEmailContent());
            }
            else
            {
                missing(issues, "completionMethod", "完成方式", row.getCompletionMethod());
            }
        }
        return result(label("客户服务", row.getCustomerName(), row.getServiceType()), issues);
    }

    private static String validateHandover(CrmProjectHandover row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "serviceManager", "客户经理", row.getServiceManager());
        missing(issues, "customerName", "客户名称", row.getCustomerName());
        missing(issues, "projectNo", "项目编号", row.getProjectNo());
        missing(issues, "projectName", "项目名称", row.getProjectName());
        missing(issues, "projectManager", "项目经理", row.getProjectManager());
        missing(issues, "flowArriveTime", "流程到达时间", row.getFlowArriveTime());
        missing(issues, "flowStatus", "流程状态", row.getFlowStatus());
        if ("是".equals(trim(row.getHasLegacyIssue())))
        {
            missing(issues, "legacyIssueSolution", "遗留问题处理方案", row.getLegacyIssueSolution());
        }
        return result(label("结项转售后", row.getProjectNo(), row.getProjectName()), issues);
    }

    private static String validateMojiadi(CrmMojiadi row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "focusType", "关注标识", row.getFocusType());
        missing(issues, "maintainType", "摸家底维护类型", row.getMaintainType());
        missing(issues, "adjustContent", "调整内容", row.getAdjustContent());
        missing(issues, "serviceManager", "客户经理", row.getServiceManager());
        missing(issues, "beforeCustomerName", "调整前客户名称", row.getBeforeCustomerName());
        missing(issues, "beforeProductName", "调整前产品名称", row.getBeforeProductName());
        return result(label("摸家底", row.getBeforeCustomerName(), row.getBeforeProductName()), issues);
    }

    private static String validateBusinessPromotion(CrmBusinessPromotion row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "publicationName", "发文名称", row.getPublicationName());
        missing(issues, "serviceManager", "客户经理", row.getServiceManager());
        missing(issues, "customerName", "客户名称", row.getCustomerName());
        missing(issues, "productName", "产品名称", row.getProductName());
        missing(issues, "notificationDate", "通知时间", row.getNotificationDate());
        missing(issues, "followStatus", "跟进状态", row.getFollowStatus());
        missing(issues, "isBusinessCustomer", "是否商务客户", row.getIsBusinessCustomer());
        missing(issues, "progress", "进度", row.getProgress());
        if (row.getProgress() != null && row.getProgress().length() > 2000) issues.add("进度超过2000字");
        if ("客服跟进".equals(trim(row.getFollowStatus()))) missing(issues, "expectedSignDate", "预计签署时间", row.getExpectedSignDate());
        if ("已签署合同".equals(trim(row.getFollowStatus())))
        {
            if (!"是".equals(trim(row.getIsContractSigned()))) issues.add("已签署合同时是否签署合同必须为是");
            missing(issues, "contractNo", "合同编号", row.getContractNo());
        }
        return result(businessPromotionLabel(row), issues);
    }

    private static String validateBusinessLead(CrmBusinessLead row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "leadNumber", "线索编号", row.getLeadNumber());
        missing(issues, "customerRelationOwner", "客户关系负责人", row.getCustomerRelationOwner());
        missing(issues, "customerName", "客户名称", row.getCustomerName());
        missing(issues, "customerHasBudget", "客户是否有预算", row.getCustomerHasBudget());
        missing(issues, "ourCompanyIsIntendedVendor", "我司是否是意向厂商", row.getOurCompanyIsIntendedVendor());
        missing(issues, "projectHasHandshake", "工程是否握手", row.getProjectHasHandshake());
        if ("中标未签署合同".equals(trim(row.getFollowUpStatus())))
            missing(issues, "expectedSignDate", "预计签署时间", row.getExpectedSignDate());
        if ("跟进中".equals(trim(row.getFollowUpStatus())) && "投标".equals(trim(row.getCurrentStage())))
            missing(issues, "expectedBidResultDate", "预计投果时间", row.getExpectedBidResultDate());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        if (CrmSigningChangeRules.requiresDecision(row, today)) {
            missing(issues, "needChange", "是否需要变更", row.getNeedChange());
            missing(issues, "generateChange", "是否生成变更", row.getGenerateChange());
            missing(issues, "changeType", "变更类型", CrmSigningChangeRules.changeType(row));
        }
        missing(issues, "currentStage", "当前节点", row.getCurrentStage());
        missing(issues, "statusCategory", "状态分类", row.getStatusCategory());
        if ("是".equals(row.getGroupChatReturned())) missing(issues, "returnDate", "回传日期", row.getReturnDate());
        issues.addAll(businessLeadChangeIssues(row, today, requiredFields));
        if (row.isBidLinked() && !Set.of("中标未签署合同", "中标已签署合同").contains(trim(row.getFollowUpStatus())))
            issues.add("线索存在中标信息时，跟进情况必须为中标未签署合同或中标已签署合同");
        return result(label("线索跟进", row.getLeadNumber(), row.getCustomerName()), issues);
    }

    public static Set<String> businessLeadChangeIssues(CrmBusinessLead row, LocalDate today)
    {
        return businessLeadChangeIssues(row, today, null);
    }

    private static Set<String> businessLeadChangeIssues(CrmBusinessLead row, LocalDate today, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        if (CrmSigningChangeRules.isEligible(row) && Set.of("投标", "投果-中标").contains(java.util.Objects.toString(trim(row.getCurrentStage()), "")))
            missing(issues, "stakeDate", "打桩日期", row.getStakeDate());
        if (row.getChangeType() != null && !Set.of("投标变更", "签合变更").contains(row.getChangeType()))
            issues.add("变更类型只能选择投标变更或签合变更");
        return issues;
    }

    private static String validateBidInfo(CrmBidInfo row, Set<String> requiredFields)
    {
        Issues issues = new Issues(requiredFields);
        missing(issues, "bidTimeType", "中标时间", row.getBidTimeType());
        missing(issues, "bidDate", "中标日期", row.getBidDate());
        missing(issues, "customerName", "客户名称", row.getCustomerName());
        missing(issues, "customerRelationOwner", "客户关系责任人", row.getCustomerRelationOwner());
        missing(issues, "bidAmount", "中标金额", row.getBidAmount());
        return result(label("中标信息", row.getCustomerName(), row.getLeadName()), issues);
    }

    private static void missing(Issues issues, String key, String field, Object value)
    {
        markRequired(issues, key);
        if (value == null || (value instanceof String && isBlank((String) value)))
        {
            issues.add("缺少" + field);
        }
    }

    private static String result(String label, Set<String> issues)
    {
        return issues.isEmpty() ? null : label + "：" + String.join("、", issues);
    }

    private static String label(String module, String first, String second)
    {
        String a = trim(first);
        String b = trim(second);
        String value = !a.isEmpty() && !b.isEmpty() ? a + "/" + b : (!a.isEmpty() ? a : (!b.isEmpty() ? b : "未命名记录"));
        return module + "[" + value + "]";
    }

    private static String businessPromotionLabel(CrmBusinessPromotion row)
    {
        List<String> keys = new ArrayList<>();
        if (!isBlank(row.getPublicationName())) keys.add(trim(row.getPublicationName()));
        if (!isBlank(row.getCustomerName())) keys.add(trim(row.getCustomerName()));
        if (!isBlank(row.getProductName())) keys.add(trim(row.getProductName()));
        return "商务推广[" + (keys.isEmpty() ? "未命名记录" : String.join("/", keys)) + "]";
    }

    private static boolean isBlank(String value)
    {
        return value == null || value.trim().isEmpty();
    }

    private static String trim(String value)
    {
        return value == null ? "" : value.trim();
    }
}
