package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmBusinessPromotion;

public interface ICrmBusinessPromotionService
{
    List<CrmBusinessPromotion> selectList(CrmBusinessPromotion query);
    CrmBusinessPromotion selectById(Long id);
    List<CrmBusinessPromotion> selectByIds(Long[] ids);
    int insert(CrmBusinessPromotion row);
    int update(CrmBusinessPromotion row);
    int importUpsert(CrmBusinessPromotion row);
    int upsertFromTask(CrmBusinessPromotion row);
    int deleteByIds(Long[] ids);
    void validateDraft(CrmBusinessPromotion row);
}
