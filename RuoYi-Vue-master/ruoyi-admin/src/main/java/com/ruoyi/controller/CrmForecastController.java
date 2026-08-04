package com.ruoyi.system.controller;

import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmForecastData;
import com.ruoyi.system.domain.CrmPivotConfig;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.service.ICrmForecastService;
import com.ruoyi.system.service.ICrmPivotConfigService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/**
 * 月度预测Controller
 */
@RestController
@RequestMapping("/crm/forecast")
public class CrmForecastController extends BaseController
{
    private static final String[] SHEET_TYPES = {"xinqian", "kaipiao_stock", "huikuan_stock"};
    private static final String[] SHEET_NAMES = {"新签", "存量开票", "存量回款"};
    private static final String PAGE_TYPE = "forecast_analysis";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> ROW_TYPE = new TypeReference<Map<String, Object>>() {};

    @Autowired
    private ICrmForecastService forecastService;

    @Autowired
    private ICrmPivotConfigService pivotConfigService;

    @Autowired
    private SysDeptMapper deptMapper;

    /** 预测分析按当前登录用户可见的责任人范围取数 */
    private Long scopeUserId()
    {
        return SecurityUtils.getUserId();
    }

    /** 上传预测数据（3 张表） */
    @PreAuthorize("@ss.hasPermi('system:forecast:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file,
                                 @RequestParam("forecastMonth") String forecastMonth)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Map<String, Object> result = forecastService.importData(
            file, forecastMonth, loginUser.getUserId(), loginUser.getUser().getNickName(), loginUser.getDeptId());
        return success(result);
    }

    /** 预测月份列表 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/months")
    public AjaxResult getMonths()
    {
        return success(forecastService.getMonths(scopeUserId()));
    }

    /** 某月某 sheet 明细 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/sheetData")
    public AjaxResult getSheetData(@RequestParam String month,
                                   @RequestParam String sheetType,
                                   @RequestParam(required = false) String managerUserIds,
                                   @RequestParam(required = false) String deptIds)
    {
        return success(forecastService.getSheetData(scopeUserId(), month, sheetType, parseIds(managerUserIds), parseIds(deptIds)));
    }

    /** 某 sheet 列定义 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/sheetColumns/{sheetType}")
    public AjaxResult getSheetColumns(@PathVariable String sheetType)
    {
        return success(forecastService.getSheetColumns(sheetType));
    }

    /** 修改单行完成情况 */
    @PreAuthorize("@ss.hasPermi('system:forecast:import')")
    @PutMapping("/status")
    public AjaxResult updateStatus(@RequestBody Map<String, Object> body)
    {
        Object idObj = body.get("id");
        Object statusObj = body.get("status");
        if (idObj == null || statusObj == null) return AjaxResult.error("参数不完整");
        Long id = Long.valueOf(String.valueOf(idObj));
        forecastService.updateStatus(scopeUserId(), id, String.valueOf(statusObj));
        return success();
    }

    /** 同步已完成 */
    @PreAuthorize("@ss.hasPermi('system:forecast:import')")
    @PostMapping("/syncCompleted")
    public AjaxResult syncCompleted(@RequestParam String month)
    {
        return success(forecastService.syncCompleted(scopeUserId(), month));
    }

    /** 汇总本部组长预测数据 */
    @PreAuthorize("@ss.hasPermi('system:forecast:import')")
    @PostMapping("/consolidate")
    public AjaxResult consolidate(@RequestParam String forecastMonth,
                                  @RequestParam(required = false) String deptIds)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        return success(forecastService.consolidate(
            forecastMonth,
            loginUser.getUserId(),
            loginUser.getUser().getNickName(),
            loginUser.getDeptId(),
            parseIds(deptIds)));
    }

    /** 筛选选项 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/filterOptions")
    public AjaxResult filterOptions()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Map<String, Object> data = new LinkedHashMap<>();
        String roleLevel = CrmRoleLevelUtils.getCurrentRoleLevel();
        data.put("roleLevel", roleLevel);
        data.put("canAggregate", false);
        data.put("canDelete", CrmRoleLevelUtils.canDelete());
        data.put("managerOptions", CrmDataScopeUtils.resolveVisibleManagers());
        data.put("groupOptions", groupOptions(roleLevel, loginUser.getDeptId()));
        data.put("currentMonth", java.time.YearMonth.now(java.time.ZoneId.of("Asia/Shanghai")).toString());
        return success(data);
    }

    /** 预测进度概览 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/overview")
    public AjaxResult overview(@RequestParam String month,
                               @RequestParam(required = false) String managerUserIds,
                               @RequestParam(required = false) String deptIds)
    {
        return success(forecastService.getOverview(scopeUserId(), month, parseIds(managerUserIds), parseIds(deptIds)));
    }

    /** 预测进度金额下钻明细 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/detail")
    public AjaxResult progressDetail(@RequestParam String month,
                                     @RequestParam String groupKey,
                                     @RequestParam(required = false) String categoryKey,
                                     @RequestParam String metricKey,
                                     @RequestParam(required = false) String managerUserIds,
                                     @RequestParam(required = false) String deptIds)
    {
        return success(forecastService.getProgressDetails(
            scopeUserId(), month, groupKey, categoryKey, metricKey,
            parseIds(managerUserIds), parseIds(deptIds)));
    }

    /** 汇总 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/summary")
    public AjaxResult summary(@RequestParam String month,
                              @RequestParam(required = false) String managerUserIds,
                              @RequestParam(required = false) String deptIds)
    {
        return success(forecastService.getSummary(scopeUserId(), month, parseIds(managerUserIds), parseIds(deptIds)));
    }

    /** 汇总表金额下钻明细 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/summary/detail")
    public AjaxResult summaryDetail(@RequestParam String month,
                                    @RequestParam String sheetType,
                                    @RequestParam(required = false) String category,
                                    @RequestParam String metricKey,
                                    @RequestParam(required = false) String managerUserIds,
                                    @RequestParam(required = false) String deptIds)
    {
        return success(forecastService.getSummaryDetails(
            scopeUserId(), month, sheetType, category, metricKey,
            parseIds(managerUserIds), parseIds(deptIds)));
    }

    /** 新签差异（本月预测 vs 去年同月完成） */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/diff")
    public AjaxResult diff(@RequestParam String month,
                           @RequestParam(required = false) String managerUserIds,
                           @RequestParam(required = false) String deptIds)
    {
        return success(forecastService.getDiff(scopeUserId(), month, parseIds(managerUserIds), parseIds(deptIds)));
    }

    /** 新签同期差异金额下钻明细 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/diff/detail")
    public AjaxResult diffDetail(@RequestParam String month,
                                 @RequestParam(required = false) String category,
                                 @RequestParam String metricKey,
                                 @RequestParam(required = false) String managerUserIds,
                                 @RequestParam(required = false) String deptIds)
    {
        return success(forecastService.getDiffDetails(
            scopeUserId(), month, category, metricKey,
            parseIds(managerUserIds), parseIds(deptIds)));
    }

    /** 透视数据：行数据 + 完成情况 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/pivotData")
    public AjaxResult pivotData(@RequestParam String month,
                                @RequestParam String sheetType,
                                @RequestParam(required = false) String managerUserIds,
                                @RequestParam(required = false) String deptIds)
    {
        List<CrmForecastData> list = forecastService.getSheetData(scopeUserId(), month, sheetType, parseIds(managerUserIds), parseIds(deptIds));
        List<Map<String, Object>> rows = new ArrayList<>(list.size());
        for (CrmForecastData d : list)
        {
            Map<String, Object> row = parse(d.getDataJson());
            row.put("完成情况", d.getCompleteStatus());
            rows.add(row);
        }
        return success(rows);
    }

    /** 透视字段 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/pivotFields/{sheetType}")
    public AjaxResult pivotFields(@PathVariable String sheetType)
    {
        List<Map<String, String>> cols = forecastService.getSheetColumns(sheetType);
        List<Map<String, String>> fields = new ArrayList<>();
        for (Map<String, String> col : cols)
        {
            fields.add(field(col.get("title"), "string"));
        }
        fields.add(field("完成情况", "string"));
        return success(fields);
    }

    /** 加载透视配置 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/pivotConfig/{sheetType}")
    public AjaxResult getPivotConfig(@PathVariable String sheetType)
    {
        CrmPivotConfig config = pivotConfigService.getConfig(SecurityUtils.getUserId(), PAGE_TYPE, sheetType);
        return success(config);
    }

    /** 保存透视配置 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @PutMapping("/pivotConfig/{sheetType}")
    public AjaxResult savePivotConfig(@PathVariable String sheetType, @RequestBody Map<String, String> body)
    {
        pivotConfigService.saveConfig(SecurityUtils.getUserId(), PAGE_TYPE, sheetType, body.get("configJson"));
        return success();
    }

    /** 导出当月预测 */
    @PreAuthorize("@ss.hasPermi('system:forecast:export')")
    @GetMapping("/export")
    public void export(@RequestParam String month,
                       @RequestParam(required = false) String managerUserIds,
                       @RequestParam(required = false) String deptIds,
                       HttpServletResponse response)
    {
        try
        {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename=" +
                URLEncoder.encode("月度预测_" + month + ".xlsx", "UTF-8"));

            try (XSSFWorkbook wb = new XSSFWorkbook();
                 OutputStream os = response.getOutputStream())
            {
                for (int s = 0; s < SHEET_TYPES.length; s++)
                {
                    Sheet sheet = wb.createSheet(SHEET_NAMES[s]);
                    List<Map<String, String>> cols = forecastService.getSheetColumns(SHEET_TYPES[s]);
                    List<CrmForecastData> data = forecastService.getSheetData(scopeUserId(), month, SHEET_TYPES[s], parseIds(managerUserIds), parseIds(deptIds));

                    Row header = sheet.createRow(0);
                    header.createCell(0).setCellValue("完成情况(系统)");
                    for (int c = 0; c < cols.size(); c++)
                    {
                        header.createCell(c + 1).setCellValue(cols.get(c).get("title"));
                    }

                    int rowIdx = 1;
                    for (CrmForecastData d : data)
                    {
                        Row row = sheet.createRow(rowIdx++);
                        row.createCell(0).setCellValue(d.getCompleteStatus() == null ? "" : d.getCompleteStatus());
                        Map<String, Object> json = parse(d.getDataJson());
                        for (int c = 0; c < cols.size(); c++)
                        {
                            Object v = json.get(cols.get(c).get("title"));
                            row.createCell(c + 1).setCellValue(v == null ? "" : String.valueOf(v));
                        }
                    }
                }
                wb.write(os);
                os.flush();
            }
        }
        catch (Exception e)
        {
            logger.error("导出月度预测失败", e);
        }
    }

    /** 删除预测明细行 */
    @PreAuthorize("@ss.hasPermi('system:forecast:import')")
    @DeleteMapping("/{ids}")
    public AjaxResult delete(@PathVariable Long[] ids)
    {
        return toAjax(forecastService.deleteByIds(scopeUserId(), ids));
    }

    private Map<String, Object> parse(String json)
    {
        if (json == null || json.isEmpty()) return new LinkedHashMap<>();
        try { return JSON.readValue(json, ROW_TYPE); }
        catch (Exception e) { return new LinkedHashMap<>(); }
    }

    private Map<String, String> field(String name, String type)
    {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("field", name);
        f.put("title", name);
        f.put("type", type);
        return f;
    }

    private List<Long> parseIds(String ids)
    {
        if (ids == null || ids.trim().isEmpty()) return null;
        List<Long> list = new ArrayList<>();
        for (String part : ids.split(","))
        {
            String trimmed = part.trim();
            if (!trimmed.isEmpty())
            {
                list.add(Long.parseLong(trimmed));
            }
        }
        return list;
    }

    private List<Map<String, Object>> groupOptions(String roleLevel, Long deptId)
    {
        List<Map<String, Object>> groups = new ArrayList<>();
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(roleLevel)) return groups;
        if (CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(roleLevel))
        {
            SysDept dept = deptMapper.selectDeptById(deptId);
            if (dept != null) groups.add(group(dept.getDeptId(), dept.getDeptName()));
            return groups;
        }
        Long parentDeptId = CrmRoleLevelUtils.isAdmin() ? 201L : deptId;
        List<SysDept> children = deptMapper.selectChildrenDeptById(parentDeptId);
        if (children != null)
        {
            for (SysDept child : children)
            {
                if (!child.getDeptId().equals(parentDeptId) && "0".equals(child.getStatus()))
                {
                    groups.add(group(child.getDeptId(), child.getDeptName()));
                }
            }
        }
        return groups;
    }

    private Map<String, Object> group(Long deptId, String deptName)
    {
        Map<String, Object> group = new LinkedHashMap<>();
        group.put("deptId", deptId);
        group.put("deptName", deptName);
        return group;
    }
}
