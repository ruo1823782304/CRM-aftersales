package com.ruoyi.system.utils;

/**
 * 无测试框架依赖的最小规则测试，可直接用 javac/java 运行。
 */
public class CrmChangeCountValidatorTest
{
    public static void main(String[] args)
    {
        CrmChangeCountValidator.validate(null, null);
        CrmChangeCountValidator.validate(1, null);
        CrmChangeCountValidator.validate(4, 3);

        assertRejected(2, null, 1);
        assertRejected(3, 3, 4);
    }

    private static void assertRejected(Integer actual, Integer maxCompleted, int expected)
    {
        try
        {
            CrmChangeCountValidator.validate(actual, maxCompleted);
            throw new AssertionError("应拒绝错误的本次变更次数: " + actual);
        }
        catch (IllegalArgumentException e)
        {
            if (e.getMessage() == null || !e.getMessage().contains("应填" + expected))
            {
                throw new AssertionError("错误提示应包含应填" + expected + "，实际为: " + e.getMessage());
            }
        }
    }
}
