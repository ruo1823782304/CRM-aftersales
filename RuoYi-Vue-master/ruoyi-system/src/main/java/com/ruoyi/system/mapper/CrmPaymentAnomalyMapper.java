package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmPaymentAnomaly;

/**
 * 回款异常Mapper接口
 */
public interface CrmPaymentAnomalyMapper
{
    public List<CrmPaymentAnomaly> selectAnomalyList(CrmPaymentAnomaly query);

    public CrmPaymentAnomaly selectAnomalyById(Long id);

    public CrmPaymentAnomaly selectActiveByPaymentId(Long paymentId);

    public int insertAnomaly(CrmPaymentAnomaly anomaly);

    public int updateAnomaly(CrmPaymentAnomaly anomaly);

    public int batchInsert(List<CrmPaymentAnomaly> list);

    public int deleteOrphaned();
}
