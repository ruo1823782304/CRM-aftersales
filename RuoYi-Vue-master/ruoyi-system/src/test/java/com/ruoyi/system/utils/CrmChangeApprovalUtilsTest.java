package com.ruoyi.system.utils;

import com.ruoyi.common.exception.ServiceException;

/** 无测试框架依赖的审批结论校验。 */
public class CrmChangeApprovalUtilsTest
{
    public static void main(String[] args)
    {
        assertEquals("通过", CrmChangeApprovalUtils.requireConclusion(" 通过 "));
        assertEquals("不通过", CrmChangeApprovalUtils.requireConclusion("不通过"));
        assertRejected(null);
        assertRejected("");
        assertRejected("驳回");
    }

    private static void assertRejected(String value)
    {
        try
        {
            CrmChangeApprovalUtils.requireConclusion(value);
            throw new AssertionError("应拒绝非法审批结论: " + value);
        }
        catch (ServiceException expected)
        {
            // expected
        }
    }

    private static void assertEquals(String expected, String actual)
    {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }
}
