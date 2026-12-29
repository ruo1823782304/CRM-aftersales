package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.beans.BeanUtils;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.mapper.CrmCustomerServiceMapper;

/** 可直接用 java 运行；验证真实生成、匹配和保存流程，无测试框架依赖。 */
public class CrmCustomerServiceTaskServiceTest
{
    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Shanghai"));
    static final int YEAR = TODAY.getYear() + 1;

    public static void main(String[] args) throws Exception
    {
        Harness h = new Harness();
        h.requirement.setTaskConfirmed(0);
        eq(0, h.tasks.generateDueTasksForRequirement(h.requirement, TODAY), "未确认不能自动生成");
        h.requirement.setTaskConfirmed(1);
        eq(4, h.tasks.generateDueTasks(TODAY), "一次生成全年任务");
        eq(4, h.rows.size(), "全年四次");
        check(h.rows.values().stream().allMatch(r -> "未激活".equals(r.getTaskStatus())), "未来任务未激活");
        h.tasks.generateDueTasks(TODAY);
        eq(4, h.rows.size(), "重复生成幂等");

        CrmCustomerServiceDone early = record(3, false);
        h.saves.importRow(early);
        Long id = early.getId();
        eq(4, h.rows.size(), "提前录入合入已有任务");
        eq("待完成", h.rows.get(id).getTaskStatus(), "提前激活未完成记录");
        eq(date(LocalDate.of(YEAR, 7, 1)), early.getDispatchDate(), "计划日期自动补齐");
        check(early.getActivatedAt() != null, "持久化激活时间");
        h.saves.importRow(record(3, false));
        eq(id, h.find(3).getId(), "重复导入保留 ID");

        CrmCustomerServiceDone completed = record(3, true);
        completed.setDispatchDate(date(TODAY.minusDays(20)));
        completed.setDeadlineDate(date(TODAY.minusDays(1)));
        h.saves.insert(completed);
        eq(id, completed.getId(), "页面新增也能更新已存在任务");
        eq("已完成", h.find(3).getTaskStatus(), "完成标识决定状态");
        eq(date(LocalDate.of(YEAR, 9, 30)), h.find(3).getDeadlineDate(), "计划日期优先");
        h.tasks.generateYear(YEAR);
        eq(4, h.rows.size(), "重新生成不重复");
        eq("客户对接人", h.find(3).getContact(), "重新生成保留业务字段");
        eq("已完成", h.find(3).getTaskStatus(), "重新生成不隐藏提前完成记录");

        CrmCustomerServiceDone reverted = record(3, false);
        reverted.setRemainingIssues("待重新确认");
        h.saves.importRow(reverted);
        eq("待完成", h.find(3).getTaskStatus(), "清空完成日期后可改回预计标识");
        eq(null, h.find(3).getContact(), "导入空白覆盖旧可选字段");
        h.tasks.generateYear(YEAR);
        eq("待完成", h.find(3).getTaskStatus(), "重新生成保留提前激活");

        h.requirement.setInspectionFreq(2);
        h.requirement.setResponsible("新的客户经理");
        h.tasks.generateYear(YEAR);
        eq(null, h.find(3).getSystemTaskKey(), "超出新计划的业务记录解除关联");
        check(h.find(3).getDeadlineDate() != null, "预计记录保留日期");
        eq(3, h.rows.size(), "只删除失效的未激活空任务");
        eq("新的客户经理", h.find(1).getResponsible(), "重新生成更新归属字段");

        Harness legacy = new Harness();
        CrmCustomerServiceDone history = record(3, true); history.setId(100L);
        legacy.rows.put(100L, history);
        legacy.tasks.generateDueTasks(TODAY);
        eq(4, legacy.rows.size(), "历史记录直接占用对应计划");
        eq(100L, legacy.find(3).getId(), "历史记录原位补齐");
        check(legacy.find(3).getDispatchDate() != null, "历史完成补齐日期");

        for (int frequency = 0; frequency <= 4; frequency++) {
            Harness annual = new Harness();
            annual.requirement.setVisitFreq(frequency);
            annual.requirement.setInspectionFreq(frequency);
            annual.requirement.setIssueTrackingFreq(frequency);
            annual.requirement.setServiceReportFreq(frequency);
            LocalDate yearStart = LocalDate.of(YEAR, 1, 1);
            eq(4 * frequency, annual.tasks.generateDueTasks(yearStart.minusDays(1)), "四类服务全年任务数");
            eq(0, annual.tasks.generateDueTasks(yearStart.minusDays(1)), "重复生成幂等");
            for (CrmCustomerServiceDone task : annual.rows.values()) {
                LocalDate dispatchDate = task.getDispatchDate().toInstant().atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
                eq("未激活", com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.taskStatus(dispatchDate.minusDays(1), task), "下发日前不激活");
                eq("待完成", com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.taskStatus(dispatchDate, task), "下发日激活");
            }
        }
        System.out.println("Customer service task checks passed");
    }

    static CrmCustomerServiceDone record(int sequence, boolean completed)
    {
        CrmCustomerServiceDone r = new CrmCustomerServiceDone();
        r.setCustomerName("测试客户"); r.setServiceType("巡检");
        r.setResponsible("客户经理"); r.setResponsibleUserId(101L);
        r.setPlanYear(YEAR); r.setPlanSequence(sequence);
        r.setFocus(completed ? "历史完成" : "预计本季完成");
        if (completed) { r.setCompletionTime(date(TODAY)); r.setCompletionMethod("现场"); r.setContact("客户对接人"); }
        return r;
    }

    static Date date(LocalDate d) { return Date.from(d.atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant()); }
    static void eq(Object a, Object b, String label) { if (!Objects.equals(a,b)) throw new AssertionError(label + ": " + a + " != " + b); }
    static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); }
    static void field(Object target, String name, Object value) throws Exception
    {
        Class<?> type = target.getClass();
        while (true) { try { Field f = type.getDeclaredField(name); f.setAccessible(true); f.set(target,value); return; }
            catch (NoSuchFieldException e) { type = type.getSuperclass(); } }
    }
    static CrmCustomerServiceDone copy(CrmCustomerServiceDone r)
    { if (r == null) return null; CrmCustomerServiceDone c = new CrmCustomerServiceDone(); BeanUtils.copyProperties(r,c); return c; }

    static class Harness
    {
        final Map<Long,CrmCustomerServiceDone> rows = new LinkedHashMap<>();
        final CrmCustomerService requirement = new CrmCustomerService();
        final CrmCustomerServiceTaskService tasks = new CrmCustomerServiceTaskService();
        final CrmCustomerServiceDoneServiceImpl saves = new CrmCustomerServiceDoneServiceImpl() {
            @Override void assertWritable(CrmCustomerServiceDone row) {
                if (!Long.valueOf(101).equals(row.getResponsibleUserId())) throw new IllegalArgumentException("无权修改");
            }
        };
        long nextId = 1;
        Harness() throws Exception
        {
            requirement.setId(10L); requirement.setCustomerName("测试客户"); requirement.setServiceYear(YEAR);
            requirement.setResponsible("客户经理"); requirement.setResponsibleUserId(101L);
            requirement.setInspectionFreq(4); requirement.setTaskConfirmed(1);
            CrmCustomerServiceMapper requirements = (CrmCustomerServiceMapper) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{CrmCustomerServiceMapper.class}, (p,m,a) -> {
                    if (m.getName().startsWith("select")) return List.of(requirement);
                    if (m.getName().equals("updateResponsible")) {
                        requirement.setResponsible((String)a[1]); requirement.setResponsibleUserId((Long)a[2]); return 1;
                    }
                    return m.getReturnType() == int.class ? 1 : null;
                });
            CrmCustomerServiceDoneMapper mapper = (CrmCustomerServiceDoneMapper) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{CrmCustomerServiceDoneMapper.class}, (p,m,a) -> {
                    switch(m.getName()) {
                        case "selectById": return copy(rows.get((Long)a[0]));
                        case "selectBySystemTaskKey": return rows.values().stream().filter(r -> Objects.equals(r.getSystemTaskKey(),a[0])).map(CrmCustomerServiceTaskServiceTest::copy).findFirst().orElse(null);
                        case "selectByBusinessKey": {
                            CrmCustomerServiceDone q=(CrmCustomerServiceDone)a[0];
                            return rows.values().stream().filter(r -> !Objects.equals(r.getId(),q.getId()) && Objects.equals(r.getCustomerName(),q.getCustomerName()) && Objects.equals(r.getServiceType(),q.getServiceType()) && Objects.equals(r.getPlanYear(),q.getPlanYear()) && Objects.equals(r.getPlanSequence(),q.getPlanSequence())).map(CrmCustomerServiceTaskServiceTest::copy).findFirst().orElse(null);
                        }
                        case "selectAllPlannedForYear": return rows.values().stream().filter(r -> r.getSystemTaskKey()!=null && Objects.equals(r.getPlanYear(),a[0])).map(CrmCustomerServiceTaskServiceTest::copy).collect(Collectors.toList());
                        case "selectCompletedForYear": return rows.values().stream().filter(r -> Objects.equals(r.getPlanYear(),a[0]) && (r.getActivatedAt()!=null || r.getCompletionTime()!=null)).map(CrmCustomerServiceTaskServiceTest::copy).collect(Collectors.toList());
                        case "selectTasksForStatusRefresh": return new ArrayList<>(rows.values());
                        case "insertDone": { CrmCustomerServiceDone r=(CrmCustomerServiceDone)a[0]; r.setId(nextId++); rows.put(r.getId(),copy(r)); return 1; }
                        case "updateDone": { CrmCustomerServiceDone r=(CrmCustomerServiceDone)a[0]; rows.put(r.getId(),copy(r)); return 1; }
                        case "deleteByIds": for (Long id : (Long[])a[0]) rows.remove(id); return 1;
                        default: return m.getReturnType()==int.class ? 0 : null;
                    }
                });
            field(tasks,"doneMapper",mapper); field(tasks,"serviceMapper",requirements);
            field(saves,"doneMapper",mapper); field(saves,"taskService",tasks);
        }
        CrmCustomerServiceDone find(int sequence) { return rows.values().stream().filter(r -> Objects.equals(r.getPlanSequence(),sequence)).findFirst().orElseThrow(); }
    }
}
