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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import com.ruoyi.system.service.ISysUserService;

/** 无测试框架依赖的周报矩阵人员排序规则测试。 */
public class CrmWeeklyReportServiceImplTest
{
    public static void main(String[] args)
    {
        sortsByRoleGroupAndPinyin();
        excludesDisabledUsersFromMonitoring();
        monitorsAllDepartmentsForAdminOnly();
        tracksProjectForecastSubmission();
    }

    private static void monitorsAllDepartmentsForAdminOnly()
    {
        SysUser admin = user(1L, "admin", 900L);
        SysUser manager = user(20L, "经理", 200L);
        SysUser member = user(21L, "组员", 201L);
        SysUser other = user(30L, "其他部门", 300L);
        SysUser disabled = user(22L, "停用人员", 201L);
        List<SysUser> users = Arrays.asList(admin, manager, member, other, disabled);
        users.forEach(user -> user.setStatus("0"));
        disabled.setStatus("1");
        SysDept child = dept(201L, 200L, 1);
        child.setAncestors("0,200");
        List<com.ruoyi.system.domain.CrmWeeklyUpdateLog> logs = new ArrayList<>();
        for (SysUser submitter : Arrays.asList(member, other, disabled))
        {
            com.ruoyi.system.domain.CrmWeeklyUpdateLog log = new com.ruoyi.system.domain.CrmWeeklyUpdateLog();
            log.setUserId(submitter.getUserId());
            log.setModuleType("contract");
            log.setSubmitted(1);
            logs.add(log);
        }
        CrmWeeklyReportServiceImpl service = new CrmWeeklyReportServiceImpl();
        inject(service, "userService", fake(ISysUserService.class, users));
        inject(service, "deptService", fake(com.ruoyi.system.service.ISysDeptService.class, List.of(child)));
        inject(service, "sysUserMapper", fake(com.ruoyi.system.mapper.SysUserMapper.class, List.of()));
        inject(service, "updateLogMapper", fake(com.ruoyi.system.mapper.CrmWeeklyUpdateLogMapper.class, logs));
        inject(service, "trendMapper", fake(com.ruoyi.system.mapper.CrmWeeklyTrendMapper.class, List.of()));
        inject(service, "bidInfoMapper", fake(com.ruoyi.system.mapper.CrmBidInfoMapper.class, List.of()));
        inject(service, "workdayCalendar", new com.ruoyi.system.utils.CrmWorkdayCalendar()
        {
            @Override
            public java.time.LocalDate firstWorkdayOfWeek(java.time.LocalDate monday) { return monday; }
        });
        SecurityContext original = SecurityContextHolder.getContext();
        try
        {
            for (SysUser viewer : Arrays.asList(admin, manager, member))
            {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                com.ruoyi.common.core.domain.model.LoginUser login = new com.ruoyi.common.core.domain.model.LoginUser(
                    viewer.getUserId(), viewer.getDeptId(), viewer, java.util.Set.of());
                context.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(login, null, List.of()));
                SecurityContextHolder.setContext(context);
                List<String> expected = viewer == admin ? List.of("admin", "经理", "组员", "其他部门")
                    : viewer == manager ? List.of("经理", "组员") : List.of("组员");
                List<String> actual = service.getMatrix("2026-W45", viewer.getDeptId()).stream()
                    .map(row -> (String) row.get("name")).collect(Collectors.toList());
                if (actual.size() != expected.size() || !actual.containsAll(expected))
                    throw new AssertionError(viewer.getNickName() + " 周报人员范围错误：" + actual);
                Map<String, Object> summary = service.getModuleSummary("2026-W45", viewer.getDeptId()).get(0);
                if (!Integer.valueOf(expected.size()).equals(summary.get("totalCount"))
                    || !Long.valueOf(viewer == admin ? 2 : 1).equals(summary.get("submittedCount")))
                    throw new AssertionError("矩阵与提交人数必须保持同一范围：" + summary);
            }
        }
        finally { SecurityContextHolder.setContext(original); }
    }

    private static <T> T fake(Class<T> type, List<?> rows)
    {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
            (proxy, method, args) -> method.getReturnType() == int.class ? 0 : rows));
    }

    private static void inject(Object target, String name, Object value)
    {
        try
        {
            java.lang.reflect.Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        }
        catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void excludesDisabledUsersFromMonitoring()
    {
        SysUser active = user(7L, "陈丝琪", 300L);
        active.setStatus("0");
        SysUser disabled = user(12L, "翟婧媖", 304L);
        disabled.setStatus("1");

        List<SysUser> monitored = CrmWeeklyReportServiceImpl.filterMonitoredUsers(
            Arrays.asList(active, disabled));
        List<Long> ids = monitored.stream().map(SysUser::getUserId).collect(Collectors.toList());
        if (!Arrays.asList(7L).equals(ids))
        {
            throw new AssertionError("停用账号不应进入周报监控：" + ids);
        }
    }

    private static void tracksProjectForecastSubmission()
    {
        try
        {
            java.lang.reflect.Field field = CrmWeeklyReportServiceImpl.class.getDeclaredField("MODULE_TYPES");
            field.setAccessible(true);
            List<String> modules = Arrays.asList((String[]) field.get(null));
            if (!modules.contains("project_forecast"))
            {
                throw new AssertionError("周报提交矩阵缺少线索动作预测模块");
            }
        }
        catch (ReflectiveOperationException e)
        {
            throw new AssertionError("无法检查周报模块配置", e);
        }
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
