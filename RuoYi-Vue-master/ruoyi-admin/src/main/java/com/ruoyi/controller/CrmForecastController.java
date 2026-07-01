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
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmForecastData;
import com.ruoyi.system.domain.CrmPivotConfig;
import com.ruoyi.system.service.ICrmForecastService;
import com.ruoyi.system.service.ICrmPivotConfigService;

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

    /** 当前作用域用户：管理员看全部(null)，普通用户看自己 */
    private Long scopeUserId()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        return loginUser.getUser().isAdmin() ? null : loginUser.getUserId();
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
    public AjaxResult getSheetData(@RequestParam String month, @RequestParam String sheetType)
    {
        return success(forecastService.getSheetData(scopeUserId(), month, sheetType));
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
        forecastService.updateStatus(id, String.valueOf(statusObj));
        return success();
    }

    /** 同步已完成 */
    @PreAuthorize("@ss.hasPermi('system:forecast:import')")
    @PostMapping("/syncCompleted")
    public AjaxResult syncCompleted(@RequestParam String month)
    {
        return success(forecastService.syncCompleted(scopeUserId(), month));
    }

    /** 预测进度概览 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/overview")
    public AjaxResult overview(@RequestParam String month)
    {
        return success(forecastService.getOverview(scopeUserId(), month));
    }

    /** 汇总 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/summary")
    public AjaxResult summary(@RequestParam String month)
    {
        return success(forecastService.getSummary(scopeUserId(), month));
    }

    /** 差异（26 预测 vs 25 同期） */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/analysis/diff")
    public AjaxResult diff(@RequestParam String month)
    {
        return success(forecastService.getDiff(scopeUserId(), month));
    }

    /** 透视数据：行数据 + 完成情况 */
    @PreAuthorize("@ss.hasPermi('system:forecast:list')")
    @GetMapping("/pivotData")
    public AjaxResult pivotData(@RequestParam String month, @RequestParam String sheetType)
    {
        List<CrmForecastData> list = forecastService.getSheetData(scopeUserId(), month, sheetType);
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
    public void export(@RequestParam String month, HttpServletResponse response)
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
                    List<CrmForecastData> data = forecastService.getSheetData(scopeUserId(), month, SHEET_TYPES[s]);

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
}
