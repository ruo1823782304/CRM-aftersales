package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.ZoneId;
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
        fridayFocusUsesCalendarWeek();
        futureCompletionTimeIsRejected();
        weeklyRefreshUsesMondayAsStart();
        updateKeepsOriginalResponsible();
        insertSynchronizesMatchingDispatchTask();
    }

    private static void fridayFocusUsesCalendarWeek()
    {
        LocalDate friday = LocalDate.of(2026, 8, 7);
        assertFocus("本周新增", LocalDate.of(2026, 8, 3), friday);
        assertFocus("本周新增", friday, friday);
        assertFocus("历史完成", LocalDate.of(2026, 8, 2), friday);
    }

    private static void futureCompletionTimeIsRejected()
    {
        LocalDate today = LocalDate.of(2026, 8, 3);
        try
        {
            CrmCustomerServiceDoneServiceImpl.validateCompletionTime(toDate(today.plusDays(1)), today);
            throw new AssertionError("完成时间晚于今天时应拒绝保存");
        }
        catch (IllegalArgumentException expected)
        {
            if (!"完成时间不能晚于今天".equals(expected.getMessage()))
            {
                throw new AssertionError("未来完成时间的错误提示不正确");
            }
        }
    }

    private static void weeklyRefreshUsesMondayAsStart() throws Exception
    {
        CrmCustomerServiceDoneServiceImpl service = new CrmCustomerServiceDoneServiceImpl();
        FakeMapper mapper = new FakeMapper();
        setMapper(service, mapper);

        service.refreshFocusForFriday(LocalDate.of(2026, 8, 7));

        if (!LocalDate.of(2026, 8, 3).equals(toLocalDate(mapper.weekStart)))
        {
            throw new AssertionError("周五刷新时本周起点应为本周一");
        }
        if (!LocalDate.of(2026, 8, 7).equals(toLocalDate(mapper.refreshToday)))
        {
            throw new AssertionError("周五刷新截止日应为周五当天");
        }
    }

    private static void assertFocus(String expected, LocalDate completionDate, LocalDate friday)
    {
        String actual = CrmCustomerServiceDoneServiceImpl.calculateFridayFocus(toDate(completionDate), friday);
        if (!expected.equals(actual))
        {
            throw new AssertionError(completionDate + " 的关注标识应为" + expected + "，实际为" + actual);
        }
    }

    private static Date toDate(LocalDate date)
    {
        return Date.from(date.atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant());
    }

    private static LocalDate toLocalDate(Date date)
    {
        return date.toInstant().atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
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
        private Date weekStart;
        private Date refreshToday;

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
        public int refreshFocusWeekly(Date weekStart, Date today)
        {
            this.weekStart = weekStart;
            this.refreshToday = today;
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
