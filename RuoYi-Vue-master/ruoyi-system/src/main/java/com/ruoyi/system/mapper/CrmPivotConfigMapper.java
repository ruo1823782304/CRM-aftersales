package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.CrmPivotConfig;
import org.apache.ibatis.annotations.Param;

/**
 * 透视表配置Mapper接口
 */
public interface CrmPivotConfigMapper
{
    public CrmPivotConfig selectByUserPageModule(@Param("userId") Long userId,
                                                  @Param("pageType") String pageType,
                                                  @Param("moduleType") String moduleType);

    public int insertCrmPivotConfig(CrmPivotConfig config);

    public int updateCrmPivotConfig(CrmPivotConfig config);
}
