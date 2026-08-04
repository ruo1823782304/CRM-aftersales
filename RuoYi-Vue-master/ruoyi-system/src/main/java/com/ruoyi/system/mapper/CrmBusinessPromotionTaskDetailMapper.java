package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmBusinessPromotionTaskDetail;

public interface CrmBusinessPromotionTaskDetailMapper
{
    CrmBusinessPromotionTaskDetail selectById(Long id);
    List<CrmBusinessPromotionTaskDetail> selectByTaskId(Long taskId);
    List<CrmBusinessPromotionTaskDetail> selectMyTasks(CrmBusinessPromotionTaskDetail query);
    int batchInsert(@Param("list") List<CrmBusinessPromotionTaskDetail> list);
    int update(CrmBusinessPromotionTaskDetail detail);
    int deleteByIds(Long[] ids);
    int countByTaskIdAndStatus(@Param("taskId") Long taskId, @Param("status") String status);
}
