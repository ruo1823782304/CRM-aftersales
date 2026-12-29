package com.ruoyi.system.controller;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.system.domain.CrmMarketPromotion;
import com.ruoyi.system.mapper.CrmMarketPromotionMapper;
import com.ruoyi.system.service.CrmMarketPromotionService;
import com.ruoyi.system.utils.CrmBusinessPromotionPermissionUtils;
import com.ruoyi.system.utils.CrmRecordSort;

/** 市场推广沿用商务推广菜单权限和数据范围，单独维护表样及数据。 */
@RestController
@RequestMapping("/crm/marketPromotion")
public class CrmMarketPromotionController extends BaseController
{
    @Autowired private CrmMarketPromotionMapper mapper;
    @Autowired private CrmMarketPromotionService service;

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmMarketPromotion query)
    {
        CrmBusinessPromotionPermissionUtils.applyReadScope(query);
        CrmRecordSort.startPage("marketPromotion");
        return getDataTable(mapper.selectList(query));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:add')")
    @Log(title = "市场推广", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmMarketPromotion row)
    {
        row.setId(null);
        return toAjax(service.save(row));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:edit')")
    @Log(title = "市场推广", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmMarketPromotion row)
    {
        if (row.getId() == null) return error("记录ID不能为空");
        return toAjax(service.save(row));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:remove')")
    @Log(title = "市场推广", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) { return toAjax(service.delete(ids)); }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:export')")
    @Log(title = "市场推广", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmMarketPromotion query,
                       @RequestParam(required = false) String ids) throws Exception
    {
        if (ids != null && !ids.isBlank()) query.getParams().put("ids",
            Arrays.stream(ids.split(",")).map(String::trim).map(Long::valueOf).toList());
        CrmBusinessPromotionPermissionUtils.applyReadScope(query);
        CrmRecordSort.startExport("marketPromotion");
        writeWorkbook(response, mapper.selectList(query), false);
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:import')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception { writeWorkbook(response, List.of(), true); }

    static XSSFWorkbook workbook(List<CrmMarketPromotion> rows, boolean template)
    {
        var wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet("市场推广");
        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        headerStyle.setWrapText(true);
        Font font = wb.createFont(); font.setBold(true); font.setColor(IndexedColors.WHITE.getIndex()); headerStyle.setFont(font);
        CellStyle textStyle = wb.createCellStyle(); textStyle.setWrapText(true);
        CellStyle dateStyle = wb.createCellStyle(); dateStyle.setWrapText(true);
        dateStyle.setDataFormat(wb.createDataFormat().getFormat(CrmExcelDates.EXCEL_FORMAT));
        Row header = sheet.createRow(0); header.setHeightInPoints(36);
        for (int c = 0; c < CrmMarketPromotion.FIELDS.length; c++)
        {
            String key = CrmMarketPromotion.FIELDS[c];
            var excel = CrmMarketPromotionService.column(key);
            Cell cell = header.createCell(c); cell.setCellValue(excel.name()); cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(c, (List.of("followProgress", "painPoints", "nextPlan").contains(key) ? 45 : 24) * 256);
            sheet.setDefaultColumnStyle(c, "followDates".equals(key) ? dateStyle : textStyle);
            if (excel.combo().length > 0)
            {
                var helper = sheet.getDataValidationHelper();
                var validation = helper.createValidation(helper.createExplicitListConstraint(excel.combo()),
                    new CellRangeAddressList(1, 1048575, c, c));
                validation.setShowErrorBox(true); validation.createErrorBox("填写错误", "请从下拉框选择");
                sheet.addValidationData(validation);
            }
        }
        int count = template ? 1000 : Math.max(1, rows.size());
        for (int r = 0; r < count; r++)
        {
            Row target = sheet.createRow(r + 1);
            var bean = r < rows.size() ? new BeanWrapperImpl(rows.get(r)) : null;
            for (int c = 0; c < CrmMarketPromotion.FIELDS.length; c++)
            {
                String key = CrmMarketPromotion.FIELDS[c];
                Cell cell = target.createCell(c); cell.setCellStyle("followDates".equals(key) ? dateStyle : textStyle);
                Object value = bean == null ? null : bean.getPropertyValue(key);
                if (value == null) continue;
                if ("followDates".equals(key))
                {
                    String[] dates = value.toString().split("\\R", -1);
                    if (dates.length == 1) CrmExcelDates.write(cell, CrmExcelDates.parse(dates[0], "跟进时间"));
                    else cell.setCellValue(Arrays.stream(dates).map(date -> date.endsWith(" 00:00:00.000")
                        ? date.substring(0, 10) : date)
                        .collect(java.util.stream.Collectors.joining("\n")));
                    target.setHeightInPoints(Math.max(22, dates.length * 18));
                }
                else if (value instanceof Number number) cell.setCellValue(number.doubleValue());
                else cell.setCellValue(value.toString());
            }
        }
        for (int c = 0; c < CrmMarketPromotion.FIELDS.length; c++)
            if (!"followDates".equals(CrmMarketPromotion.FIELDS[c]))
            {
                if ("communicationCount".equals(CrmMarketPromotion.FIELDS[c]))
                    com.ruoyi.common.utils.poi.ExcelUtil.styleColumn(sheet, c, 0, "0");
                else com.ruoyi.common.utils.poi.ExcelUtil.styleTextColumn(sheet, c, 0);
            }
        sheet.createFreezePane(0, 1);
        if (template)
        {
            Sheet guide = wb.createSheet("填写说明");
            String[] tips = { "推广产品、机构名称必填；相同推广产品＋机构名称导入时更新整条记录，空白字段也会覆盖。",
                "客户经理留空时归属当前导入人，填写时须在当前用户可写范围内。",
                "一条业务记录可填写多次跟进：跟进时间和跟进进度两格分别按行对应，同一次进度请勿另起行。",
                "日期支持Excel原生日期、文本日期和公式；多次日期用单元格内换行分隔，显示为yyyy-mm-dd。",
                "沟通次数填写非负整数；手机号按文本填写。",
                "是否产生线索可留空；产生线索时填写线索编号，提交本周数据时如在线索跟进中未找到，将提醒，核对后可继续提交。" };
            for (int i = 0; i < tips.length; i++) guide.createRow(i).createCell(0).setCellValue(tips[i]);
            guide.setColumnWidth(0, 110 * 256);
        }
        CrmFieldWorkbookHook.apply(wb);
        return wb;
    }

    private void writeWorkbook(HttpServletResponse response, List<CrmMarketPromotion> rows, boolean template) throws Exception
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + URLEncoder.encode(
            template ? "市场推广导入模板.xlsx" : "市场推广.xlsx", StandardCharsets.UTF_8).replace("+", "%20"));
        try (var wb = workbook(rows, template)) { wb.write(response.getOutputStream()); }
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:import')")
    @Log(title = "市场推广", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        int success = 0;
        List<Map<String, Object>> failures = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(file.getInputStream()))
        {
            CrmFieldWorkbookHook.normalizeImport(wb);
            Sheet sheet = wb.getSheetAt(0);
            Map<String, Integer> columns = headers(sheet);
            var formatter = new DataFormatter();
            var evaluator = wb.getCreationHelper().createFormulaEvaluator();
            for (int r = 1; r <= sheet.getLastRowNum(); r++)
            {
                Row source = sheet.getRow(r);
                if (source == null) continue;
                boolean blank = true;
                for (int c : columns.values()) if (!formatter.formatCellValue(source.getCell(c), evaluator).isBlank()) { blank = false; break; }
                if (blank) continue;
                try { service.importUpsert(readRow(source, columns)); success++; }
                catch (Exception e) { failures.add(Map.of("row", r + 1, "msg", "工作表“" + sheet.getSheetName() + "”第" + (r + 1) + "行：" + CrmImportUtils.toFriendlyImportMsg(e))); }
            }
        }
        return AjaxResult.success("导入完成", Map.of("successCount", success, "failCount", failures.size(), "failDetails", failures));
    }

    static Map<String, Integer> headers(Sheet sheet)
    {
        Row row = sheet.getRow(0);
        if (row == null) throw new IllegalArgumentException("模板有误，请重新下载导入模板");
        Map<String, Integer> columns = new HashMap<>();
        var formatter = new DataFormatter();
        for (Cell cell : row)
        {
            String name = formatter.formatCellValue(cell).trim();
            if (!name.isEmpty() && columns.put(name, cell.getColumnIndex()) != null) throw new IllegalArgumentException("模板有误，表头重复：" + name);
        }
        Map<String, Integer> result = new HashMap<>();
        for (String key : CrmMarketPromotion.FIELDS)
        {
            String label = CrmMarketPromotionService.column(key).name();
            if (!columns.containsKey(label)) throw new IllegalArgumentException("模板有误，缺少表头“" + label + "”");
            result.put(key, columns.get(label));
        }
        return result;
    }

    static CrmMarketPromotion readRow(Row source, Map<String, Integer> columns)
    {
        var row = new CrmMarketPromotion();
        var bean = new BeanWrapperImpl(row);
        var formatter = new DataFormatter();
        var evaluator = source.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();
        for (String key : CrmMarketPromotion.FIELDS)
        {
            Cell cell = source.getCell(columns.get(key));
            String value = formatter.formatCellValue(cell, evaluator);
            if ("followDates".equals(key) && !value.isBlank())
            {
                CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
                if (type == CellType.NUMERIC || !value.contains("\n") && !value.contains("\r"))
                {
                    var format = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
                    format.setTimeZone(java.util.TimeZone.getTimeZone(CrmExcelDates.ZONE));
                    value = format.format(CrmExcelDates.read(cell, "跟进时间"));
                }
            }
            if ("communicationCount".equals(key))
            {
                try { row.setCommunicationCount(value.isBlank() ? null : BigDecimal.valueOf(new BigDecimal(value.trim()).intValueExact())); }
                catch (ArithmeticException | NumberFormatException e) { throw new IllegalArgumentException("沟通次数“" + value + "”必须为非负整数，且不超过2147483647"); }
            }
            else bean.setPropertyValue(key, value);
        }
        return row;
    }
}
