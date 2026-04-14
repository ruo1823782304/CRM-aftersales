package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface CrmUserCustomerMapper
{
    public List<Long> selectCustomerIdsByUserId(Long userId);

    public int deleteByUserId(Long userId);

    public int batchInsert(@Param("userId") Long userId, @Param("customerIds") Long[] customerIds);
}
