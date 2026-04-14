package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmCustomerService;
import org.apache.ibatis.annotations.Param;

/**
 * 客户服务要求Mapper接口
 */
public interface CrmCustomerServiceMapper
{
    List<CrmCustomerService> selectList(CrmCustomerService query);

    CrmCustomerService selectById(Long id);

    List<CrmCustomerService> selectByIds(Long[] ids);

    CrmCustomerService selectByCustomerAndYear(@Param("customerName") String customerName, @Param("serviceYear") Integer serviceYear);

    List<CrmCustomerService> selectAllForYear(@Param("serviceYear") int serviceYear);

    int insertService(CrmCustomerService service);

    int updateService(CrmCustomerService service);

    int deleteByIds(Long[] ids);
}
