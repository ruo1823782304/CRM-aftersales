package com.ruoyi.system.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.exception.ServiceException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmCustomer;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.domain.CrmPatchTask;
import com.ruoyi.system.domain.CrmPatchTaskDetail;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.CrmPatchTaskDetailMapper;
import com.ruoyi.system.mapper.CrmPatchTaskMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmPatchService;
import com.ruoyi.system.service.ICrmPatchTaskService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;

/**
 * 补丁推送任务Service业务层处理
 */
@Service
public class CrmPatchTaskServiceImpl implements ICrmPatchTaskService
{
    @Autowired
    private CrmPatchTaskMapper patchTaskMapper;

    @Autowired
    private CrmPatchTaskDetailMapper detailMapper;

    @Autowired
    private CrmCustomerMapper customerMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private ICrmPatchService crmPatchService;

    @Override
    public CrmPatchTask selectCrmPatchTaskById(Long id)
    {
        CrmPatchTask task = patchTaskMapper.selectCrmPatchTaskById(id);
        if (task != null)
        {
            List<CrmPatchTaskDetail> details = selectDetailsByTaskId(id);
            if (details.isEmpty()) checkTaskOwner(task);
            hydrateCustomerTypes(task);
            int dispatched = (int)details.stream().filter(d -> "已下发".equals(d.getStatus())).count();
            int pending = (int)details.stream().filter(d -> "未下发".equals(d.getStatus())).count();
            task.setTotalCount(dispatched + pending);
            task.setConfirmedCount(dispatched);
        }
        return task;
    }

    @Override
    public List<CrmPatchTask> selectCrmPatchTaskList(CrmPatchTask crmPatchTask)
    {
        CrmDataScopeUtils.setResponsibleScope(crmPatchTask);
        List<CrmPatchTask> list = patchTaskMapper.selectCrmPatchTaskList(crmPatchTask);
        for (CrmPatchTask task : list)
        {
            hydrateCustomerTypes(task);
            List<CrmPatchTaskDetail> details = selectDetailsByTaskId(task.getId());
            int dispatched = (int)details.stream().filter(d -> "已下发".equals(d.getStatus())).count();
            int pending = (int)details.stream().filter(d -> "未下发".equals(d.getStatus())).count();
            task.setTotalCount(dispatched + pending);
            task.setConfirmedCount(dispatched);
        }
        return list;
    }

    @Override
    @Transactional
    public int createTask(CrmPatchTask task)
    {
        String productModule = trim(task.getProductModule());
        String patchVersion = trim(task.getPatchVersion());
        List<String> versions = clean(task.getVersions());
        List<String> customerTypes = clean(task.getCustomerTypes());
        if (productModule == null) throw new ServiceException("产品模块不能为空");
        if (patchVersion == null) throw new ServiceException("补丁版本编号不能为空");
        if (versions.isEmpty()) throw new ServiceException("版本不能为空");
        if (customerTypes.isEmpty()) throw new ServiceException("客户机构类型不能为空");

        // 统一按有效客户档案匹配：产品模块精确匹配，版本和客户机构类型按多选值匹配。
        List<CrmCustomer> customers = customerMapper.selectTaskDispatchCandidates(productModule, versions, customerTypes);
        if (customers == null) customers = Collections.emptyList();
        List<CrmPatchTaskDetail> details = new ArrayList<>();
        Set<String> detailKeys = new HashSet<>();
        Set<Long> allowed = CrmDataScopeUtils.getOperableUserIds();
        for (CrmCustomer customer : customers)
        {
            if (customer == null) continue;
            String nickName = trim(customer.getCustomerManager());
            String customerName = trim(customer.getCustomerName());
            if (nickName == null || customerName == null)
            {
                continue;
            }
            SysUser user = sysUserMapper.selectUserByNickName(nickName);
            if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag()))
            {
                continue;
            }
            if (!CrmDataScopeUtils.isOperable(allowed, user.getUserId())) continue;
            String detailKey = nickName + "|" + customerName + "|" + productModule;
            if (!detailKeys.add(detailKey))
            {
                continue;
            }
            CrmPatchTaskDetail detail = new CrmPatchTaskDetail();
            detail.setServiceManager(nickName);
            detail.setCustomerName(customerName);
            detail.setProductModule(productModule);
            detail.setVersion(trim(customer.getVersion()));
            detail.setPatchVersion(patchVersion);
            detail.setSuggestUpdateTime(task.getSuggestUpdateTime());
            details.add(detail);
        }
        if (details.isEmpty()) throw new ServiceException("没有匹配到可下发的有效客户数据");

        task.setProductModule(productModule);
        task.setPatchVersion(patchVersion);
        task.setVersions(versions);
        task.setVersion(String.join(",", versions));
        task.setCustomerTypes(customerTypes);
        task.setCustomerTypeList(String.join(",", customerTypes));
        task.setStatus("未下发");
        task.setCreateBy(SecurityUtils.getUsername());
        task.setCreateTime(DateUtils.getNowDate());
        patchTaskMapper.insertCrmPatchTask(task);
        for (CrmPatchTaskDetail detail : details) detail.setTaskId(task.getId());
        detailMapper.batchInsertDetails(details);
        return details.size();
    }

    @Override
    public Map<String, Object> getOptions()
    {
        Map<String, Object> result = new HashMap<>();
        result.put("productModules", customerMapper.selectActiveProductModules());
        result.put("versions", customerMapper.selectActiveVersions());
        result.put("customerTypes", customerMapper.selectActiveCustomerTypes());
        return result;
    }

    @Override
    public List<CrmPatchTaskDetail> selectDetailsByTaskId(Long taskId)
    {
        CrmPatchTaskDetail query = new CrmPatchTaskDetail(); query.setTaskId(taskId);
        CrmDataScopeUtils.setResponsibleScope(query);
        return detailMapper.selectDetailsByServiceManager(query);
    }

    @Override
    public List<CrmPatchTaskDetail> selectMyTaskDetails(CrmPatchTaskDetail query)
    {
        return detailMapper.selectDetailsByServiceManager(query);
    }

    @Override
    public boolean isSuggestUpdateLocked(String customerName, String patchVersion)
    {
        String normalizedCustomerName = trim(customerName);
        String normalizedPatchVersion = trim(patchVersion);
        if (normalizedCustomerName == null || normalizedPatchVersion == null)
        {
            return false;
        }
        return detailMapper.countDispatchedWithSuggestion(
                normalizedCustomerName, normalizedPatchVersion) > 0;
    }

    @Override
    @Transactional
    public int dispatchDetails(Long[] detailIds, List<String> allowedServiceManagers)
    {
        int count = 0;
        Set<Long> taskIds = new HashSet<>();
        Date now = DateUtils.getNowDate();

        for (Long detailId : detailIds)
        {
            CrmPatchTaskDetail detail = detailMapper.selectCrmPatchTaskDetailById(detailId);
            if (detail == null || !"未下发".equals(detail.getStatus()))
            {
                continue;
            }
            if (allowedServiceManagers != null && !allowedServiceManagers.contains(detail.getServiceManager()))
            {
                continue;
            }

            detail.setStatus("已下发");
            detail.setConfirmTime(now);
            detailMapper.updateCrmPatchTaskDetail(detail);

            // 写入 crm_patch 表
            CrmPatch patch = new CrmPatch();
            patch.setServiceManager(detail.getServiceManager());
            patch.setCustomerName(detail.getCustomerName());
            patch.setProductModule(detail.getProductModule());
            patch.setVersion(detail.getVersion());
            patch.setPatchVersion(detail.getPatchVersion());
            patch.setSuggestUpdateTime(detail.getSuggestUpdateTime());
            patch.setPatchNotifyTime(now);
            // Bug-4: 补丁推送时间不自动填充，由用户手动在补丁信息编辑页填写
            crmPatchService.upsertCrmPatch(patch);

            taskIds.add(detail.getTaskId());
            count++;
        }

        for (Long taskId : taskIds)
        {
            refreshTaskStatus(taskId);
        }

        return count;
    }

    @Override
    @Transactional
    public int deleteDetails(Long[] detailIds, List<String> allowedServiceManagers)
    {
        List<Long> deletableIds = new ArrayList<>();
        Set<Long> taskIds = new HashSet<>();
        for (Long detailId : detailIds)
        {
            CrmPatchTaskDetail detail = detailMapper.selectCrmPatchTaskDetailById(detailId);
            if (detail == null || (allowedServiceManagers != null && !allowedServiceManagers.contains(detail.getServiceManager())))
            {
                continue;
            }
            deletableIds.add(detailId);
            taskIds.add(detail.getTaskId());
        }
        if (deletableIds.isEmpty())
        {
            return 0;
        }
        int count = detailMapper.deleteCrmPatchTaskDetailByIds(deletableIds.toArray(new Long[0]));
        for (Long taskId : taskIds)
        {
            refreshTaskStatus(taskId);
        }
        return count;
    }

    @Override
    @Transactional
    public int discardDetails(Long[] detailIds, String reason, List<String> allowedServiceManagers)
    {
        int count = 0;
        Set<Long> taskIds = new HashSet<>();
        for (Long detailId : detailIds)
        {
            CrmPatchTaskDetail detail = detailMapper.selectCrmPatchTaskDetailById(detailId);
            if (detail == null || !"未下发".equals(detail.getStatus()))
            {
                continue;
            }
            if (allowedServiceManagers != null && !allowedServiceManagers.contains(detail.getServiceManager()))
            {
                continue;
            }
            detail.setStatus("废弃");
            detail.setDiscardReason(reason.trim());
            detailMapper.updateCrmPatchTaskDetail(detail);
            taskIds.add(detail.getTaskId());
            count++;
        }
        for (Long taskId : taskIds)
        {
            refreshTaskStatus(taskId);
        }
        return count;
    }

    private void refreshTaskStatus(Long taskId)
    {
        int pending = detailMapper.countByTaskIdAndStatus(taskId, "未下发");
        int dispatched = detailMapper.countByTaskIdAndStatus(taskId, "已下发");
        CrmPatchTask task = new CrmPatchTask();
        task.setId(taskId);
        task.setStatus(pending == 0 && dispatched > 0 ? "已下发" : "未下发");
        patchTaskMapper.updateCrmPatchTask(task);
    }

    @Override
    @Transactional
    public int deleteCrmPatchTaskByIds(Long[] ids)
    {
        // 级联删除明细
        for (Long id : ids)
        {
            CrmPatchTask task = patchTaskMapper.selectCrmPatchTaskById(id);
            if (task != null) checkTaskOwner(task);
            for (CrmPatchTaskDetail detail : detailMapper.selectDetailsByTaskId(id))
                CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, detail.getServiceManager()));
        }
        for (Long id : ids)
        {
            detailMapper.deleteByTaskId(id);
        }
        return patchTaskMapper.deleteCrmPatchTaskByIds(ids);
    }

    private void checkTaskOwner(CrmPatchTask task)
    {
        SysUser owner = sysUserMapper.selectUserByUserName(task.getCreateBy());
        CrmNamedDataExemption.checkWrite(owner == null ? null : owner.getUserId());
    }

    private void hydrateCustomerTypes(CrmPatchTask task)
    {
        if (task == null) return;
        task.setVersions(split(task.getVersion()));
        task.setCustomerTypes(split(task.getCustomerTypeList()));
    }

    private List<String> split(String value)
    {
        if (value == null || value.trim().isEmpty()) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        for (String item : value.split(","))
        {
            String cleaned = trim(item);
            if (cleaned != null) result.add(cleaned);
        }
        return result;
    }

    private List<String> clean(List<String> values)
    {
        if (values == null) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        for (String value : values)
        {
            String cleaned = trim(value);
            if (cleaned != null && !result.contains(cleaned)) result.add(cleaned);
        }
        return result;
    }

    private String trim(String value)
    {
        if (value == null) return null;
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }
}
