package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmPatchTask;
import com.ruoyi.system.domain.CrmPatchTaskDetail;

/**
 * 补丁推送任务Service接口
 */
public interface ICrmPatchTaskService
{
    public CrmPatchTask selectCrmPatchTaskById(Long id);

    public List<CrmPatchTask> selectCrmPatchTaskList(CrmPatchTask crmPatchTask);

    /** 创建补丁任务，返回生成的未下发代办明细数量 */
    public int createTask(CrmPatchTask task);

    /** 获取有效客户档案中的产品模块、客户机构类型选项。 */
    public Map<String, Object> getOptions();

    public List<CrmPatchTaskDetail> selectDetailsByTaskId(Long taskId);

    /** 查询当前用户的代办明细 */
    public List<CrmPatchTaskDetail> selectMyTaskDetails(CrmPatchTaskDetail query);

    /** 下发代办明细，写入 crm_patch */
    public int dispatchDetails(Long[] detailIds, List<String> allowedServiceManagers);

    public int deleteDetails(Long[] detailIds, List<String> allowedServiceManagers);

    public int discardDetails(Long[] detailIds, String reason, List<String> allowedServiceManagers);

    public int deleteCrmPatchTaskByIds(Long[] ids);

    /** 下发人是否在下发时已经指定建议更新时间。 */
    public boolean isSuggestUpdateLocked(String customerName, String patchVersion);
}
