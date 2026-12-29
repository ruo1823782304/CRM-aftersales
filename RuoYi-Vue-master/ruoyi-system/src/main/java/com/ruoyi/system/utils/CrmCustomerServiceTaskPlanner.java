package com.ruoyi.system.utils;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** 客户服务年度任务的月份、截止日和状态规则。 */
public final class CrmCustomerServiceTaskPlanner
{
    public static final List<String> FOCUS_OPTIONS = List.of("本周新增", "历史完成", "预计下周完成", "预计本月完成", "预计下月完成", "预计本季完成");

    private CrmCustomerServiceTaskPlanner() {}

    public static List<PlanPeriod> planPeriods(int year, Integer annualFrequency)
    {
        if (annualFrequency == null || annualFrequency == 0)
        {
            return Collections.emptyList();
        }
        int[] dispatchMonths;
        switch (annualFrequency)
        {
            case 12: dispatchMonths = new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}; break;
            case 6: dispatchMonths = new int[]{1, 3, 5, 7, 9, 11}; break;
            case 4: dispatchMonths = new int[]{1, 4, 7, 10}; break;
            case 3: dispatchMonths = new int[]{1, 4, 7}; break;
            case 2: dispatchMonths = new int[]{4, 10}; break;
            case 1: dispatchMonths = new int[]{10}; break;
            default: throw new IllegalArgumentException("客户服务频次仅支持0、1、2、3、4、6、12次/年");
        }

        java.util.ArrayList<PlanPeriod> periods = new java.util.ArrayList<>(dispatchMonths.length);
        for (int i = 0; i < dispatchMonths.length; i++)
        {
            int month = dispatchMonths[i];
            LocalDate dispatchDate = LocalDate.of(year, month, 1);
            LocalDate deadline;
            if (annualFrequency == 6)
            {
                deadline = YearMonth.of(year, month + 1).atEndOfMonth();
            }
            else if (annualFrequency == 3 || annualFrequency == 4)
            {
                deadline = YearMonth.of(year, month + 2).atEndOfMonth();
            }
            else if (annualFrequency == 2)
            {
                deadline = LocalDate.of(year, month == 4 ? 6 : 12, month == 4 ? 30 : 31);
            }
            else if (annualFrequency == 1)
            {
                deadline = LocalDate.of(year, 12, 31);
            }
            else
            {
                deadline = YearMonth.of(year, month).atEndOfMonth();
            }
            periods.add(new PlanPeriod(i + 1, month, dispatchDate, deadline));
        }
        return periods;
    }

    public static List<Integer> planMonths(Integer annualFrequency)
    {
        return planPeriods(2000, annualFrequency).stream()
            .map(PlanPeriod::getPlanMonth).collect(Collectors.toList());
    }

    public static LocalDate deadline(int year, int month)
    {
        return YearMonth.of(year, month).atEndOfMonth();
    }

    public static boolean isCompletedFocus(String focus)
    {
        return "本周新增".equals(focus) || "历史完成".equals(focus);
    }

    public static boolean isPlannedFocus(String focus)
    {
        return focus != null && !isCompletedFocus(focus) && FOCUS_OPTIONS.contains(focus);
    }

    /** 客服特殊约定：下周完成默认下一自然周周五，仍可手工修改。 */
    public static LocalDate expectedCompletionDate(String focus, LocalDate today)
    {
        return switch (focus == null ? "" : focus)
        {
            case "预计下周完成" -> today.with(java.time.DayOfWeek.MONDAY).plusDays(11);
            case "预计本月完成" -> YearMonth.from(today).atEndOfMonth();
            case "预计下月完成" -> YearMonth.from(today).plusMonths(1).atEndOfMonth();
            case "预计本季完成" -> YearMonth.of(today.getYear(), ((today.getMonthValue() - 1) / 3 + 1) * 3).atEndOfMonth();
            default -> null;
        };
    }

    public static String taskStatus(LocalDate today, LocalDate dispatchDate,
                                    LocalDate deadline, String focus, boolean activated)
    {
        if (isCompletedFocus(focus)) return "已完成";
        if (!activated && dispatchDate != null && today.isBefore(dispatchDate)) return "未激活";
        return deadline != null && today.isAfter(deadline) ? "已超期" : "待完成";
    }

    public static String taskStatus(LocalDate today, com.ruoyi.system.domain.CrmCustomerServiceDone task)
    {
        java.time.ZoneId zone = java.time.ZoneId.of("Asia/Shanghai");
        LocalDate dispatch = task.getDispatchDate() == null ? null
            : java.time.Instant.ofEpochMilli(task.getDispatchDate().getTime()).atZone(zone).toLocalDate();
        LocalDate deadline = task.getDeadlineDate() == null ? null
            : java.time.Instant.ofEpochMilli(task.getDeadlineDate().getTime()).atZone(zone).toLocalDate();
        return taskStatus(today, dispatch, deadline, task.getFocus(), task.getActivatedAt() != null);
    }

    public static String completionFocus(LocalDate completionDate, LocalDate today)
    {
        LocalDate weekStart = today.with(java.time.DayOfWeek.MONDAY);
        return !completionDate.isBefore(weekStart) && !completionDate.isAfter(today)
            ? "本周新增" : "历史完成";
    }

    /** 未完成计划的关注标识：截止月之前关注本季，进入截止月后关注本月。 */
    public static String plannedFocus(LocalDate today, LocalDate deadline)
    {
        if (today == null || deadline == null || today.isAfter(deadline)) return "";
        return YearMonth.from(today).equals(YearMonth.from(deadline))
            ? "预计本月完成" : "预计本季完成";
    }

    public static String systemTaskKey(Long requirementId, String serviceType, int year, int sequence)
    {
        return requirementId + ":" + serviceType + ":" + year + ":" + sequence;
    }

    public static final class PlanPeriod
    {
        private final int sequence;
        private final int planMonth;
        private final LocalDate dispatchDate;
        private final LocalDate deadline;

        private PlanPeriod(int sequence, int planMonth, LocalDate dispatchDate, LocalDate deadline)
        {
            this.sequence = sequence;
            this.planMonth = planMonth;
            this.dispatchDate = dispatchDate;
            this.deadline = deadline;
        }

        public int getSequence() { return sequence; }
        public int getPlanMonth() { return planMonth; }
        public LocalDate getDispatchDate() { return dispatchDate; }
        public LocalDate getDeadline() { return deadline; }
    }
}
