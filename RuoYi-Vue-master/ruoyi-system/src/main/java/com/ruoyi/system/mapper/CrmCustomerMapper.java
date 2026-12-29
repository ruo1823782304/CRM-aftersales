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

    /** 客户管理中登记过的全部客户名称（中标导入使用，包含停用客户）。 */
    public List<String> selectManagedCustomerNames();

    public List<String> selectNamesByNameOrShortName(@Param("name") String name);

    public List<CrmCustomer> selectCustomersByManagerAndProductModule(@Param("customerManager") String customerManager,
                                                                      @Param("productModule") String productModule);

    public List<CrmCustomer> selectCustomersByManagerProductAndVersion(@Param("customerManager") String customerManager,
                                                                       @Param("productModule") String productModule,
                                                                       @Param("version") String version);

    /** 任务下发统一匹配：有效客户、产品模块精确匹配，版本和客户机构类型按多选值匹配。 */
    public List<CrmCustomer> selectTaskDispatchCandidates(@Param("productModule") String productModule,
                                                           @Param("versions") List<String> versions,
                                                           @Param("customerTypes") List<String> customerTypes);

    public List<String> selectActiveProductModules();

    public List<String> selectActiveVersions();

    public List<String> selectActiveCustomerTypes();

    public int insertCrmCustomer(CrmCustomer crmCustomer);

    public int batchInsertCrmCustomer(List<CrmCustomer> list);

    public int batchUpsertCrmCustomer(List<CrmCustomer> list);

    public int updateCrmCustomer(CrmCustomer crmCustomer);

    /**
     * 按客户名称 + 产品模块匹配客户，并按非空参数同步版本/目前补丁。
     */
    public int updateVersionAndPatchByCustomerAndProduct(@Param("customerName") String customerName,
                                                          @Param("productModule") String productModule,
                                                          @Param("version") String version,
                                                          @Param("currentPatch") String currentPatch);

    public int deleteCrmCustomerById(Long id);

    public int deleteCrmCustomerByIds(Long[] ids);
}
