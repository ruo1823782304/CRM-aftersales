package com.ruoyi.system.utils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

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

/** 无测试框架依赖的周提交业务校验测试。 */
public class CrmWeeklyDataValidatorTest
{
    public static void main(String[] args)
    {
        validatesContractRulesAndAcceptsZero();
        validatesConditionalFields();
        validatesBusinessLeadRequiredFieldsOnSubmit();
        validatesBusinessPromotionRequiredFields();
        formatsAtMostTenRows();
    }

    private static void validatesContractRulesAndAcceptsZero()
    {
        CrmContract valid = new CrmContract();
        valid.setCustomerName("客户A");
        valid.setProductMode("维护");
        valid.setCanSign("是");
        valid.setEstimatedAmount(BigDecimal.ZERO);
        valid.setMaintainStart(new Date());
        valid.setMaintainEnd(new Date());
        valid.setFocus("已完成");
        valid.setContractNo("HT-1");
        valid.setActualAmount(BigDecimal.ZERO);
        assertEmpty("contract", valid);

        valid.setFocus("跟进中");
        List<String> errors = CrmWeeklyDataValidator.validate("contract", List.of(valid));
        assertContains(errors, "关注标识必须为已完成");
    }

    private static void validatesConditionalFields()
    {
        CrmInvoice invoice = new CrmInvoice();
        invoice.setCustomerName("客户B");
        invoice.setPaymentType("标准维护");
        invoice.setNeedChange("是");
        assertContains(CrmWeeklyDataValidator.validate("invoice", List.of(invoice)), "预计变更时间");

        CrmPayment payment = new CrmPayment();
        payment.setCustomerName("客户C");
        assertContains(CrmWeeklyDataValidator.validate("payment", List.of(payment)), "款项类型");

        CrmIssue issue = new CrmIssue();
        issue.setIssueNo("ISSUE-1");
        issue.setAnomalySituation("客诉问题");
        issue.setIssueCategory("问题");
        issue.setFollowResponsibility("客服");
        issue.setIssueStatus("客服沟通中");
        issue.setCurrentProgress("处理中");
        assertContains(CrmWeeklyDataValidator.validate("issue", List.of(issue)), "原因");

        CrmPatch patch = new CrmPatch();
        patch.setCustomerName("客户D");
        patch.setUpdated("是");
        assertContains(CrmWeeklyDataValidator.validate("patch", List.of(patch)), "客户更新时间");

        CrmPatch patchWithoutPushInfo = new CrmPatch();
        patchWithoutPushInfo.setCustomerName("客户D");
        patchWithoutPushInfo.setUpdated("否");
        assertEmpty("patch", patchWithoutPushInfo);

        CrmCustomerServiceDone done = new CrmCustomerServiceDone();
        done.setCustomerName("客户E");
        done.setResponsible("李四");
        done.setServiceType("回访");
        done.setCompletionMethod("邮件");
        done.setCompletionTime(new Date());
        done.setContact("王五");
        assertContains(CrmWeeklyDataValidator.validate("customer_service", List.of(done)), "回访邮件反馈时间");

        CrmProjectHandover handover = new CrmProjectHandover();
        handover.setServiceManager("赵六");
        handover.setCustomerName("客户F");
        handover.setProjectNo("P-1");
        handover.setProjectName("项目1");
        handover.setProjectManager("经理");
        handover.setFlowArriveTime(new Date());
        handover.setFlowStatus("已到达");
        handover.setHasLegacyIssue("是");
        assertContains(CrmWeeklyDataValidator.validate("handover", List.of(handover)), "遗留问题处理方案");

        CrmMojiadi mojiadi = new CrmMojiadi();
        mojiadi.setFocusType("本周新增");
        mojiadi.setMaintainType("调整");
        mojiadi.setAdjustContent("调整产品");
        mojiadi.setServiceManager("钱七");
        mojiadi.setBeforeCustomerName("客户G");
        assertContains(CrmWeeklyDataValidator.validate("mojiadi", List.of(mojiadi)), "调整前产品名称");

        CrmBusinessLead lead = new CrmBusinessLead();
        lead.setLeadNumber("L-1");
        lead.setCustomerRelationOwner("钱七");
        lead.setCustomerName("客户H");
        lead.setNeedChange("是");
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "预计变更时间");
    }

    private static void formatsAtMostTenRows()
    {
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < 12; i++) errors.add("错误" + i);
        String message = CrmWeeklyDataValidator.formatMessage(errors);
        if (!message.contains("另2条") || message.contains("错误10"))
        {
            throw new AssertionError("错误消息应只展开前10条，实际为: " + message);
        }
    }

    private static void validatesBusinessLeadRequiredFieldsOnSubmit()
    {
        CrmBusinessLead lead = new CrmBusinessLead();
        lead.setLeadNumber("L-多人负责人");
        List<String> errors = CrmWeeklyDataValidator.validate("business_lead", List.of(lead));
        assertContains(errors, "缺少客户关系负责人");
        assertContains(errors, "缺少客户名称");

        lead.setCustomerRelationOwner("张三、李四");
        lead.setCustomerName("客户A");
        lead.setNeedChange("否");
        assertEmpty("business_lead", lead);

        lead.setNeedChange("是");
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "预计变更时间");
        lead.setExpectedChangeDate(new Date());
        lead.setChangeCount(1);
        lead.setAnomalyReason("计划调整");
        assertEmpty("business_lead", lead);
    }

    private static void validatesBusinessPromotionRequiredFields()
    {
        CrmBusinessPromotion promotion = new CrmBusinessPromotion();
        promotion.setPublicationName("发文A");
        promotion.setCustomerName("客户H");
        promotion.setProductName("产品A");

        List<String> errors = CrmWeeklyDataValidator.validate("business_promotion", List.of(promotion));
        assertContains(errors, "商务推广[发文A/客户H/产品A]");
        assertContains(errors, "客户经理");
        assertContains(errors, "通知时间");
        assertContains(errors, "跟进状态");
        assertContains(errors, "是否商务客户");
        assertContains(errors, "进度");

        promotion.setServiceManager("李四");
        promotion.setNotificationDate(new Date());
        promotion.setFollowStatus("商务跟进");
        promotion.setIsBusinessCustomer("是");
        promotion.setProgress("已联系客户");
        assertEmpty("business_promotion", promotion);

        promotion.setProgress("进".repeat(2001));
        assertContains(CrmWeeklyDataValidator.validate("business_promotion", List.of(promotion)), "进度超过2000字");
    }

    private static void assertEmpty(String moduleType, Object row)
    {
        List<String> errors = CrmWeeklyDataValidator.validate(moduleType, List.of(row));
        if (!errors.isEmpty()) throw new AssertionError("预期通过校验，实际为: " + errors);
    }

    private static void assertContains(List<String> errors, String expected)
    {
        if (errors.stream().noneMatch(error -> error.contains(expected)))
        {
            throw new AssertionError("预期包含“" + expected + "”，实际为: " + errors);
        }
    }
}
