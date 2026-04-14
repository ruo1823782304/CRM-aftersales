package com.ruoyi.system.service.impl;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.ruoyi.system.domain.CrmPivotConfig;
import com.ruoyi.system.mapper.CrmPivotConfigMapper;
import com.ruoyi.system.service.ICrmPivotConfigService;

/**
 * 透视表配置Service实现
 */
@Service
public class CrmPivotConfigServiceImpl implements ICrmPivotConfigService
{
    @Autowired
    private CrmPivotConfigMapper pivotConfigMapper;

    @Override
    public CrmPivotConfig getConfig(Long userId, String pageType, String moduleType)
    {
        return pivotConfigMapper.selectByUserPageModule(userId, pageType, moduleType);
    }

    @Override
    public void saveConfig(Long userId, String pageType, String moduleType, String configJson)
    {
        CrmPivotConfig existing = pivotConfigMapper.selectByUserPageModule(userId, pageType, moduleType);
        if (existing != null)
        {
            existing.setConfigJson(configJson);
            pivotConfigMapper.updateCrmPivotConfig(existing);
        }
        else
        {
            CrmPivotConfig config = new CrmPivotConfig();
            config.setUserId(userId);
            config.setPageType(pageType);
            config.setModuleType(moduleType);
            config.setConfigJson(configJson);
            pivotConfigMapper.insertCrmPivotConfig(config);
        }
    }
}
