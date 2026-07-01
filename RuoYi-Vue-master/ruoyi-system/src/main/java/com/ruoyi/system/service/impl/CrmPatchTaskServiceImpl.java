package com.ruoyi.system.service.impl;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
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
            task.setTotalCount(detailMapper.countByTaskId(id));
            task.setConfirmedCount(detailMapper.countByTaskIdAndStatus(id, "已确认"));
        }
        return task;
    }

    @Override
    public List<CrmPatchTask> selectCrmPatchTaskList(CrmPatchTask crmPatchTask)
    {
        List<CrmPatchTask> list = patchTaskMapper.selectCrmPatchTaskList(crmPatchTask);
        for (CrmPatchTask task : list)
        {
            task.setTotalCount(detailMapper.countByTaskId(task.getId()));
            task.setConfirmedCount(detailMapper.countByTaskIdAndStatus(task.getId(), "已确认"));
        }
        return list;
    }

    @Override
    @Transactional
    public int createAndDispatch(CrmPatchTask task)
    {
        // 1. 插入任务主表
        task.setStatus("已下发");
        task.setCreateBy(SecurityUtils.getUsername());
        task.setCreateTime(DateUtils.getNowDate());
        patchTaskMapper.insertCrmPatchTask(task);

        // 2. 解析目标用户，按负责客户生成代办
        List<Long> userIds = task.getTargetUserIds();
        if (userIds == null || userIds.isEmpty())
        {
            return 0;
        }

        List<CrmPatchTaskDetail> details = new ArrayList<>();
        Set<String> detailKeys = new HashSet<>();
        for (Long userId : userIds)
        {
            SysUser user = sysUserMapper.selectUserById(userId);
            if (user == null || user.getNickName() == null || user.getNickName().trim().isEmpty())
            {
                continue;
            }

            String nickName = user.getNickName().trim();
            List<CrmCustomer> customers = customerMapper.selectCustomersByManagerProductAndVersion(nickName, task.getProductModule(), task.getVersion());
            if (customers == null)
            {
                continue;
            }

            for (CrmCustomer customer : customers)
            {
                if (customer == null || customer.getCustomerName() == null || customer.getCustomerName().trim().isEmpty())
                {
                    continue;
                }
                String customerName = customer.getCustomerName().trim();
                String detailKey = nickName + "|" + customerName + "|" + task.getProductModule();
                if (!detailKeys.add(detailKey))
                {
                    continue;
                }
                CrmPatchTaskDetail detail = new CrmPatchTaskDetail();
                detail.setTaskId(task.getId());
                detail.setServiceManager(nickName);
                detail.setCustomerName(customerName);
                detail.setProductModule(task.getProductModule());
                detail.setVersion(task.getVersion());
                detail.setPatchVersion(task.getPatchVersion());
                detail.setOpsPatchVersion(task.getOpsPatchVersion());
                detail.setSuggestUpdateTime(task.getSuggestUpdateTime());
                details.add(detail);
            }
        }

        // 3. 批量插入明细
        if (!details.isEmpty())
        {
            detailMapper.batchInsertDetails(details);
        }
        else
        {
            // 没有匹配的负责客户，直接标记任务完成
            task.setStatus("已完成");
            patchTaskMapper.updateCrmPatchTask(task);
        }

        return details.size();
    }

    @Override
    public List<CrmPatchTaskDetail> selectDetailsByTaskId(Long taskId)
    {
        return detailMapper.selectDetailsByTaskId(taskId);
    }

    @Override
    public List<CrmPatchTaskDetail> selectMyTaskDetails(CrmPatchTaskDetail query)
    {
        return detailMapper.selectDetailsByServiceManager(query);
    }

    @Override
    @Transactional
    public int confirmDetails(Long[] detailIds, List<String> allowedServiceManagers)
    {
        int count = 0;
        Long taskId = null;
        Date now = DateUtils.getNowDate();

        for (Long detailId : detailIds)
        {
            CrmPatchTaskDetail detail = detailMapper.selectCrmPatchTaskDetailById(detailId);
            if (detail == null || "已确认".equals(detail.getStatus()))
            {
                continue;
            }
            if (allowedServiceManagers != null && !allowedServiceManagers.contains(detail.getServiceManager()))
            {
                continue;
            }

            // 更新明细状态
            detail.setStatus("已确认");
            detail.setConfirmTime(now);
            detailMapper.updateCrmPatchTaskDetail(detail);

            // 写入 crm_patch 表
            CrmPatch patch = new CrmPatch();
            patch.setServiceManager(detail.getServiceManager());
            patch.setCustomerName(detail.getCustomerName());
            patch.setProductModule(detail.getProductModule());
            patch.setVersion(detail.getVersion());
            patch.setPatchVersion(detail.getPatchVersion());
            patch.setOpsPatchVersion(detail.getOpsPatchVersion());
            patch.setSuggestUpdateTime(detail.getSuggestUpdateTime());
            // OPT-1: 补丁通知时间自动取任务下发时间（任务创建时间），不手动填写
            CrmPatchTask parentTask = patchTaskMapper.selectCrmPatchTaskById(detail.getTaskId());
            patch.setPatchNotifyTime(parentTask != null ? parentTask.getCreateTime() : now);
            // Bug-4: 补丁推送时间不自动填充，由用户手动在补丁信息编辑页填写
            crmPatchService.upsertCrmPatch(patch);

            taskId = detail.getTaskId();
            count++;
        }

        // 检查任务是否全部确认完成
        if (taskId != null)
        {
            int pending = detailMapper.countByTaskIdAndStatus(taskId, "待确认");
            if (pending == 0)
            {
                CrmPatchTask task = new CrmPatchTask();
                task.setId(taskId);
                task.setStatus("已完成");
                patchTaskMapper.updateCrmPatchTask(task);
            }
        }

        return count;
    }

    @Override
    @Transactional
    public int deleteCrmPatchTaskByIds(Long[] ids)
    {
        // 级联删除明细
        for (Long id : ids)
        {
            detailMapper.deleteByTaskId(id);
        }
        return patchTaskMapper.deleteCrmPatchTaskByIds(ids);
    }
}
