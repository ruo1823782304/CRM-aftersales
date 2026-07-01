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

    public int countByPaymentRoundsAndScope(@Param("paymentRounds") List<String> paymentRounds,
                                            @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    public int markCompletedByPaymentRoundsAndScope(@Param("paymentRounds") List<String> paymentRounds,
                                                     @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    /**
     * 已完成同步：按 payment_round 定位开票行，全量回写完成态：
     * invoiced='是', invoice_amount, invoice_date, focus='已完成'。
     */
    public int markInvoiceCompletedByPaymentRound(@Param("paymentRound") String paymentRound,
                                                   @Param("invoiceAmount") java.math.BigDecimal invoiceAmount,
                                                   @Param("invoiceDate") java.util.Date invoiceDate,
                                                   @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    public int insertCrmInvoice(CrmInvoice crmInvoice);

    public int updateCrmInvoice(CrmInvoice crmInvoice);

    public int deleteCrmInvoiceById(Long id);

    public int deleteCrmInvoiceByIds(Long[] ids);

    public List<CrmInvoice> selectAnomalyInvoices();

    public List<CrmInvoice> selectChangeInvoices();

    /** 批量更新关注标识：把 ids 对应的行 focus 统一改为指定值（每周五关注标识修正用，避免逐行 UPDATE） */
    public int updateFocusBatch(@Param("ids") List<Long> ids, @Param("focus") String focus);

    /** 按业务键(客户+合同+笔次)取开票ID，用于变更历史导入回填 invoice_id；无匹配返回 null。 */
    public Long selectIdByBusinessKey(@Param("customerName") String customerName, @Param("contractName") String contractName, @Param("paymentRound") String paymentRound);

    /** 轻量更新 generate_change（变更生成后复位为否，绕开保存联动避免二次触发）。 */
    public int updateGenerateChange(@Param("id") Long id, @Param("v") String v);
}
