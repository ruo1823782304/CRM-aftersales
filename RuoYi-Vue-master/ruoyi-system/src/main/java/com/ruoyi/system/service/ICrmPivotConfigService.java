package com.ruoyi.system.service;

import com.ruoyi.system.domain.CrmPivotConfig;

/**
 * 透视表配置Service接口
 */
public interface ICrmPivotConfigService
{
    /** 获取配置 */
    public CrmPivotConfig getConfig(Long userId, String pageType, String moduleType);

    /** 保存/更新配置 */
    public void saveConfig(Long userId, String pageType, String moduleType, String configJson);
}
