package com.ruoyi.system.service.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;

/** 无测试框架依赖的周报矩阵人员排序规则测试。 */
public class CrmWeeklyReportServiceImplTest
{
    public static void main(String[] args)
    {
        sortsByRoleGroupAndPinyin();
    }

    private static void sortsByRoleGroupAndPinyin()
    {
        Map<Long, SysDept> depts = new HashMap<>();
        depts.put(200L, dept(200L, 100L, 1));
        depts.put(201L, dept(201L, 100L, 2));
        depts.put(300L, dept(300L, 200L, 1));
        depts.put(301L, dept(301L, 200L, 2));
        depts.put(302L, dept(302L, 200L, 3));

        List<SysUser> users = new ArrayList<>(Arrays.asList(
            user(8L, "周芷若", 300L),
            user(7L, "陈丝琪", 300L),
            user(6L, "二组组长", 301L),
            user(5L, "一组组长", 300L),
            user(4L, "二部经理", 201L),
            user(3L, "一部经理", 200L),
            user(2L, "客服总监", 100L),
            user(1L, "admin", null),
            user(9L, "胡丽欢", 300L),
            user(10L, "尚莹", 301L),
            user(11L, "三组成员", 302L)
        ));

        Map<Long, Integer> ranks = new LinkedHashMap<>();
        ranks.put(1L, 0);
        ranks.put(2L, 1);
        ranks.put(3L, 2);
        ranks.put(4L, 2);
        ranks.put(5L, 3);
        ranks.put(6L, 3);
        ranks.put(7L, 4);
        ranks.put(8L, 4);
        ranks.put(9L, 4);
        ranks.put(10L, 4);
        ranks.put(11L, 4);

        CrmWeeklyReportServiceImpl.sortMatrixUsers(users, ranks, depts);

        List<String> actual = users.stream().map(SysUser::getNickName).collect(Collectors.toList());
        List<String> expected = Arrays.asList(
            "admin", "客服总监", "一部经理", "二部经理", "一组组长", "二组组长",
            "陈丝琪", "胡丽欢", "周芷若", "尚莹", "三组成员"
        );
        if (!expected.equals(actual))
        {
            throw new AssertionError("周报矩阵人员顺序错误：" + actual);
        }
    }

    private static SysUser user(Long id, String name, Long deptId)
    {
        SysUser user = new SysUser();
        user.setUserId(id);
        user.setNickName(name);
        user.setDeptId(deptId);
        return user;
    }

    private static SysDept dept(Long id, Long parentId, int orderNum)
    {
        SysDept dept = new SysDept();
        dept.setDeptId(id);
        dept.setParentId(parentId);
        dept.setOrderNum(orderNum);
        return dept;
    }
}
