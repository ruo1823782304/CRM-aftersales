package com.ruoyi.system.utils;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ruoyi.system.domain.CrmBusinessLead;

/** 无 Spring 环境下验证线索两类多人负责人的权限归属合并。 */
public class CrmBusinessLeadPermissionUtilsTest
{
    public static void main(String[] args)
    {
        CrmBusinessLead row = new CrmBusinessLead();
        row.setCustomerRelationOwner("张三、李四");
        row.setBusinessOwner("王五；李四");
        row.setResponsibleUserIds("99");

        List<Map<String, Object>> users = Arrays.asList(
            user(11L, "张三"), user(12L, "李四"), user(13L, "王五"));
        Set<Long> owners = CrmBusinessLeadPermissionUtils.resolveOwnerUserIds(row, users);
        assertEquals(Set.of(11L, 12L, 13L), owners, "双负责人字段合并");
        if (owners.contains(99L)) throw new AssertionError("姓名已解析时不得保留过期责任ID");
    }

    private static Map<String, Object> user(Long userId, String nickName)
    {
        Map<String, Object> user = new HashMap<>();
        user.put("userId", userId);
        user.put("nickName", nickName);
        return user;
    }

    private static void assertEquals(Object expected, Object actual, String label)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(label + "预期=" + expected + "，实际=" + actual);
    }
}
