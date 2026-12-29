package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.domain.CrmDispatchTask;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.mapper.CrmCustomerServiceMapper;
import com.ruoyi.system.mapper.CrmDispatchTaskMapper;

/**
 * 客户服务任务重导规则的最小回归测试，可通过 main 方法直接运行。
 */
public class CrmDispatchServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        zeroFrequencyKeepsCompletedTaskAndRemovesPendingTasks();
        reimportRecreatesUnprocessedTaskAsPendingDispatch();
        completedDataMarksMatchingServiceTaskAsCompleted();
        plannedCompletionOnlyMarksItsOwnPeriod();
        processingMyTaskFillsExistingEmptyPlan();
    }

    private static void zeroFrequencyKeepsCompletedTaskAndRemovesPendingTasks() throws Exception
    {
        CrmCustomerService serviceRow = serviceRow(7L, 0);
        TaskMapperHandler tasks = new TaskMapperHandler(
                serviceTask(11L, 7L, "巡检#1", "已处理"),
                serviceTask(12L, 7L, "巡检#2", "待处理"),
                serviceTask(13L, 7L, "巡检#3", "待下发"));
        CrmDispatchServiceImpl service = createService(serviceRow, tasks, 1);

        int generated = service.regenerateServiceNodes(2026, Collections.singleton(7L));

        assertEquals(0, generated, "频率为 0 时不应生成新任务");
        assertTrue(tasks.byId.containsKey(11L), "历史已处理任务必须保留归档");
        assertTrue(tasks.byId.containsKey(12L), "旧通用链路停止后不得改写历史未处理任务");
        assertTrue(tasks.byId.containsKey(13L), "旧通用链路停止后不得改写历史待下发任务");
        assertEquals(3, tasks.byId.size(), "旧通用客户服务任务应原样归档");
    }

    private static void reimportRecreatesUnprocessedTaskAsPendingDispatch() throws Exception
    {
        CrmCustomerService serviceRow = serviceRow(7L, 2);
        TaskMapperHandler tasks = new TaskMapperHandler(
                serviceTask(11L, 7L, "巡检#1", "已处理"),
                serviceTask(12L, 7L, "巡检#2", "待处理"));
        CrmDispatchServiceImpl service = createService(serviceRow, tasks, 1);

        int generated = service.regenerateServiceNodes(2026, Collections.singleton(7L));

        assertEquals(0, generated, "客户服务重导不得再生成通用任务");
        assertTrue(tasks.byId.containsKey(11L), "已处理任务必须保留");
        assertTrue(tasks.byId.containsKey(12L), "历史未处理任务只归档，不重建不删除");
    }

    private static void completedDataMarksMatchingServiceTaskAsCompleted() throws Exception
    {
        Date completionTime = date(2026, Calendar.MARCH, 15);
        CrmDispatchTask original = serviceTask(21L, 7L, "巡检#1", "待处理");
        original.setProductMode("巡检 2 次/年");
        original.setTaskDesc("完成巡检");
        TaskMapperHandler tasks = new TaskMapperHandler(original);
        CrmDispatchServiceImpl service = createService(serviceRow(7L, 2), tasks, completionTime);

        CrmCustomerServiceDone done = new CrmCustomerServiceDone();
        done.setCustomerName("测试客户");
        done.setServiceType("巡检");
        done.setCompletionTime(completionTime);

        int synced = service.syncCompletedServiceTask(done);

        CrmDispatchTask completed = tasks.byId.get(21L);
        assertEquals(0, synced, "客户关怀完成数据不再同步通用任务");
        assertEquals("待处理", completed.getStatus(), "历史通用任务状态不得被新链路改写");
        assertEquals(null, completed.getProcessTime(), "历史通用任务处理时间不得被新链路改写");
        assertEquals("巡检 2 次/年", completed.getProductMode(), "任务台账应保留客户服务任务内容");
        assertEquals("完成巡检", completed.getTaskDesc(), "任务台账应保留客户服务任务描述");
    }

    private static void plannedCompletionOnlyMarksItsOwnPeriod() throws Exception
    {
        Date completionTime = date(2026, Calendar.SEPTEMBER, 15);
        CrmDispatchTask firstHalf = serviceTask(31L, 7L, "巡检#1", "待处理");
        CrmDispatchTask secondHalf = serviceTask(32L, 7L, "巡检#2", "待处理");
        TaskMapperHandler tasks = new TaskMapperHandler(firstHalf, secondHalf);
        CrmDispatchServiceImpl service = createService(serviceRow(7L, 2), tasks, completionTime);

        CrmCustomerServiceDone done = new CrmCustomerServiceDone();
        done.setCustomerName("测试客户");
        done.setServiceType("巡检");
        done.setCompletionTime(completionTime);
        done.setServiceRequirementId(7L);
        done.setPlanYear(2026);
        done.setPlanSequence(2);

        int synced = service.syncCompletedServiceTask(done);

        assertEquals(0, synced, "新链路不得处理历史通用客户服务期次");
        assertEquals("待处理", tasks.byId.get(31L).getStatus(), "不应误完成上一期任务");
        assertEquals("待处理", tasks.byId.get(32L).getStatus(), "对应历史任务也应保持归档状态");
        assertEquals(null, tasks.byId.get(32L).getProcessTime(), "对应历史任务不得同步完成时间");
    }

    private static void processingMyTaskFillsExistingEmptyPlan() throws Exception
    {
        Date completionTime = date(2026, Calendar.AUGUST, 8);
        CrmDispatchTask original = serviceTask(41L, 7L, "巡检#2", "待处理");
        original.setResponsible("测试客服");
        original.setResponsibleUserId(101L);
        original.setAmountOrFreq("频率 2");
        TaskMapperHandler tasks = new TaskMapperHandler(original);

        CrmCustomerServiceDone emptyPlan = new CrmCustomerServiceDone();
        emptyPlan.setId(55L);
        emptyPlan.setResponsible("测试客服");
        emptyPlan.setResponsibleUserId(101L);
        emptyPlan.setCustomerName("测试客户");
        emptyPlan.setServiceType("巡检");
        emptyPlan.setServiceRequirementId(7L);
        emptyPlan.setPlanYear(2026);
        emptyPlan.setPlanMonth(12);
        emptyPlan.setPlanSequence(2);
        emptyPlan.setSystemTaskKey("7:巡检:2026:2");


        java.util.concurrent.atomic.AtomicReference<CrmCustomerServiceDone> completed =
            new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicInteger inserted = new java.util.concurrent.atomic.AtomicInteger();
        CrmCustomerServiceDoneMapper doneMapper = proxy(CrmCustomerServiceDoneMapper.class,
            (proxy, method, args) -> {
                if ("selectBySystemTaskKey".equals(method.getName())) return emptyPlan;
                if ("completeSystemTask".equals(method.getName()))
                {
                    completed.set((CrmCustomerServiceDone) args[0]);
                    return 1;
                }
                if ("insertDone".equals(method.getName())) return inserted.incrementAndGet();
                return defaultValue(method.getReturnType());
            });
        CrmCustomerServiceTaskService taskService = new CrmCustomerServiceTaskService();
        setField(taskService, "doneMapper", doneMapper);

        CrmDispatchServiceImpl service = new CrmDispatchServiceImpl();
        setField(service, "taskMapper", proxy(CrmDispatchTaskMapper.class, tasks));
        setField(service, "doneMapper", doneMapper);


        CrmDispatchTask input = new CrmDispatchTask();
        input.setId(41L);
        input.setCompletionMethod("现场");
        input.setCompletionTime(completionTime);
        input.setContact("客户对接人");

        int rows = service.processTask(input, null);

        assertEquals(0, rows, "我的任务接口必须拒绝历史客户服务任务");
        assertEquals("待处理", tasks.byId.get(41L).getStatus(), "历史客户服务任务应保持归档状态");
        assertEquals(0, inserted.get(), "有空计划时不应另外新增完成记录");
        assertEquals(null, completed.get(), "通用任务处理不得回填客户关怀计划任务");
    }

    private static CrmDispatchServiceImpl createService(CrmCustomerService serviceRow,
            TaskMapperHandler tasks, int doneCount) throws Exception
    {
        Date[] completionTimes = new Date[doneCount];
        for (int i = 0; i < doneCount; i++) completionTimes[i] = date(2026, Calendar.JANUARY, i + 1);
        return createService(serviceRow, tasks, completionTimes);
    }

    private static CrmDispatchServiceImpl createService(CrmCustomerService serviceRow,
            TaskMapperHandler tasks, Date... completionTimes) throws Exception
    {
        CrmDispatchServiceImpl service = new CrmDispatchServiceImpl();
        setField(service, "taskMapper", proxy(CrmDispatchTaskMapper.class, tasks));
        setField(service, "customerServiceMapper", proxy(CrmCustomerServiceMapper.class,
                (proxy, method, args) -> {
                    if ("selectByIds".equals(method.getName())) return Collections.singletonList(serviceRow);
                    if ("selectList".equals(method.getName())) return Collections.singletonList(serviceRow);
                    return defaultValue(method.getReturnType());
                }));
        setField(service, "doneMapper", proxy(CrmCustomerServiceDoneMapper.class,
                (proxy, method, args) -> {
                    if ("countByCustomerAndTypeAndYear".equals(method.getName())) return completionTimes.length;
                    if ("selectCompletionTimesByCustomerAndTypeAndYear".equals(method.getName()))
                        return new ArrayList<>(Arrays.asList(completionTimes));
                    return defaultValue(method.getReturnType());
                }));
        return service;
    }

    private static Date date(int year, int month, int day)
    {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month, day);
        return calendar.getTime();
    }

    private static CrmCustomerService serviceRow(Long id, int inspectionFreq)
    {
        CrmCustomerService service = new CrmCustomerService();
        service.setId(id);
        service.setCustomerName("测试客户");
        service.setResponsible("测试客服");
        service.setResponsibleUserId(101L);
        service.setServiceYear(2026);
        service.setVisitFreq(0);
        service.setInspectionFreq(inspectionFreq);
        service.setIssueTrackingFreq(0);
        service.setServiceReportFreq(0);
        return service;
    }

    private static CrmDispatchTask serviceTask(Long id, Long refId, String node, String status)
    {
        CrmDispatchTask task = new CrmDispatchTask();
        task.setId(id);
        task.setSource("客户服务");
        task.setRefId(refId);
        task.setRefKey("svc:" + refId + ":巡检");
        task.setTaskName("巡检");
        task.setNode(node);
        task.setCustomerName("测试客户");
        task.setStatus(status);
        task.setTaskYear(2026);
        return task;
    }

    private static void setField(Object target, String name, Object value) throws Exception
    {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler)
    {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }

    private static Object defaultValue(Class<?> type)
    {
        if (!type.isPrimitive()) return null;
        if (boolean.class.equals(type)) return false;
        if (char.class.equals(type)) return '\0';
        if (byte.class.equals(type)) return (byte) 0;
        if (short.class.equals(type)) return (short) 0;
        if (int.class.equals(type)) return 0;
        if (long.class.equals(type)) return 0L;
        if (float.class.equals(type)) return 0F;
        return 0D;
    }

    private static void assertTrue(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private static void assertFalse(boolean condition, String message)
    {
        assertTrue(!condition, message);
    }

    private static void assertEquals(Object expected, Object actual, String message)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError(message + "，期望=" + expected + "，实际=" + actual);
        }
    }

    private static class TaskMapperHandler implements InvocationHandler
    {
        private final Map<Long, CrmDispatchTask> byId = new LinkedHashMap<>();
        private long nextId = 100L;

        private TaskMapperHandler(CrmDispatchTask... initial)
        {
            Arrays.stream(initial).forEach(task -> byId.put(task.getId(), task));
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args)
        {
            switch (method.getName())
            {
                case "selectList":
                    return new ArrayList<>(byId.values());
                case "selectByUk":
                    return findByUk(String.valueOf(args[0]), String.valueOf(args[1]), String.valueOf(args[2]));
                case "selectByIdForUpdate":
                    return byId.get((Long) args[0]);
                case "selectServiceTasksForReconcile":
                    return selectForReconcile(String.valueOf(args[0]), String.valueOf(args[1]), (Integer) args[2]);
                case "deleteByIds":
                    for (Long id : (Long[]) args[0]) byId.remove(id);
                    return ((Long[]) args[0]).length;
                case "deleteUnprocessedServiceTasksByRefIds":
                    Set<Long> refIds = Set.of((Long[]) args[0]);
                    List<Long> deleteIds = new ArrayList<>();
                    for (CrmDispatchTask task : byId.values())
                    {
                        if (refIds.contains(task.getRefId()) && !"已处理".equals(task.getStatus()))
                            deleteIds.add(task.getId());
                    }
                    deleteIds.forEach(byId::remove);
                    return deleteIds.size();
                case "insert":
                    CrmDispatchTask inserted = (CrmDispatchTask) args[0];
                    inserted.setId(nextId++);
                    byId.put(inserted.getId(), inserted);
                    return 1;
                case "update":
                    CrmDispatchTask updated = (CrmDispatchTask) args[0];
                    byId.put(updated.getId(), updated);
                    return 1;
                default:
                    return defaultValue(method.getReturnType());
            }
        }

        private CrmDispatchTask findByUk(String source, String refKey, String node)
        {
            for (CrmDispatchTask task : byId.values())
            {
                if (source.equals(task.getSource()) && refKey.equals(task.getRefKey()) && node.equals(task.getNode()))
                    return task;
            }
            return null;
        }

        private List<CrmDispatchTask> selectForReconcile(String customerName, String taskName, Integer year)
        {
            List<CrmDispatchTask> result = new ArrayList<>();
            for (CrmDispatchTask task : byId.values())
            {
                if (customerName.equals(task.getCustomerName()) && taskName.equals(task.getTaskName())
                        && year.equals(task.getTaskYear())) result.add(task);
            }
            return result;
        }

        private CrmDispatchTask findByNode(String node)
        {
            for (CrmDispatchTask task : byId.values())
            {
                if (node.equals(task.getNode())) return task;
            }
            return null;
        }
    }
}
