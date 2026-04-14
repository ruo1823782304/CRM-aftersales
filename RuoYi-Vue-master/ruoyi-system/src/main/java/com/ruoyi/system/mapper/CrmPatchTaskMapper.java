package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmPatchTask;

/**
 * 补丁推送任务Mapper接口
 */
public interface CrmPatchTaskMapper
{
    public CrmPatchTask selectCrmPatchTaskById(Long id);

    public List<CrmPatchTask> selectCrmPatchTaskList(CrmPatchTask crmPatchTask);

    public int insertCrmPatchTask(CrmPatchTask crmPatchTask);

    public int updateCrmPatchTask(CrmPatchTask crmPatchTask);

    public int deleteCrmPatchTaskById(Long id);

    public int deleteCrmPatchTaskByIds(Long[] ids);
}
