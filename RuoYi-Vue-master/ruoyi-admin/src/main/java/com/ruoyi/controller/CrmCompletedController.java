package com.ruoyi.system.controller;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.utils.CrmCompletedTemplateConfig;
import com.ruoyi.system.utils.CrmCompletedWorkbookUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/**
 * 已完成数据Controller
 */
@RestController
@RequestMapping("/crm/completed")
public class CrmCompletedController extends BaseController
{
    private static final String HISTORY_STATUS_PREFIX = "历史导入-";

    @Autowired
    private ICrmCompletedService completedService;

    /** 下载导入模板 */
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        try
        {
            generateTemplate(response);
        }
        catch (Exception e)
        {
            logger.error("下载模板失败", e);
        }
    }

    /** 上传已完成数据 */
    @PreAuthorize("@ss.hasPermi('system:completed:import')")
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long userId = loginUser.getUserId();
        String userName = loginUser.getUser().getNickName();
        Long deptId = loginUser.getDeptId();
        Map<String, Object> result = completedService.importData(file, userId, userName, deptId);
        return success(result);
    }

    /** 导入历史年份已完成数据：用于同期统计，不覆盖当前快照。仅管理员可维护 */
    @PreAuthorize("@ss.hasPermi('system:completed:import')")
    @PostMapping("/importHistory")
    public AjaxResult importHistory(@RequestParam("file") MultipartFile file,
                                    @RequestParam("year") Integer year)
    {
        if (!CrmRoleLevelUtils.isAdmin() && !CrmRoleLevelUtils.isDataEntry(CrmRoleLevelUtils.getCurrentResolvedUser()))
        {
            return AjaxResult.error("无权限：历史数据仅管理员或部门管理员可维护");
        }
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long userId = loginUser.getUserId();
        String userName = loginUser.getUser().getNickName();
        Long deptId = loginUser.getDeptId();
        Map<String, Object> result = completedService.importHistoryData(file, year, userId, userName, deptId);
        return success(result);
    }

    /** 获取上传记录列表 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/uploads")
    public AjaxResult getUploads(@RequestParam(required = false) Long deptId)
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        // 管理员查看所有上传记录，不按userId过滤
        Long userId = loginUser.getUser().isAdmin() ? null : loginUser.getUserId();
        List<CrmCompletedUpload> list = completedService.getUploadList(userId, deptId);
        if (userId != null && deptId == null)
        {
            Set<Long> existingIds = new HashSet<>();
            for (CrmCompletedUpload upload : list)
            {
                existingIds.add(upload.getId());
            }
            for (CrmCompletedUpload upload : completedService.getUploadList(null, null))
            {
                if (isHistoryUpload(upload) && existingIds.add(upload.getId()))
                {
                    list.add(upload);
                }
            }
        }
        return success(list);
    }

    /** 获取当前用户最新上传记录（管理员可查看所有人的） */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/latest")
    public AjaxResult getLatest()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        // 管理员查看所有人的最新上传，普通用户仅看自己的
        Long userId = loginUser.getUser().isAdmin() ? null : loginUser.getUserId();
        CrmCompletedUpload upload = completedService.getLatestUpload(userId);
        return success(upload);
    }

    /** 获取某sheet数据 */
    @PreAuthorize("@ss.hasPermi('system:completed:list')")
    @GetMapping("/sheetData")
    public AjaxResult getSheetData(@RequestParam Long uploadId, @RequestParam String sheetType)
    {
        List<CrmCompletedData> list = completedService.getSheetData(uploadId, sheetType);
        return success(list);
    }

    /** 获取sheet列定义 */
    @GetMapping("/sheetColumns/{sheetType}")
    public AjaxResult getSheetColumns(@PathVariable String sheetType)
    {
        List<Map<String, String>> cols = completedService.getSheetColumns(sheetType);
        return success(cols);
    }

    /** 汇总下级数据 */
    @PreAuthorize("@ss.hasPermi('system:completed:consolidate')")
    @PostMapping("/consolidate")
    public AjaxResult consolidate()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        Long userId = loginUser.getUserId();
        String userName = loginUser.getUser().getNickName();
        Long deptId = loginUser.getDeptId();
        CrmCompletedUpload result = completedService.consolidate(userId, userName, deptId);
        return success(result);
    }

    /** 同步最新已上传的已完成数据到开票/回款关注标识 */
    @PreAuthorize("@ss.hasAnyPermi('system:completed:consolidate,system:completed:import')")
    @PostMapping("/sync")
    public AjaxResult sync(@RequestBody Map<String, Object> request)
    {
        Long userId = SecurityUtils.getUserId();
        Object typeObj = request == null ? null : request.get("type");
        String type = typeObj == null ? "" : String.valueOf(typeObj).trim();
        Map<String, Object> result = completedService.syncCompleted(type, userId);
        return success(result);
    }

    /** 导出为Excel */
    @PreAuthorize("@ss.hasPermi('system:completed:export')")
    @GetMapping("/export")
    public void export(@RequestParam Long uploadId, HttpServletResponse response)
    {
        try
        {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename=" +
                URLEncoder.encode("已完成数据导出.xlsx", "UTF-8"));

            try (XSSFWorkbook wb = loadTemplateWorkbook();
                 OutputStream os = response.getOutputStream())
            {
                Map<String, CellStyle[]> templateStyles = CrmCompletedWorkbookUtils.clearDataRows(wb);

                for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
                {
                    Sheet sheet = wb.getSheet(CrmCompletedTemplateConfig.sheetName(sheetType));
                    List<Map<String, String>> cols = completedService.getSheetColumns(sheetType);
                    List<CrmCompletedData> data = completedService.getSheetData(uploadId, sheetType);
                    CellStyle[] baseStyles = templateStyles.get(sheetType);
                    CellStyle[] amountStyles = new CellStyle[cols.size()];
                    CellStyle[] percentStyles = new CellStyle[cols.size()];
                    CellStyle[] dateStyles = new CellStyle[cols.size()];

                    Row headerRow = sheet.getRow(0);
                    if (headerRow == null) headerRow = sheet.createRow(0);
                    for (int c = 0; c < cols.size(); c++)
                    {
                        Cell headerCell = headerRow.getCell(c);
                        if (headerCell == null) headerCell = headerRow.createCell(c);
                        headerCell.setCellValue(cols.get(c).get("title"));
                    }

                    // 写数据
                    com.fasterxml.jackson.databind.ObjectMapper jsonMapper = new com.fasterxml.jackson.databind.ObjectMapper();
                    int rowIdx = 1;
                    for (CrmCompletedData d : data)
                    {
                        Row row = sheet.createRow(rowIdx++);
                        try
                        {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> rowData = jsonMapper.readValue(d.getDataJson(), Map.class);
                            for (int c = 0; c < cols.size(); c++)
                            {
                                String title = cols.get(c).get("title");
                                Object val = rowData.get(title);
                                Cell cell = row.createCell(c);
                                if (baseStyles != null && c < baseStyles.length && baseStyles[c] != null)
                                {
                                    cell.setCellStyle(baseStyles[c]);
                                }
                                String sval = val == null ? "" : val.toString();
                                if (sval.isEmpty())
                                {
                                    cell.setCellValue("");
                                }
                                else if (CrmCompletedTemplateConfig.isNumberField(sheetType, title))
                                {
                                    Double amt = parseExportAmount(sval);
                                    if (amt != null)
                                    {
                                        cell.setCellValue(amt);
                                        if (amountStyles[c] == null)
                                        {
                                            amountStyles[c] = wb.createCellStyle();
                                            if (baseStyles != null && c < baseStyles.length && baseStyles[c] != null)
                                                amountStyles[c].cloneStyleFrom(baseStyles[c]);
                                            amountStyles[c].setDataFormat(wb.createDataFormat().getFormat("0.00"));
                                        }
                                        cell.setCellStyle(amountStyles[c]);
                                        if (sval.trim().endsWith("%")) {
                                            if (percentStyles[c] == null) {
                                                percentStyles[c] = wb.createCellStyle();
                                                percentStyles[c].cloneStyleFrom(amountStyles[c]);
                                                percentStyles[c].setDataFormat(wb.createDataFormat().getFormat("0.00%"));
                                            }
                                            cell.setCellStyle(percentStyles[c]);
                                        }
                                    }
                                    else cell.setCellValue(sval);
                                }
                                else if (CrmCompletedTemplateConfig.isDateField(sheetType, title))
                                {
                                    Date date = com.ruoyi.common.utils.poi.CrmExcelDates.parse(sval, title);
                                    if (date != null)
                                    {
                                        com.ruoyi.common.utils.poi.CrmExcelDates.write(cell, date);
                                        if (dateStyles[c] == null)
                                        {
                                            dateStyles[c] = wb.createCellStyle();
                                            if (baseStyles != null && c < baseStyles.length && baseStyles[c] != null)
                                                dateStyles[c].cloneStyleFrom(baseStyles[c]);
                                            dateStyles[c].setDataFormat(wb.createDataFormat().getFormat("yyyy-mm-dd"));
                                        }
                                        cell.setCellStyle(dateStyles[c]);
                                    }
                                    else
                                    {
                                        cell.setCellValue(sval);
                                    }
                                }
                                else
                                {
                                    cell.setCellValue(sval);
                                }
                            }
                        }
                        catch (Exception error) {
                            throw new com.ruoyi.common.exception.ServiceException("导出「" + sheet.getSheetName()
                                + "」第" + (row.getRowNum() + 1) + "行失败：" + error.getMessage());
                        }
                    }
                }
                CrmCompletedWorkbookUtils.applyDropdowns(wb);
                com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
                wb.write(os);
                os.flush();
            }
        }
        catch (Exception e)
        {
            logger.error("导出已完成数据失败", e);
            throw new com.ruoyi.common.exception.ServiceException("导出已完成数据失败：" + e.getMessage());
        }
    }

    /** 金额字符串转数字（去千分位/空白）；非数字返回 null */
    private Double parseExportAmount(String s)
    {
        if (s == null) return null;
        String t = s.replace(",", "").replace("，", "").trim();
        if (t.isEmpty()) return null;
        try { return t.endsWith("%") ? new java.math.BigDecimal(t.substring(0, t.length() - 1)).movePointLeft(2).doubleValue() : Double.valueOf(t); }
        catch (Exception e) { return null; }
    }

    private boolean isHistoryUpload(CrmCompletedUpload upload)
    {
        return upload != null && upload.getStatus() != null && upload.getStatus().startsWith(HISTORY_STATUS_PREFIX);
    }

    /** 动态生成模板 */
    private void generateTemplate(HttpServletResponse response) throws Exception
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=" +
            URLEncoder.encode("已完成数据导入模板.xlsx", "UTF-8"));

        try (XSSFWorkbook wb = loadTemplateWorkbook();
             OutputStream os = response.getOutputStream())
        {
            CrmCompletedWorkbookUtils.clearDataRows(wb);
            CrmCompletedWorkbookUtils.applyDropdowns(wb);
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
            wb.write(os);
            os.flush();
        }
    }

    private XSSFWorkbook loadTemplateWorkbook() throws Exception
    {
        InputStream is = getClass().getClassLoader().getResourceAsStream("templates/completed_template.xlsx");
        if (is != null)
        {
            try (InputStream templateStream = is)
            {
                return new XSSFWorkbook(templateStream);
            }
        }

        XSSFWorkbook workbook = new XSSFWorkbook();
        for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
        {
            Sheet sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(sheetType));
            Row header = sheet.createRow(0);
            String[] headers = CrmCompletedTemplateConfig.headers(sheetType);
            for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
        }
        return workbook;
    }
}
