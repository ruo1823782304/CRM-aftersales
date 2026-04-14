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

    public int insertCrmPayment(CrmPayment crmPayment);

    public int updateCrmPayment(CrmPayment crmPayment);

    public int deleteCrmPaymentById(Long id);

    public int deleteCrmPaymentByIds(Long[] ids);

    public List<CrmPayment> selectAnomalyPayments();

    public List<CrmPayment> selectChangePayments();
}
