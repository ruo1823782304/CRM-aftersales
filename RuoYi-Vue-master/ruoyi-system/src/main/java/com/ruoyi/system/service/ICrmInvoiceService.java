package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmInvoice;

/**
 * 发票管理Service接口
 */
public interface ICrmInvoiceService
{
    public CrmInvoice selectCrmInvoiceById(Long id);

    public List<CrmInvoice> selectCrmInvoiceList(CrmInvoice crmInvoice);

    public List<CrmInvoice> selectCrmInvoiceByIds(Long[] ids);

    public int insertCrmInvoice(CrmInvoice crmInvoice);

    public int updateCrmInvoice(CrmInvoice crmInvoice);

    public int deleteCrmInvoiceByIds(Long[] ids);

    public int deleteCrmInvoiceById(Long id);

    public void upsertCrmInvoice(CrmInvoice crmInvoice);

    /** 刷新所有发票的关注标识 */
    public void refreshFocusAll();
}
