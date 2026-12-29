package com.ruoyi.system.utils;

import java.util.List;
import java.util.function.Consumer;

/** 数据刷新批处理工具，避免一次 SQL 拼接过多主键。 */
public final class CrmBatchUtils
{
    public static final int DEFAULT_BATCH_SIZE = 1000;

    private CrmBatchUtils()
    {
    }

    public static <T> void forEachBatch(List<T> values, Consumer<List<T>> consumer)
    {
        if (values == null || values.isEmpty())
        {
            return;
        }
        for (int start = 0; start < values.size(); start += DEFAULT_BATCH_SIZE)
        {
            int end = Math.min(start + DEFAULT_BATCH_SIZE, values.size());
            consumer.accept(values.subList(start, end));
        }
    }
}
