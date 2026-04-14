package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmInvoice;

/**
 * 发票管理Mapper接口
 */
public interface CrmInvoiceMapper
{
    public CrmInvoice selectCrmInvoiceById(Long id);

    public List<CrmInvoice> selectCrmInvoiceList(CrmInvoice crmInvoice);

    public List<CrmInvoice> selectCrmInvoiceByIds(Long[] ids);

    public CrmInvoice selectByPaymentRound(@Param("paymentRound") String paymentRound);

    public int insertCrmInvoice(CrmInvoice crmInvoice);

    public int updateCrmInvoice(CrmInvoice crmInvoice);

    public int deleteCrmInvoiceById(Long id);

    public int deleteCrmInvoiceByIds(Long[] ids);

    public List<CrmInvoice> selectAnomalyInvoices();

    public List<CrmInvoice> selectChangeInvoices();
}
