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

    /** 周五关注标识刷新，仅返回非已完成记录。 */
    public List<CrmPayment> selectAllForFocusRefresh();

    public CrmPayment selectByBusinessKey(@Param("customerName") String customerName,
                                          @Param("paymentRound") String paymentRound);

    public int countByPaymentRoundsAndScope(@Param("paymentRounds") List<String> paymentRounds,
                                            @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    public int markCompletedByPaymentRoundsAndScope(@Param("paymentRounds") List<String> paymentRounds,
                                                     @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    public int insertCrmPayment(CrmPayment crmPayment);

    public int updateCrmPayment(CrmPayment crmPayment);

    public int deleteCrmPaymentById(Long id);

    public int deleteCrmPaymentByIds(Long[] ids);

    public List<CrmPayment> selectAnomalyPayments();

    public List<CrmPayment> selectChangePayments();

    /** 批量更新关注标识：把 ids 对应的行 focus 统一改为指定值（每周五关注标识修正用，避免逐行 UPDATE） */
    public int updateFocusBatch(@Param("ids") List<Long> ids, @Param("focus") String focus);

    /** 按业务键(客户+回款笔次)取回款ID，用于变更历史导入回填 payment_id；无匹配返回 null。 */
    public Long selectIdByBusinessKey(@Param("customerName") String customerName, @Param("paymentRound") String paymentRound);

    /** 审批通过后把变更后的应回款时间回灌源数据。 */
    public int updatePaymentDueDate(@Param("id") Long id, @Param("paymentDueDate") java.util.Date paymentDueDate);
}
