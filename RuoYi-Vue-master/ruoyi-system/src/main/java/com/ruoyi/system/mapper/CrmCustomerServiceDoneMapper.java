package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import org.apache.ibatis.annotations.Param;

/**
 * 客户服务已完成Mapper接口
 */
public interface CrmCustomerServiceDoneMapper
{
    List<CrmCustomerServiceDone> selectList(CrmCustomerServiceDone query);

    CrmCustomerServiceDone selectById(Long id);

    List<CrmCustomerServiceDone> selectByIds(Long[] ids);

    int insertDone(CrmCustomerServiceDone done);

    int deleteByIds(Long[] ids);

    int countByCustomerAndTypeAndYear(@Param("customerName") String customerName,
            @Param("serviceType") String serviceType, @Param("year") int year);
}
