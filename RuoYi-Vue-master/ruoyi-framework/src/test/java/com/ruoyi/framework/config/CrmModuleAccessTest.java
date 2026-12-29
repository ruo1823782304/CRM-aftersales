package com.ruoyi.framework.config;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;
import com.ruoyi.common.annotation.RepeatSubmit;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.framework.interceptor.RepeatSubmitInterceptor;
import com.ruoyi.framework.web.service.PermissionService;
import com.ruoyi.system.mapper.SysUserMapper;

/** Run main without Spring Boot, Redis, or a database. Even stale wildcard permissions must not bypass role gates. */
public class CrmModuleAccessTest
{
    private static SysUser actor;

    public static void main(String[] args) throws Exception
    {
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("users", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(),
            new Class<?>[]{SysUserMapper.class}, (proxy, method, values) -> actor));
        new SpringUtils().postProcessBeanFactory(beans);
        var config = new ResourcesConfig();
        var repeat = ResourcesConfig.class.getDeclaredField("repeatSubmitInterceptor");
        repeat.setAccessible(true);
        repeat.set(config, new RepeatSubmitInterceptor()
        {
            @Override public boolean isRepeatSubmit(HttpServletRequest request, RepeatSubmit annotation) { return false; }
        });
        class Registry extends InterceptorRegistry { List<Object> entries() { return getInterceptors(); } }
        var registry = new Registry();
        config.addInterceptors(registry);
        var guard = (MappedInterceptor) registry.entries().get(0);
        var permissions = new PermissionService();
        try
        {
            for (String role : List.of("admin", "sysadmin", "director", "manager", "team_lead", "data_entry", "staff", "unknown"))
            {
                login(role, "0");
                boolean leader = !Set.of("staff", "unknown").contains(role);
                for (String path : List.of("/crm/forecast", "/crm/forecast/status", "/crm/forecast/export",
                    "/crm/completed/importTemplate", "/crm/completed/export", "/crm/completedAnalysis/overview", "/crm/completedAnalysis/export",
                    "/crm/customer/list", "/crm/weekly/subordinates",
                    "/crm/dispatch/list", "/crm/dispatch/export", "/crm/dispatch/analysis", "/crm/dispatch/plan",
                    "/crm/dispatch/importContract", "/crm/dispatch/importService", "/crm/dispatch/generate",
                    "/crm/dispatch/dispatch", "/crm/dispatch/importTemplate/contract", "/crm/businessPromotionTask/list",
                    "/crm/patchTask", "/crm/patchTask/list", "/crm/patchTask/dispatch", "/crm/patchTask/details/1",
                    "/crm/agent/sessions/123/events", "/crm/departmentReport/departments", "/crm/departmentReport/generate"))
                {
                    var request = request(path);
                    check(guard.matches(request), "Missing protected endpoint: " + path);
                    try { check(guard.preHandle(request, null, new Object()) && leader, "Unexpected access: " + role + path); }
                    catch (AccessDeniedException expected) { check(!leader, "Leader denied: " + role + path); }
                }
                for (String path : List.of("/crm/forecast/sheetData", "/crm/forecast/months", "/crm/forecast/filterOptions",
                    "/crm/forecast/analysis/overview", "/crm/forecast/analysis/summary/detail", "/crm/forecast/analysis/diff/detail",
                    "/crm/completed/latest", "/crm/completed/uploads", "/crm/completed/sheetData", "/crm/completed/sheetColumns/kaipiao",
                    "/crm/completedAnalysis/pivotData/kaipiao", "/crm/completedAnalysis/pivotFields/kaipiao", "/crm/completedAnalysis/pivotConfig/kaipiao",
                    "/crm/weekly/matrix", "/crm/weekly/moduleSummary", "/crm/weekly/trend",
                    "/crm/signForecast/list", "/crm/signForecast/options", "/crm/signForecast/importTemplate", "/crm/signForecast/export", "/crm/signForecast/check/export"))
                    check(guard.matches(request(path)) && guard.preHandle(request(path), null, new Object()), "Employee read denied: " + role + path);
                for (String[] endpoint : List.of(new String[]{"/crm/signForecast", "POST"}, new String[]{"/crm/signForecast/importData", "POST"},
                    new String[]{"/crm/signForecast/check", "POST"}, new String[]{"/crm/signForecast/123", "PUT"}))
                    check(guard.preHandle(request(endpoint[0], endpoint[1]), null, new Object()), "Own forecast operation denied: " + role);
                for (String[] endpoint : List.of(new String[]{"/crm/completed/importData", "POST"}, new String[]{"/crm/completed/importHistory", "POST"},
                    new String[]{"/crm/completed/consolidate", "POST"}, new String[]{"/crm/completed/sync", "POST"},
                    new String[]{"/crm/completedAnalysis/pivotConfig/kaipiao", "PUT"}, new String[]{"/crm/forecast/pivotConfig/xinqian", "PUT"},
                    new String[]{"/crm/forecast/importData", "POST"}, new String[]{"/crm/forecast/status", "PUT"}, new String[]{"/crm/forecast/row", "PUT"},
                    new String[]{"/crm/forecast/syncCompleted", "POST"}, new String[]{"/crm/forecast/consolidate", "POST"},
                    new String[]{"/crm/forecast/123", "DELETE"}, new String[]{"/crm/signForecast/123", "DELETE"}, new String[]{"/crm/signForecast/settings", "PUT"}))
                {
                    try { check(guard.preHandle(request(endpoint[0], endpoint[1]), null, new Object()) && leader, "Unexpected write: " + role + endpoint[0]); }
                    catch (AccessDeniedException expected) { check(!leader, "Leader write denied: " + role); }
                }
                check(permissions.hasAnyRoles("admin,data_entry") == Set.of("admin", "data_entry").contains(role), "Todo role gate: " + role);
                for (String path : List.of("/crm/dispatch/myTasks", "/crm/dispatch/ledger", "/crm/dispatch/exportTask",
                    "/crm/dispatch/process", "/crm/dispatch/years", "/crm/dispatch/overdueAlert", "/crm/dispatch/overdueAlert/snooze"))
                    check(!guard.matches(request(path)), "Employee task endpoint restricted: " + role + path);
            }
            login("team_lead", "1");
            try { guard.preHandle(request("/crm/forecast/status", "PUT"), null, new Object()); throw new AssertionError("Disabled role accepted"); }
            catch (AccessDeniedException expected) { /* Disabled roles resolve to staff. */ }
            for (String path : List.of("/crm/weekly/currentWeek", "/crm/weekly/submitStatus", "/crm/weekly/submit",
                "/crm/customer/names", "/crm/customerService/list", "/crm/contract/list", "/crm/dashboard/summary"))
                check(!guard.matches(request(path)), "Shared/business endpoint accidentally restricted: " + path);
        }
        finally { SecurityContextHolder.clearContext(); }
        System.out.println("Module access passed: all roles, disabled roles, stale wildcard denial, protected endpoints, and shared endpoint exceptions.");
    }

    private static void login(String key, String status)
    {
        var role = new SysRole(); role.setRoleKey(key); role.setStatus(status);
        actor = new SysUser(); actor.setUserId("admin".equals(key) ? 1L : 100L); actor.setUserName(key);
        actor.setStatus("0"); actor.setDelFlag("0"); actor.setRoles(List.of(role));
        var login = new LoginUser(actor.getUserId(), 201L, actor, Set.of("*:*:*"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null));
    }

    private static HttpServletRequest request(String path)
    {
        return request(path, "GET");
    }

    private static HttpServletRequest request(String path, String verb)
    {
        var attributes = new HashMap<String, Object>();
        attributes.put(ServletRequestPathUtils.PATH_ATTRIBUTE, org.springframework.http.server.RequestPath.parse(path, ""));
        var request = (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
            new Class<?>[]{HttpServletRequest.class}, (proxy, method, values) -> switch (method.getName())
            {
                case "getRequestURI", "getServletPath" -> path;
                case "getContextPath" -> "";
                case "getMethod" -> verb;
                case "getAttribute" -> attributes.get(values[0]);
                case "setAttribute" -> { attributes.put((String) values[0], values[1]); yield null; }
                default -> null;
            });
        return request;
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
