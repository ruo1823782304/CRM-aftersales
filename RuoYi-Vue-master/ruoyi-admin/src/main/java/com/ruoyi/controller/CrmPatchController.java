package com.ruoyi.system.controller;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.service.ICrmPatchService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 补丁管理Controller
 */
@RestController
@RequestMapping("/crm/patch")
public class CrmPatchController extends BaseController
{
    @Autowired
    private ICrmPatchService crmPatchService;

    @Autowired
    private com.ruoyi.system.service.ICrmContractService crmContractService;

    /** 查询补丁管理列表 */
    @PreAuthorize("@ss.hasPermi('system:patch:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmPatch crmPatch)
    {
        CrmDataScopeUtils.setResponsibleScope(crmPatch, true);
        startPage();
        List<CrmPatch> list = crmPatchService.selectCrmPatchList(crmPatch);
        return getDataTable(list);
    }

    /** 导出补丁管理列表（ids 有值时只导出选中行） */
    @PreAuthorize("@ss.hasPermi('system:patch:export')")
    @Log(title = "补丁管理", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmPatch crmPatch,
                       @RequestParam(required = false) String ids)
    {
        CrmDataScopeUtils.setResponsibleScope(crmPatch, true);
        List<CrmPatch> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = crmPatchService.selectCrmPatchByIds(idArr);
        } else {
            list = crmPatchService.selectCrmPatchList(crmPatch);
        }
        ExcelUtil<CrmPatch> util = new ExcelUtil<>(CrmPatch.class);
        util.exportExcel(response, list, "补丁管理数据");
    }

    /** 下载导入模板（含下拉验证） */
    @PreAuthorize("@ss.hasPermi('system:patch:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("补丁信息导入");

        // 表头样式
        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        String[] headers = {
            "客服经理", "客户名称", "产品模块", "版本", "补丁版本编号",
            "运维补丁版本号", "补丁通知时间", "补丁推送时间", "接收人", "接收人是否确认",
            "建议更新时间", "客户更新时间", "是否已更新", "备注"
        };
        int[] colWidths = {
            3500, 4000, 3500, 3000, 4000,
            4500, 5000, 5000, 3000, 4000,
            4000, 4000, 3500, 8000
        };

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, colWidths[i]);
        }

        // 下拉验证（列号按 headers 数组的 0-based 索引）
        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        int maxRows = 1000;

        // 产品模块 (col 2) — 从合同表动态获取
        List<String> modes = crmContractService.selectDistinctProductModes();
        if (modes != null && !modes.isEmpty()) {
            addDropdown(sheet, dvHelper, modes.toArray(new String[0]), 1, maxRows, 2, 2);
        }
        // 版本 (col 3)
        addDropdown(sheet, dvHelper, new String[]{"UPRR", "UPS", "NUPS", "SUPS", "SUPRR", "其他"}, 1, maxRows, 3, 3);
        // 接收人是否确认 (col 9)
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 9, 9);
        // 是否已更新 (col 12)
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 12, 12);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("补丁信息导入模板.xlsx", "UTF-8"));
        wb.write(response.getOutputStream());
        wb.close();
    }

    /** 导入补丁数据 */
    @PreAuthorize("@ss.hasPermi('system:patch:add')")
    @Log(title = "补丁管理", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Workbook wb = WorkbookFactory.create(file.getInputStream());
        Sheet sheet = wb.getSheetAt(0);

        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            wb.close();
            return AjaxResult.error("表样不一致 导入失败");
        }
        Map<String, Integer> hMap = new HashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            String h = getCellStr(headerRow, i);
            if (h != null && !h.isEmpty()) hMap.put(h, i);
        }

        // 校验表头
        String[] requiredHeaders = {
            "客服经理", "客户名称", "产品模块", "版本", "补丁版本编号",
            "运维补丁版本号", "补丁通知时间", "补丁推送时间", "接收人", "接收人是否确认",
            "建议更新时间", "客户更新时间", "是否已更新", "备注"
        };
        for (String rh : requiredHeaders) {
            if (!hMap.containsKey(rh)) {
                wb.close();
                return AjaxResult.error("表样不一致 导入失败");
            }
        }

        // 数据权限门禁：仅允许导入客服经理在当前用户可写范围内的行
        // （staff=仅本人 / 管理层=本人+全部管理层、不含员工 / admin=不限）
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int skipNoPermission = 0;

        int successCount = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();

        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String customerName = getByHeaders(row, hMap, "客户名称");
            if (customerName == null || customerName.isEmpty()) continue;

            try {
                CrmPatch p = new CrmPatch();
                p.setServiceManager(getByHeaders(row, hMap, "客服经理"));
                // 客服经理须在当前用户可写范围内，否则跳过（不允许导入他人/员工数据）
                if (writableUserIds != null) {
                    Long respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(p.getServiceManager());
                    if (!CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) { skipNoPermission++; continue; }
                }
                p.setCustomerName(customerName);
                p.setProductModule(getByHeaders(row, hMap, "产品模块"));
                p.setVersion(getByHeaders(row, hMap, "版本"));
                p.setPatchVersion(getByHeaders(row, hMap, "补丁版本编号"));
                p.setOpsPatchVersion(getByHeaders(row, hMap, "运维补丁版本号"));
                p.setPatchNotifyTime(getDateByHeaders(row, hMap, "补丁通知时间"));
                p.setPatchPushTime(getDateByHeaders(row, hMap, "补丁推送时间"));
                p.setReceiver(getByHeaders(row, hMap, "接收人"));
                p.setReceiverConfirmed(getByHeaders(row, hMap, "接收人是否确认"));
                p.setSuggestUpdateTime(getDateByHeaders(row, hMap, "建议更新时间"));
                p.setCustomerUpdateTime(getDateByHeaders(row, hMap, "客户更新时间"));
                p.setUpdated(getByHeaders(row, hMap, "是否已更新"));
                p.setRemark(getByHeaders(row, hMap, "备注"));

                crmPatchService.upsertCrmPatch(p);
                successCount++;
            } catch (Exception e) {
                Map<String, Object> fail = new HashMap<>();
                fail.put("row", i + 1);
                fail.put("msg", toFriendlyImportMsg(e));
                failDetails.add(fail);
            }
        }
        wb.close();

        Map<String, Object> resultData = new HashMap<>();
        resultData.put("successCount", successCount);
        resultData.put("failCount", failDetails.size());
        resultData.put("failDetails", failDetails);
        resultData.put("skipCount", skipNoPermission);
        if (skipNoPermission > 0) {
            resultData.put("skipSummary", "客服经理非本人/超出可写范围 " + skipNoPermission + " 条");
        }
        return AjaxResult.success("导入完成", resultData);
    }

    /** 获取补丁管理详细信息 */
    @PreAuthorize("@ss.hasPermi('system:patch:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        return success(crmPatchService.selectCrmPatchById(id));
    }

    /** 新增补丁管理 */
    @PreAuthorize("@ss.hasPermi('system:patch:add')")
    @Log(title = "补丁管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmPatch crmPatch)
    {
        // 写入范围校验：员工仅本人，管理层同部互写、不含员工
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null) {
            Long respUserId = crmPatch.getServiceManagerUserId();
            if (respUserId == null) respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(crmPatch.getServiceManager());
            if (respUserId != null && !CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) {
                return AjaxResult.error("无权新增该责任人的数据");
            }
        }
        return toAjax(crmPatchService.insertCrmPatch(crmPatch));
    }

    /** 修改补丁管理 */
    @PreAuthorize("@ss.hasPermi('system:patch:edit')")
    @Log(title = "补丁管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmPatch crmPatch)
    {
        // 写入范围校验：员工仅本人，管理层（总监/经理/组长）互相可写、不含员工
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null && crmPatch.getId() != null) {
            CrmPatch cur = crmPatchService.selectCrmPatchById(crmPatch.getId());
            if (cur != null && !CrmDataScopeUtils.isOperable(writableUserIds, cur.getServiceManagerUserId())) {
                return AjaxResult.error("无权修改该数据");
            }
        }
        return toAjax(crmPatchService.updateCrmPatch(crmPatch));
    }

    /** 删除补丁管理 */
    @PreAuthorize("@ss.hasPermi('system:patch:remove')")
    @Log(title = "补丁管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        return toAjax(crmPatchService.deleteCrmPatchByIds(ids));
    }

    // ===================== Excel 辅助方法 =====================

    private void addDropdown(XSSFSheet sheet, XSSFDataValidationHelper dvHelper,
            String[] options, int firstRow, int lastRow, int firstCol, int lastCol)
    {
        XSSFDataValidationConstraint constraint = (XSSFDataValidationConstraint)
                dvHelper.createExplicitListConstraint(options);
        CellRangeAddressList range = new CellRangeAddressList(firstRow, lastRow, firstCol, lastCol);
        XSSFDataValidation validation = (XSSFDataValidation) dvHelper.createValidation(constraint, range);
        validation.setShowErrorBox(true);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validation.createErrorBox("输入错误", "请从下拉列表中选择");
        sheet.addValidationData(validation);
    }

    private String getByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                String val = getCellStr(row, col);
                if (val != null) return val;
            }
        }
        return null;
    }

    private java.util.Date getDateByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                java.util.Date d = getCellDate(row, col, h);
                if (d != null) return d;
            }
        }
        return null;
    }

    private String getCellStr(Row row, int col)
    {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        switch (cell.getCellType()) {
            case STRING:  return cell.getStringCellValue().trim();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return new SimpleDateFormat("yyyy-MM-dd").format(cell.getDateCellValue());
                }
                return String.valueOf((long) cell.getNumericCellValue());
            case BOOLEAN: return String.valueOf(cell.getBooleanCellValue());
            default:      return null;
        }
    }

    private java.util.Date getCellDate(Row row, int col, String fieldName)
    {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue();
        }
        if (cell.getCellType() == CellType.STRING) {
            String s = cell.getStringCellValue().trim();
            if (s.isEmpty()) return null;
            java.util.Date parsed = parseStrictDate(s, "yyyy-MM-dd HH:mm:ss");
            if (parsed != null) return parsed;
            parsed = parseStrictDate(s, "yyyy-MM-dd");
            if (parsed != null) return parsed;
            parsed = parseStrictDate(s, "yyyy/MM/dd");
            if (parsed != null) return parsed;
            throw new IllegalArgumentException("「" + fieldName + "」日期格式不正确：当前填写“" + s + "”，请使用 yyyy-MM-dd、yyyy/MM/dd 或 yyyy-MM-dd HH:mm:ss，不要混入文字或其他符号");
        }
        return null;
    }

    private java.util.Date parseStrictDate(String value, String pattern)
    {
        if ("yyyy-MM-dd HH:mm:ss".equals(pattern)
                && !value.matches("\\d{4}-\\d{1,2}-\\d{1,2}\\s+\\d{1,2}:\\d{1,2}:\\d{1,2}")) {
            return null;
        }
        if ("yyyy-MM-dd".equals(pattern)
                && !value.matches("\\d{4}-\\d{1,2}-\\d{1,2}")) {
            return null;
        }
        if ("yyyy/MM/dd".equals(pattern)
                && !value.matches("\\d{4}/\\d{1,2}/\\d{1,2}")) {
            return null;
        }
        try {
            SimpleDateFormat sdf = new SimpleDateFormat(pattern);
            sdf.setLenient(false);
            return sdf.parse(value);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** 把行解析/入库异常转成对用户友好的中文提示，避免直接抛出数据库报错 */
    private String toFriendlyImportMsg(Exception e)
    {
        if (e instanceof IllegalArgumentException && e.getMessage() != null) {
            return e.getMessage();
        }
        String m = e.getMessage() == null ? "" : e.getMessage();
        java.util.regex.Matcher tooLong = java.util.regex.Pattern
                .compile("Data too long for column '([^']+)'").matcher(m);
        if (tooLong.find()) {
            return "「" + cnColumn(tooLong.group(1)) + "」内容过长，超出系统长度限制，请缩短后重试";
        }
        if (m.contains("Incorrect") && (m.contains("value") || m.contains("date") || m.contains("decimal"))) {
            return "该行存在格式不正确的字段，请检查日期等是否按要求填写";
        }
        return "该行数据有误，请检查内容是否符合模板格式要求";
    }

    /** crm_patch 列名 → 中文字段名（用于友好提示） */
    private String cnColumn(String col)
    {
        switch (col) {
            case "service_manager":   return "客服经理";
            case "customer_name":     return "客户名称";
            case "product_module":    return "产品模块";
            case "version":           return "版本";
            case "patch_version":     return "补丁版本编号";
            case "ops_patch_version": return "运维补丁版本号";
            case "receiver":          return "接收人";
            case "remark":            return "备注";
            default:                  return col;
        }
    }
}
