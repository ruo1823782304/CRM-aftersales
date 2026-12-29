package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmMojiadi;

/**
 * 摸家底Service接口
 */
public interface ICrmMojiadiService
{
    List<CrmMojiadi> selectList(CrmMojiadi query);

    CrmMojiadi selectById(Long id);

    List<CrmMojiadi> selectByIds(Long[] ids);

    int insert(CrmMojiadi mojiadi);

    int update(CrmMojiadi mojiadi);

    int completeOwnNewRecords();

    int deleteByIds(Long[] ids);

    /** 导入：纯增量插入，无业务主键、不去重 */
    int importInsert(CrmMojiadi mojiadi);
}
