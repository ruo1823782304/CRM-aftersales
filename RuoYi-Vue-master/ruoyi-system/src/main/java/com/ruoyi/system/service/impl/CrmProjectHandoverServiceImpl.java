package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmProjectHandover;
import com.ruoyi.system.mapper.CrmProjectHandoverMapper;
import com.ruoyi.system.service.ICrmProjectHandoverService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.CrmFridayRefreshTask;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmFridayRefreshPolicy;

/**
 * 结项转售后Service业务层处理
 */
@Service
public class CrmProjectHandoverServiceImpl implements ICrmProjectHandoverService, CrmFridayRefreshTask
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
        handover.setCustomerName(CrmCustomerNames.require(handover.getCustomerName()));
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

    @Override
    public int order()
    {
        return 50;
    }

    @Override
    public String moduleName()
    {
        return "结项转售后";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void refreshFriday(LocalDate thisFriday)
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
        handover.setCustomerName(CrmCustomerNames.require(handover.getCustomerName()));
        fillResponsibleUserId(handover);
        applyFridayImportAdjustType(handover);
        String customerName = handover.getCustomerName();
        String projectName = handover.getProjectName();
        int rows;
        if (customerName != null && !customerName.isEmpty()
                && projectName != null && !projectName.isEmpty()) {
            CrmProjectHandover existing = handoverMapper.selectByCustomerAndProjectName(customerName, projectName);
            if (existing != null) {
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(existing.getResponsibleUserId(), existing.getServiceManager()));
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

    private void applyFridayImportAdjustType(CrmProjectHandover handover)
    {
        LocalDateTime importTime = CrmFridayRefreshPolicy.now();
        LocalDate today = importTime.toLocalDate();
        if (!CrmFridayRefreshPolicy.shouldRecalculateImport(
            importTime, handover.getAdjustType(), "历史完成"))
        {
            return;
        }
        LocalDate[] window = adjustTypeWindow(today);
        ZoneId zone = CrmFridayRefreshPolicy.CRM_ZONE;
        Date weekStart = Date.from(window[0].atStartOfDay(zone).toInstant());
        Date weekEnd = Date.from(window[1].atStartOfDay(zone).toInstant());
        boolean inWindow = inWindow(handover.getFlowArriveTime(), weekStart, weekEnd)
            || inWindow(handover.getFlowHandleTime(), weekStart, weekEnd)
            || handover.getFlowHandleTime() == null;
        handover.setAdjustType(inWindow ? "本周新增" : "历史完成");
    }

    private static boolean inWindow(Date value, Date start, Date end)
    {
        return value != null && !value.before(start) && value.before(end);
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
