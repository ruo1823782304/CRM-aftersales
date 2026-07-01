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

    /** 批量更新关注标识：把 ids 对应的行 focus 统一改为指定值（每周五关注标识修正用，避免逐行 UPDATE） */
    public int updateFocusBatch(@Param("ids") List<Long> ids, @Param("focus") String focus);

    /** 按业务键(客户+合同+笔次)取回款ID，用于变更历史导入回填 payment_id；无匹配返回 null。 */
    public Long selectIdByBusinessKey(@Param("customerName") String customerName, @Param("contractName") String contractName, @Param("paymentRound") String paymentRound);

    /** 轻量更新 generate_change（变更生成后复位为否，绕开保存联动避免二次触发）。 */
    public int updateGenerateChange(@Param("id") Long id, @Param("v") String v);
}
