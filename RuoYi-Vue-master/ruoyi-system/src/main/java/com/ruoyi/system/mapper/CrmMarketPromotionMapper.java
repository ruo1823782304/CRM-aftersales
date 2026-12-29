package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmMarketPromotion;

public interface CrmMarketPromotionMapper
{
    List<CrmMarketPromotion> selectList(CrmMarketPromotion query);
    CrmMarketPromotion selectById(Long id);
    CrmMarketPromotion selectByBusinessKey(CrmMarketPromotion row);
    int insert(CrmMarketPromotion row);
    int update(CrmMarketPromotion row);
    int deleteByIds(Long[] ids);
}
