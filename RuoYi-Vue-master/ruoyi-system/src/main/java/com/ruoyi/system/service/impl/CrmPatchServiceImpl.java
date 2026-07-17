package com.ruoyi.system.service.impl;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmPatchMapper;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.service.ICrmPatchService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 补丁管理Service业务层处理
 */
@Service
public class CrmPatchServiceImpl implements ICrmPatchService
{
    @Autowired
    private CrmPatchMapper crmPatchMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Override
    public CrmPatch selectCrmPatchById(Long id)
    {
        return crmPatchMapper.selectCrmPatchById(id);
    }

    @Override
    public List<CrmPatch> selectCrmPatchList(CrmPatch crmPatch)
    {
        return crmPatchMapper.selectCrmPatchList(crmPatch);
    }

    @Override
    public List<CrmPatch> selectCrmPatchByIds(Long[] ids)
    {
        return crmPatchMapper.selectCrmPatchByIds(ids);
    }

    @Override
    public int insertCrmPatch(CrmPatch crmPatch)
    {
        fillResponsibleUserId(crmPatch);
        crmPatch.setCreateTime(DateUtils.getNowDate());
        int rows = crmPatchMapper.insertCrmPatch(crmPatch);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "patch", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateCrmPatch(CrmPatch crmPatch)
    {
        fillResponsibleUserId(crmPatch);
        crmPatch.setUpdateTime(DateUtils.getNowDate());
        int rows = crmPatchMapper.updateCrmPatch(crmPatch);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "patch", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmPatchByIds(Long[] ids)
    {
        int rows = crmPatchMapper.deleteCrmPatchByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "patch", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmPatchById(Long id)
    {
        int rows = crmPatchMapper.deleteCrmPatchById(id);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "patch", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int upsertCrmPatch(CrmPatch crmPatch)
    {
        fillResponsibleUserId(crmPatch);
        CrmPatch existing = crmPatchMapper.selectByCustomerAndProduct(
                crmPatch.getCustomerName(), crmPatch.getProductModule(), crmPatch.getPatchVersion());
        int rows;
        if (existing != null) {
            crmPatch.setId(existing.getId());
            crmPatch.setUpdateTime(DateUtils.getNowDate());
            rows = crmPatchMapper.updateCrmPatch(crmPatch);
        } else {
            crmPatch.setCreateTime(DateUtils.getNowDate());
            rows = crmPatchMapper.insertCrmPatch(crmPatch);
        }
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "patch", rows); } catch (Exception ignored) {}
        return rows;
    }

    private void fillResponsibleUserId(CrmPatch crmPatch)
    {
        if (crmPatch == null || crmPatch.getServiceManagerUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmPatch.getServiceManager());
        if (userId != null)
        {
            crmPatch.setServiceManagerUserId(userId);
        }
    }
}
