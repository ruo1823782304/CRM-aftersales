package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmBusinessPromotionTask;
import com.ruoyi.system.domain.CrmBusinessPromotionTaskDetail;

public interface ICrmBusinessPromotionTaskService
{
    List<CrmBusinessPromotionTask> selectList(CrmBusinessPromotionTask query);
    CrmBusinessPromotionTask selectById(Long id);
    int createTask(CrmBusinessPromotionTask task);
    List<CrmBusinessPromotionTaskDetail> selectDetails(Long taskId);
    List<CrmBusinessPromotionTaskDetail> selectMyTasks(CrmBusinessPromotionTaskDetail query);
    int dispatch(Long[] ids);
    int deleteDetails(Long[] ids);
    int discard(Long[] ids, String reason);
    Map<String, Object> getOptions();
}
