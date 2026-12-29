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
        validatesOnlyUrgentContractFocuses();
        validatesContractRulesAndAcceptsZero();
        validatesContractAnnualInvoiceAmount();
        validatesForecastDatesBeforeWeeklySubmission();
        validatesConditionalFields();
        validatesCustomerServiceFocusRequiredFields();
        validatesBusinessLeadRequiredFieldsOnSubmit();
        validatesBusinessPromotionRequiredFields();
        formatsAllRowsOnSeparateLines();
        exposesTheSameWeeklyRequirementsForFormHints();
        System.out.println("Weekly data validation checks passed for all modules.");
    }

    private static void validatesOnlyUrgentContractFocuses()
    {
        CrmContract row = new CrmContract();
        row.setActualAmount(BigDecimal.ONE);
        row.setContractNo("HT-SCOPE");
        row.setAmountChangeDirection("增加");
        for (String focus : new String[]{null, "", "  ", "已完成", "不能签署", "60天内", "90天内", "大于90天", "跟进中", "未知标识"})
        {
            row.setFocus(focus);
            assertEmpty("contract", row);
            if (!CrmWeeklyDataValidator.requiredFields("contract", row).isEmpty())
                throw new AssertionError("Skipped contract focus must have no weekly form hints: " + focus);
        }
        for (String focus : List.of("已超期", "2周", "4周", "6周", " 2周 "))
        {
            row.setFocus(focus);
            List<String> errors = CrmWeeklyDataValidator.validate("contract", List.of(row));
            for (String label : List.of("是否能正常签署", "预计签署时间", "预测维护金额", "本年预计开票金额", "签署金额变更原因", "维护开始时间", "预计结束时间", "关注标识必须为已完成"))
                assertContains(errors, label);
            if (!CrmWeeklyDataValidator.requiredFields("contract", row).containsAll(List.of(
                "canSign", "signDate", "estimatedAmount", "annualInvoiceAmount", "amountChangeReason", "maintainStart", "maintainEnd", "actualAmount")))
                throw new AssertionError("Urgent contract focus must retain weekly form hints: " + focus);
        }
    }

    private static void exposesTheSameWeeklyRequirementsForFormHints()
    {
        CrmIssue issue = new CrmIssue();
        issue.setAnomalySituation("无问题");
        var fields = CrmWeeklyDataValidator.requiredFields("issue", issue);
        if (!fields.containsAll(List.of("anomalySituation", "issueCategory", "followResponsibility", "issueStatus", "currentProgress"))
            || fields.contains("cause")) throw new AssertionError("Issue default weekly fields");
        issue.setAnomalySituation("处理超期"); issue.setCause("已填原因");
        fields = CrmWeeklyDataValidator.requiredFields("issue", issue);
        if (!fields.containsAll(List.of("cause", "followUpPlan"))) throw new AssertionError("Filled fields must retain their weekly star");
        CrmInvoice invoice = new CrmInvoice(); invoice.setNeedChange("是");
        fields = CrmWeeklyDataValidator.requiredFields("invoice", invoice);
        if (!fields.containsAll(List.of("expectedInvoiceTime", "needChange", "expectedChangeTime", "changeReason", "changeCount", "firstInvoiceTime")))
            throw new AssertionError("Invoice conditional weekly requirements");
        invoice.setNeedChange("否");
        if (CrmWeeklyDataValidator.requiredFields("invoice", invoice).contains("changeReason")) throw new AssertionError("Inactive condition must clear star");
        CrmBusinessLead lead = new CrmBusinessLead();
        lead.setFollowUpStatus("跟进中"); lead.setCurrentStage("投标");
        lead.setStakeDate(java.sql.Date.valueOf(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"))));
        if (!CrmWeeklyDataValidator.requiredFields("business_lead", lead).containsAll(List.of("stakeDate", "expectedBidResultDate", "customerRelationOwner")))
            throw new AssertionError("Filled stake date and bidding forecast must keep stars");
        lead.setFollowUpStatus("中标未签署合同");
        fields = CrmWeeklyDataValidator.requiredFields("business_lead", lead);
        if (!fields.contains("expectedSignDate") || fields.contains("expectedBidResultDate")) throw new AssertionError("Award condition must switch forecast stars");
        for (String status : List.of("跟进中", "线索放弃", "中标已签署合同")) {
            lead.setFollowUpStatus(status);
            if (CrmWeeklyDataValidator.requiredFields("business_lead", lead).contains("expectedSignDate"))
                throw new AssertionError(status + ": expected signing date must be optional");
        }
        CrmPatch patch = new CrmPatch(); patch.setPushStatusLabel(CrmPatch.PUSHED); patch.setReceiver("已填接收人"); patch.setReceiverConfirmed("否");
        if (!CrmWeeklyDataValidator.requiredFields("patch", patch).containsAll(List.of("pushStatusLabel", "receiver", "receiverConfirmed")))
            throw new AssertionError("Populated push fields still required");
    }

    private static void validatesContractRulesAndAcceptsZero()
    {
        CrmContract valid = new CrmContract();
        valid.setCustomerName("客户A");
        valid.setProductMode("维护");
        valid.setCanSign("是");
        valid.setSignDate(new Date());
        valid.setEstimatedAmount(BigDecimal.ZERO);
        valid.setMaintainStart(new Date());
        valid.setMaintainEnd(new Date());
        valid.setFocus("已完成");
        valid.setContractNo("HT-1");
        valid.setActualAmount(BigDecimal.ZERO);
        assertEmpty("contract", valid);

        valid.setAmountChangeDirection("增加");
        assertEmpty("contract", valid);
        valid.setAmountChangeDirection("减少");
        assertEmpty("contract", valid);
        valid.setFocus("2周");
        valid.setContractNo(null);
        valid.setAmountChangeDirection("增加");
        assertContains(CrmWeeklyDataValidator.validate("contract", List.of(valid)), "签署金额变更原因");
        valid.setAmountChangeReason("客户增加范围");
        assertEmpty("contract", valid);
        valid.setAmountChangeDirection("减少");
        valid.setAmountChangeReason(" ");
        assertContains(CrmWeeklyDataValidator.validate("contract", List.of(valid)), "签署金额变更原因");
        valid.setAmountChangeReason("客户缩减范围");
        assertEmpty("contract", valid);

        valid.setFocus("4周");
        valid.setContractNo("HT-1");
        List<String> errors = CrmWeeklyDataValidator.validate("contract", List.of(valid));
        assertContains(errors, "关注标识必须为已完成");
    }

    private static void validatesContractAnnualInvoiceAmount()
    {
        CrmContract row = new CrmContract();
        row.setCustomerName("开票金额自检");
        row.setCanSign("是");
        row.setFocus("6周");
        row.setSignDate(new Date());
        row.setEstimatedAmount(BigDecimal.TEN);
        row.setMaintainStart(new Date());
        row.setMaintainEnd(new Date());
        assertEmpty("contract", row);
        row.setActualAmount(new BigDecimal("0.00"));
        assertEmpty("contract", row);
        for (String amount : List.of("100.01", "-1.00"))
        {
            row.setActualAmount(new BigDecimal(amount));
            row.setAnnualInvoiceAmount(null);
            assertContains(CrmWeeklyDataValidator.validate("contract", List.of(row)), "本年预计开票金额");
            row.setAnnualInvoiceAmount(BigDecimal.ZERO);
            assertEmpty("contract", row);
            row.setAnnualInvoiceAmount(new BigDecimal("200.50"));
            assertEmpty("contract", row);
        }
        row.setFocus("已完成");
        row.setContractNo("HT-INVOICE");
        row.setAnnualInvoiceAmount(null);
        assertEmpty("contract", row);
    }

    private static void validatesForecastDatesBeforeWeeklySubmission()
    {
        CrmContract contract = new CrmContract();
        contract.setFocus("2周");
        contract.setCustomerName("客户日期");
        contract.setCanSign("是");
        contract.setEstimatedAmount(BigDecimal.ZERO);
        contract.setMaintainStart(new Date());
        contract.setMaintainEnd(new Date());
        assertContains(CrmWeeklyDataValidator.validate("contract", List.of(contract)), "预计签署时间");
        for (String focus : List.of("已完成", "不能签署", "60天内", "90天内", "大于90天"))
        {
            contract.setFocus(focus);
            if ("已完成".equals(focus))
            {
                contract.setContractNo("HT-DATE");
                contract.setActualAmount(BigDecimal.ZERO);
            }
            else
            {
                contract.setContractNo(null);
                contract.setActualAmount(null);
            }
            assertEmpty("contract", contract);
        }
        contract.setFocus("4周");
        contract.setSignDate(new Date());
        assertEmpty("contract", contract);

        CrmInvoice invoice = new CrmInvoice();
        invoice.setCustomerName("客户日期");
        invoice.setPaymentType("维护");
        invoice.setNeedChange("否");
        assertContains(CrmWeeklyDataValidator.validate("invoice", List.of(invoice)), "预计开票时间");
        invoice.setExpectedInvoiceTime(new Date());
        assertEmpty("invoice", invoice);

        CrmPayment payment = new CrmPayment();
        payment.setCustomerName("客户日期");
        payment.setPaymentType("维护");
        payment.setNeedChange("否");
        assertContains(CrmWeeklyDataValidator.validate("payment", List.of(payment)), "预计回款时间");
        payment.setPaymentDueDate(new Date());
        assertContains(CrmWeeklyDataValidator.validate("payment", List.of(payment)), "预计回款时间");
        payment.setExpectedPaymentTime(new Date());
        assertEmpty("payment", payment);
    }

    private static void validatesConditionalFields()
    {
        CrmInvoice invoice = new CrmInvoice();
        invoice.setCustomerName("客户B");
        invoice.setPaymentType("标准维护");
        invoice.setNeedChange("是");
        invoice.setExpectedInvoiceTime(new Date());
        List<String> invoiceErrors = CrmWeeklyDataValidator.validate("invoice", List.of(invoice));
        assertContains(invoiceErrors, "预计变更时间");
        assertContains(invoiceErrors, "变更原因");
        assertContains(invoiceErrors, "本次变更次数");
        assertContains(invoiceErrors, "第一次应开票时间");
        invoice.setExpectedChangeTime(new Date());
        invoice.setChangeReason("客户计划调整");
        invoice.setChangeCount(1);
        invoice.setFirstInvoiceTime(new Date());
        assertEmpty("invoice", invoice);

        CrmPayment payment = new CrmPayment();
        payment.setCustomerName("客户C");
        assertContains(CrmWeeklyDataValidator.validate("payment", List.of(payment)), "款项类型");

        payment.setPaymentType("项目尾款");
        payment.setNeedChange("是");
        payment.setExpectedPaymentTime(new Date());
        List<String> paymentErrors = CrmWeeklyDataValidator.validate("payment", List.of(payment));
        assertContains(paymentErrors, "预计变更时间");
        assertContains(paymentErrors, "变更原因");
        assertContains(paymentErrors, "本次变更次数");
        assertContains(paymentErrors, "第一次应回款时间");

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
        patch.setPatchVersion("PATCH-1");
        patch.setUpdated("是");
        assertContains(CrmWeeklyDataValidator.validate("patch", List.of(patch)), "客户更新时间");

        CrmPatch patchWithoutPushInfo = new CrmPatch();
        patchWithoutPushInfo.setCustomerName("客户D");
        patchWithoutPushInfo.setPatchVersion("PATCH-2");
        patchWithoutPushInfo.setUpdated("否");
        assertContains(CrmWeeklyDataValidator.validate("patch", List.of(patchWithoutPushInfo)), "推送状态");
        patchWithoutPushInfo.setPushStatusLabel(CrmPatch.NOT_PUSHED);
        assertEmpty("patch", patchWithoutPushInfo);
        patchWithoutPushInfo.setPushStatusLabel(CrmPatch.NO_PUSH);
        assertContains(CrmWeeklyDataValidator.validate("patch", List.of(patchWithoutPushInfo)), "不推送原因");
        patchWithoutPushInfo.setNoPushReason("客户确认无需更新");
        assertEmpty("patch", patchWithoutPushInfo);

        CrmPatch patchWithPushTimeOnly = new CrmPatch();
        patchWithPushTimeOnly.setCustomerName("客户D");
        patchWithPushTimeOnly.setPatchVersion("PATCH-3");
        patchWithPushTimeOnly.setPushStatusLabel(CrmPatch.PUSHED);
        List<String> patchPushErrors = CrmWeeklyDataValidator.validate("patch", List.of(patchWithPushTimeOnly));
        assertContains(patchPushErrors, "缺少接收人");
        assertContains(patchPushErrors, "接收人是否确认");

        CrmPatch patchWithReceiverOnly = new CrmPatch();
        patchWithReceiverOnly.setCustomerName("客户D");
        patchWithReceiverOnly.setPatchVersion("PATCH-4");
        patchWithReceiverOnly.setReceiver("张三");
        assertContains(CrmWeeklyDataValidator.validate("patch", List.of(patchWithReceiverOnly)), "推送状态");

        CrmPatch patchWithUpdateTimeAndNoStatus = new CrmPatch();
        patchWithUpdateTimeAndNoStatus.setCustomerName("客户D");
        patchWithUpdateTimeAndNoStatus.setPatchVersion("PATCH-5");
        patchWithUpdateTimeAndNoStatus.setCustomerUpdateTime(new Date());
        patchWithUpdateTimeAndNoStatus.setUpdated("否");
        assertContains(CrmWeeklyDataValidator.validate("patch", List.of(patchWithUpdateTimeAndNoStatus)), "必须为是");

        CrmPatch validPatch = new CrmPatch();
        validPatch.setCustomerName("客户D");
        validPatch.setPatchVersion("PATCH-6");
        validPatch.setPushStatusLabel(CrmPatch.PUSHED);
        validPatch.setReceiver("张三");
        validPatch.setReceiverConfirmed("否");
        validPatch.setCustomerUpdateTime(new Date());
        validPatch.setUpdated("是");
        assertEmpty("patch", validPatch);

        CrmCustomerServiceDone done = new CrmCustomerServiceDone();
        done.setFocus("本周新增");
        done.setCustomerName("客户E");
        done.setResponsible("李四");
        done.setServiceType("巡检");
        done.setCompletionMethod("远程");
        done.setCompletionTime(new Date());
        done.setContact("王五");
        done.setPlanYear(2026);
        done.setPlanSequence(1);
        assertEmpty("customer_service", done);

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
        lead.setCurrentStage("投标");
        lead.setExpectedCompletionDate(new Date(0));
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "打桩日期");
    }

    private static void validatesCustomerServiceFocusRequiredFields()
    {
        CrmCustomerServiceDone missingFocus = new CrmCustomerServiceDone();
        missingFocus.setCustomerName("客户未选关注标识");
        missingFocus.setResponsible("李四");
        missingFocus.setServiceType("回访");
        assertContains(CrmWeeklyDataValidator.validate("customer_service", List.of(missingFocus)), "关注标识");

        for (String focus : List.of("预计下周完成", "预计本月完成", "预计下月完成", "预计本季完成"))
        {
            CrmCustomerServiceDone planned = new CrmCustomerServiceDone();
            planned.setFocus(focus);
            planned.setCustomerName("客户计划");
            planned.setResponsible("李四");
            planned.setServiceType("回访");
            assertContains(CrmWeeklyDataValidator.validate("customer_service", List.of(planned)), "预计完成时间");
            planned.setExpectedCompletionTime(java.sql.Date.valueOf(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).minusDays(1)));
            assertContains(CrmWeeklyDataValidator.validate("customer_service", List.of(planned)), "预计完成时间");
            planned.setExpectedCompletionTime(new Date());
            assertEmpty("customer_service", planned);
            planned.setCompletionTime(new Date());
            List<String> errors = CrmWeeklyDataValidator.validate("customer_service", List.of(planned));
            assertContains(errors, "关注标识须选择本周新增或历史完成");
            assertContains(errors, "回访内容");
        }

        for (String focus : List.of("本周新增", "历史完成"))
        {
            CrmCustomerServiceDone completed = new CrmCustomerServiceDone();
            completed.setFocus(focus);
            completed.setCustomerName("客户完成");
            completed.setResponsible("李四");
            completed.setServiceType("巡检");
            List<String> errors = CrmWeeklyDataValidator.validate("customer_service", List.of(completed));
            assertContains(errors, "完成方式");
            assertContains(errors, "完成时间");
            assertContains(errors, "客户对接人");
            assertContains(errors, "关注标识须选择预计完成项");
            assertContains(errors, "计划年份");
            assertContains(errors, "服务次数");
            completed.setCompletionMethod("现场");
            completed.setCompletionTime(new Date());
            completed.setContact("王五");
            completed.setPlanYear(2026);
            completed.setPlanSequence(1);
            assertEmpty("customer_service", completed);

            completed.setServiceType("回访");
            completed.setCompletionMethod(null);
            errors = CrmWeeklyDataValidator.validate("customer_service", List.of(completed));
            assertContains(errors, "级别");
            assertContains(errors, "部门");
            assertContains(errors, "接触形式");
            completed.setVisitContactLevel("经理");
            completed.setVisitContactDepartment("信息部");
            completed.setVisitContactMethod("会议");
            completed.setVisitEmailContent("核对服务情况");
            completed.setVisitEmailFeedbackTime(null);
            boolean recordingRequired = "本周新增".equals(focus);
            if (CrmWeeklyDataValidator.requiredFields("customer_service", completed).contains("visitEmailFeedbackTime") != recordingRequired)
                throw new AssertionError("仅本周新增回访需要录音上传时间提示");
            if (recordingRequired)
            {
                assertContains(CrmWeeklyDataValidator.validate("customer_service", List.of(completed)), "回访录音上传时间");
                completed.setVisitEmailFeedbackTime(new Date());
                if (!CrmWeeklyDataValidator.requiredFields("customer_service", completed).contains("visitEmailFeedbackTime"))
                    throw new AssertionError("录音上传时间已填后仍须保留必填提示");
            }
            assertEmpty("customer_service", completed);
        }
    }

    private static void formatsAllRowsOnSeparateLines()
    {
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < 12; i++) errors.add("错误" + i);
        String message = CrmWeeklyDataValidator.formatMessage(errors);
        if (message.lines().count() != 13 || !message.contains("12.错误11") || message.contains("另2条"))
        {
            throw new AssertionError("错误消息应返回全部记录，每条数据独立一行，实际为: " + message);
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
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "缺少客户是否有预算");
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "缺少我司是否是意向厂商");
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "缺少工程是否握手");
        lead.setCustomerHasBudget("是");
        lead.setOurCompanyIsIntendedVendor("否");
        lead.setProjectHasHandshake("是");
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "当前节点");
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "状态分类");
        lead.setCurrentStage("交流");
        lead.setStatusCategory("方案交流");
        assertEmpty("business_lead", lead);
        for (String status : List.of("跟进中", "线索放弃", "中标已签署合同")) {
            lead.setFollowUpStatus(status);
            assertEmpty("business_lead", lead);
        }
        lead.setFollowUpStatus("中标未签署合同");
        assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "预计签署时间");
        lead.setFollowUpStatus(null);

        lead.setNeedChange("是");
        assertEmpty("business_lead", lead);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        for (String stage : List.of("投标", "投果-中标")) {
            lead.setCurrentStage(stage);
            for (int remaining : new int[]{6, 5, 0, -1}) {
                lead.setStakeDate(java.sql.Date.valueOf(today.minusDays(("投标".equals(stage) ? 14 : 42) - remaining)));
                lead.setNeedChange(null);
                lead.setGenerateChange(null);
                errors = CrmWeeklyDataValidator.validate("business_lead", List.of(lead));
                if (remaining <= 5) {
                    assertContains(errors, "是否需要变更");
                    assertContains(errors, "是否生成变更");
                } else {
                    assertEmpty("business_lead", lead);
                }
                lead.setNeedChange("否");
                lead.setGenerateChange("否");
                assertEmpty("business_lead", lead);
            }
        }
        lead.setNeedChange(null);
        lead.setGenerateChange(null);
        for (String status : List.of("放弃", "中标")) {
            lead.setLeadDisposition(status);
            lead.setContractSigned("中标".equals(status) ? "是" : "否");
            assertEmpty("business_lead", lead);
        }
        lead.setLeadDisposition(null);
        lead.setContractSigned(null);
        for (String stage : List.of("立项", "交流", "预算", "报价", "投果-败标")) {
            lead.setCurrentStage(stage);
            assertEmpty("business_lead", lead);
        }
        lead.setBidLinked(true);
        for (String status : List.of("跟进中", "线索放弃")) {
            lead.setFollowUpStatus(status);
            assertContains(CrmWeeklyDataValidator.validate("business_lead", List.of(lead)), "中标信息");
        }
        for (String status : List.of("中标未签署合同", "中标已签署合同")) {
            lead.setFollowUpStatus(status);
            lead.setExpectedSignDate(new Date());
            assertEmpty("business_lead", lead);
        }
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
