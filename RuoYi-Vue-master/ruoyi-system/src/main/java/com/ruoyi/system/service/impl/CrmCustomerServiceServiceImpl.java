package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.util.List;
import java.util.Map;
import java.time.LocalDate;
import java.time.ZoneId;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.mapper.CrmCustomerServiceMapper;
import com.ruoyi.system.service.ICrmCustomerServiceService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner;

/**
 * 客户服务要求Service业务层处理
 */
@Service
public class CrmCustomerServiceServiceImpl implements ICrmCustomerServiceService
{
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private CrmCustomerServiceMapper serviceMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private CrmCustomerServiceTaskService taskService;

    @Override
    public List<CrmCustomerService> selectList(CrmCustomerService query)
    {
        return serviceMapper.selectList(query);
    }

    @Override
    public CrmCustomerService selectById(Long id)
    {
        return serviceMapper.selectById(id);
    }

    @Override
    public List<CrmCustomerService> selectByIds(Long[] ids)
    {
        return serviceMapper.selectByIds(ids);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insert(CrmCustomerService service)
    {
        service.setCustomerName(CrmCustomerNames.require(service.getCustomerName()));
        validateFrequencies(service);
        fillResponsibleUserId(service);
        service.setCreateTime(DateUtils.getNowDate());
        int rows = serviceMapper.insertService(service);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int update(CrmCustomerService service)
    {
        validateFrequencies(service);
        CrmCustomerService before = service.getId() == null ? null : serviceMapper.selectById(service.getId());
        fillResponsibleUserId(service);
        service.setUpdateTime(DateUtils.getNowDate());
        int rows = serviceMapper.updateService(service);
        if (rows > 0)
        {
            CrmCustomerService after = serviceMapper.selectById(service.getId());
            taskService.reconcileFrequencyChange(before, after, LocalDate.now(CRM_ZONE));
        }
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteByIds(Long[] ids)
    {
        int rows = serviceMapper.deleteByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    /**
     * 导入 upsert：按 customerName + serviceYear 去重
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int upsert(CrmCustomerService service)
    {
        service.setCustomerName(CrmCustomerNames.require(service.getCustomerName()));
        validateFrequencies(service);
        fillResponsibleUserId(service);
        CrmCustomerService existing = serviceMapper.selectByCustomerAndYear(
                service.getCustomerName(), service.getServiceYear());
        int rows;
        if (existing != null) {
            com.ruoyi.system.utils.CrmNamedDataExemption.checkWrite(
                com.ruoyi.system.utils.CrmNamedDataExemption.ownerId(existing.getResponsibleUserId(), existing.getResponsible()));
            service.setId(existing.getId());
            rows = serviceMapper.updateService(service);
            if (rows > 0)
            {
                CrmCustomerService after = serviceMapper.selectById(service.getId());
                taskService.reconcileFrequencyChange(existing, after, LocalDate.now(CRM_ZONE));
                serviceMapper.markUnconfirmed(service.getId());
            }
        } else {
            rows = serviceMapper.insertService(service);
        }
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public Map<String, Object> previewAnnualTasks(int year)
    {
        return taskService.previewYear(year);
    }

    @Override
    public Map<String, Object> generateAnnualTasks(int year)
    {
        return taskService.generateYear(year);
    }

    private void fillResponsibleUserId(CrmCustomerService service)
    {
        if (service == null || service.getResponsible() == null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(service.getResponsible());
        if (userId == null) throw new IllegalArgumentException("未找到客户经理对应的有效用户：" + service.getResponsible());
        service.setResponsibleUserId(userId);
    }

    private static void validateFrequencies(CrmCustomerService service)
    {
        if (service == null) throw new IllegalArgumentException("客户服务要求不能为空");
        int year = service.getServiceYear() == null ? LocalDate.now(CRM_ZONE).getYear() : service.getServiceYear();
        CrmCustomerServiceTaskPlanner.planPeriods(year, service.getVisitFreq());
        CrmCustomerServiceTaskPlanner.planPeriods(year, service.getInspectionFreq());
        CrmCustomerServiceTaskPlanner.planPeriods(year, service.getIssueTrackingFreq());
        CrmCustomerServiceTaskPlanner.planPeriods(year, service.getServiceReportFreq());
    }
}
