package com.ruoyi.system.controller;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.SysConfig;
import com.ruoyi.system.mapper.SysConfigMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ISysConfigService;
import com.ruoyi.system.service.impl.SysConfigServiceImpl;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** 实际配置 Service、缓存和 Controller 的内存回归；不写业务数据库。 */
public class CrmSidebarThemeCheck
{
    private static SysUser actor;
    private static SysConfig stored;
    private static boolean failWrite;
    private static int writes;

    public static void main(String[] args) throws Exception
    {
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class},
            (proxy, method, values) -> actor));
        new SpringUtils().postProcessBeanFactory(beans);
        var mapper = (SysConfigMapper) Proxy.newProxyInstance(SysConfigMapper.class.getClassLoader(), new Class<?>[]{SysConfigMapper.class},
            (proxy, method, values) -> {
                switch (method.getName())
                {
                    case "checkConfigKeyUnique": case "selectConfigById": case "selectConfig": return copy(stored);
                    case "insertConfig": case "updateConfig":
                        if (failWrite) return 0;
                        stored = copy((SysConfig) values[0]); stored.setConfigId(901L); writes++; return 1;
                    default: throw new AssertionError(method.getName());
                }
            });
        var cachedValues = new HashMap<String, Object>();
        var cache = new RedisCache()
        {
            @Override public <T> void setCacheObject(String key, T value) { cachedValues.put(key, value); }
            @SuppressWarnings("unchecked")
            @Override public <T> T getCacheObject(String key) { return (T) cachedValues.get(key); }
        };
        var service = new SysConfigServiceImpl();
        inject(service, "configMapper", mapper); inject(service, "redisCache", cache);
        var controller = new CrmAppearanceController();
        inject(controller, "configService", service); inject(controller, "configMapper", mapper);
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        login("staff");
        check("original".equals(controller.sidebarTheme().get("data")), "未配置时所有用户读原版");
        for (String role : List.of("staff", "sysadmin", "data_entry", "director", "manager", "team_lead"))
        {
            login(role);
            check(Integer.valueOf(403).equals(controller.saveSidebarTheme(Map.of("theme", "blue")).get("code")), role + "写入拒绝");
            var config = new SysConfig(); config.setConfigKey(ISysConfigService.SIDEBAR_THEME_KEY); config.setConfigValue("blue");
            try { service.insertConfig(config); throw new AssertionError("通用配置新增不得绕过权限"); }
            catch (ServiceException expected) { check(Integer.valueOf(403).equals(expected.getCode()), "Service拒绝越权"); }
        }
        check(writes == 0, "拒绝请求未写库");
        login("admin");
        for (String invalid : List.of("", "mint", "BLUE", "#fff"))
            check(!controller.saveSidebarTheme(Map.of("theme", invalid)).isSuccess(), "拒绝未支持配色");
        check(!controller.saveSidebarTheme(Map.of()).isSuccess(), "缺值拒绝");
        for (String theme : List.of("blue", "graphite", "original"))
        {
            login("admin");
            check(controller.saveSidebarTheme(Map.of("theme", theme)).isSuccess(), "admin保存" + theme);
            check(theme.equals(stored.getConfigValue()), "持久化" + theme);
            cachedValues.clear();
            for (String role : List.of("staff", "sysadmin", "manager", "admin"))
            {
                login(role);
                for (int i = 0; i < 2; i++)
                {
                    var response = json.readTree(json.writeValueAsString(controller.sidebarTheme()));
                    check(theme.equals(response.path("data").asText()), "首次和缓存HTTP JSON对所有用户一致");
                }
            }
        }
        login("sysadmin");
        var config = copy(stored); config.setConfigValue("blue");
        try { service.updateConfig(config); throw new AssertionError("通用配置修改不得绕过权限"); }
        catch (ServiceException expected) { check(Integer.valueOf(403).equals(expected.getCode()), "编辑拒绝"); }
        config = copy(stored); config.setConfigKey("other.key");
        try { service.updateConfig(config); throw new AssertionError("不能改名绕过权限"); }
        catch (ServiceException expected) { check(expected.getMessage().contains("不能改名"), "原配置键保护"); }
        try { service.deleteConfigByIds(new Long[]{901L}); throw new AssertionError("通用配置删除不得绕过权限"); }
        catch (ServiceException expected) { check(Integer.valueOf(403).equals(expected.getCode()), "删除拒绝"); }
        login("admin"); failWrite = true;
        check(!controller.saveSidebarTheme(Map.of("theme", "blue")).isSuccess(), "写入0行不冒充成功");
        check("original".equals(controller.sidebarTheme().get("data")), "失败保留原缓存");
        SecurityContextHolder.clearContext();
        System.out.println("PASS: admin-only writes, generic-config bypass protection, three themes, global reads, persisted/cache values, Jackson 3 response and failed saves.");
    }

    private static void login(String role)
    {
        actor = new SysUser(); actor.setUserId("admin".equals(role) ? 1L : 20L); actor.setUserName(role);
        actor.setStatus("0"); actor.setDelFlag("0");
        var entry = new SysRole(); entry.setRoleKey(role); entry.setStatus("0"); actor.setRoles(List.of(entry));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(actor.getUserId(), 201L, actor, Set.of("*:*:*")), null, List.of()));
    }

    private static SysConfig copy(SysConfig source)
    {
        if (source == null) return null;
        var result = new SysConfig(); result.setConfigId(source.getConfigId()); result.setConfigKey(source.getConfigKey());
        result.setConfigName(source.getConfigName()); result.setConfigValue(source.getConfigValue()); result.setConfigType(source.getConfigType());
        return result;
    }

    private static void inject(Object target, String name, Object value) throws Exception
    {
        var field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }

    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }
}
