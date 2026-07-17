package com.ruoyi.system.service.impl;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.mapper.CrmCustomerServiceMapper;
import com.ruoyi.system.service.ICrmCustomerServiceService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 客户服务要求Service业务层处理
 */
@Service
public class CrmCustomerServiceServiceImpl implements ICrmCustomerServiceService
{
    @Autowired
    private CrmCustomerServiceMapper serviceMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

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
    public int insert(CrmCustomerService service)
    {
        fillResponsibleUserId(service);
        service.setCreateTime(DateUtils.getNowDate());
        int rows = serviceMapper.insertService(service);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int update(CrmCustomerService service)
    {
        fillResponsibleUserId(service);
        service.setUpdateTime(DateUtils.getNowDate());
        int rows = serviceMapper.updateService(service);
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
    public int upsert(CrmCustomerService service)
    {
        fillResponsibleUserId(service);
        CrmCustomerService existing = serviceMapper.selectByCustomerAndYear(
                service.getCustomerName(), service.getServiceYear());
        int rows;
        if (existing != null) {
            service.setId(existing.getId());
            rows = serviceMapper.updateService(service);
        } else {
            rows = serviceMapper.insertService(service);
        }
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "customer_service", rows); } catch (Exception ignored) {}
        return rows;
    }

    private void fillResponsibleUserId(CrmCustomerService service)
    {
        if (service == null || service.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(service.getResponsible());
        if (userId != null)
        {
            service.setResponsibleUserId(userId);
        }
    }
}
