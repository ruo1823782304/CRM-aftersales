package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.service.ICrmDispatchService;

/**
 * 无测试框架依赖的最小规则测试，可直接用 javac/java 运行。
 */
public class CrmCustomerServiceDoneServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        updateKeepsOriginalResponsible();
        insertSynchronizesMatchingDispatchTask();
    }

    private static void insertSynchronizesMatchingDispatchTask() throws Exception
    {
        CrmCustomerServiceDoneServiceImpl service = new CrmCustomerServiceDoneServiceImpl();
        FakeMapper mapper = new FakeMapper();
        setMapper(service, mapper);
        AtomicReference<CrmCustomerServiceDone> synced = new AtomicReference<>();
        ICrmDispatchService dispatchService = (ICrmDispatchService) Proxy.newProxyInstance(
                ICrmDispatchService.class.getClassLoader(), new Class<?>[]{ICrmDispatchService.class},
                (proxy, method, args) -> {
                    if ("syncCompletedServiceTask".equals(method.getName()))
                    {
                        synced.set((CrmCustomerServiceDone) args[0]);
                        return 1;
                    }
                    return method.getReturnType().equals(int.class) ? 0 : null;
                });
        setField(service, "dispatchService", dispatchService);

        CrmCustomerServiceDone done = new CrmCustomerServiceDone();
        done.setCustomerName("测试客户");
        done.setServiceType("巡检");
        done.setCompletionTime(new Date());

        int rows = service.insert(done);

        if (rows != 1) throw new AssertionError("应新增 1 条客户服务已完成数据");
        if (synced.get() != done) throw new AssertionError("新增完成数据后应立即同步对应任务");
    }

    private static void updateKeepsOriginalResponsible() throws Exception
    {
        CrmCustomerServiceDoneServiceImpl service = new CrmCustomerServiceDoneServiceImpl();
        FakeMapper mapper = new FakeMapper();
        setMapper(service, mapper);

        CrmCustomerServiceDone existing = new CrmCustomerServiceDone();
        existing.setId(7L);
        existing.setResponsible("张瑶瑶");
        existing.setResponsibleUserId(101L);
        mapper.existing = existing;

        CrmCustomerServiceDone update = new CrmCustomerServiceDone();
        update.setId(7L);
        update.setResponsible("明皓");
        update.setResponsibleUserId(202L);
        update.setCustomerName("修改后的客户");

        int rows = service.update(update);

        if (rows != 1)
        {
            throw new AssertionError("应更新 1 条记录");
        }
        if (!"张瑶瑶".equals(mapper.updated.getResponsible()))
        {
            throw new AssertionError("修改时不应变更客户经理");
        }
        if (!Long.valueOf(101L).equals(mapper.updated.getResponsibleUserId()))
        {
            throw new AssertionError("修改时不应变更客户经理用户ID");
        }
        if (!"修改后的客户".equals(mapper.updated.getCustomerName()))
        {
            throw new AssertionError("其他字段应允许修改");
        }
    }

    private static void setMapper(CrmCustomerServiceDoneServiceImpl service, CrmCustomerServiceDoneMapper mapper)
            throws Exception
    {
        setField(service, "doneMapper", mapper);
    }

    private static void setField(CrmCustomerServiceDoneServiceImpl service, String name, Object value)
            throws Exception
    {
        Field field = CrmCustomerServiceDoneServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }

    private static class FakeMapper implements CrmCustomerServiceDoneMapper
    {
        private CrmCustomerServiceDone existing;
        private CrmCustomerServiceDone updated;

        @Override
        public List<CrmCustomerServiceDone> selectList(CrmCustomerServiceDone query)
        {
            return Collections.emptyList();
        }

        @Override
        public CrmCustomerServiceDone selectById(Long id)
        {
            return existing;
        }

        @Override
        public List<CrmCustomerServiceDone> selectByIds(Long[] ids)
        {
            return Collections.emptyList();
        }

        @Override
        public int insertDone(CrmCustomerServiceDone done)
        {
            return 1;
        }

        @Override
        public int updateDone(CrmCustomerServiceDone done)
        {
            updated = done;
            return 1;
        }

        @Override
        public int deleteByIds(Long[] ids)
        {
            return 0;
        }

        @Override
        public int countByCustomerAndTypeAndYear(String customerName, String serviceType, int year)
        {
            return 0;
        }

        @Override
        public List<Date> selectCompletionTimesByCustomerAndTypeAndYear(
                String customerName, String serviceType, int year)
        {
            return Collections.emptyList();
        }
    }
}
