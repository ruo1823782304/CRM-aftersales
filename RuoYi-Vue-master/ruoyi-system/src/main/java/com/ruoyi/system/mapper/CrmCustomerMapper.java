package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmCustomer;

public interface CrmCustomerMapper
{
    public CrmCustomer selectCrmCustomerById(Long id);

    public List<CrmCustomer> selectCrmCustomerList(CrmCustomer crmCustomer);

    public List<CrmCustomer> selectCrmCustomerByIds(Long[] ids);

    public List<String> selectAllCustomerNames();

    public List<CrmCustomer> selectCustomersByManagerAndProductModule(@Param("customerManager") String customerManager,
                                                                      @Param("productModule") String productModule);

    public List<CrmCustomer> selectCustomersByManagerProductAndVersion(@Param("customerManager") String customerManager,
                                                                       @Param("productModule") String productModule,
                                                                       @Param("version") String version);

    public int insertCrmCustomer(CrmCustomer crmCustomer);

    public int batchInsertCrmCustomer(List<CrmCustomer> list);

    public int batchUpsertCrmCustomer(List<CrmCustomer> list);

    public int updateCrmCustomer(CrmCustomer crmCustomer);

    public int deleteCrmCustomerById(Long id);

    public int deleteCrmCustomerByIds(Long[] ids);
}
