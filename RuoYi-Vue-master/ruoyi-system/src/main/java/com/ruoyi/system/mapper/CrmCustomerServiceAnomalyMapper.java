package com.ruoyi.system.mapper;

import java.util.Date;
import java.util.List;
import com.ruoyi.system.domain.CrmCustomerServiceAnomaly;
import org.apache.ibatis.annotations.Param;

/**
 * 客户服务异常Mapper接口
 */
public interface CrmCustomerServiceAnomalyMapper
{
    List<CrmCustomerServiceAnomaly> selectAnomalyList(CrmCustomerServiceAnomaly query);

    CrmCustomerServiceAnomaly selectAnomalyById(Long id);

    CrmCustomerServiceAnomaly selectActiveByServiceIdAndType(@Param("serviceId") Long serviceId,
            @Param("serviceType") String serviceType, @Param("deadlineDate") Date deadlineDate);

    int insertAnomaly(CrmCustomerServiceAnomaly anomaly);

    int updateAnomaly(CrmCustomerServiceAnomaly anomaly);

    int batchInsert(List<CrmCustomerServiceAnomaly> list);

    int deleteOrphaned();
}
