package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.util.Date;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmBusinessPromotion;

/** 无测试框架依赖的商务推广字段规则测试。 */
public class CrmBusinessPromotionServiceImplTest
{
    public static void main(String[] args)
    {
        acceptsBusinessKeyOnlyDraft();
        rejectsDraftWithoutBusinessKey();
        rejectsInvalidEnumAndAmount();
    }

    private static void acceptsBusinessKeyOnlyDraft()
    {
        CrmBusinessPromotionServiceImpl service = new CrmBusinessPromotionServiceImpl();
        CrmBusinessPromotion row = new CrmBusinessPromotion();
        row.setPublicationName("发文A");
        row.setCustomerName("客户A");
        row.setProductName("产品A");
        service.validateDraft(row);
    }

    private static void rejectsDraftWithoutBusinessKey()
    {
        CrmBusinessPromotionServiceImpl service = new CrmBusinessPromotionServiceImpl();
        CrmBusinessPromotion row = new CrmBusinessPromotion();
        row.setPublicationName("发文A");
        row.setCustomerName("客户A");
        expectFailure(() -> service.validateDraft(row), "产品名称");
    }

    private static void rejectsInvalidEnumAndAmount()
    {
        CrmBusinessPromotionServiceImpl service = new CrmBusinessPromotionServiceImpl();
        CrmBusinessPromotion invalidStatus = validRow();
        invalidStatus.setFollowStatus("未知状态");
        expectFailure(() -> service.validateDraft(invalidStatus), "跟进状态");

        CrmBusinessPromotion negativeAmount = validRow();
        negativeAmount.setQuotation(new BigDecimal("-0.01"));
        expectFailure(() -> service.validateDraft(negativeAmount), "不能小于0");

        CrmBusinessPromotion preciseAmount = validRow();
        preciseAmount.setDealPrice(new BigDecimal("1.001"));
        expectFailure(() -> service.validateDraft(preciseAmount), "两位小数");
    }

    private static CrmBusinessPromotion validRow()
    {
        CrmBusinessPromotion row = new CrmBusinessPromotion();
        row.setPublicationName("发文A");
        row.setServiceManager("李四");
        row.setCustomerName("客户A");
        row.setProductName("产品A");
        row.setNotificationDate(new Date());
        row.setFollowStatus("商务跟进");
        row.setIsBusinessCustomer("是");
        row.setProgress("已联系客户");
        return row;
    }

    private static void expectFailure(Runnable action, String expected)
    {
        try
        {
            action.run();
            throw new AssertionError("预期校验失败：" + expected);
        }
        catch (ServiceException e)
        {
            if (e.getMessage() == null || !e.getMessage().contains(expected))
            {
                throw new AssertionError("预期包含“" + expected + "”，实际为：" + e.getMessage());
            }
        }
    }
}
