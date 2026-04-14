package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmInvoiceChange;

public interface ICrmInvoiceChangeService
{
    public List<CrmInvoiceChange> selectChangeList(CrmInvoiceChange query);
    public CrmInvoiceChange selectChangeById(Long id);
    public int submitChange(CrmInvoiceChange change);
    public int approveAndConclude(Long id, String approvalResult);
    public int approveAndDispatch(Long id, String approvalResult);
    public void generateChanges();
}
