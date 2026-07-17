package com.ruoyi.system.service.impl;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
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
