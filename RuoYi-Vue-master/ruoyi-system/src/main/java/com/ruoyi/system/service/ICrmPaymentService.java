package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmPayment;

/**
 * 回款管理Service接口
 */
public interface ICrmPaymentService
{
    public CrmPayment selectCrmPaymentById(Long id);

    public List<CrmPayment> selectCrmPaymentList(CrmPayment crmPayment);

    public List<CrmPayment> selectCrmPaymentByIds(Long[] ids);

    public int insertCrmPayment(CrmPayment crmPayment);

    public int updateCrmPayment(CrmPayment crmPayment);

    public int deleteCrmPaymentByIds(Long[] ids);

    public int deleteCrmPaymentById(Long id);

    public void upsertCrmPayment(CrmPayment crmPayment);

    public void refreshFocusAll();
}
