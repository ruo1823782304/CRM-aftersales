package com.ruoyi.system.controller;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.service.CrmSignForecastService;
import com.ruoyi.system.service.CrmSignForecastRules.Field;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.NumberToTextConverter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

@RestController
@RequestMapping("/crm/signForecast")
public class CrmSignForecastController extends BaseController
{
    private final CrmSignForecastService service;
    @org.springframework.beans.factory.annotation.Autowired
    private RedisCache cache;
    private final com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
    public CrmSignForecastController(CrmSignForecastService service) { this.service=service; }
    @GetMapping("/options")
    @PreAuthorize("@ss.hasPermi('system:signForecast:list')")
    public AjaxResult options() { return success(service.options()); }
    @GetMapping("/list")
    @PreAuthorize("@ss.hasPermi('system:signForecast:list')")
    public Map<String,Object> list(@RequestParam Map<String,String> query) { return service.list(query,false); }

    @PostMapping("/check")
    @PreAuthorize("@ss.hasPermi('system:signForecast:list')")
    public AjaxResult check() throws Exception
    {
        Map<String,Object> result = new LinkedHashMap<>(service.check());
        result.put("checkId", UUID.randomUUID().toString());
        result.put("canExport", SecurityUtils.hasPermi("system:signForecast:export"));
        cache.setCacheObject("crm:signForecast:check:" + SecurityUtils.getUserId(), json.writeValueAsString(result), 60, java.util.concurrent.TimeUnit.MINUTES);
        return success(result);
    }

    @GetMapping("/check/export")
    @PreAuthorize("@ss.hasPermi('system:signForecast:list') and @ss.hasPermi('system:signForecast:export')")
    @SuppressWarnings("unchecked")
    public void exportCheck(HttpServletResponse response, @RequestParam String checkId) throws Exception
    {
        String saved = cache.getCacheObject("crm:signForecast:check:" + SecurityUtils.getUserId());
        if (saved == null) throw new ServiceException("校验结果已过期，请重新校验");
        Map<String,Object> result = json.readValue(saved, new com.fasterxml.jackson.core.type.TypeReference<Map<String,Object>>() {});
        if (!Objects.equals(checkId, result.get("checkId"))) throw new ServiceException("校验结果已更新，请下载最近一次校验结果");
        List<Map<String,Object>> problems = (List<Map<String,Object>>) result.get("problems");
        service.checkReadable(problems.stream().map(p -> p.get("recordId").toString()).toList());
        List<String> keys = List.of("recordId", "customerName", "productName", "serviceManager", "fieldKey", "field", "originalValue", "rule", "reason");
        com.ruoyi.common.utils.poi.ExcelUtil.exportTable(response,
            List.of("记录ID", "客户", "产品", "客服专员", "字段key", "字段", "原值", "规则", "原因"),
            java.util.Collections.nCopies(keys.size(), "text"),
            problems.stream().map(problem -> keys.stream().map(problem::get).toList()).toList());
    }

    @PostMapping
    @PreAuthorize("@ss.hasPermi('system:signForecast:add')")
    @Log(title="新签预测",businessType=BusinessType.INSERT)
    public AjaxResult add(@RequestBody Map<String,Object> row) { service.save(row,null); return success(); }
    @PutMapping("/{id}")
    @PreAuthorize("@ss.hasPermi('system:signForecast:edit')")
    @Log(title="新签预测",businessType=BusinessType.UPDATE)
    public AjaxResult edit(@PathVariable Long id,@RequestBody Map<String,Object> row) { service.save(row,id); return success(); }
    @DeleteMapping("/{ids}")
    @PreAuthorize("@ss.hasPermi('system:signForecast:remove')")
    @Log(title="新签预测",businessType=BusinessType.DELETE)
    public AjaxResult delete(@PathVariable Long[] ids) { return toAjax(service.delete(ids)); }
    public record Settings(List<Field> fields,long version) {}
    @PutMapping("/settings")
    @PreAuthorize("@ss.hasPermi('system:signForecast:settings')")
    @Log(title="新签预测字段设置",businessType=BusinessType.UPDATE)
    public AjaxResult settings(@RequestBody Settings body) { service.settings(body.fields(),body.version()); return success(); }

    @GetMapping("/importTemplate")
    @PreAuthorize("@ss.hasPermi('system:signForecast:import')")
    public void template(HttpServletResponse response) throws Exception { workbook(response,List.of(),true); }
    @GetMapping("/export")
    @PreAuthorize("@ss.hasPermi('system:signForecast:export')")
    @SuppressWarnings("unchecked")
    public void export(HttpServletResponse response,@RequestParam Map<String,String> query) throws Exception
    { workbook(response,(List<Map<String,Object>>)service.list(query,true).get("rows"),false); }
    private void workbook(HttpServletResponse response,List<Map<String,Object>> rows,boolean template) throws Exception
    {
        List<Field> fields=service.fields();
        boolean admin=!template && service.admin();
        try (XSSFWorkbook wb=new XSSFWorkbook()) {
            Sheet sheet=wb.createSheet("新签预测"), options=wb.createSheet("下拉选项");
            Row header=sheet.createRow(0);
            CellStyle heading=wb.createCellStyle(); Font font=wb.createFont(); font.setBold(true); heading.setFont(font);
            heading.setFillForegroundColor(IndexedColors.YELLOW.getIndex()); heading.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            CellStyle date=wb.createCellStyle(); date.setDataFormat(wb.createDataFormat().getFormat("yyyy-mm-dd"));
            for (int c=0;c<fields.size();c++) {
                Field f=fields.get(c); Cell cell=header.createCell(c); cell.setCellValue(f.label()); cell.setCellStyle(heading);
                sheet.setColumnWidth(c,(c==0 || c==2 ? 28 : 22)*256);
                if (f.type().equals("date")) sheet.setDefaultColumnStyle(c,date);
                else if (f.type().equals("amount")) com.ruoyi.common.utils.poi.ExcelUtil.styleColumn(sheet,c,0,
                    com.ruoyi.common.utils.poi.ExcelUtil.numberFormat(f.label()));
                else com.ruoyi.common.utils.poi.ExcelUtil.styleTextColumn(sheet,c,0);
                if (f.type().equals("enum")) {
                    for (int n=0;n<f.options().size();n++) {
                        Row r=options.getRow(n); if (r==null) r=options.createRow(n);
                        r.createCell(c).setCellValue(f.options().get(n));
                    }
                    Name name=wb.createName(); name.setNameName("options_"+c);
                    String letter=org.apache.poi.ss.util.CellReference.convertNumToColString(c);
                    name.setRefersToFormula("'下拉选项'!$"+letter+"$1:$"+letter+"$"+f.options().size());
                    DataValidationHelper helper=sheet.getDataValidationHelper();
                    DataValidation validation=helper.createValidation(helper.createFormulaListConstraint(name.getNameName()),new CellRangeAddressList(1,1048575,c,c));
                    validation.setErrorStyle(DataValidation.ErrorStyle.STOP); validation.setShowErrorBox(true); validation.createErrorBox("填写错误","请从下拉选项选择"); sheet.addValidationData(validation);
                }
            }
            wb.setSheetHidden(1,true); sheet.createFreezePane(0,1);
            for (int n=0;n<rows.size();n++) {
                Row r=sheet.createRow(n+1);
                for (int c=0;c<fields.size();c++) {
                    Field f=fields.get(c); Object value=rows.get(n).get(f.key());
                    Cell cell=r.createCell(c);
                    cell.setCellStyle(sheet.getColumnStyle(c));
                    if (f.type().equals("date")) cell.setCellStyle(date);
                    if (value==null) continue;
                    if (f.type().equals("amount")) {
                        BigDecimal decimal=(BigDecimal)value;
                        double number=decimal.doubleValue();
                        if (decimal.compareTo(new BigDecimal(NumberToTextConverter.toText(number)))==0
                                && decimal.compareTo(BigDecimal.valueOf(number))==0) cell.setCellValue(number);
                        else cell.setCellValue(decimal.stripTrailingZeros().toPlainString());
                    }
                    else if (f.type().equals("date")) { cell.setCellValue(java.sql.Date.valueOf(value.toString())); cell.setCellStyle(date); }
                    else cell.setCellValue(value.toString());
                }
            }
            com.ruoyi.system.utils.CrmFieldWorkbookRules.borderDataRows(sheet,0);
            if (!template) for (int c=0;c<fields.size();c++) {
                Field f=fields.get(c);
                if (f.key().equals("difference") || !admin && !f.editable())
                    com.ruoyi.system.utils.CrmFieldWorkbookRules.shadeReadOnlyColumn(sheet,c,0);
            }
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition","attachment;filename*=UTF-8''"+URLEncoder.encode(template?"新签预测导入模板.xlsx":"新签预测.xlsx",StandardCharsets.UTF_8));
            wb.write(response.getOutputStream());
        }
    }
    @PostMapping("/importData")
    @PreAuthorize("@ss.hasPermi('system:signForecast:import')")
    @Log(title="新签预测",businessType=BusinessType.IMPORT)
    public AjaxResult importData(@RequestParam MultipartFile file) throws Exception
    {
        if (file.isEmpty()) return error("请选择Excel文件");
        List<Map<String,Object>> rows=new ArrayList<>(), errors=new ArrayList<>(); List<Field> fields=service.fields();
        try (Workbook wb=WorkbookFactory.create(file.getInputStream())) {
            if (wb.getNumberOfSheets()==0) return error("模板有误，请重新下载模板");
            Sheet sheet=wb.getSheetAt(0); Row header=sheet.getRow(0);
            FormulaEvaluator evaluator=wb.getCreationHelper().createFormulaEvaluator();
            for (int c=0;c<fields.size();c++)
                if (header==null || !fields.get(c).label().equals(CrmImportUtils.cellText(header.getCell(c),evaluator))) return error("模板有误，请重新下载导入模板后重试");
            CrmSignForecastFormulaCheck formulas = new CrmSignForecastFormulaCheck(wb, fields, evaluator);
            for (int n=1;n<=sheet.getLastRowNum();n++) {
                Row excel=sheet.getRow(n); if (excel==null) continue;
                Set<Integer> invalidFormulas = new HashSet<>();
                for (Cell cell : excel) {
                    try { formulas.check(cell); } // 包括不入库的U差异公式。
                    catch (ServiceException e) {
                        errors.add(Map.of("sheet", sheet.getSheetName(), "row", n+1, "msg", e.getMessage()));
                        invalidFormulas.add(cell.getColumnIndex());
                    }
                }
                Map<String,Object> row=new HashMap<>(); boolean filled=false;
                for (int c=0;c<fields.size();c++) {
                    try {
                        Field f=fields.get(c); if (f.key().equals("difference")) continue;
                        if (invalidFormulas.contains(c)) continue;
                        Cell cell=excel.getCell(c); Object value;
                        if (f.type().equals("amount")) value=CrmImportUtils.cellDecimal(cell,f.label(),evaluator);
                        else if (f.type().equals("date")) {
                            java.util.Date date=CrmImportUtils.cellDate(cell,f.label());
                            value=date==null?null:com.ruoyi.common.utils.poi.CrmExcelDates.format(date);
                        } else value=CrmImportUtils.cellText(cell,evaluator);
                        row.put(f.key(),value); filled |= value!=null;
                    } catch (IllegalArgumentException e) {
                        errors.add(Map.of("sheet", sheet.getSheetName(), "row", n+1, "msg",
                            "单元格" + org.apache.poi.ss.util.CellReference.convertNumToColString(c) + (n+1) + "：" + e.getMessage()));
                    }
                }
                if (filled) { row.put("_row",n+1); row.put("_sheet",sheet.getSheetName()); rows.add(row); }
            }
        }
        Map<String,Object> result = service.importRows(rows, errors);
        if (!errors.isEmpty()) {
            errors.sort(Comparator.comparingInt(error -> ((Number)error.get("row")).intValue()));
            long invalidRows = errors.stream().map(error -> List.of(error.get("sheet"), error.get("row"))).distinct().count();
            return AjaxResult.error("发现" + invalidRows + "行数据有问题，共" + errors.size() + "项校验提示；本次导入全部未保存", result);
        }
        return success(result);
    }
}
