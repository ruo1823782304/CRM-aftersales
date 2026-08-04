package com.ruoyi.system.service.impl;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import com.ruoyi.system.domain.CrmProjectHandover;
import com.ruoyi.system.mapper.CrmProjectHandoverMapper;
import com.ruoyi.system.service.ICrmProjectHandoverService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 结项转售后Service业务层处理
 */
@Service
public class CrmProjectHandoverServiceImpl implements ICrmProjectHandoverService
{
    @Autowired
    private CrmProjectHandoverMapper handoverMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Override
    public List<CrmProjectHandover> selectList(CrmProjectHandover query)
    {
        return handoverMapper.selectList(query);
    }

    @Override
    public CrmProjectHandover selectById(Long id)
    {
        return handoverMapper.selectById(id);
    }

    @Override
    public List<CrmProjectHandover> selectByIds(Long[] ids)
    {
        return handoverMapper.selectByIds(ids);
    }

    @Override
    public int insert(CrmProjectHandover handover)
    {
        fillResponsibleUserId(handover);
        fillDefaultAdjustType(handover);
        handover.setCreateTime(DateUtils.getNowDate());
        int rows = handoverMapper.insertHandover(handover);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "handover", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int update(CrmProjectHandover handover)
    {
        fillResponsibleUserId(handover);
        handover.setUpdateTime(DateUtils.getNowDate());
        int rows = handoverMapper.updateHandover(handover);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "handover", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteByIds(Long[] ids)
    {
        int rows = handoverMapper.deleteByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "handover", rows); } catch (Exception ignored) {}
        return rows;
    }

    /** 每周五 01:40 以“上周五（含）至本周五（不含）”窗口刷新关注标识。 */
    @Scheduled(cron = "0 40 1 * * FRI", zone = "Asia/Shanghai")
    public void refreshAdjustTypeWeekly()
    {
        LocalDate thisFriday = LocalDate.now(ZoneId.of("Asia/Shanghai"))
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        refreshAdjustTypes(thisFriday);
    }

    void refreshAdjustTypes(LocalDate thisFriday)
    {
        LocalDate[] window = adjustTypeWindow(thisFriday);
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        Date weekStart = Date.from(window[0].atStartOfDay(zone).toInstant());
        Date weekEnd = Date.from(window[1].atStartOfDay(zone).toInstant());
        handoverMapper.refreshAdjustTypes(weekStart, weekEnd);
    }

    static LocalDate[] adjustTypeWindow(LocalDate thisFriday)
    {
        return new LocalDate[]{thisFriday.minusWeeks(1), thisFriday};
    }

    /**
     * 导入 upsert：按 客户名称+项目名称 复合主键去重；任一为空时直接新增
     */
    @Override
    public int upsert(CrmProjectHandover handover)
    {
        fillResponsibleUserId(handover);
        String customerName = handover.getCustomerName();
        String projectName = handover.getProjectName();
        int rows;
        if (customerName != null && !customerName.isEmpty()
                && projectName != null && !projectName.isEmpty()) {
            CrmProjectHandover existing = handoverMapper.selectByCustomerAndProjectName(customerName, projectName);
            if (existing != null) {
                handover.setId(existing.getId());
                rows = handoverMapper.updateHandover(handover);
                try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "handover", rows); } catch (Exception ignored) {}
                return rows;
            }
        }
        handover.setCreateTime(DateUtils.getNowDate());
        rows = handoverMapper.insertHandover(handover);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "handover", rows); } catch (Exception ignored) {}
        return rows;
    }

    private void fillDefaultAdjustType(CrmProjectHandover handover)
    {
        if (handover != null && (handover.getAdjustType() == null || handover.getAdjustType().trim().isEmpty()))
        {
            handover.setAdjustType("本周新增");
        }
    }

    private void fillResponsibleUserId(CrmProjectHandover handover)
    {
        if (handover == null || handover.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(handover.getServiceManager());
        if (userId != null)
        {
            handover.setResponsibleUserId(userId);
        }
    }
}
