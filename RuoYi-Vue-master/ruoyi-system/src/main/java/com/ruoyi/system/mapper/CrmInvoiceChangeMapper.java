package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmInvoiceChange;

public interface CrmInvoiceChangeMapper
{
    public List<CrmInvoiceChange> selectChangeList(CrmInvoiceChange query);
    public CrmInvoiceChange selectChangeById(Long id);
    public CrmInvoiceChange selectActiveByInvoiceId(Long invoiceId);
    public int insertChange(CrmInvoiceChange change);
    public int updateChange(CrmInvoiceChange change);
    public int batchInsert(List<CrmInvoiceChange> list);
    public int deleteOrphaned();
}
