package com.ruoyi.system.service.impl;

import java.time.Instant;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.mapper.CrmCustomerServiceMapper;
import com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner;
import com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner.PlanPeriod;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/** 客户服务要求到月度任务的生成、调整、历史关联和状态刷新。 */
@Service
public class CrmCustomerServiceTaskService
{
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private CrmCustomerServiceMapper serviceMapper;

    @Autowired
    private CrmCustomerServiceDoneMapper doneMapper;

    public Map<String, Object> previewYear(int year)
    {
        LocalDate today = LocalDate.now(CRM_ZONE);
        return analyze(year, scopedRequirements(serviceMapper.selectAllForYear(year))).summary(today);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generateYear(int year)
    {
        LocalDate today = LocalDate.now(CRM_ZONE);
        List<CrmCustomerService> requirements = scopedRequirements(serviceMapper.selectAllForYear(year));
        PlanAnalysis analysis = analyze(year, requirements);
        reconcileObsoleteTasks(year, requirements, today);
        ApplyResult applied = applyAnalysis(analysis, year, today);
        SysUser operator = currentOperator();
        int confirmed = serviceMapper.confirmYear(year,
            operator == null ? null : operator.getUserId(),
            operator == null ? null : operator.getNickName(), ownerFilter());
        // 管理员主动正式生成/重新生成年度任务属于显式重算入口：即使不是周五，
        // 也按操作当天重新归类该年度真实完成记录；每日自动补任务不走此例外。
        int focusRecalculated = doneMapper.refreshCompletionFocus(
            toDate(today.with(DayOfWeek.MONDAY)), toDate(today), year, false, ownerFilter());
        Map<String, Object> result = analysis.summary(today);
        result.put("createdCount", applied.created);
        result.put("linkedCount", applied.linked);
        result.put("replacedTaskCount", applied.replaced);
        result.put("confirmedRequirementCount", confirmed);
        result.put("focusRecalculatedCount", focusRecalculated);
        return result;
    }

    /** 补齐已确认年度全量任务，未来任务保持未激活。 */
    @Transactional(rollbackFor = Exception.class)
    public int generateDueTasks(LocalDate today)
    {
        Map<Integer, List<CrmCustomerService>> byYear = new LinkedHashMap<>();
        for (CrmCustomerService requirement : safeList(serviceMapper.selectConfirmedThroughYear(9999)))
        {
            if (requirement.getServiceYear() == null) continue;
            byYear.computeIfAbsent(requirement.getServiceYear(), key -> new ArrayList<>()).add(requirement);
        }
        int created = 0;
        for (Map.Entry<Integer, List<CrmCustomerService>> entry : byYear.entrySet())
        {
            PlanAnalysis analysis = analyze(entry.getKey(), entry.getValue());
            created += applyAnalysis(analysis, entry.getKey(), today).created;
        }
        return created;
    }

    /** 补齐已确认要求的全量计划任务。 */
    @Transactional(rollbackFor = Exception.class)
    public int generateDueTasksForRequirement(CrmCustomerService requirement, LocalDate today)
    {
        if (requirement == null || requirement.getServiceYear() == null
            || !Integer.valueOf(1).equals(requirement.getTaskConfirmed())) return 0;
        PlanAnalysis analysis = analyze(requirement.getServiceYear(),
            Collections.singletonList(requirement));
        return applyAnalysis(analysis, requirement.getServiceYear(), today).created;
    }

    /** 频次变化保留业务数据，记录变更并要求重新正式生成。 */
    @Transactional(rollbackFor = Exception.class)
    public void reconcileFrequencyChange(CrmCustomerService before, CrmCustomerService after, LocalDate today)
    {
        if (before == null || after == null || after.getId() == null) return;
        Map<String, Integer> oldFrequencies = frequencies(before);
        Map<String, Integer> newFrequencies = frequencies(after);
        SysUser operator = currentOperator();
        Long operatorId = operator == null ? null : operator.getUserId();
        String operatorName = operator == null ? null : operator.getNickName();

        boolean changed = false;
        for (String serviceType : newFrequencies.keySet())
        {
            Integer oldFrequency = normalizeFrequency(oldFrequencies.get(serviceType));
            Integer newFrequency = normalizeFrequency(newFrequencies.get(serviceType));
            if (Objects.equals(oldFrequency, newFrequency)) continue;
            changed = true;

            doneMapper.insertFrequencyLog(after.getId(), serviceType, oldFrequency, newFrequency,
                operatorId, operatorName);
        }
        if (changed) serviceMapper.markUnconfirmed(after.getId());
    }

    public int refreshTaskStatuses(LocalDate today)
    {
        int changed = 0;
        for (CrmCustomerServiceDone task : doneMapper.selectTasksForStatusRefresh())
        {
            String status = CrmCustomerServiceTaskPlanner.taskStatus(today, task);
            if (!status.equals(task.getTaskStatus()) || (task.getActivatedAt() == null && !"未激活".equals(status)))
            {
                changed += doneMapper.updateTaskStatus(task.getId(), status);
            }
        }
        return changed;
    }

    private ApplyResult applyAnalysis(PlanAnalysis analysis, int year, LocalDate today)
    {
        ApplyResult result = new ApplyResult();
        for (TaskSpec spec : analysis.tasks)
        {
            if (spec.completion != null)
            {
                CrmCustomerServiceDone planning = buildTask(spec.requirement, spec.serviceType,
                    year, spec.period, today);
                copyPlanning(planning, spec.completion);
                copyTaskIdentity(planning, spec.completion);
                if (synchronizeCompletion(spec.completion) != 1)
                {
                    throw new IllegalStateException("历史完成记录状态已变化，请重新预览后再生成");
                }
                if (spec.existing != null) result.replaced++;
                result.linked++;
            }
            else if (spec.existing == null)
            {
                result.created += insertSystemTask(spec.requirement, spec.serviceType,
                    year, spec.period, today);
            }
            else
            {
                refreshExistingPlanning(spec, year, today);
            }
        }
        return result;
    }

    private int insertSystemTask(CrmCustomerService requirement, String serviceType,
                                 int year, PlanPeriod period, LocalDate today)
    {
        int sequence = period.getSequence();
        String key = CrmCustomerServiceTaskPlanner.systemTaskKey(requirement.getId(), serviceType, year, sequence);
        if (doneMapper.selectBySystemTaskKey(key) != null) return 0;
        CrmCustomerServiceDone task = buildTask(requirement, serviceType, year, period, today);
        CrmCustomerServiceDone existingBusiness = doneMapper.selectByBusinessKey(task);
        if (existingBusiness != null)
        {
            copyPlanning(task, existingBusiness);
            copyTaskIdentity(task, existingBusiness);
            existingBusiness.setActivatedAt(existingBusiness.getActivatedAt() == null ? new Date() : existingBusiness.getActivatedAt());
            existingBusiness.setTaskStatus(CrmCustomerServiceTaskPlanner.taskStatus(today, existingBusiness));
            existingBusiness.setUpdateTime(new Date());
            doneMapper.updateDone(existingBusiness);
            return 0;
        }
        try
        {
            return doneMapper.insertDone(task);
        }
        catch (DuplicateKeyException ignored)
        {
            return 0;
        }
    }

    private CrmCustomerServiceDone buildTask(CrmCustomerService requirement, String serviceType,
                                             int year, PlanPeriod period,
                                             LocalDate today)
    {
        CrmCustomerServiceDone task = new CrmCustomerServiceDone();
        task.setServiceRequirementId(requirement.getId());
        task.setResponsible(requirement.getResponsible());
        task.setResponsibleUserId(requirement.getResponsibleUserId());
        task.setCustomerName(requirement.getCustomerName());
        task.setServiceType(serviceType);
        task.setPlanYear(year);
        task.setPlanMonth(period.getPlanMonth());
        task.setPlanSequence(period.getSequence());
        task.setDispatchDate(toDate(period.getDispatchDate()));
        task.setDeadlineDate(toDate(period.getDeadline()));
        task.setFocus(CrmCustomerServiceTaskPlanner.plannedFocus(today, period.getDeadline()));
        LocalDate expected = CrmCustomerServiceTaskPlanner.expectedCompletionDate(task.getFocus(), today);
        if (expected != null && !today.isBefore(period.getDispatchDate())) task.setExpectedCompletionTime(toDate(expected));
        if (!today.isBefore(period.getDispatchDate())) task.setActivatedAt(toDate(period.getDispatchDate()));
        task.setTaskStatus(CrmCustomerServiceTaskPlanner.taskStatus(today, task));
        task.setSystemTaskKey(CrmCustomerServiceTaskPlanner.systemTaskKey(
            requirement.getId(), serviceType, year, period.getSequence()));
        return task;
    }

    private PlanAnalysis analyze(int year, List<CrmCustomerService> requirements)
    {
        List<CrmCustomerServiceDone> existing = scopedDone(doneMapper.selectAllPlannedForYear(year));
        List<CrmCustomerServiceDone> completed = scopedDone(doneMapper.selectCompletedForYear(year));
        Map<String, CrmCustomerServiceDone> existingByKey = new HashMap<>();
        for (CrmCustomerServiceDone row : existing)
        {
            if (row.getSystemTaskKey() != null) existingByKey.put(row.getSystemTaskKey(), row);
        }

        Set<String> desiredKeys = new HashSet<>();
        for (CrmCustomerService requirement : requirements)
        {
            if (requirement == null || requirement.getId() == null) continue;
            for (Map.Entry<String, Integer> entry : frequencies(requirement).entrySet())
            {
                int frequency = normalizeFrequency(entry.getValue());
                for (int sequence = 1; sequence <= frequency; sequence++)
                {
                    desiredKeys.add(CrmCustomerServiceTaskPlanner.systemTaskKey(
                        requirement.getId(), entry.getKey(), year, sequence));
                }
            }
        }

        Set<Long> alreadyPlannedCompletionIds = new HashSet<>();
        for (CrmCustomerServiceDone row : completed)
        {
            String key = row.getSystemTaskKey();
            CrmCustomerServiceDone planned = key == null ? null : existingByKey.get(key);
            if (row.getId() != null && desiredKeys.contains(key) && planned != null
                && Objects.equals(row.getId(), planned.getId()))
            {
                alreadyPlannedCompletionIds.add(row.getId());
            }
        }

        Map<String, List<CrmCustomerService>> requirementsByCustomer = new HashMap<>();
        for (CrmCustomerService requirement : requirements)
        {
            requirementsByCustomer.computeIfAbsent(normalizeCustomerName(requirement.getCustomerName()),
                key -> new ArrayList<>()).add(requirement);
        }

        Map<String, List<CrmCustomerServiceDone>> completionsByRequirementType = new HashMap<>();
        int unmatchedNoPlan = 0;
        int candidateCount = 0;
        for (CrmCustomerServiceDone row : completed)
        {
            if (row.getId() != null && alreadyPlannedCompletionIds.contains(row.getId())) continue;
            candidateCount++;
            List<CrmCustomerService> matchingRequirements = requirementsByCustomer.get(
                normalizeCustomerName(row.getCustomerName()));
            if (matchingRequirements == null || matchingRequirements.size() != 1)
            {
                unmatchedNoPlan++;
                continue;
            }
            CrmCustomerService requirement = matchingRequirements.get(0);
            String serviceType = normalizeServiceType(row.getServiceType());
            int frequency = normalizeFrequency(frequencies(requirement).get(serviceType));
            if (frequency <= 0)
            {
                unmatchedNoPlan++;
                continue;
            }
            completionsByRequirementType.computeIfAbsent(
                requirementTypeKey(requirement.getId(), serviceType),
                key -> new ArrayList<>()).add(row);
        }
        for (List<CrmCustomerServiceDone> candidates : completionsByRequirementType.values())
        {
            candidates.sort(Comparator
                .comparing(CrmCustomerServiceDone::getCompletionTime, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(row -> row.getId() == null ? Long.MAX_VALUE : row.getId()));
        }

        PlanAnalysis analysis = new PlanAnalysis(completed.size(), requirements.size());
        analysis.alreadyLinkedCount = alreadyPlannedCompletionIds.size();
        analysis.unmatchedNoPlanCount = unmatchedNoPlan;
        for (CrmCustomerService requirement : requirements)
        {
            for (Map.Entry<String, Integer> entry : frequencies(requirement).entrySet())
            {
                int frequency = normalizeFrequency(entry.getValue());
                List<PlanPeriod> periods = CrmCustomerServiceTaskPlanner.planPeriods(year, frequency);
                List<CrmCustomerServiceDone> candidates = completionsByRequirementType.getOrDefault(
                    requirementTypeKey(requirement.getId(), entry.getKey()), new ArrayList<>());

                for (PlanPeriod period : periods)
                {
                    int sequence = period.getSequence();
                    analysis.desiredCount++;
                    String key = CrmCustomerServiceTaskPlanner.systemTaskKey(
                        requirement.getId(), entry.getKey(), year, sequence);
                    CrmCustomerServiceDone existingTask = existingByKey.get(key);
                    CrmCustomerServiceDone linkable = null;
                    List<CrmCustomerServiceDone> exact = candidates.stream()
                        .filter(row -> Objects.equals(row.getPlanSequence(), sequence)).collect(java.util.stream.Collectors.toList());
                    if (exact.size() > 1 || (!exact.isEmpty() && existingTask != null && !replaceable(existingTask)))
                        throw new IllegalStateException("同一计划存在多条业务记录，请核对 " + key + "，记录 "
                            + exact.stream().map(row -> String.valueOf(row.getId())).collect(java.util.stream.Collectors.joining("、")));
                    if (existingTask == null || replaceable(existingTask))
                    {
                        // 明确填写服务次数时精确匹配；只有未填写次数的历史数据按完成时间补位。
                        linkable = candidates.stream()
                            .filter(row -> Objects.equals(row.getPlanSequence(), sequence))
                            .findFirst().orElseGet(() -> candidates.stream()
                                .filter(row -> row.getPlanSequence() == null && row.getCompletionTime() != null
                                    && CrmCustomerServiceTaskPlanner.isCompletedFocus(row.getFocus())).findFirst().orElse(null));
                        if (linkable != null)
                        {
                            candidates.remove(linkable);
                            analysis.linkableCount++;
                            if (existingTask == null) analysis.linkMissingCount++;
                            else analysis.replaceExistingCount++;
                        }
                    }
                    if (existingTask == null && linkable == null)
                    {
                        analysis.newTaskCount++;
                    }
                    analysis.tasks.add(new TaskSpec(requirement, entry.getKey(), frequency,
                        period, existingTask, linkable));
                }
                analysis.unmatchedExcessCount += candidates.size();
            }
        }
        analysis.unmatchedCount = Math.max(0, candidateCount - analysis.linkableCount);
        return analysis;
    }

    /** 保存前匹配，不在此处落库；所有入口使用同一套计划归属规则。 */
    public void matchPlanning(CrmCustomerServiceDone done)
    {
        done.setServiceRequirementId(null);
        done.setSystemTaskKey(null);
        done.setPlanMonth(null);
        done.setCustomerName(done.getCustomerName().trim());
        done.setServiceType(normalizeServiceType(done.getServiceType()));
        CrmCustomerService requirement = findConfirmedRequirement(done.getCustomerName(), done.getPlanYear());
        if (requirement == null) return;
        List<PlanPeriod> periods = CrmCustomerServiceTaskPlanner.planPeriods(done.getPlanYear(),
            normalizeFrequency(frequencies(requirement).get(done.getServiceType())));
        int sequence = done.getPlanSequence();
        if (sequence > periods.size()) return;
        CrmCustomerServiceDone planning = buildTask(requirement, done.getServiceType(),
            done.getPlanYear(), periods.get(sequence - 1), LocalDate.now(CRM_ZONE));
        copyPlanning(planning, done);
        copyTaskIdentity(planning, done);
    }

    /** 管理员改派计划任务时同步年度要求，避免每日任务对账恢复旧负责人。 */
    public void reassignRequirement(Long requirementId, String responsible, Long responsibleUserId)
    {
        if (requirementId != null)
            serviceMapper.updateResponsible(requirementId, responsible, responsibleUserId);
    }

    /** 年度对账使用：只将业务记录合入空任务，冲突的业务记录不静默覆盖。 */
    @Transactional(rollbackFor = Exception.class)
    public int synchronizeCompletion(CrmCustomerServiceDone done)
    {
        if (done == null || done.getSystemTaskKey() == null) return 0;
        CrmCustomerServiceDone existing = doneMapper.selectBySystemTaskKey(done.getSystemTaskKey());
        if (existing != null && !Objects.equals(existing.getId(), done.getId()))
        {
            if (!replaceable(existing))
                throw new IllegalStateException("同一计划存在多条业务记录，请核对记录 " + existing.getId() + "、" + done.getId());
            // 先释放旧业务行的唯一键；同一事务失败时完整回滚。
            if (done.getId() != null) doneMapper.deleteByIds(new Long[]{done.getId()});
            done.setId(existing.getId());
        }
        done.setActivatedAt(done.getActivatedAt() == null ? new Date() : done.getActivatedAt());
        done.setTaskStatus(CrmCustomerServiceTaskPlanner.taskStatus(LocalDate.now(CRM_ZONE), done));
        done.setUpdateTime(new Date());
        return doneMapper.updateDone(done);
    }

    private void reconcileObsoleteTasks(int year, List<CrmCustomerService> requirements, LocalDate today)
    {
        Set<String> desired = new HashSet<>();
        for (CrmCustomerService requirement : requirements)
            for (Map.Entry<String, Integer> entry : frequencies(requirement).entrySet())
                for (PlanPeriod period : CrmCustomerServiceTaskPlanner.planPeriods(year, normalizeFrequency(entry.getValue())))
                    desired.add(CrmCustomerServiceTaskPlanner.systemTaskKey(requirement.getId(), entry.getKey(), year, period.getSequence()));
        for (CrmCustomerServiceDone row : scopedDone(doneMapper.selectAllPlannedForYear(year)))
        {
            if (desired.contains(row.getSystemTaskKey())) continue;
            if (replaceable(row) && "未激活".equals(CrmCustomerServiceTaskPlanner.taskStatus(today, row)))
                doneMapper.deleteByIds(new Long[]{row.getId()});
            else
            {
                row.setServiceRequirementId(null);
                row.setSystemTaskKey(null);
                row.setPlanMonth(null);
                row.setUpdateTime(new Date());
                doneMapper.updateDone(row);
            }
        }
    }

    private List<Long> ownerFilter()
    {
        if (com.ruoyi.common.utils.SecurityUtils.getAuthentication() == null) return null;
        Set<Long> ids = com.ruoyi.system.utils.CrmDataScopeUtils.getReadableUserIds(CrmRoleLevelUtils.getCurrentResolvedUser());
        return ids == null ? null : ids.isEmpty() ? Collections.singletonList(-1L) : new ArrayList<>(ids);
    }

    private List<CrmCustomerService> scopedRequirements(List<CrmCustomerService> rows)
    {
        List<Long> owners = ownerFilter();
        return safeList(rows).stream().filter(row -> owners == null || owners.contains(
            com.ruoyi.system.utils.CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()))).collect(java.util.stream.Collectors.toList());
    }

    private List<CrmCustomerServiceDone> scopedDone(List<CrmCustomerServiceDone> rows)
    {
        List<Long> owners = ownerFilter();
        return safeList(rows).stream().filter(row -> owners == null || owners.contains(
            com.ruoyi.system.utils.CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()))).collect(java.util.stream.Collectors.toList());
    }

    private static void copyPlanning(CrmCustomerServiceDone source, CrmCustomerServiceDone target)
    {
        target.setServiceRequirementId(source.getServiceRequirementId());
        target.setPlanYear(source.getPlanYear());
        target.setPlanMonth(source.getPlanMonth());
        target.setPlanSequence(source.getPlanSequence());
        target.setDispatchDate(source.getDispatchDate());
        target.setDeadlineDate(source.getDeadlineDate());
        target.setSystemTaskKey(source.getSystemTaskKey());
    }

    /** 计划归属以年度要求为准，完成方式、时间、对接人等业务字段仍取已完成记录。 */
    private static void copyTaskIdentity(CrmCustomerServiceDone source, CrmCustomerServiceDone target)
    {
        target.setResponsible(source.getResponsible());
        target.setResponsibleUserId(source.getResponsibleUserId());
        target.setCustomerName(source.getCustomerName());
        target.setServiceType(source.getServiceType());
    }

    private void refreshExistingPlanning(TaskSpec spec, int year, LocalDate today)
    {
        CrmCustomerServiceDone planned = buildTask(spec.requirement, spec.serviceType, year, spec.period, today);
        CrmCustomerServiceDone existing = spec.existing;
        copyPlanning(planned, existing);
        copyTaskIdentity(planned, existing);
        if (existing.getActivatedAt() == null) existing.setActivatedAt(planned.getActivatedAt());
        existing.setTaskStatus(CrmCustomerServiceTaskPlanner.taskStatus(today, existing));
        existing.setUpdateTime(new Date());
        doneMapper.updateDone(existing);
    }

    private static boolean replaceable(CrmCustomerServiceDone task)
    {
        return task != null && !CrmCustomerServiceTaskPlanner.isCompletedFocus(task.getFocus())
            && task.getCompletionTime() == null && blank(task.getCompletionMethod())
            && blank(task.getContact()) && task.getVisitEmailFeedbackTime() == null
            && blank(task.getRemainingIssues());
    }

    private static boolean blank(String value) { return value == null || value.trim().isEmpty(); }

    private static Map<String, Integer> frequencies(CrmCustomerService requirement)
    {
        Map<String, Integer> result = new LinkedHashMap<>();
        result.put("回访", requirement.getVisitFreq());
        result.put("巡检", requirement.getInspectionFreq());
        result.put("问题追踪记录表", requirement.getIssueTrackingFreq());
        result.put("服务报告", requirement.getServiceReportFreq());
        return result;
    }

    private static int normalizeFrequency(Integer frequency)
    {
        return frequency == null || frequency < 0 ? 0 : frequency;
    }

    private CrmCustomerService findConfirmedRequirement(String customerName, int year)
    {
        String normalizedCustomer = normalizeCustomerName(customerName);
        CrmCustomerService match = null;
        for (CrmCustomerService requirement : safeList(serviceMapper.selectConfirmedForYear(year)))
        {
            if (!normalizedCustomer.equals(normalizeCustomerName(requirement.getCustomerName()))) continue;
            if (match != null) return null;
            match = requirement;
        }
        return match;
    }

    private static String requirementTypeKey(Long requirementId, String serviceType)
    {
        return String.valueOf(requirementId) + "\u0000" + String.valueOf(serviceType);
    }

    private static String normalizeCustomerName(String value)
    {
        if (value == null) return "";
        StringBuilder normalized = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++)
        {
            char ch = value.charAt(i);
            if (!Character.isWhitespace(ch) && !Character.isSpaceChar(ch)) normalized.append(ch);
        }
        return normalized.toString();
    }

    private static String normalizeServiceType(String value)
    {
        String normalized = normalizeCustomerName(value);
        if ("问题追踪".equals(normalized) || "问题追踪表".equals(normalized)
            || "问题跟踪记录表".equals(normalized)) return "问题追踪记录表";
        if ("服务报告(年)".equals(normalized) || "服务报告（年）".equals(normalized)) return "服务报告";
        return normalized;
    }

    private static <T> List<T> safeList(List<T> rows)
    {
        return rows == null ? Collections.emptyList() : rows;
    }

    private static SysUser currentOperator()
    {
        try
        {
            return CrmRoleLevelUtils.getCurrentResolvedUser();
        }
        catch (RuntimeException ignored)
        {
            return null;
        }
    }

    private static LocalDate toLocalDate(Date value)
    {
        return value == null ? null : Instant.ofEpochMilli(value.getTime()).atZone(CRM_ZONE).toLocalDate();
    }

    private static Date toDate(LocalDate value)
    {
        return Date.from(value.atStartOfDay(CRM_ZONE).toInstant());
    }

    private static final class TaskSpec
    {
        private final CrmCustomerService requirement;
        private final String serviceType;
        private final int frequency;
        private final PlanPeriod period;
        private final CrmCustomerServiceDone existing;
        private final CrmCustomerServiceDone completion;

        private TaskSpec(CrmCustomerService requirement, String serviceType, int frequency,
                         PlanPeriod period, CrmCustomerServiceDone existing,
                          CrmCustomerServiceDone completion)
        {
            this.requirement = requirement;
            this.serviceType = serviceType;
            this.frequency = frequency;
            this.period = period;
            this.existing = existing;
            this.completion = completion;
        }
    }

    private static final class ApplyResult
    {
        private int created;
        private int linked;
        private int replaced;
    }

    private static final class PlanAnalysis
    {
        private int desiredCount;
        private int newTaskCount;
        private int linkableCount;
        private int unmatchedCount;
        private int linkMissingCount;
        private int replaceExistingCount;
        private int unmatchedNoPlanCount;
        private int unmatchedExcessCount;
        private int unmatchedOccupiedCount;
        private final int legacyCount;
        private final int requirementCount;
        private int alreadyLinkedCount;
        private final List<TaskSpec> tasks = new ArrayList<>();

        private PlanAnalysis(int legacyCount, int requirementCount)
        {
            this.legacyCount = legacyCount;
            this.requirementCount = requirementCount;
        }

        private Map<String, Object> summary(LocalDate today)
        {
            int dueTaskCount = 0;
            int futureTaskCount = 0;
            for (TaskSpec task : tasks)
            {
                if (task.existing != null || task.completion != null) continue;
                if (task.period.getDispatchDate().isAfter(today)) futureTaskCount++;
                else dueTaskCount++;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("requirementCount", requirementCount);
            result.put("desiredTaskCount", desiredCount);
            result.put("newTaskCount", newTaskCount);
            result.put("linkableCount", linkableCount);
            result.put("unmatchedCount", unmatchedCount);
            result.put("alreadyLinkedCount", alreadyLinkedCount);
            result.put("pendingTaskCount", dueTaskCount);
            result.put("futureTaskCount", futureTaskCount);
            result.put("unableToLinkCount", unmatchedCount);
            result.put("legacyCount", legacyCount);
            result.put("linkMissingCount", linkMissingCount);
            result.put("replaceExistingCount", replaceExistingCount);
            result.put("unmatchedNoPlanCount", unmatchedNoPlanCount);
            result.put("unmatchedExcessCount", unmatchedExcessCount);
            result.put("unmatchedOccupiedCount", unmatchedOccupiedCount);
            return result;
        }
    }
}
