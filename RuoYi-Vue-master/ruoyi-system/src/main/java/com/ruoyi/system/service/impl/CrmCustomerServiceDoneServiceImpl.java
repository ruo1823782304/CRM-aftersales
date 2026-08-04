package com.ruoyi.system.service.impl;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.service.ICrmCustomerServiceDoneService;
import com.ruoyi.system.service.ICrmDispatchService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 客户服务已完成Service业务层处理
 */
@Service
public class CrmCustomerServiceDoneServiceImpl implements ICrmCustomerServiceDoneService
{
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private CrmCustomerServiceDoneMapper doneMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private ICrmDispatchService dispatchService;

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
        LocalDate today = LocalDate.now(CRM_ZONE);
        validateCompletionTime(done.getCompletionTime(), today);
        refreshFocusOnFriday(done, today);
        if (done.getRemainingIssues() != null && done.getRemainingIssues().length() > 1000)
        {
            throw new IllegalArgumentException("遗留事项不能超过1000字");
        }
        fillResponsibleUserId(done);
        done.setCreateTime(DateUtils.getNowDate());
        int rows = doneMapper.insertDone(done);
        if (rows > 0) dispatchService.syncCompletedServiceTask(done);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int update(CrmCustomerServiceDone done)
    {
        LocalDate today = LocalDate.now(CRM_ZONE);
        validateCompletionTime(done.getCompletionTime(), today);
        refreshFocusOnFriday(done, today);
        if (done.getRemainingIssues() != null && done.getRemainingIssues().length() > 1000)
        {
            throw new IllegalArgumentException("遗留事项不能超过1000字");
        }
        CrmCustomerServiceDone cur = doneMapper.selectById(done.getId());
        if (cur != null)
        {
            done.setResponsible(cur.getResponsible());
            done.setResponsibleUserId(cur.getResponsibleUserId());
        }
        done.setUpdateTime(DateUtils.getNowDate());
        int rows = doneMapper.updateDone(done);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    /** 每周五 01:35（上海时区）刷新全部已有记录；周五稍后新增/修改的数据由写入逻辑同步计算。 */
    @Scheduled(cron = "0 35 1 * * FRI", zone = "Asia/Shanghai")
    public void refreshFocusWeekly()
    {
        refreshFocusForFriday(LocalDate.now(CRM_ZONE));
    }

    void refreshFocusForFriday(LocalDate friday)
    {
        LocalDate weekStart = friday.with(DayOfWeek.MONDAY);
        doneMapper.refreshFocusWeekly(toDate(weekStart), toDate(friday));
    }

    private void refreshFocusOnFriday(CrmCustomerServiceDone done, LocalDate today)
    {
        if (done == null || today.getDayOfWeek() != DayOfWeek.FRIDAY || done.getCompletionTime() == null)
        {
            return;
        }
        done.setFocus(calculateFridayFocus(done.getCompletionTime(), today));
    }

    static String calculateFridayFocus(java.util.Date completionTime, LocalDate friday)
    {
        LocalDate completionDate = toLocalDate(completionTime);
        LocalDate weekStart = friday.with(DayOfWeek.MONDAY);
        return !completionDate.isBefore(weekStart) && !completionDate.isAfter(friday)
                ? "本周新增" : "历史完成";
    }

    static void validateCompletionTime(java.util.Date completionTime, LocalDate today)
    {
        if (completionTime != null && toLocalDate(completionTime).isAfter(today))
        {
            throw new IllegalArgumentException("完成时间不能晚于今天");
        }
    }

    private static LocalDate toLocalDate(java.util.Date date)
    {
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
