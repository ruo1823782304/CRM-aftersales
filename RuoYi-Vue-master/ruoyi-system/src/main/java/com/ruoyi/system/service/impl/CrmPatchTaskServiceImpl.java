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
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.domain.CrmPatchTask;
import com.ruoyi.system.domain.CrmPatchTaskDetail;
import com.ruoyi.system.mapper.CrmContractMapper;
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
    private CrmContractMapper contractMapper;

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

        // 2. 解析目标用户，获取 nickName 列表
        List<Long> userIds = task.getTargetUserIds();
        if (userIds == null || userIds.isEmpty())
        {
            return 0;
        }

        Set<String> nickNames = new HashSet<>();
        for (Long userId : userIds)
        {
            SysUser user = sysUserMapper.selectUserById(userId);
            if (user != null && user.getNickName() != null)
            {
                nickNames.add(user.getNickName());
            }
        }

        // 3. 对每个人查询其负责的、包含该产品模块的未办结合同
        List<CrmPatchTaskDetail> details = new ArrayList<>();
        for (String nickName : nickNames)
        {
            CrmContract query = new CrmContract();
            query.setResponsible(nickName);
            query.setProductMode(task.getProductModule());
            List<CrmContract> contracts = contractMapper.selectCrmContractList(query);
            for (CrmContract contract : contracts)
            {
                // 跳过已办结的合同
                if ("已办结".equals(contract.getIsConcluded()))
                {
                    continue;
                }
                CrmPatchTaskDetail detail = new CrmPatchTaskDetail();
                detail.setTaskId(task.getId());
                detail.setServiceManager(contract.getResponsible());
                detail.setCustomerName(contract.getCustomerName());
                detail.setProductModule(task.getProductModule());
                detail.setVersion(task.getVersion());
                detail.setPatchVersion(task.getPatchVersion());
                detail.setOpsPatchVersion(task.getOpsPatchVersion());
                details.add(detail);
            }
        }

        // 4. 批量插入明细
        if (!details.isEmpty())
        {
            detailMapper.batchInsertDetails(details);
        }
        else
        {
            // 没有匹配的合同，直接标记任务完成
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
    public List<CrmPatchTaskDetail> selectMyTaskDetails(String nickName, CrmPatchTaskDetail query)
    {
        query.setServiceManager(nickName);
        return detailMapper.selectDetailsByServiceManager(query);
    }

    @Override
    @Transactional
    public int confirmDetails(Long[] detailIds)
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
            patch.setPatchPushTime(now);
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
