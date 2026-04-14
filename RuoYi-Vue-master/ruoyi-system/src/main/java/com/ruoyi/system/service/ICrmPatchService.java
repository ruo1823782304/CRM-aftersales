package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmPatch;

/**
 * 补丁管理Service接口
 */
public interface ICrmPatchService
{
    public CrmPatch selectCrmPatchById(Long id);

    public List<CrmPatch> selectCrmPatchList(CrmPatch crmPatch);

    public List<CrmPatch> selectCrmPatchByIds(Long[] ids);

    public int insertCrmPatch(CrmPatch crmPatch);

    public int updateCrmPatch(CrmPatch crmPatch);

    public int deleteCrmPatchByIds(Long[] ids);

    public int deleteCrmPatchById(Long id);

    public int upsertCrmPatch(CrmPatch crmPatch);
}
