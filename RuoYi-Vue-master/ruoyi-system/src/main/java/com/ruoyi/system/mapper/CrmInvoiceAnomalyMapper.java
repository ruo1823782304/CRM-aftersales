package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmInvoiceAnomaly;

/**
 * 开票异常Mapper接口
 */
public interface CrmInvoiceAnomalyMapper
{
    public List<CrmInvoiceAnomaly> selectAnomalyList(CrmInvoiceAnomaly query);

    public CrmInvoiceAnomaly selectAnomalyById(Long id);

    public CrmInvoiceAnomaly selectActiveByInvoiceId(Long invoiceId);

    public int insertAnomaly(CrmInvoiceAnomaly anomaly);

    public int updateAnomaly(CrmInvoiceAnomaly anomaly);

    public int batchInsert(List<CrmInvoiceAnomaly> list);

    public int deleteOrphaned();
}
