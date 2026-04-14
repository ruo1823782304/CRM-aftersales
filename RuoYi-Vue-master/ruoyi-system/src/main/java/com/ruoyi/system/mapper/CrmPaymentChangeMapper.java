package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmPaymentChange;

public interface CrmPaymentChangeMapper
{
    public List<CrmPaymentChange> selectChangeList(CrmPaymentChange query);
    public CrmPaymentChange selectChangeById(Long id);
    public CrmPaymentChange selectActiveByPaymentId(Long paymentId);
    public int insertChange(CrmPaymentChange change);
    public int updateChange(CrmPaymentChange change);
    public int batchInsert(List<CrmPaymentChange> list);
    public int deleteOrphaned();
}
