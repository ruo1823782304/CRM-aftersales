package com.ruoyi.system.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.SysConfig;
import com.ruoyi.system.mapper.SysConfigMapper;
import com.ruoyi.system.service.ISysConfigService;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/** 全系统侧栏配色：登录用户读取，仅 admin 修改。 */
@RestController
@RequestMapping("/crm/appearance")
public class CrmAppearanceController
{
    @Autowired
    private ISysConfigService configService;
    @Autowired
    private SysConfigMapper configMapper;

    @GetMapping("/sidebarTheme")
    public AjaxResult sidebarTheme()
    {
        String value = configService.selectConfigByKey(ISysConfigService.SIDEBAR_THEME_KEY);
        return AjaxResult.success("操作成功", "blue".equals(value) || "graphite".equals(value) ? value : "original");
    }

    @Log(title = "侧栏配色", businessType = BusinessType.UPDATE)
    @PutMapping("/sidebarTheme")
    public AjaxResult saveSidebarTheme(@RequestBody Map<String, String> body)
    {
        if (!CrmRoleLevelUtils.LEVEL_ADMIN.equals(CrmRoleLevelUtils.getCurrentRoleLevel()))
        {
            return AjaxResult.error(403, "仅 admin 可修改侧栏配色");
        }
        String theme = body.get("theme");
        if (!"original".equals(theme) && !"blue".equals(theme) && !"graphite".equals(theme))
        {
            return AjaxResult.error("侧栏配色仅支持原版、浅雾蓝和石墨灰");
        }
        SysConfig config = configMapper.checkConfigKeyUnique(ISysConfigService.SIDEBAR_THEME_KEY);
        int rows;
        if (config == null)
        {
            config = new SysConfig();
            config.setConfigKey(ISysConfigService.SIDEBAR_THEME_KEY);
            config.setConfigName("全系统侧栏配色");
            config.setConfigType("Y");
            config.setConfigValue(theme);
            config.setCreateBy(SecurityUtils.getUsername());
            rows = configService.insertConfig(config);
        }
        else
        {
            config.setConfigValue(theme);
            config.setUpdateBy(SecurityUtils.getUsername());
            rows = configService.updateConfig(config);
        }
        return rows > 0 ? AjaxResult.success("操作成功", theme) : AjaxResult.error("侧栏配色保存失败，请重试");
    }
}
