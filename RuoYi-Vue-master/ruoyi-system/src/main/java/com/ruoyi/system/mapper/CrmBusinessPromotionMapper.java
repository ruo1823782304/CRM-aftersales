package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmBusinessPromotion;

public interface CrmBusinessPromotionMapper
{
    List<CrmBusinessPromotion> selectList(CrmBusinessPromotion query);
    CrmBusinessPromotion selectById(Long id);
    List<CrmBusinessPromotion> selectByIds(Long[] ids);
    CrmBusinessPromotion selectByBusinessKey(@Param("publicationName") String publicationName,
        @Param("customerName") String customerName, @Param("productName") String productName);
    int insert(CrmBusinessPromotion row);
    int update(CrmBusinessPromotion row);
    int updateBasicInfo(CrmBusinessPromotion row);
    int deleteByIds(Long[] ids);
    int countTotal();
    int countCreatedBetween(@Param("start") String start, @Param("end") String end);
    int countChangedBetween(@Param("start") String start, @Param("end") String end);
}
