package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 无测试框架依赖的最小规则测试，可直接用 javac/java 运行。
 */
public class CrmWeeklySubmissionUtilsTest
{
    public static void main(String[] args)
    {
        List<Map<String, Object>> matrix = new ArrayList<>();
        matrix.add(row("胡丽欢", "已提交"));
        matrix.add(row("张瑶瑶", "部分提交"));
        matrix.add(row("吴雨涵", "未提交"));
        matrix.add(row("张瑶瑶", "部分提交"));
        matrix.add(row(" ", "未提交"));

        List<String> names = CrmWeeklySubmissionUtils.findIncompleteNames(matrix);
        if (!List.of("张瑶瑶", "吴雨涵").equals(names))
        {
            throw new AssertionError("应只返回部分提交和未提交人员，实际为: " + names);
        }

        if (!CrmWeeklySubmissionUtils.findIncompleteNames(null).isEmpty())
        {
            throw new AssertionError("空矩阵不应返回未提交人员");
        }
    }

    private static Map<String, Object> row(String name, String status)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", name);
        row.put("status", status);
        return row;
    }
}
