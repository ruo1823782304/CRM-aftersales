package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmBusinessPromotion;
import com.ruoyi.system.domain.CrmBusinessPromotionTask;
import com.ruoyi.system.domain.CrmBusinessPromotionTaskDetail;
import com.ruoyi.system.mapper.CrmBusinessPromotionTaskDetailMapper;
import com.ruoyi.system.mapper.CrmBusinessPromotionTaskMapper;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.service.ICrmBusinessPromotionService;

/** 无测试框架依赖的商务推广任务同步与删除规则测试。 */
public class CrmBusinessPromotionTaskServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        rejectsTaskWithoutMatchedCustomers();
        dispatchesOnceAndDeletingTodoKeepsMainData();
    }

    private static void rejectsTaskWithoutMatchedCustomers() throws Exception
    {
        CrmBusinessPromotionTaskServiceImpl service = new CrmBusinessPromotionTaskServiceImpl();
        AtomicBoolean taskInserted = new AtomicBoolean(false);
        set(service, "customerMapper", proxy(CrmCustomerMapper.class, (method, values) -> {
            if ("selectTaskDispatchCandidates".equals(method)) return Collections.emptyList();
            return defaultValue(values);
        }));
        set(service, "taskMapper", proxy(CrmBusinessPromotionTaskMapper.class, (method, values) -> {
            if ("insert".equals(method)) taskInserted.set(true);
            return defaultValue(values);
        }));

        CrmBusinessPromotionTask task = new CrmBusinessPromotionTask();
        task.setPublicationName("发文A");
        task.setProductModule("产品A");
        task.setVersions(Arrays.asList("V1", "V2"));
        task.setCustomerTypes(Arrays.asList("银行", "农信"));
        try
        {
            service.createTask(task);
            throw new AssertionError("没有匹配客户时应拒绝创建任务");
        }
        catch (ServiceException e)
        {
            if (!e.getMessage().contains("没有匹配")) throw e;
        }
        if (taskInserted.get()) throw new AssertionError("没有匹配客户时不能写入空任务");
    }

    private static void dispatchesOnceAndDeletingTodoKeepsMainData() throws Exception
    {
        CrmBusinessPromotionTaskServiceImpl service = new CrmBusinessPromotionTaskServiceImpl();
        Map<Long, CrmBusinessPromotionTaskDetail> store = new LinkedHashMap<>();
        CrmBusinessPromotionTaskDetail detail = new CrmBusinessPromotionTaskDetail();
        detail.setId(1L);
        detail.setTaskId(10L);
        detail.setPublicationName("发文A");
        detail.setServiceManager("李四");
        detail.setResponsibleUserId(2L);
        detail.setCustomerName("客户A");
        detail.setProductName("产品A");
        detail.setStatus("未下发");
        store.put(detail.getId(), detail);

        AtomicReference<String> parentStatus = new AtomicReference<>();
        set(service, "detailMapper", proxy(CrmBusinessPromotionTaskDetailMapper.class, (method, returnType) -> {
            if ("selectById".equals(method)) return store.get(currentArgs()[0]);
            if ("update".equals(method))
            {
                CrmBusinessPromotionTaskDetail value = (CrmBusinessPromotionTaskDetail) currentArgs()[0];
                store.put(value.getId(), value);
                return 1;
            }
            if ("deleteByIds".equals(method))
            {
                int count = 0;
                for (Long id : (Long[]) currentArgs()[0]) if (store.remove(id) != null) count++;
                return count;
            }
            if ("countByTaskIdAndStatus".equals(method))
            {
                Long taskId = (Long) currentArgs()[0];
                String status = (String) currentArgs()[1];
                return (int) store.values().stream().filter(v -> taskId.equals(v.getTaskId()) && status.equals(v.getStatus())).count();
            }
            return defaultValue(returnType);
        }));
        set(service, "taskMapper", proxy(CrmBusinessPromotionTaskMapper.class, (method, returnType) -> {
            if ("updateStatus".equals(method))
            {
                parentStatus.set(((CrmBusinessPromotionTask) currentArgs()[0]).getStatus());
                return 1;
            }
            return defaultValue(returnType);
        }));

        List<CrmBusinessPromotion> synced = new ArrayList<>();
        AtomicBoolean mainDeleted = new AtomicBoolean(false);
        set(service, "promotionService", proxy(ICrmBusinessPromotionService.class, (method, returnType) -> {
            if ("upsertFromTask".equals(method))
            {
                synced.add((CrmBusinessPromotion) currentArgs()[0]);
                return 1;
            }
            if ("deleteByIds".equals(method)) mainDeleted.set(true);
            return defaultValue(returnType);
        }));

        loginAsAdmin();
        try
        {
            if (service.dispatch(new Long[]{1L}) != 1) throw new AssertionError("未下发待办应成功下发");
            if (synced.size() != 1 || synced.get(0).getNotificationDate() == null) throw new AssertionError("下发应同步主数据并写入通知时间");
            if (!"已下发".equals(store.get(1L).getStatus()) || !"已下发".equals(parentStatus.get())) throw new AssertionError("下发后明细和主任务状态不正确");
            if (service.dispatch(new Long[]{1L}) != 0 || synced.size() != 1) throw new AssertionError("已下发待办不能重复同步");
            if (service.deleteDetails(new Long[]{1L}) != 1) throw new AssertionError("待办应支持删除");
            if (mainDeleted.get()) throw new AssertionError("删除已下发待办不能删除商务推广主数据");
        }
        finally
        {
            SecurityContextHolder.clearContext();
        }
    }

    private interface Handler { Object invoke(String method, Class<?> returnType); }
    private static final ThreadLocal<Object[]> ARGS = new ThreadLocal<>();

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Handler handler)
    {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{ type }, (proxy, method, args) -> {
            ARGS.set(args == null ? new Object[0] : args);
            try { return handler.invoke(method.getName(), method.getReturnType()); }
            finally { ARGS.remove(); }
        });
    }

    private static Object[] currentArgs() { return ARGS.get(); }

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

    private static void set(Object target, String fieldName, Object value) throws Exception
    {
        Field field = target.getClass().getDeclaredField(fieldName);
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
