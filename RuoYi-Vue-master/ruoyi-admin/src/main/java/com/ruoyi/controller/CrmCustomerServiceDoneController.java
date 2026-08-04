package com.ruoyi.system.controller;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.service.ICrmCustomerServiceDoneService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 客户服务已完成Controller
 */
@RestController
@RequestMapping("/crm/customerServiceDone")
public class CrmCustomerServiceDoneController extends BaseController
{
    private static final String[] IMPORT_HEADERS = {
        "关注标识", "客户经理", "客户名称", "服务类型", "完成方式", "完成时间", "客户对接人",
        "回访邮件反馈时间", "遗留事项"
    };

    @Autowired
    private ICrmCustomerServiceDoneService doneService;

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmCustomerServiceDone query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        startPage();
        List<CrmCustomerServiceDone> list = doneService.selectList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(doneService.selectById(id));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:add')")
    @Log(title = "客户服务已完成", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmCustomerServiceDone done)
    {
        // 写入范围校验：员工仅本人，管理层同部互写、不含员工
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null) {
            Long respUserId = done.getResponsibleUserId();
            if (respUserId == null) respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(done.getResponsible());
            if (respUserId != null && !CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) {
                return AjaxResult.error("无权新增该责任人的数据");
            }
        }
        return toAjax(doneService.insert(done));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:edit')")
    @Log(title = "客户服务已完成", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmCustomerServiceDone done)
    {
        CrmCustomerServiceDone cur = done.getId() != null ? doneService.selectById(done.getId()) : null;
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null && cur != null
                && !CrmDataScopeUtils.isOperable(writableUserIds, cur.getResponsibleUserId())) {
            return AjaxResult.error("无权修改该数据");
        }
        return toAjax(doneService.update(done));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:remove')")
    @Log(title = "客户服务已完成", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        // 数据权限：非超管只能删除自身可操作范围内（本人/本部门及以下）的记录
        Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        if (operableUserIds != null) {
            for (CrmCustomerServiceDone t : doneService.selectByIds(ids)) {
                if (!CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) {
                    return AjaxResult.error("无权删除他人数据");
                }
            }
        }
        return toAjax(doneService.deleteByIds(ids));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:export')")
    @Log(title = "客户服务已完成", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmCustomerServiceDone query,
                       @RequestParam(required = false) String ids)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        List<CrmCustomerServiceDone> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = doneService.selectByIds(idArr);
            // 选中行导出同样受数据权限约束：剔除超出当前用户可操作范围的记录
            Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
            if (operableUserIds != null) {
                list = list.stream()
                        .filter(r -> CrmDataScopeUtils.isOperable(operableUserIds, r.getResponsibleUserId()))
                        .collect(java.util.stream.Collectors.toList());
            }
        } else {
            list = doneService.selectList(query);
        }
        ExcelUtil<CrmCustomerServiceDone> util = new ExcelUtil<>(CrmCustomerServiceDone.class);
        util.exportExcel(response, list, "客户服务已完成导入");
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("客户服务已完成导入");

        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        int[] colWidths = { 3000, 3000, 5000, 3500, 3000, 4000, 4000, 4500, 10000 };

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < IMPORT_HEADERS.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(IMPORT_HEADERS[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, colWidths[i]);
        }

        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        addDropdown(sheet, dvHelper, new String[]{"本周新增", "历史完成"}, 1, 1000, 0, 0);
        addDropdown(sheet, dvHelper, new String[]{"回访", "巡检", "问题追踪记录表", "服务报告"}, 1, 1000, 3, 3);
        addDropdown(sheet, dvHelper, new String[]{"现场", "远程"}, 1, 1000, 4, 4);
        addCompletionDateValidation(sheet, dvHelper, 1, 1000, 5, 5);
        addDateValidation(sheet, dvHelper, 1, 1000, 7, 7);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("客户服务已完成导入模板.xlsx", "UTF-8"));
        wb.write(response.getOutputStream());
        wb.close();
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:add')")
    @Log(title = "客户服务已完成", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Workbook wbk = WorkbookFactory.create(file.getInputStream());

        // 1. 校验工作表名称（导出与模板的工作表名统一为"客户服务已完成导入"，故可直接按名校验）
        Sheet sheet = wbk.getSheet("客户服务已完成导入");
        if (sheet == null) {
            wbk.close();
            return AjaxResult.error("模板有误，请重新下载导入模板后重试（缺少工作表：客户服务已完成导入）");
        }

        // 2. 读取表头行，建立 列名→列索引 映射（trim 后入表）
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            wbk.close();
            return AjaxResult.error("模板有误，请重新下载导入模板后重试");
        }
        Map<String, Integer> hMap = new HashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            String h = getCellStr(headerRow, i);
            if (h != null && !h.isEmpty()) hMap.put(h, i);
        }

        // 3. 校验必需表头是否齐全（顺序不限，多余列忽略）
        for (String rh : IMPORT_HEADERS) {
            if (!hMap.containsKey(rh)) {
                wbk.close();
                return AjaxResult.error("模板有误，请重新下载导入模板后重试（缺少必需表头：" + rh + "）");
            }
        }

        // 数据权限门禁：仅允许导入客户经理在当前用户可写范围内的行
        // （staff=仅本人 / 管理层=本人+全部管理层、不含员工 / admin=不限）
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int skipNoPermission = 0;

        int successCount = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();

        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String customerName = getByHeaders(row, hMap, "客户名称");
            if (customerName == null || customerName.isEmpty()) continue;

            try {
                CrmCustomerServiceDone done = new CrmCustomerServiceDone();
                done.setFocus(getByHeaders(row, hMap, "关注标识"));
                done.setResponsible(getByHeaders(row, hMap, "客户经理"));
                // 客户经理须在当前用户可写范围内，否则跳过（不允许导入他人/员工数据）
                if (writableUserIds != null) {
                    Long respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(done.getResponsible());
                    if (!CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) { skipNoPermission++; continue; }
                }
                done.setCustomerName(customerName);
                done.setServiceType(getByHeaders(row, hMap, "服务类型"));
                done.setCompletionMethod(getByHeaders(row, hMap, "完成方式"));
                done.setCompletionTime(getCellDate(row, hMap.get("完成时间"), "完成时间"));
                done.setContact(getByHeaders(row, hMap, "客户对接人"));
                java.util.Date feedbackTime = getCellDate(row, hMap.get("回访邮件反馈时间"), "回访邮件反馈时间");
                if (hasCellValue(row, hMap.get("回访邮件反馈时间")) && feedbackTime == null) {
                    throw new IllegalArgumentException("回访邮件反馈时间必须为日期格式");
                }
                done.setVisitEmailFeedbackTime(feedbackTime);
                String remainingIssues = getByHeaders(row, hMap, "遗留事项");
                if (remainingIssues != null && remainingIssues.length() > 1000) {
                    throw new IllegalArgumentException("遗留事项不能超过1000字");
                }
                done.setRemainingIssues(remainingIssues);

                doneService.insert(done);
                successCount++;
            } catch (Exception e) {
                Map<String, Object> fail = new HashMap<>();
                fail.put("row", i + 1);
                fail.put("msg", CrmImportUtils.toFriendlyImportMsg(e));
                failDetails.add(fail);
            }
        }
        wbk.close();

        Map<String, Object> resultData = new HashMap<>();
        resultData.put("successCount", successCount);
        resultData.put("failCount", failDetails.size());
        resultData.put("failDetails", failDetails);
        resultData.put("skipCount", skipNoPermission);
        if (skipNoPermission > 0) {
            resultData.put("skipSummary", "客户经理非本人/超出可写范围 " + skipNoPermission + " 条");
        }
        return AjaxResult.success("导入完成", resultData);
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

    private void addDateValidation(XSSFSheet sheet, XSSFDataValidationHelper dvHelper,
            int firstRow, int lastRow, int firstCol, int lastCol)
    {
        XSSFDataValidationConstraint constraint = (XSSFDataValidationConstraint)
                dvHelper.createDateConstraint(DataValidationConstraint.OperatorType.BETWEEN,
                        "DATE(1900,1,1)", "DATE(9999,12,31)", "yyyy-MM-dd");
        CellRangeAddressList range = new CellRangeAddressList(firstRow, lastRow, firstCol, lastCol);
        XSSFDataValidation validation = (XSSFDataValidation) dvHelper.createValidation(constraint, range);
        validation.setShowErrorBox(true);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validation.createErrorBox("输入错误", "请填写日期格式 yyyy-MM-dd");
        sheet.addValidationData(validation);
    }

    private void addCompletionDateValidation(XSSFSheet sheet, XSSFDataValidationHelper dvHelper,
            int firstRow, int lastRow, int firstCol, int lastCol)
    {
        XSSFDataValidationConstraint constraint = (XSSFDataValidationConstraint)
                dvHelper.createDateConstraint(DataValidationConstraint.OperatorType.BETWEEN,
                        "DATE(1900,1,1)", "TODAY()", "yyyy-MM-dd");
        CellRangeAddressList range = new CellRangeAddressList(firstRow, lastRow, firstCol, lastCol);
        XSSFDataValidation validation = (XSSFDataValidation) dvHelper.createValidation(constraint, range);
        validation.setShowErrorBox(true);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validation.createErrorBox("输入错误", "完成时间不能晚于今天");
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

    private java.util.Date getCellDate(Row row, Integer col, String fieldName)
    {
        if (col == null) return null;
        return CrmImportUtils.cellDate(row.getCell(col), fieldName);
    }

    private boolean hasCellValue(Row row, Integer col)
    {
        if (col == null) return false;
        String value = getCellStr(row, col);
        return value != null && !value.trim().isEmpty();
    }
}
