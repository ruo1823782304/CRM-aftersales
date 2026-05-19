package com.ruoyi.system.controller;

import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmPivotConfig;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmPivotConfigService;

/**
 * 已完成分析Controller
 */
@RestController
@RequestMapping("/crm/completedAnalysis")
public class CrmCompletedAnalysisController extends BaseController
{
    @Autowired
    private ICrmCompletedService completedService;

    @Autowired
    private ICrmPivotConfigService pivotConfigService;

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> ROW_TYPE =
        new TypeReference<Map<String, Object>>() {};

    /** 获取某sheet全部数据用于透视 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/pivotData/{sheetType}")
    public AjaxResult getPivotData(@PathVariable String sheetType)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        // 管理员查看全库最新上传（通常是已汇总数据），普通用户仅看自己的最新上传
        Long userId = loginUser.getUser().isAdmin() ? null : loginUser.getUserId();
        CrmCompletedUpload upload = completedService.getLatestUpload(userId);
        if (upload == null)
        {
            return success(Collections.emptyList());
        }
        List<CrmCompletedData> list = completedService.getSheetData(upload.getId(), sheetType);
        List<Map<String, Object>> rows = new ArrayList<>(list.size());
        for (CrmCompletedData d : list)
        {
            String json = d.getDataJson();
            if (json == null || json.isEmpty())
            {
                rows.add(new LinkedHashMap<>());
                continue;
            }
            try
            {
                rows.add(JSON_MAPPER.readValue(json, ROW_TYPE));
            }
            catch (Exception e)
            {
                rows.add(new LinkedHashMap<>());
            }
        }
        return success(rows);
    }

    /** 获取某sheet的字段列表 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/pivotFields/{sheetType}")
    public AjaxResult getPivotFields(@PathVariable String sheetType)
    {
        List<Map<String, String>> cols = completedService.getSheetColumns(sheetType);
        // 转为字段定义格式
        List<Map<String, String>> fields = new ArrayList<>();
        for (Map<String, String> col : cols)
        {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("field", col.get("title"));
            f.put("title", col.get("title"));
            f.put("type", "string");
            fields.add(f);
        }
        return success(fields);
    }

    /** 加载透视配置 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/pivotConfig/{sheetType}")
    public AjaxResult getPivotConfig(@PathVariable String sheetType)
    {
        Long userId = SecurityUtils.getUserId();
        CrmPivotConfig config = pivotConfigService.getConfig(userId, "completed_analysis", sheetType);
        return success(config);
    }

    /** 保存透视配置 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @PutMapping("/pivotConfig/{sheetType}")
    public AjaxResult savePivotConfig(@PathVariable String sheetType, @RequestBody Map<String, String> body)
    {
        Long userId = SecurityUtils.getUserId();
        pivotConfigService.saveConfig(userId, "completed_analysis", sheetType, body.get("configJson"));
        return success();
    }
}
