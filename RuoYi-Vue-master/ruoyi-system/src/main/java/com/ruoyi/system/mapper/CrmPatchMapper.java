package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmPatch;
import org.apache.ibatis.annotations.Param;

/**
 * 补丁管理Mapper接口
 */
public interface CrmPatchMapper
{
    public CrmPatch selectCrmPatchById(Long id);

    public List<CrmPatch> selectCrmPatchList(CrmPatch crmPatch);

    public List<CrmPatch> selectCrmPatchByIds(Long[] ids);

    public CrmPatch selectByCustomerAndProduct(@Param("customerName") String customerName,
                                                @Param("productModule") String productModule,
                                                @Param("patchVersion") String patchVersion);

    public int insertCrmPatch(CrmPatch crmPatch);

    public int updateCrmPatch(CrmPatch crmPatch);

    public int deleteCrmPatchById(Long id);

    public int deleteCrmPatchByIds(Long[] ids);
}
