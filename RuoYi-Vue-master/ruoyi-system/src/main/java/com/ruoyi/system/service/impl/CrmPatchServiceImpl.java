package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.exception.ServiceException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmPatchMapper;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.service.ICrmPatchService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmWeeklyDataValidator;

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
        crmPatch.setCustomerName(CrmCustomerNames.require(crmPatch.getCustomerName()));
        normalizeForSave(crmPatch);
        validatePushStatus(crmPatch);
        ensureBusinessKeyUnique(crmPatch);
        fillResponsibleUserId(crmPatch);
        crmPatch.setCreateTime(DateUtils.getNowDate());
        int rows = crmPatchMapper.insertCrmPatch(crmPatch);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "patch", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateCrmPatch(CrmPatch crmPatch)
    {
        normalizeForSave(crmPatch);
        validatePushStatus(crmPatch);
        ensureBusinessKeyUnique(crmPatch);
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
        crmPatch.setCustomerName(CrmCustomerNames.require(crmPatch.getCustomerName()));
        normalizeForSave(crmPatch);
        if (crmPatch.getPushStatusLabel() != null) validatePushStatus(crmPatch);
        fillResponsibleUserId(crmPatch);
        CrmPatch existing = crmPatchMapper.selectByCustomerAndPatchVersion(
                crmPatch.getCustomerName(), crmPatch.getPatchVersion());
        int rows;
        if (existing != null) {
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(existing.getServiceManagerUserId(), existing.getServiceManager()));
            // 任务确认等增量来源不携带推送信息时，保留已维护的成对字段。
            if (crmPatch.getPushStatusLabel() == null && crmPatch.getPatchPushTime() == null && isBlank(crmPatch.getReceiver())) {
                crmPatch.setPatchPushTime(existing.getPatchPushTime());
                crmPatch.setReceiver(existing.getReceiver());
            }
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

    private void normalizeForSave(CrmPatch crmPatch)
    {
        if (crmPatch == null)
        {
            throw new ServiceException("补丁信息不能为空");
        }
        crmPatch.setCustomerName(trimToNull(crmPatch.getCustomerName()));
        crmPatch.setPatchVersion(trimToNull(crmPatch.getPatchVersion()));
        crmPatch.setReceiver(trimToNull(crmPatch.getReceiver()));
        crmPatch.setReceiverConfirmed(trimToNull(crmPatch.getReceiverConfirmed()));
        crmPatch.setPushStatusLabel(trimToNull(crmPatch.getPushStatusLabel()));
        crmPatch.setNoPushConfirmed(CrmPatch.NO_PUSH.equals(crmPatch.getPushStatusLabel()));
        if (CrmPatch.NO_PUSH.equals(crmPatch.getPushStatusLabel()))
        {
            crmPatch.setNoPushReason(trimToNull(crmPatch.getNoPushReason()));
        }
        else
        {
            crmPatch.setNoPushReason(null);
        }
    }

    private void validatePushStatus(CrmPatch patch)
    {
        var issues = CrmWeeklyDataValidator.patchPushIssues(patch);
        if (!issues.isEmpty()) throw new ServiceException(String.join("，", issues));
    }

    private void ensureBusinessKeyUnique(CrmPatch crmPatch)
    {
        CrmPatch existing = crmPatchMapper.selectByCustomerAndPatchVersion(
                crmPatch.getCustomerName(), crmPatch.getPatchVersion());
        if (existing != null && (crmPatch.getId() == null || !existing.getId().equals(crmPatch.getId())))
        {
            throw new ServiceException("客户名称+补丁版本编号已存在，请勿重复新增");
        }
    }

    private String trimToNull(String value)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private boolean isBlank(String value)
    {
        return value == null || value.trim().isEmpty();
    }

    private void fillResponsibleUserId(CrmPatch crmPatch)
    {
        if (crmPatch == null || isBlank(crmPatch.getServiceManager()))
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
