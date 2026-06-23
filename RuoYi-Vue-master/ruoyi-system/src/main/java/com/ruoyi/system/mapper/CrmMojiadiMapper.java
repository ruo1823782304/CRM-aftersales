package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmMojiadi;

/**
 * 摸家底Mapper接口
 */
public interface CrmMojiadiMapper
{
    List<CrmMojiadi> selectList(CrmMojiadi query);

    CrmMojiadi selectById(Long id);

    List<CrmMojiadi> selectByIds(Long[] ids);

    int insertMojiadi(CrmMojiadi mojiadi);

    int updateMojiadi(CrmMojiadi mojiadi);

    int deleteByIds(Long[] ids);

    /** 每周一0点定时任务：本周调整 -> 历史调整 */
    int updateFocusToHistory();
}
