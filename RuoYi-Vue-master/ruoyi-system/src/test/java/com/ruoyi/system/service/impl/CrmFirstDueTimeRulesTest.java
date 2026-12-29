package com.ruoyi.system.service.impl;

import java.util.Date;

/** 开票、回款第一次应到期时间自动计算规则回归测试。 */
public class CrmFirstDueTimeRulesTest
{
    public static void main(String[] args)
    {
        Date dueTime = new Date(1_000L);
        Date firstChangeTime = new Date(2_000L);

        assertSame(dueTime, CrmInvoiceServiceImpl.resolveFirstInvoiceTime(null, dueTime, firstChangeTime));
        assertSame(dueTime, CrmInvoiceServiceImpl.resolveFirstInvoiceTime(0, dueTime, firstChangeTime));
        assertSame(dueTime, CrmInvoiceServiceImpl.resolveFirstInvoiceTime(1, dueTime, firstChangeTime));
        assertSame(firstChangeTime, CrmInvoiceServiceImpl.resolveFirstInvoiceTime(2, dueTime, firstChangeTime));
        assertSame(null, CrmInvoiceServiceImpl.resolveFirstInvoiceTime(2, dueTime, null));

        assertSame(dueTime, CrmPaymentServiceImpl.resolveFirstPaymentTime(null, dueTime, firstChangeTime));
        assertSame(dueTime, CrmPaymentServiceImpl.resolveFirstPaymentTime(0, dueTime, firstChangeTime));
        assertSame(dueTime, CrmPaymentServiceImpl.resolveFirstPaymentTime(1, dueTime, firstChangeTime));
        assertSame(firstChangeTime, CrmPaymentServiceImpl.resolveFirstPaymentTime(2, dueTime, firstChangeTime));
        assertSame(null, CrmPaymentServiceImpl.resolveFirstPaymentTime(2, dueTime, null));
    }

    private static void assertSame(Object expected, Object actual)
    {
        if (expected != actual)
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
