package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmCustomerServiceAnomaly;

/**
 * 客户服务异常Service接口
 */
public interface ICrmCustomerServiceAnomalyService
{
    List<CrmCustomerServiceAnomaly> selectAnomalyList(CrmCustomerServiceAnomaly query);

    CrmCustomerServiceAnomaly selectAnomalyById(Long id);

    int submitProgress(CrmCustomerServiceAnomaly anomaly);

    int submitNote(CrmCustomerServiceAnomaly anomaly);

    int conclude(Long id);

    int dispatch(Long id, String leaderNote);

    void generateAnomalies();
}
