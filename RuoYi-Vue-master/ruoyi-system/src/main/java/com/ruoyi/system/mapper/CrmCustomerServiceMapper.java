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

    List<CrmCustomerService> selectConfirmedForYear(@Param("serviceYear") int serviceYear);

    List<CrmCustomerService> selectConfirmedThroughYear(@Param("serviceYear") int serviceYear);

    CrmCustomerService selectConfirmedByCustomerAndYear(@Param("customerName") String customerName,
                                                         @Param("serviceYear") Integer serviceYear);

    int insertService(CrmCustomerService service);

    int updateService(CrmCustomerService service);

    int updateResponsible(@Param("id") Long id, @Param("responsible") String responsible,
                          @Param("responsibleUserId") Long responsibleUserId);

    int markUnconfirmed(@Param("id") Long id);

    default int confirmYear(int serviceYear, Long confirmedBy, String confirmedName) {
        return confirmYear(serviceYear, confirmedBy, confirmedName, null);
    }
    int confirmYear(@Param("serviceYear") int serviceYear, @Param("confirmedBy") Long confirmedBy,
                    @Param("confirmedName") String confirmedName, @Param("userIds") List<Long> userIds);

    int deleteByIds(Long[] ids);
}
