package com.ruoyi.system.controller;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.mapper.CrmPatchMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.impl.CrmPatchServiceImpl;

/** 无测试框架依赖：经理编辑权限和归属ID回归检查。 */
public class CrmManagerEditingTest
{
    public static void main(String[] args) throws Exception
    {
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", proxy(SysUserMapper.class, (p, method, values) -> {
            if (!"selectRetainedUserByNickName".equals(method.getName())) throw new AssertionError(method);
            if (!"新经理".equals(values[0])) return null;
            SysUser user = new SysUser();
            user.setUserId(2L);
            user.setDelFlag("0");
            return user;
        }));
        new SpringUtils().postProcessBeanFactory(beans);
        managerEditingRequiresAdminAndValidUser();
        patchSaveResolvesOwnerDespiteOldId();
        System.out.println("Manager editing checks passed");
    }

    private static void managerEditingRequiresAdminAndValidUser()
    {
        CrmContract current = new CrmContract();
        current.setResponsible("原经理");
        current.setResponsibleUserId(1L);
        CrmPatch patchCurrent = new CrmPatch();
        patchCurrent.setServiceManager("原经理");
        patchCurrent.setServiceManagerUserId(1L);
        for (boolean admin : new boolean[]{false, true})
        {
            CrmContract incoming = new CrmContract();
            incoming.setResponsible(" 新经理 ");
            incoming.setResponsibleUserId(999L);
            CrmContractController.applyEditFieldRules(incoming, current, admin);
            equal(admin ? "新经理" : "原经理", incoming.getResponsible());
            equal(admin ? 2L : 1L, incoming.getResponsibleUserId());

            CrmPatch patch = new CrmPatch();
            patch.setServiceManager(" 新经理 ");
            patch.setServiceManagerUserId(999L);
            CrmPatchController.applyEditFieldRules(patch, patchCurrent, admin);
            equal(admin ? "新经理" : "原经理", patch.getServiceManager());
            equal(admin ? 2L : 1L, patch.getServiceManagerUserId());
        }
        for (String name : Arrays.asList(null, " ", "不存在的经理"))
        {
            CrmContract incoming = new CrmContract();
            incoming.setResponsible(name);
            rejected(() -> CrmContractController.applyEditFieldRules(incoming, current, true));
            CrmPatch patch = new CrmPatch();
            patch.setServiceManager(name);
            rejected(() -> CrmPatchController.applyEditFieldRules(patch, patchCurrent, true));
        }
        // 同名保存也不能由客户端伪造归属ID。
        CrmContract incoming = new CrmContract();
        incoming.setResponsible("原经理");
        incoming.setResponsibleUserId(999L);
        CrmContractController.applyEditFieldRules(incoming, current, true);
        equal(1L, incoming.getResponsibleUserId());
        CrmPatch patch = new CrmPatch();
        patch.setServiceManager("原经理");
        patch.setServiceManagerUserId(999L);
        CrmPatchController.applyEditFieldRules(patch, patchCurrent, true);
        equal(1L, patch.getServiceManagerUserId());
    }

    private static void patchSaveResolvesOwnerDespiteOldId() throws Exception
    {
        CrmPatchServiceImpl service = new CrmPatchServiceImpl();
        set(service, "crmPatchMapper", proxy(CrmPatchMapper.class, (p, method, values) -> {
            if ("selectByCustomerAndPatchVersion".equals(method.getName())) return null;
            if ("updateCrmPatch".equals(method.getName())) return 1;
            throw new AssertionError(method);
        }));
        CrmPatch patch = new CrmPatch();
        patch.setId(1L);
        patch.setPushStatusLabel(CrmPatch.NOT_PUSHED);
        patch.setServiceManager("新经理");
        patch.setServiceManagerUserId(1L);
        equal(1, service.updateCrmPatch(patch));
        equal(2L, patch.getServiceManagerUserId());
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler)
    {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }

    private static void set(Object target, String name, Object value) throws Exception
    {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void equal(Object expected, Object actual)
    {
        if (!java.util.Objects.equals(expected, actual))
            throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private static void rejected(Runnable action)
    {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid manager must be rejected");
    }
}
