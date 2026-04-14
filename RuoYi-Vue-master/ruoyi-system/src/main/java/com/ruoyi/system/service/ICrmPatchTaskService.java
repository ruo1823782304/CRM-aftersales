package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmPatchTask;
import com.ruoyi.system.domain.CrmPatchTaskDetail;

/**
 * 补丁推送任务Service接口
 */
public interface ICrmPatchTaskService
{
    public CrmPatchTask selectCrmPatchTaskById(Long id);

    public List<CrmPatchTask> selectCrmPatchTaskList(CrmPatchTask crmPatchTask);

    /** 创建并下发补丁任务，返回生成的代办明细数量 */
    public int createAndDispatch(CrmPatchTask task);

    public List<CrmPatchTaskDetail> selectDetailsByTaskId(Long taskId);

    /** 查询当前用户的代办明细 */
    public List<CrmPatchTaskDetail> selectMyTaskDetails(String nickName, CrmPatchTaskDetail query);

    /** 确认代办明细，写入 crm_patch */
    public int confirmDetails(Long[] detailIds);

    public int deleteCrmPatchTaskByIds(Long[] ids);
}
