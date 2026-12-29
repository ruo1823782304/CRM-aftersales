package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.service.ICrmCustomerServiceDoneService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.CrmFridayRefreshTask;
import com.ruoyi.system.service.CrmFieldMaintenanceService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner;
import com.ruoyi.system.utils.CrmFridayRefreshPolicy;

/**
 * 客户服务已完成Service业务层处理
 */
@Service
public class CrmCustomerServiceDoneServiceImpl implements ICrmCustomerServiceDoneService, CrmFridayRefreshTask
{
    @Autowired(required = false)
    private CrmFieldMaintenanceService fieldMaintenance;
    private static final Logger log = LoggerFactory.getLogger(CrmCustomerServiceDoneServiceImpl.class);
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private CrmCustomerServiceDoneMapper doneMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private CrmCustomerServiceTaskService taskService;

    @Override
    public List<CrmCustomerServiceDone> selectList(CrmCustomerServiceDone query)
    {
        return doneMapper.selectList(query);
    }

    @Override
    public CrmCustomerServiceDone selectById(Long id)
    {
        return doneMapper.selectById(id);
    }

    @Override
    public List<CrmCustomerServiceDone> selectByIds(Long[] ids)
    {
        return doneMapper.selectByIds(ids);
    }

    @Override
    @Transactional
    public int insert(CrmCustomerServiceDone done)
    {
        return insertInternal(done, false);
    }

    @Override
    @Transactional
    public int importRow(CrmCustomerServiceDone done)
    {
        return insertInternal(done, true);
    }

    private int insertInternal(CrmCustomerServiceDone done, boolean imported)
    {
        done.setCustomerName(CrmCustomerNames.require(done.getCustomerName()));
        return save(done, imported, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int update(CrmCustomerServiceDone done)
    {
        return save(done, false, true);
    }

    private int save(CrmCustomerServiceDone done, boolean imported, boolean editing)
    {
        LocalDateTime now = CrmFridayRefreshPolicy.now();
        LocalDate today = now.toLocalDate();
        boolean expectedTimeSpecified = done.isExpectedCompletionTimeSpecified();
        if (fieldMaintenance == null || !fieldMaintenance.validateConfigured("customerServiceDone", "focus", done.getFocus())) validateFocusPresent(done);
        validateCompletionDetails(done, isCompletedFocus(done.getFocus()));
        validateCompletionTime(done.getCompletionTime(), today);
        validateVisitDetails(done);
        if (done.getRemainingIssues() != null && done.getRemainingIssues().length() > 1000)
            throw new IllegalArgumentException("遗留事项不能超过1000字");
        validateBusinessKey(done);
        CrmCustomerServiceDone original = editing && done.getId() != null ? doneMapper.selectById(done.getId()) : null;
        if (editing && original == null) throw new IllegalArgumentException("记录不存在，请刷新后重试");
        if (original != null)
        {
            assertWritable(original);
            if (!java.util.Objects.equals(original.getServiceType(), done.getServiceType()))
                throw new IllegalArgumentException("服务类型不可修改");
        }
        else done.setId(null); // 新增及导入不接受调用方提供的数据库身份。
        String requestedResponsible = trim(done.getResponsible());
        Long requestedResponsibleUserId = done.getResponsibleUserId();
        boolean responsibleChanged = original != null
            && !java.util.Objects.equals(requestedResponsible, trim(original.getResponsible()));
        taskService.matchPlanning(done);
        if (responsibleChanged)
            taskService.reassignRequirement(done.getServiceRequirementId(), requestedResponsible, requestedResponsibleUserId);
        CrmCustomerServiceDone target = doneMapper.selectByBusinessKey(done);
        if (done.getSystemTaskKey() != null)
        {
            CrmCustomerServiceDone planned = doneMapper.selectBySystemTaskKey(done.getSystemTaskKey());
            if (planned != null && !java.util.Objects.equals(planned.getId(), done.getId()))
            {
                if (target != null && !java.util.Objects.equals(target.getId(), planned.getId()))
                    throw new IllegalArgumentException("同一计划存在多条记录，请先执行存量对账");
                target = planned;
            }
        }
        if (target != null)
        {
            assertWritable(target);
            if (editing) throw new IllegalArgumentException("修改后的主键已被另一条记录使用，请通过导入更新该记录");
            done.setId(target.getId());
        }
        CrmCustomerServiceDone existingPlan = target == null ? original : target;
        if (done.getServiceRequirementId() == null && existingPlan != null && existingPlan.getSystemTaskKey() != null
            && java.util.Objects.equals(done.getCustomerName(), existingPlan.getCustomerName())
            && java.util.Objects.equals(done.getServiceType(), existingPlan.getServiceType())
            && java.util.Objects.equals(done.getPlanYear(), existingPlan.getPlanYear())
            && java.util.Objects.equals(done.getPlanSequence(), existingPlan.getPlanSequence()))
        {
            // 计划修改尚未重新确认时，继续使用已正式生成的计划。
            done.setServiceRequirementId(existingPlan.getServiceRequirementId());
            done.setSystemTaskKey(existingPlan.getSystemTaskKey());
            done.setPlanMonth(existingPlan.getPlanMonth());
            done.setDispatchDate(existingPlan.getDispatchDate());
            done.setDeadlineDate(existingPlan.getDeadlineDate());
            done.setResponsible(existingPlan.getResponsible());
            done.setResponsibleUserId(existingPlan.getResponsibleUserId());
        }
        if (done.getServiceRequirementId() == null && original != null)
        {
            done.setResponsible(original.getResponsible());
            done.setResponsibleUserId(original.getResponsibleUserId());
        }
        if (responsibleChanged)
        {
            done.setResponsible(requestedResponsible);
            done.setResponsibleUserId(requestedResponsibleUserId);
        }
        fillResponsibleUserId(done);
        assertWritable(done);
        CrmCustomerServiceDone previous = target == null ? original : target;
        if (imported && previous != null)
        {
            if (done.getDispatchDate() == null) done.setDispatchDate(previous.getDispatchDate());
            if (done.getDeadlineDate() == null) done.setDeadlineDate(previous.getDeadlineDate());
            preserveBlankVisitImportFields(done, previous);
        }
        if (!isCompletedFocus(done.getFocus()) && (done.getDispatchDate() == null || done.getDeadlineDate() == null))
            throw new IllegalArgumentException("预计类记录未匹配到计划，请填写下发日期和截止日期");
        if (done.getDispatchDate() != null && done.getDeadlineDate() != null
            && done.getDispatchDate().after(done.getDeadlineDate()))
            throw new IllegalArgumentException("下发日期不能晚于截止日期");
        done.setActivatedAt(previous != null && previous.getActivatedAt() != null ? previous.getActivatedAt() : DateUtils.getNowDate());
        boolean recalculate = imported && isCompletedFocus(done.getFocus())
            && CrmFridayRefreshPolicy.shouldRecalculateImport(now, done.getFocus(), "历史完成");
        applyCompletionRules(done, today, recalculate);
        prepareExpectedCompletionTime(done, previous, today, expectedTimeSpecified);
        done.setUpdateTime(DateUtils.getNowDate());
        int rows;
        if (done.getId() != null) rows = doneMapper.updateDone(done);
        else
        {
            done.setCreateTime(DateUtils.getNowDate());
            try { rows = doneMapper.insertDone(done); }
            catch (org.springframework.dao.DuplicateKeyException conflict)
            {
                done.setId(null);
                CrmCustomerServiceDone concurrent = doneMapper.selectByBusinessKey(done);
                if (concurrent == null) throw conflict;
                assertWritable(concurrent);
                if (imported) preserveBlankVisitImportFields(done, concurrent);
                prepareExpectedCompletionTime(done, concurrent, today, expectedTimeSpecified);
                done.setId(concurrent.getId());
                rows = doneMapper.updateDone(done);
            }
        }
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    private static void prepareExpectedCompletionTime(CrmCustomerServiceDone done, CrmCustomerServiceDone previous,
                                                      LocalDate today, boolean specified)
    {
        if (!specified)
        {
            LocalDate defaultDate = CrmCustomerServiceTaskPlanner.expectedCompletionDate(done.getFocus(), today);
            if (defaultDate != null && (previous == null || !java.util.Objects.equals(previous.getFocus(), done.getFocus())))
                done.setExpectedCompletionTime(toDate(defaultDate));
            else done.setExpectedCompletionTime(previous == null ? null : previous.getExpectedCompletionTime());
        }
        clearExpiredExpectedCompletionTime(done, today);
    }

    static void clearExpiredExpectedCompletionTime(CrmCustomerServiceDone done, LocalDate today)
    {
        LocalDate expected = toLocalDate(done.getExpectedCompletionTime());
        if (expected != null && expected.isBefore(today)) done.setExpectedCompletionTime(null);
    }

    void assertWritable(CrmCustomerServiceDone row)
    {
        java.util.Set<Long> scope = com.ruoyi.system.utils.CrmDataScopeUtils.getRoleTierWritableUserIds();
        Long owner = row.getResponsibleUserId();
        if (owner == null) owner = CrmResponsibleUserUtils.resolveUserIdByNickName(row.getResponsible());
        if (scope != null && !com.ruoyi.system.utils.CrmDataScopeUtils.isOperable(scope, owner))
            throw new IllegalArgumentException("无权修改该客户经理的记录或匹配任务");
    }

    /** 每日零点刷新激活及超期状态；周五归类仍由统一调度器执行。 */
    @Scheduled(cron = "0 0 0 * * *", zone = "Asia/Shanghai")
    public void refreshDailyTaskStatuses()
    {
        LocalDate today = LocalDate.now(CRM_ZONE);
        doneMapper.clearExpiredExpectedCompletionTimes(toDate(today));
        taskService.generateDueTasks(today);
        taskService.refreshTaskStatuses(today);
    }

    @Override
    public int order()
    {
        return 70;
    }

    @Override
    public String moduleName()
    {
        return "客户服务已完成";
    }

    @Override
    @Transactional
    public void refreshFriday(LocalDate friday)
    {
        taskService.generateDueTasks(friday);
        taskService.refreshTaskStatuses(friday);
        refreshFocusForFriday(friday);
    }

    /**
     * 补丁上线并重启后立即执行一次存量对账，不必等待次日定时任务。
     * 对账只回填有对应完成记录的空任务并补齐到期差额，重复执行保持幂等。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void reconcileCustomerServiceTasksAfterStartup()
    {
        LocalDate today = LocalDate.now(CRM_ZONE);
        try
        {
            doneMapper.clearExpiredExpectedCompletionTimes(toDate(today));
            taskService.generateDueTasks(today);
            taskService.refreshTaskStatuses(today);
        }
        catch (Exception e)
        {
            // 不阻断整个系统启动；保留错误日志，次日定时任务还会再次尝试。
            log.error("启动后客户服务任务存量对账失败", e);
        }
    }

    void refreshFocusForFriday(LocalDate friday)
    {
        LocalDate weekStart = friday.with(DayOfWeek.MONDAY);
        doneMapper.refreshCompletionFocus(toDate(weekStart), toDate(friday), null, true);
    }

    private void applyCompletionRules(CrmCustomerServiceDone done, LocalDate today, boolean recalculateFocus)
    {
        if (done == null)
        {
            return;
        }
        LocalDate completionDate = toLocalDate(done.getCompletionTime());
        if (completionDate != null)
        {
            if (recalculateFocus)
            {
                done.setFocus(CrmCustomerServiceTaskPlanner.completionFocus(completionDate, today));
            }
        }
        done.setTaskStatus(CrmCustomerServiceTaskPlanner.taskStatus(today, done));
    }

    static String calculateFridayFocus(java.util.Date completionTime, LocalDate friday)
    {
        LocalDate completionDate = toLocalDate(completionTime);
        return CrmCustomerServiceTaskPlanner.completionFocus(completionDate, friday);
    }

    static void validateCompletionTime(java.util.Date completionTime, LocalDate today)
    {
        if (completionTime != null && toLocalDate(completionTime).isAfter(today))
        {
            throw new IllegalArgumentException("完成时间不能晚于今天");
        }
    }

    private void validateCompletionDetails(CrmCustomerServiceDone done, boolean required)
    {
        if (done == null) throw new IllegalArgumentException("客户服务完成信息不能为空");
        if (blank(done.getCustomerName())) throw new IllegalArgumentException("请填写客户名称");
        if (blank(done.getResponsible())) throw new IllegalArgumentException("请填写客户经理");
        if (blank(done.getFocus())) throw new IllegalArgumentException("请选择关注标识");
        if (blank(done.getServiceType())) throw new IllegalArgumentException("请选择服务类型");
        if (!required)
        {
            if (done.getCompletionTime() != null) throw new IllegalArgumentException("有完成时间时，关注标识请选择本周新增或历史完成");
            return;
        }
        if (done.getCompletionTime() == null) throw new IllegalArgumentException("请选择完成时间");
        if (!"回访".equals(trim(done.getServiceType())) || !blank(done.getCompletionMethod()))
        {
            String completionMethod = trim(done.getCompletionMethod());
            boolean configuredMethod = fieldMaintenance != null
                && fieldMaintenance.validateConfigured("customerServiceDone", "completionMethod", completionMethod);
            if (blank(completionMethod) || (!configuredMethod && !"现场".equals(completionMethod) && !"远程".equals(completionMethod)))
                throw new IllegalArgumentException("请选择完成方式（现场或远程）");
            done.setCompletionMethod(completionMethod);
        }
        done.setContact(trim(done.getContact()));
        if (blank(done.getContact())) throw new IllegalArgumentException("请填写客户对接人");
    }

    private void preserveBlankVisitImportFields(CrmCustomerServiceDone done, CrmCustomerServiceDone previous)
    {
        if (previous == null || !"回访".equals(done.getServiceType())) return;
        if (done.getCompletionMethod() == null) done.setCompletionMethod(previous.getCompletionMethod());
        if (!done.isVisitDetailsSpecified()) return;
        if (done.getVisitContactPerson() == null) done.setVisitContactPerson(previous.getVisitContactPerson());
        if (done.getVisitContactLevel() == null) done.setVisitContactLevel(previous.getVisitContactLevel());
        if (done.getVisitContactDepartment() == null) done.setVisitContactDepartment(previous.getVisitContactDepartment());
        if (done.getVisitContactMethod() == null) done.setVisitContactMethod(previous.getVisitContactMethod());
        if (done.getVisitEmailContent() == null) done.setVisitEmailContent(previous.getVisitEmailContent());
    }

    private void validateVisitDetails(CrmCustomerServiceDone done)
    {
        if (!"回访".equals(trim(done.getServiceType())) || !done.isVisitDetailsSpecified()) return;
        done.setVisitContactPerson(visitText(done.getVisitContactPerson(), 200, "接触人员"));
        done.setVisitContactLevel(visitText(done.getVisitContactLevel(), 100, "级别"));
        done.setVisitContactDepartment(visitText(done.getVisitContactDepartment(), 200, "部门"));
        done.setVisitContactMethod(visitText(done.getVisitContactMethod(), 100, "接触形式"));
        done.setVisitEmailContent(visitText(done.getVisitEmailContent(), 10000, "回访邮件内容"));
    }

    private String visitText(String value, int max, String label)
    {
        String text = trim(value);
        if (text != null && text.length() > max) throw new IllegalArgumentException(label + "不能超过" + max + "字");
        return text;
    }

    private void validateBusinessKey(CrmCustomerServiceDone done)
    {
        if (done.getPlanYear() == null || done.getPlanYear() < 1000 || done.getPlanYear() > 9999)
            throw new IllegalArgumentException("请填写有效的计划年份");
        if (done.getPlanSequence() == null || done.getPlanSequence() < 1)
            throw new IllegalArgumentException("服务次数必须为正整数");
        done.setCustomerName(done.getCustomerName().trim());
        done.setServiceType(done.getServiceType().trim());
    }

    static void validateFocusPresent(CrmCustomerServiceDone done)
    {
        if (done == null || blank(done.getFocus())) throw new IllegalArgumentException("请选择关注标识");
        done.setFocus(done.getFocus().trim());
        if (!CrmCustomerServiceTaskPlanner.FOCUS_OPTIONS.contains(done.getFocus()))
            throw new IllegalArgumentException("关注标识无效，请从现有选项中选择");
    }

    private static boolean isCompletedFocus(String focus)
    {
        return CrmCustomerServiceTaskPlanner.isCompletedFocus(focus);
    }

    private static boolean blank(String value)
    {
        return value == null || value.trim().isEmpty();
    }

    private static String trim(String value)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static LocalDate toLocalDate(java.util.Date date)
    {
        if (date == null) return null;
        return Instant.ofEpochMilli(date.getTime()).atZone(CRM_ZONE).toLocalDate();
    }

    private static java.util.Date toDate(LocalDate date)
    {
        return java.util.Date.from(date.atStartOfDay(CRM_ZONE).toInstant());
    }

    @Override
    public int deleteByIds(Long[] ids)
    {
        int rows = doneMapper.deleteByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    private void fillResponsibleUserId(CrmCustomerServiceDone done)
    {
        if (done == null || done.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(done.getResponsible());
        if (userId != null)
        {
            done.setResponsibleUserId(userId);
        }
    }

}
