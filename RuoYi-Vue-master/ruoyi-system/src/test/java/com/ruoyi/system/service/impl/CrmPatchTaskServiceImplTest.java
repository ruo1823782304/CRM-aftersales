package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.domain.CrmCustomer;
import com.ruoyi.system.domain.CrmPatchTask;
import com.ruoyi.system.domain.CrmPatchTaskDetail;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.CrmPatchTaskDetailMapper;
import com.ruoyi.system.mapper.CrmPatchTaskMapper;
import com.ruoyi.system.mapper.SysUserMapper;

/** 无测试框架依赖的补丁任务客户匹配与去重测试。 */
public class CrmPatchTaskServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        matchesByProductAndCustomerTypesThenDeduplicates();
    }

    private static void matchesByProductAndCustomerTypesThenDeduplicates() throws Exception
    {
        CrmPatchTaskServiceImpl service = new CrmPatchTaskServiceImpl();
        List<CrmCustomer> candidates = Arrays.asList(
            customer("李四", "客户A", "产品A", "V1", "银行"),
            customer("李四", "客户A", "产品A", "V2", "银行"),
            customer("李四", "客户B", "产品A", "V3", "农信"));
        set(service, "customerMapper", proxy(CrmCustomerMapper.class, (method, args) -> {
            if ("selectTaskDispatchCandidates".equals(method.getName()))
            {
                if (!"产品A".equals(args[0])) throw new AssertionError("产品模块应精确传入客户匹配查询");
                if (!Arrays.asList("V1", "V2", "V3").equals(args[1])) throw new AssertionError("版本多选值传递不正确");
                if (!Arrays.asList("银行", "农信").equals(args[2])) throw new AssertionError("客户机构类型多选值传递不正确");
                return candidates;
            }
            return defaultValue(method.getReturnType());
        }));
        set(service, "sysUserMapper", proxy(SysUserMapper.class, (method, args) -> {
            if ("selectUserByNickName".equals(method.getName()))
            {
                SysUser user = new SysUser();
                user.setUserId(2L);
                user.setNickName(String.valueOf(args[0]));
                user.setStatus("0");
                user.setDelFlag("0");
                return user;
            }
            return defaultValue(method.getReturnType());
        }));
        set(service, "patchTaskMapper", proxy(CrmPatchTaskMapper.class, (method, args) -> {
            if ("insertCrmPatchTask".equals(method.getName()))
            {
                ((CrmPatchTask) args[0]).setId(10L);
                return 1;
            }
            return defaultValue(method.getReturnType());
        }));
        List<CrmPatchTaskDetail> inserted = new ArrayList<>();
        set(service, "detailMapper", proxy(CrmPatchTaskDetailMapper.class, (method, args) -> {
            if ("batchInsertDetails".equals(method.getName()))
            {
                @SuppressWarnings("unchecked")
                List<CrmPatchTaskDetail> values = (List<CrmPatchTaskDetail>) args[0];
                inserted.addAll(values);
                return values.size();
            }
            return defaultValue(method.getReturnType());
        }));

        CrmPatchTask task = new CrmPatchTask();
        task.setProductModule("产品A");
        task.setPatchVersion("PATCH-1");
        task.setVersions(Arrays.asList("V1", "V2", "V3", "V1"));
        task.setCustomerTypes(Arrays.asList("银行", "农信", "银行"));

        loginAsAdmin();
        try
        {
            int count = service.createTask(task);
            if (count != 2 || inserted.size() != 2) throw new AssertionError("应按客户经理＋客户名称＋产品名称去重为2条待办");
            if (!"银行,农信".equals(task.getCustomerTypeList())) throw new AssertionError("任务应保存去重后的客户机构类型条件");
            if (!"V1,V2,V3".equals(task.getVersion())) throw new AssertionError("任务应保存去重后的版本多选条件");
            if (!Arrays.asList("V1", "V3").equals(Arrays.asList(inserted.get(0).getVersion(), inserted.get(1).getVersion())))
                throw new AssertionError("待办版本应使用匹配客户档案自身的版本");
            if (inserted.stream().anyMatch(detail -> detail.getSuggestUpdateTime() != null))
                throw new AssertionError("下发人未填写建议更新时间时应允许创建任务并保持为空");
        }
        finally
        {
            SecurityContextHolder.clearContext();
        }
    }

    private static CrmCustomer customer(String manager, String name, String product, String version, String type)
    {
        CrmCustomer row = new CrmCustomer();
        row.setCustomerManager(manager);
        row.setCustomerName(name);
        row.setProductModule(product);
        row.setVersion(version);
        row.setCustomerType(type);
        row.setStatus("0");
        return row;
    }

    private interface Handler { Object invoke(java.lang.reflect.Method method, Object[] args) throws Throwable; }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Handler handler)
    {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{ type },
            (value, method, args) -> handler.invoke(method, args == null ? new Object[0] : args));
    }

    private static Object defaultValue(Class<?> type)
    {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0D;
        if (type == float.class) return 0F;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return (char) 0;
        return null;
    }

    private static void set(Object target, String name, Object value) throws Exception
    {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void loginAsAdmin()
    {
        SysUser user = new SysUser();
        user.setUserId(1L);
        user.setUserName("admin");
        LoginUser loginUser = new LoginUser(1L, null, user, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(loginUser, null, Collections.emptyList()));
    }
}
