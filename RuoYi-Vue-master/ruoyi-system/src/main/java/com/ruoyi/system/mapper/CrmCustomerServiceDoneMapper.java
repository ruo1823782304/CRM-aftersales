package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Date;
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

    int updateDone(CrmCustomerServiceDone done);

    /** 每周五按完成时间所在自然周持久化刷新关注标识。 */
    int refreshFocusWeekly(@Param("weekStart") Date weekStart, @Param("today") Date today);

    int deleteByIds(Long[] ids);

    int countByCustomerAndTypeAndYear(@Param("customerName") String customerName,
            @Param("serviceType") String serviceType, @Param("year") int year);

    /** 按时间顺序读取用于匹配任务台账的完成时间。 */
    List<Date> selectCompletionTimesByCustomerAndTypeAndYear(@Param("customerName") String customerName,
            @Param("serviceType") String serviceType, @Param("year") int year);
}
