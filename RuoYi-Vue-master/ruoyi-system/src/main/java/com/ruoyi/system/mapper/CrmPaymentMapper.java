package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmPayment;

/**
 * 回款管理Mapper接口
 */
public interface CrmPaymentMapper
{
    public CrmPayment selectCrmPaymentById(Long id);

    public List<CrmPayment> selectCrmPaymentList(CrmPayment crmPayment);

    public List<CrmPayment> selectCrmPaymentByIds(Long[] ids);

    public CrmPayment selectByPaymentRound(@Param("paymentRound") String paymentRound);

    public int countByPaymentRoundsAndScope(@Param("paymentRounds") List<String> paymentRounds,
                                            @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    public int markCompletedByPaymentRoundsAndScope(@Param("paymentRounds") List<String> paymentRounds,
                                                     @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    /**
     * 已完成同步：按 payment_round 定位回款行，全量回写完成态：
     * paid='是', paid_amount, payment_date, focus='已完成'。
     */
    public int markPaymentCompletedByPaymentRound(@Param("paymentRound") String paymentRound,
                                                   @Param("paidAmount") java.math.BigDecimal paidAmount,
                                                   @Param("paymentDate") java.util.Date paymentDate,
                                                   @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    public int insertCrmPayment(CrmPayment crmPayment);

    public int updateCrmPayment(CrmPayment crmPayment);

    public int deleteCrmPaymentById(Long id);

    public int deleteCrmPaymentByIds(Long[] ids);

    public List<CrmPayment> selectAnomalyPayments();

    public List<CrmPayment> selectChangePayments();
}
