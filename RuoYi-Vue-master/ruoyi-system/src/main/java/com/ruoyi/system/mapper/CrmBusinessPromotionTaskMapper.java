package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmBusinessPromotionTask;

public interface CrmBusinessPromotionTaskMapper
{
    List<CrmBusinessPromotionTask> selectList(CrmBusinessPromotionTask query);
    CrmBusinessPromotionTask selectById(Long id);
    int insert(CrmBusinessPromotionTask task);
    int updateStatus(CrmBusinessPromotionTask task);
}
