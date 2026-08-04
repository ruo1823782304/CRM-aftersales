package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 周报提交进度规则。
 */
public final class CrmWeeklySubmissionUtils
{
    private CrmWeeklySubmissionUtils()
    {
    }

    /**
     * 返回提交矩阵中仍有模块未提交的人员，保持矩阵顺序并按姓名去重。
     */
    public static List<String> findIncompleteNames(List<Map<String, Object>> matrix)
    {
        Set<String> names = new LinkedHashSet<>();
        if (matrix == null)
        {
            return new ArrayList<>();
        }

        for (Map<String, Object> row : matrix)
        {
            if (row == null || "已提交".equals(row.get("status")))
            {
                continue;
            }
            Object value = row.get("name");
            String name = value == null ? "" : value.toString().trim();
            if (!name.isEmpty())
            {
                names.add(name);
            }
        }
        return new ArrayList<>(names);
    }
}
