package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.domain.CrmBusinessPromotion;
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
    private static final int MAX_MESSAGE_ROWS = 10;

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
            String error = validateRecord(moduleType, record);
            if (error != null)
            {
                errors.add(error);
            }
        }
        return errors;
    }

    public static String formatMessage(List<String> errors)
    {
        if (errors == null || errors.isEmpty())
        {
            return "";
        }
        StringBuilder message = new StringBuilder("本周数据存在")
            .append(errors.size()).append("条错误，无法提交：");
        int visible = Math.min(errors.size(), MAX_MESSAGE_ROWS);
        for (int i = 0; i < visible; i++)
        {
            if (i > 0) message.append("；");
            message.append(i + 1).append(".").append(errors.get(i));
        }
        if (errors.size() > visible)
        {
            message.append("；另").append(errors.size() - visible).append("条");
        }
        return message.toString();
    }

    private static String validateRecord(String moduleType, Object record)
    {
        switch (moduleType)
        {
            case "contract":
                return validateContract((CrmContract) record);
            case "invoice":
                return validateInvoice((CrmInvoice) record);
            case "payment":
                return validatePayment((CrmPayment) record);
            case "issue":
                return validateIssue((CrmIssue) record);
            case "patch":
                return validatePatch((CrmPatch) record);
            case "customer_service":
                return validateCustomerServiceDone((CrmCustomerServiceDone) record);
            case "handover":
                return validateHandover((CrmProjectHandover) record);
            case "mojiadi":
                return validateMojiadi((CrmMojiadi) record);
            case "business_promotion":
                return validateBusinessPromotion((CrmBusinessPromotion) record);
            case "business_lead":
                return validateBusinessLead((CrmBusinessLead) record);
            default:
                return null;
        }
    }

    private static String validateContract(CrmContract row)
    {
        Set<String> issues = new LinkedHashSet<>();
        missing(issues, "是否能正常签署", row.getCanSign());
        missing(issues, "预计维护金额", row.getEstimatedAmount());
        missing(issues, "维护开始时间", row.getMaintainStart());
        missing(issues, "预计结束时间", row.getMaintainEnd());
        if ("已完成".equals(trim(row.getFocus())))
        {
            missing(issues, "实际签署金额", row.getActualAmount());
            missing(issues, "合同编号", row.getContractNo());
        }
        if (!isBlank(row.getContractNo()))
        {
            if (!"已完成".equals(trim(row.getFocus())))
            {
                issues.add("合同编号有值时关注标识必须为已完成");
            }
            missing(issues, "实际签署金额", row.getActualAmount());
        }
        return result(label("新签", row.getCustomerName(), row.getProductMode()), issues);
    }

    private static String validateInvoice(CrmInvoice row)
    {
        Set<String> issues = new LinkedHashSet<>();
        validateChangeFields(issues, row.getPaymentType(), row.getNeedChange(),
            row.getExpectedChangeTime(), row.getChangeReason(), row.getChangeCount(), row.getCumulativeChangeTime());
        return result(label("开票", row.getCustomerName(), row.getPaymentRound()), issues);
    }

    private static String validatePayment(CrmPayment row)
    {
        Set<String> issues = new LinkedHashSet<>();
        validateChangeFields(issues, row.getPaymentType(), row.getNeedChange(),
            row.getExpectedChangeTime(), row.getChangeReason(), row.getChangeCount(), row.getCumulativeChangeTime());
        return result(label("回款", row.getCustomerName(), row.getPaymentRound()), issues);
    }

    private static void validateChangeFields(Set<String> issues, String paymentType, String needChange,
                                             Object expectedChangeTime, String changeReason,
                                             Integer changeCount, String cumulativeChangeTime)
    {
        missing(issues, "款项类型", paymentType);
        missing(issues, "是否需要变更", needChange);
        if ("是".equals(trim(needChange)))
        {
            missing(issues, "预计变更时间", expectedChangeTime);
            missing(issues, "变更原因", changeReason);
            missing(issues, "本次变更次数", changeCount);
            missing(issues, "累计变更时间", cumulativeChangeTime);
        }
    }

    private static String validateIssue(CrmIssue row)
    {
        Set<String> issues = new LinkedHashSet<>();
        missing(issues, "异常情况", row.getAnomalySituation());
        missing(issues, "问题类型", row.getIssueCategory());
        missing(issues, "跟进责任", row.getFollowResponsibility());
        missing(issues, "问题状态", row.getIssueStatus());
        missing(issues, "目前进度", row.getCurrentProgress());
        if (!isBlank(row.getAnomalySituation()) && !"无问题".equals(trim(row.getAnomalySituation())))
        {
            missing(issues, "原因", row.getCause());
            missing(issues, "后续计划", row.getFollowUpPlan());
        }
        return result(label("问题", row.getIssueNo(), row.getCustomerName()), issues);
    }

    private static String validatePatch(CrmPatch row)
    {
        Set<String> issues = new LinkedHashSet<>();
        if ("是".equals(trim(row.getUpdated())))
        {
            missing(issues, "客户更新时间", row.getCustomerUpdateTime());
        }
        if (row.getCustomerUpdateTime() != null && !"是".equals(trim(row.getUpdated())))
        {
            issues.add("填写客户更新时间时是否已更新必须为是");
        }
        return result(label("补丁", row.getCustomerName(), row.getPatchVersion()), issues);
    }

    private static String validateCustomerServiceDone(CrmCustomerServiceDone row)
    {
        Set<String> issues = new LinkedHashSet<>();
        missing(issues, "客户名称", row.getCustomerName());
        missing(issues, "客户经理", row.getResponsible());
        missing(issues, "服务类型", row.getServiceType());
        missing(issues, "完成方式", row.getCompletionMethod());
        missing(issues, "完成时间", row.getCompletionTime());
        missing(issues, "客户对接人", row.getContact());
        if ("回访".equals(trim(row.getServiceType())))
        {
            missing(issues, "回访邮件反馈时间", row.getVisitEmailFeedbackTime());
        }
        return result(label("客户服务", row.getCustomerName(), row.getServiceType()), issues);
    }

    private static String validateHandover(CrmProjectHandover row)
    {
        Set<String> issues = new LinkedHashSet<>();
        missing(issues, "客户经理", row.getServiceManager());
        missing(issues, "客户名称", row.getCustomerName());
        missing(issues, "项目编号", row.getProjectNo());
        missing(issues, "项目名称", row.getProjectName());
        missing(issues, "项目经理", row.getProjectManager());
        missing(issues, "流程到达时间", row.getFlowArriveTime());
        missing(issues, "流程状态", row.getFlowStatus());
        if ("是".equals(trim(row.getHasLegacyIssue())))
        {
            missing(issues, "遗留问题处理方案", row.getLegacyIssueSolution());
        }
        return result(label("结项转售后", row.getProjectNo(), row.getProjectName()), issues);
    }

    private static String validateMojiadi(CrmMojiadi row)
    {
        Set<String> issues = new LinkedHashSet<>();
        missing(issues, "关注标识", row.getFocusType());
        missing(issues, "摸家底维护类型", row.getMaintainType());
        missing(issues, "调整内容", row.getAdjustContent());
        missing(issues, "客户经理", row.getServiceManager());
        missing(issues, "调整前客户名称", row.getBeforeCustomerName());
        missing(issues, "调整前产品名称", row.getBeforeProductName());
        return result(label("摸家底", row.getBeforeCustomerName(), row.getBeforeProductName()), issues);
    }

    private static String validateBusinessPromotion(CrmBusinessPromotion row)
    {
        Set<String> issues = new LinkedHashSet<>();
        missing(issues, "发文名称", row.getPublicationName());
        missing(issues, "客户经理", row.getServiceManager());
        missing(issues, "客户名称", row.getCustomerName());
        missing(issues, "产品名称", row.getProductName());
        missing(issues, "通知时间", row.getNotificationDate());
        missing(issues, "跟进状态", row.getFollowStatus());
        missing(issues, "是否商务客户", row.getIsBusinessCustomer());
        missing(issues, "进度", row.getProgress());
        if (row.getProgress() != null && row.getProgress().length() > 2000) issues.add("进度超过2000字");
        return result(businessPromotionLabel(row), issues);
    }

    private static String validateBusinessLead(CrmBusinessLead row)
    {
        Set<String> issues = new LinkedHashSet<>();
        missing(issues, "线索编号", row.getLeadNumber());
        missing(issues, "客户关系负责人", row.getCustomerRelationOwner());
        missing(issues, "客户名称", row.getCustomerName());
        if ("是".equals(trim(row.getNeedChange())))
        {
            missing(issues, "预计变更时间", row.getExpectedChangeDate());
            missing(issues, "变更次数", row.getChangeCount());
            missing(issues, "异常原因", row.getAnomalyReason());
        }
        return result(label("线索跟进", row.getLeadNumber(), row.getCustomerName()), issues);
    }

    private static void missing(Set<String> issues, String field, Object value)
    {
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
