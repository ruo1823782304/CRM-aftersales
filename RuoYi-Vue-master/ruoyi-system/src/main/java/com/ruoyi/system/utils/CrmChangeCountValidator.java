package com.ruoyi.system.utils;

/** 开票/回款信息「本次变更次数」规则。 */
public final class CrmChangeCountValidator
{
    private CrmChangeCountValidator()
    {
    }

    /**
     * 未填写时允许保存；填写时必须等于同一笔次已完结记录最大次数 + 1。
     * 没有已完结记录时，首次只能填写 1。
     */
    public static void validate(Integer actual, Integer maxCompleted)
    {
        if (actual == null)
        {
            return;
        }
        int expected = maxCompleted == null ? 1 : maxCompleted + 1;
        if (actual != expected)
        {
            throw new IllegalArgumentException("本次变更次数填写错误，应填" + expected);
        }
    }
}
