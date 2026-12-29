package com.ruoyi.system.service.impl;

import java.lang.reflect.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;
import com.ruoyi.system.utils.CrmWorkdayCalendar;

/** No server/database: own rows, hostile filters, named-account downgrade and weekly isolation. */
public class CrmEmployeeAnalysisTest
{
    private static SysUser actor;
    private static boolean duplicateName;

    public static void main(String[] args) throws Exception
    {
        SysRole role = new SysRole(); role.setRoleKey("staff"); role.setStatus("0"); role.setDataScope("1");
        actor = new SysUser(); actor.setUserId(108L); actor.setUserName("yanyue"); actor.setNickName("本人");
        actor.setDeptId(303L); actor.setStatus("0"); actor.setDelFlag("0"); actor.setRoles(List.of(role));
        SysUserMapper users = proxy(SysUserMapper.class, (p, m, a) -> switch (m.getName()) {
            case "selectUserByUserName", "selectUserById" -> actor;
            case "selectUserIdsByDeptIdAndChildren", "selectActiveUserIdsByRoleKeys", "selectRetainedUserIdsByRoleKeys" -> List.of(108L, 109L);
            case "selectNickNamesByUserIds" -> List.of("本人");
            case "selectAllRetainedUserBriefs" -> List.of(Map.of("userId", 108L, "nickName", "本人"),
                Map.of("userId", 109L, "nickName", duplicateName ? "本人" : "他人"));
            default -> throw new AssertionError(m.getName());
        });
        SysDept dept = new SysDept(); dept.setDeptId(303L); dept.setAncestors("0,100,201");
        var beans = new DefaultListableBeanFactory(); beans.registerSingleton("users", users);
        beans.registerSingleton("departments", proxy(SysDeptMapper.class, (p, m, a) -> dept));
        new SpringUtils().postProcessBeanFactory(beans);
        var login = new LoginUser(108L, 303L, actor, Set.of("*:*:*"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null));
        try
        {
            CrmCompletedServiceImpl completed = new CrmCompletedServiceImpl();
            inject(completed, "userMapper", users);
            CrmCompletedUpload upload = new CrmCompletedUpload(); upload.setId(1L); upload.setStatus("已导入");
            inject(completed, "uploadMapper", proxy(CrmCompletedUploadMapper.class, (p, m, a) -> upload));
            inject(completed, "dataMapper", proxy(CrmCompletedDataMapper.class, (p, m, a) -> List.of(
                row(108L, "本人"), row(109L, "本人"), row(null, "本人"), row(null, "他人"))));
            var visible = completed.getSheetData(999L, "kaipiao");
            check(visible.size() == 2 && visible.stream().noneMatch(r -> Long.valueOf(109L).equals(r.getResponsibleUserId())), "Shared upload must only return own rows");
            duplicateName = true;
            check(completed.getSheetData(999L, "kaipiao").size() == 1, "Ambiguous legacy names must not expose another account's data");
            duplicateName = false;

            CrmForecastServiceImpl forecast = new CrmForecastServiceImpl();
            inject(forecast, "userMapper", users);
            check(call(forecast, "readableForecastUserIds", new Class<?>[]{Long.class, List.class, List.class}, 999L, null, null).equals(List.of(108L)), "Caller ID cannot expand forecast scope");
            check(call(forecast, "readableForecastUserIds", new Class<?>[]{Long.class, List.class, List.class}, 108L, List.of(109L), null).equals(List.of()), "Foreign manager filter must return empty");
            check(call(forecast, "readableForecastUserIds", new Class<?>[]{Long.class, List.class, List.class}, 108L, List.of(108L, 109L), null).equals(List.of(108L)), "Mixed filter must intersect self");

            CrmSignForecastService sign = new CrmSignForecastService(proxy(DataSource.class, (p, m, a) -> null), users, null);
            for (boolean write : List.of(false, true))
                check(call(sign, "scope", new Class<?>[]{boolean.class}, write).equals(List.of(108L)), "Named username must not expand staff sign forecast read/write scope");
            call(sign, "checkOwner", new Class<?>[]{Object.class}, 108L);
            try { call(sign, "checkOwner", new Class<?>[]{Object.class}, 109L); throw new AssertionError("Foreign owner accepted"); }
            catch (InvocationTargetException expected) { check(expected.getCause() instanceof ServiceException, "Owner denied before writing"); }

            CrmWeeklyReportServiceImpl weekly = new CrmWeeklyReportServiceImpl();
            inject(weekly, "sysUserMapper", users);
            inject(weekly, "deptService", proxy(ISysDeptService.class, (p, m, a) -> List.of(dept)));
            inject(weekly, "workdayCalendar", new CrmWorkdayCalendar() {
                @Override public java.time.LocalDate firstWorkdayOfWeek(java.time.LocalDate monday) { return monday; }
            });
            inject(weekly, "updateLogMapper", proxy(CrmWeeklyUpdateLogMapper.class, (p, m, a) -> List.of(log(108L), log(109L))));
            inject(weekly, "trendMapper", proxy(CrmWeeklyTrendMapper.class, (p, m, a) -> {
                check(m.getName().equals("selectPersonalSummary") && a[0].equals(108L), "Global counts must never be queried for staff");
                return List.of(Map.of("moduleType", "contract", "stock", 7L, "added", 2L, "changed", 1L));
            }));
            check(weekly.getMatrix("2026-W40", 200L).size() == 1, "Matrix must only include self even for foreign dept");
            var summary = weekly.getModuleSummary("2026-W40", 200L).get(0);
            check(summary.get("stock").equals(7) && summary.get("increment").equals(3), "Personal counts preserved");
            check(summary.get("submittedCount").equals(1L) && summary.get("totalCount").equals(1), "Foreign submissions excluded");
            check(weekly.getTrend(12).isEmpty(), "Global trend snapshots must not leak");
            actor.setUserId(1L); actor.setUserName("admin"); actor.setRoles(List.of());
            check(call(forecast, "baseReadableForecastUserIds", new Class<?>[]{Long.class}, 1L) == null, "Built-in admin keeps global scope without explicit roles");
            check(call(sign, "scope", new Class<?>[]{boolean.class}, false) == null && call(sign, "scope", new Class<?>[]{boolean.class}, true) == null, "Built-in admin sign forecast scope preserved");
        }
        finally { SecurityContextHolder.clearContext(); }
        System.out.println("Employee analysis passed: own rows, forged filters/IDs, named scope, write ownership and weekly isolation.");
    }

    private static CrmCompletedData row(Long owner, String name)
    {
        var row = new CrmCompletedData(); row.setResponsibleUserId(owner); row.setResponsible(name); row.setSheetType("kaipiao"); row.setDataJson("{\"开票责任人\":\"" + (Long.valueOf(109L).equals(owner) ? "他人" : name) + "\"}"); return row;
    }
    private static CrmWeeklyUpdateLog log(Long owner)
    {
        var log = new CrmWeeklyUpdateLog(); log.setUserId(owner); log.setModuleType("contract"); log.setSubmitted(1); return log;
    }
    private static <T> T proxy(Class<T> type, InvocationHandler handler) { return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler)); }
    private static void inject(Object target, String name, Object value) throws Exception { var field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value); }
    private static Object call(Object target, String name, Class<?>[] types, Object... args) throws Exception { var method = target.getClass().getDeclaredMethod(name, types); method.setAccessible(true); return method.invoke(target, args); }
    private static void check(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
}
