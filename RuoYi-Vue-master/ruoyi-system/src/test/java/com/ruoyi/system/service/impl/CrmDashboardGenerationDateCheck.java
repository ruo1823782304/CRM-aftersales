package com.ruoyi.system.service.impl;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.service.ICrmCompletedService;
import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.TimeZone;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Run via scripts/check-dashboard-batch6.ps1; no database or application startup. */
public class CrmDashboardGenerationDateCheck
{
    public static void main(String[] args) throws Exception
    {
        TimeZone original = TimeZone.getDefault();
        try
        {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            var user = new SysUser();
            user.setUserId(1L);
            user.setUserName("admin");
            var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
            beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(com.ruoyi.system.mapper.SysUserMapper.class.getClassLoader(),
                new Class<?>[]{com.ruoyi.system.mapper.SysUserMapper.class}, (proxy, method, parameters) -> user));
            new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
            var login = new LoginUser();
            login.setUser(user);
            login.setUserId(1L);
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
            var upload = new CrmCompletedUpload();
            upload.setId(1L);
            upload.setCreateTime(java.util.Date.from(java.time.Instant.parse("2001-01-01T23:34:56Z")));
            upload.setUpdateTime(java.util.Date.from(java.time.Instant.parse("2002-02-01T23:34:56Z")));
            var completed = Proxy.newProxyInstance(ICrmCompletedService.class.getClassLoader(), new Class<?>[]{ICrmCompletedService.class},
                (proxy, method, parameters) -> "getLatestUpload".equals(method.getName()) ? upload : List.of());
            var service = new CrmDashboardServiceImpl();
            var field = CrmDashboardServiceImpl.class.getDeclaredField("completedService");
            field.setAccessible(true);
            field.set(service, completed);
            var start = LocalDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0);
            var stats = service.getCompletedStats(null, null, null);
            var generated = LocalDateTime.parse((String) stats.get("generatedAt"), DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            if (generated.isBefore(start) || generated.isAfter(LocalDateTime.now(ZoneId.of("Asia/Shanghai")))) throw new AssertionError(stats);
            if (!"2002-02-02 07:34:56".equals(stats.get("uploadedAt"))) throw new AssertionError(stats);
            if (upload.getUpdateTime().getTime() != java.time.Instant.parse("2002-02-01T23:34:56Z").toEpochMilli()) throw new AssertionError("Source timestamp changed");
            upload.setUpdateTime(null);
            if (!"2001-01-02 07:34:56".equals(service.getCompletedStats(null, null, null).get("uploadedAt"))) throw new AssertionError("Create time fallback");
            upload.setCreateTime(null);
            if (service.getCompletedStats(null, null, null).get("uploadedAt") != null) throw new AssertionError("Invented upload time");
            System.out.println("PASS: actual generation time, Shanghai timezone, original upload precision and fallback");
        }
        finally
        {
            TimeZone.setDefault(original);
            SecurityContextHolder.clearContext();
        }
    }
}
