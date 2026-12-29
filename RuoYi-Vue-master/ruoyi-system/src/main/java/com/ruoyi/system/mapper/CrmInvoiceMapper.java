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

    /** 周五关注标识刷新，仅返回非已完成记录。 */
    public List<CrmInvoice> selectAllForFocusRefresh();

    public CrmInvoice selectByBusinessKey(@Param("customerName") String customerName,
                                          @Param("paymentRound") String paymentRound);

    public int countByPaymentRoundsAndScope(@Param("paymentRounds") List<String> paymentRounds,
                                            @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    public int markCompletedByPaymentRoundsAndScope(@Param("paymentRounds") List<String> paymentRounds,
                                                     @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    public int insertCrmInvoice(CrmInvoice crmInvoice);

    public int updateCrmInvoice(CrmInvoice crmInvoice);

    public int deleteCrmInvoiceById(Long id);

    public int deleteCrmInvoiceByIds(Long[] ids);

    public List<CrmInvoice> selectAnomalyInvoices();

    public List<CrmInvoice> selectChangeInvoices();

    /** 批量更新关注标识：把 ids 对应的行 focus 统一改为指定值（每周五关注标识修正用，避免逐行 UPDATE） */
    public int updateFocusBatch(@Param("ids") List<Long> ids, @Param("focus") String focus);

    /** 按业务键(客户+回款笔次)取开票ID，用于变更历史导入回填 invoice_id；无匹配返回 null。 */
    public Long selectIdByBusinessKey(@Param("customerName") String customerName, @Param("paymentRound") String paymentRound);

    /** 审批通过后把变更后的应开票时间回灌源数据。 */
    public int updateInvoiceDueDate(@Param("id") Long id, @Param("invoiceDueDate") java.util.Date invoiceDueDate);
}
