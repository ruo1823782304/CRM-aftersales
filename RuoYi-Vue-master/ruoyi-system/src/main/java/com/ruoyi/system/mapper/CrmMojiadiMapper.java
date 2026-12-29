package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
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

    int completeOwnNewRecords(@Param("userId") Long userId, @Param("nickName") String nickName);

    int completeScopedNewRecords(CrmMojiadi query);

    int deleteByIds(Long[] ids);

}
