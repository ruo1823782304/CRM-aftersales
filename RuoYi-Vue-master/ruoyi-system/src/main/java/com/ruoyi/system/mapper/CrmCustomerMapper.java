package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmCustomer;

public interface CrmCustomerMapper
{
    public CrmCustomer selectCrmCustomerById(Long id);

    public List<CrmCustomer> selectCrmCustomerList(CrmCustomer crmCustomer);

    public List<CrmCustomer> selectCrmCustomerByIds(Long[] ids);

    public List<String> selectAllCustomerNames();

    public int insertCrmCustomer(CrmCustomer crmCustomer);

    public int batchInsertCrmCustomer(List<CrmCustomer> list);

    public int updateCrmCustomer(CrmCustomer crmCustomer);

    public int deleteCrmCustomerById(Long id);

    public int deleteCrmCustomerByIds(Long[] ids);
}
