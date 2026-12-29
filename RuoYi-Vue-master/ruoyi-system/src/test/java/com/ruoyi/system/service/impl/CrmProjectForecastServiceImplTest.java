package com.ruoyi.system.service.impl;

import java.util.Date;
import java.util.List;
import java.lang.reflect.Proxy;
import com.ruoyi.system.domain.CrmProjectForecast;
import com.ruoyi.system.mapper.CrmProjectForecastMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;

/** 项目预测完成情况与实际完成日期联动规则测试。 */
public class CrmProjectForecastServiceImplTest
{
    private static final CrmProjectForecastServiceImpl SERVICE = new CrmProjectForecastServiceImpl();

    public static void main(String[] args) throws Exception
    {
        completedRequiresActualDate();
        actualDateRequiresCompleted();
        validStatusDatePairs();
        deleteRequiresLeaderRole();
        mixedScopeDeleteIsRejected();
    }

    private static void completedRequiresActualDate()
    {
        assertRuleFailure("已完成", null, "实际完成日期必填");
    }

    private static void actualDateRequiresCompleted()
    {
        assertRuleFailure("待完成", new Date(), "完成情况必须为已完成");
    }

    private static void validStatusDatePairs()
    {
        SERVICE.validateProgress("已完成", new Date(), "");
        SERVICE.validateProgress("待完成", null, "");
        SERVICE.validateProgress("不可完成", null, "");
        SERVICE.validateProgress("逾期", null, "");
    }

    private static void deleteRequiresLeaderRole()
    {
        SysUser user = new SysUser(20L);
        SysRole role = new SysRole();
        role.setStatus("0");
        user.setRoles(List.of(role));
        for (String key : List.of("team_lead", "manager", "director", "sysadmin", "admin"))
        {
            role.setRoleKey(key);
            assertTrue(CrmProjectForecastServiceImpl.canDelete(user), key + "应可删除授权范围内的记录");
        }
        role.setRoleKey("staff");
        assertTrue(!CrmProjectForecastServiceImpl.canDelete(user), "普通员工不得删除");
        role.setRoleKey("team_lead");
        role.setStatus("1");
        assertTrue(!CrmProjectForecastServiceImpl.canDelete(user), "停用角色不得删除");
    }

    private static void mixedScopeDeleteIsRejected() throws Exception
    {
        SysUser viewer = new SysUser(42L);
        viewer.setUserName("teamlead-test");
        viewer.setStatus("0");
        viewer.setDelFlag("0");
        viewer.setDeptId(200L);
        SysRole role = new SysRole();
        role.setRoleKey("team_lead");
        role.setStatus("0");
        viewer.setRoles(List.of(role));
        CrmProjectForecast own = new CrmProjectForecast();
        own.setCustomerManagerUserId(42L);
        CrmProjectForecast outside = new CrmProjectForecast();
        outside.setCustomerManagerUserId(43L);
        var service = new CrmProjectForecastServiceImpl();
        var userMapper = CrmProjectForecastServiceImpl.class.getDeclaredField("userMapper");
        userMapper.setAccessible(true);
        SysUserMapper users = (SysUserMapper)Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class},
            (proxy, method, args) -> "selectUserById".equals(method.getName()) ? viewer : List.of(42L));
        userMapper.set(service, users);
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("users", users);
        beans.registerSingleton("departments", Proxy.newProxyInstance(com.ruoyi.system.mapper.SysDeptMapper.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.SysDeptMapper.class}, (p,m,a) -> {
                var dept = new com.ruoyi.common.core.domain.entity.SysDept(); dept.setDeptId(200L); dept.setAncestors("0,100"); return dept;
            }));
        new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
        var mapper = CrmProjectForecastServiceImpl.class.getDeclaredField("mapper");
        mapper.setAccessible(true);
        mapper.set(service, Proxy.newProxyInstance(CrmProjectForecastMapper.class.getClassLoader(), new Class<?>[]{CrmProjectForecastMapper.class},
            (proxy, method, args) -> {
                if ("selectByIds".equals(method.getName())) return List.of(own, outside);
                throw new AssertionError("越权时不得调用删除");
            }));
        try
        {
            service.deleteByIds(42L, new Long[]{1L, 2L});
            throw new AssertionError("批量请求包含越权记录应整体拒绝");
        }
        catch (ServiceException e)
        {
            assertTrue(e.getMessage().contains("无权删除"), "返回越权删除错误");
        }
    }

    private static void assertTrue(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private static void assertRuleFailure(String status, Date actualDate, String expected)
    {
        try
        {
            SERVICE.validateProgress(status, actualDate, "");
            throw new AssertionError("预期校验失败：" + expected);
        }
        catch (ServiceException e)
        {
            if (e.getMessage() == null || !e.getMessage().contains(expected))
                throw new AssertionError("预期包含“" + expected + "”，实际为：" + e.getMessage());
        }
    }
}
