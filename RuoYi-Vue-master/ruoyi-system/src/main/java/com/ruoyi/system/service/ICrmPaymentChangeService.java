package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmPaymentChange;

public interface ICrmPaymentChangeService
{
    public List<CrmPaymentChange> selectChangeList(CrmPaymentChange query);
    public CrmPaymentChange selectChangeById(Long id);
    public int submitChange(CrmPaymentChange change);
    public int approveAndConclude(Long id, String approvalResult);
    public int approveAndDispatch(Long id, String approvalResult);
    public void generateChanges();
}
