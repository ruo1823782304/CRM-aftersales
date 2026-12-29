package com.ruoyi.system.utils;

/** 无测试框架依赖的实名业务豁免规则回归测试。 */
public class CrmNamedDataExemptionTest
{
    public static void main(String[] args)
    {
        assertGranted(CrmNamedDataExemption.MODULE_COMPLETED);
        assertGranted(CrmNamedDataExemption.MODULE_FORECAST);
        assertGranted(CrmNamedDataExemption.MODULE_INVOICE);
        assertGranted(CrmNamedDataExemption.MODULE_PAYMENT);
        assertGranted(CrmNamedDataExemption.MODULE_BUSINESS_LEAD);

        if (!CrmNamedDataExemption.grantsChangeSubmission(
                CrmNamedDataExemption.MODULE_INVOICE, "yanyue", "zhangyaoyao")
            || !CrmNamedDataExemption.grantsChangeSubmission(
                CrmNamedDataExemption.MODULE_PAYMENT, "yanyue", "zhangyaoyao"))
        {
            throw new AssertionError("颜悦应能代张瑶瑶提交开票/回款变更申请");
        }
        if (!CrmNamedDataExemption.grantsTargetSelfApproval(
                CrmNamedDataExemption.MODULE_INVOICE, "zhangyaoyao", "zhangyaoyao")
            || !CrmNamedDataExemption.grantsTargetSelfApproval(
                CrmNamedDataExemption.MODULE_PAYMENT, "zhangyaoyao", "zhangyaoyao"))
        {
            throw new AssertionError("张瑶瑶应能审核本人名下的指定开票/回款变更");
        }

        if (!CrmNamedDataExemption.grants("contract", "yanyue", "zhangyaoyao"))
        {
            throw new AssertionError("合同模块应包含指定代理");
        }
        if (CrmNamedDataExemption.grants(null, "yanyue", "zhangyaoyao"))
        {
            throw new AssertionError("未指定模块时不得启用实名豁免");
        }
        if (CrmNamedDataExemption.grants(CrmNamedDataExemption.MODULE_INVOICE,
                "other", "zhangyaoyao"))
        {
            throw new AssertionError("豁免不得扩散到其它查看人");
        }
        if (CrmNamedDataExemption.grants(CrmNamedDataExemption.MODULE_INVOICE,
                "yanyue", "other"))
        {
            throw new AssertionError("豁免不得扩散到其它目标用户");
        }
        if (CrmNamedDataExemption.grantsChangeSubmission(
                CrmNamedDataExemption.MODULE_COMPLETED, "yanyue", "zhangyaoyao"))
        {
            throw new AssertionError("代提交能力不得扩散到非开票/回款模块");
        }
    }

    private static void assertGranted(String module)
    {
        if (!CrmNamedDataExemption.grants(module, "yanyue", "zhangyaoyao"))
        {
            throw new AssertionError(module + " 模块缺少颜悦→张瑶瑶豁免");
        }
    }
}
