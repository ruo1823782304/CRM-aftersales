package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import com.ruoyi.system.utils.CrmRecordSort;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.service.ICrmCustomerServiceDoneService;
import com.ruoyi.common.utils.poi.CrmFieldWorkbookHook;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmCustomerServiceTaskPlanner;

/**
 * 客户服务已完成Controller
 */
@RestController
@RequestMapping("/crm/customerServiceDone")
public class CrmCustomerServiceDoneController extends BaseController
{
    private static final String VISIT = "回访";
    private static final String LEGACY_SHEET = "客户服务已完成导入";
    private static final List<String> SERVICE_TYPES = List.of(VISIT, "巡检", "服务报告", "问题追踪记录表");
    private static final List<String> VISIT_HEADERS = List.of(
        "关注标识", "预计完成时间", "客户经理", "客户名称", "完成时间", "客户对接人", "级别", "部门",
        "接触形式", "回访内容", "遗留事项", "计划年份", "服务次数"
    );
    private static final List<String> SERVICE_HEADERS = List.of(
        "关注标识", "预计完成时间", "客户经理", "客户名称", "完成方式", "完成时间", "客户对接人",
        "遗留事项", "计划年份", "服务次数"
    );
    private static final List<String> LEGACY_HEADERS = List.of(
        "关注标识", "客户经理", "客户名称", "服务类型", "完成方式", "完成时间", "客户对接人",
        "遗留事项", "计划年份", "服务次数"
    );

    @Autowired
    private ICrmCustomerServiceDoneService doneService;

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmCustomerServiceDone query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startPage("customerServiceDone");
        List<CrmCustomerServiceDone> list = doneService.selectList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmCustomerServiceDone row = doneService.selectById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        return success(row != null && !"未激活".equals(row.getTaskStatus()) ? row : null);
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:add')")
    @Log(title = "客户服务已完成", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmCustomerServiceDone done)
    {
        CrmNamedDataExemption.checkWrite((done.getResponsible() != null && !done.getResponsible().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, done.getResponsible()) : done.getResponsibleUserId()));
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
        if (cur != null && !Objects.equals(done.getResponsible(), cur.getResponsible())) {
            if (!CrmRoleLevelUtils.canSystemSettings()) return AjaxResult.error("客户经理仅管理员可修改");
            Long responsibleUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils
                    .resolveUserIdByNickName(done.getResponsible());
            if (responsibleUserId == null) return AjaxResult.error("未找到对应的客户经理账号");
            done.setResponsibleUserId(responsibleUserId);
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
                       @RequestParam(required = false) String ids) throws IOException
    {
        query.setServiceType(null);
        CrmDataScopeUtils.setResponsibleScope(query, true);
        List<CrmCustomerServiceDone> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = doneService.selectByIds(idArr).stream()
                .filter(r -> !"未激活".equals(r.getTaskStatus()))
                .collect(java.util.stream.Collectors.toList());
            // 选中行导出同样受数据权限约束：剔除超出当前用户可操作范围的记录
            Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
            if (operableUserIds != null) {
                list = list.stream()
                        .filter(r -> CrmDataScopeUtils.isOperable(operableUserIds, r.getResponsibleUserId()))
                        .collect(java.util.stream.Collectors.toList());
            }
        } else {
            CrmRecordSort.startExport("customerServiceDone");
            list = doneService.selectList(query);
        }
        downloadWorkbook(response, "客户服务情况.xlsx", list, false);
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws IOException
    {
        downloadWorkbook(response, "客户服务情况导入模板.xlsx", List.of(), true);
    }

    private void downloadWorkbook(HttpServletResponse response, String fileName, List<CrmCustomerServiceDone> rows,
                                  boolean template) throws IOException
    {
        if (rows.stream().anyMatch(row -> !SERVICE_TYPES.contains(Objects.toString(row.getServiceType(), ""))))
            throw new ServiceException("存在服务类型为空或无效的记录，请核对后再导出");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + URLEncoder.encode(fileName, StandardCharsets.UTF_8));
        writeWorkbook(response.getOutputStream(), rows, template);
    }

    void writeWorkbook(OutputStream output, List<CrmCustomerServiceDone> rows, boolean template) throws IOException
    {
        SXSSFWorkbook wb = new SXSSFWorkbook(200);
        try (wb) {

            CellStyle headerStyle = wb.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);

            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(wb.createDataFormat().getFormat("yyyy-mm-dd"));
            for (String type : SERVICE_TYPES) {
                boolean visit = VISIT.equals(type);
                Sheet sheet = wb.createSheet(type);
                List<String> headers;
                if (template) {
                    headers = new ArrayList<>(templateHeaders(type));
                    if (visit) headers.addAll(List.of("完成方式", "回访录音上传时间"));
                } else {
                    headers = new ArrayList<>(List.of("关注标识", "客户经理", "客户名称", "计划年份", "预计完成时间",
                        "服务次数", "下发日期", "截止日期", "任务状态", "完成方式", "完成时间", "客户对接人"));
                    if (visit) headers.addAll(List.of("回访录音上传时间", "接触人员", "级别", "部门", "接触形式", "回访内容"));
                    headers.add("遗留事项");
                }

                Row headerRow = sheet.createRow(0);
                for (int i = 0; i < headers.size(); i++) {
                    String header = headers.get(i);
                    Cell cell = headerRow.createCell(i);
                    cell.setCellValue(header);
                    cell.setCellStyle(headerStyle);
                    if (List.of("预计完成时间", "完成时间", "下发日期", "截止日期", "回访录音上传时间").contains(header))
                        sheet.setDefaultColumnStyle(i, dateStyle);
                    sheet.setColumnWidth(i, switch (header) {
                        case "遗留事项", "回访内容" -> 10000;
                        case "客户名称", "部门" -> 5000;
                        default -> 4000;
                    });
                }
                if (template) {
                    addDropdown(sheet, CrmCustomerServiceTaskPlanner.FOCUS_OPTIONS.toArray(String[]::new), 0);
                    if (visit) {
                        addDropdown(sheet, new String[]{"吃饭", "聊天", "会议"}, headers.indexOf("接触形式"));
                    }
                    addDropdown(sheet, new String[]{"现场", "远程"}, headers.indexOf("完成方式"));
                    int completionTime = headers.indexOf("完成时间");
                    addCompletionDateValidation(sheet, completionTime);
                }
                CrmFieldWorkbookHook.apply(wb, sheet);
                int rowNum = 1;
                for (CrmCustomerServiceDone row : rows) {
                    if (!type.equals(row.getServiceType())) continue;
                    Row target = sheet.createRow(rowNum++);
                    for (int i = 0; i < headers.size(); i++) {
                        Object value = exportValue(row, headers.get(i));
                        if (value == null) continue;
                        Cell cell = target.createCell(i);
                        if (value instanceof Number number) cell.setCellValue(number.doubleValue());
                        else if (value instanceof Date date) {
                            com.ruoyi.common.utils.poi.CrmExcelDates.write(cell, date);
                            cell.setCellStyle(dateStyle);
                        } else cell.setCellValue(value.toString());
                    }
                }
            }
            wb.write(output);
        } finally {
            wb.dispose();
        }
    }

    private Object exportValue(CrmCustomerServiceDone row, String header)
    {
        return switch (header) {
            case "关注标识" -> row.getFocus();
            case "预计完成时间" -> row.getExpectedCompletionTime();
            case "客户经理" -> row.getResponsible();
            case "客户名称" -> row.getCustomerName();
            case "完成方式" -> row.getCompletionMethod();
            case "完成时间" -> row.getCompletionTime();
            case "客户对接人" -> row.getContact();
            case "级别" -> row.getVisitContactLevel();
            case "部门" -> row.getVisitContactDepartment();
            case "接触形式" -> row.getVisitContactMethod();
            case "回访内容" -> row.getVisitEmailContent();
            case "遗留事项" -> row.getRemainingIssues();
            case "计划年份" -> row.getPlanYear();
            case "服务次数" -> row.getPlanSequence();
            case "下发日期" -> row.getDispatchDate();
            case "截止日期" -> row.getDeadlineDate();
            case "任务状态" -> row.getTaskStatus();
            case "接触人员" -> row.getVisitContactPerson();
            case "回访录音上传时间" -> row.getVisitEmailFeedbackTime();
            default -> throw new IllegalArgumentException("未知导出列：" + header);
        };
    }

    private static List<String> templateHeaders(String serviceType)
    {
        return VISIT.equals(serviceType) ? VISIT_HEADERS : SERVICE_HEADERS;
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceDone:add')")
    @Log(title = "客户服务已完成", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws IOException
    {
        try (Workbook wbk = WorkbookFactory.create(file.getInputStream())) {
            return importWorkbook(wbk);
        }
    }

    AjaxResult importWorkbook(Workbook wbk)
    {
        Map<String, Map<String, Integer>> headersByType = new LinkedHashMap<>();
        try {
            List<String> visible = new ArrayList<>();
            for (int i = 0; i < wbk.getNumberOfSheets(); i++)
                if (!wbk.isSheetHidden(i) && !wbk.isSheetVeryHidden(i)) visible.add(wbk.getSheetName(i));
            boolean legacy = visible.equals(List.of(LEGACY_SHEET));
            if (!legacy) {
                for (String type : SERVICE_TYPES)
                    if (!visible.contains(type)) throw new IllegalArgumentException("缺少工作表「" + type + "」");
                for (String name : visible)
                    if (!SERVICE_TYPES.contains(name)) throw new IllegalArgumentException("工作表名称有误：「" + name + "」");
            }
            CrmFieldWorkbookHook.normalizeImport(wbk);
            for (String name : legacy ? List.of(LEGACY_SHEET) : SERVICE_TYPES)
                headersByType.put(name, readHeaders(wbk.getSheet(name), legacy ? LEGACY_HEADERS : templateHeaders(name)));
        } catch (IllegalArgumentException ex) {
            return AjaxResult.error("模板有误：" + ex.getMessage() + "，请使用最新导入模板");
        }

        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int successCount = 0;
        int skipNoPermission = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();
        for (var entry : headersByType.entrySet()) {
            String name = entry.getKey();
            Sheet sheet = wbk.getSheet(name);
            Map<String, Integer> headers = entry.getValue();
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null || headers.values().stream().noneMatch(col -> hasCellValue(row, col))) continue;
                try {
                    String type = LEGACY_SHEET.equals(name) ? getByHeaders(row, headers, "服务类型") : name;
                    CrmCustomerServiceDone done = readImportRow(row, headers, type);
                    if (writableUserIds != null) {
                        Long owner = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(done.getResponsible());
                        if (!CrmDataScopeUtils.isOperable(writableUserIds, owner)) { skipNoPermission++; continue; }
                    }
                    doneService.importRow(done);
                    successCount++;
                } catch (Exception ex) {
                    failDetails.add(Map.of("row", i + 1, "msg", "「" + name + "」" + CrmImportUtils.toFriendlyImportMsg(ex)));
                }
            }
        }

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

    private Map<String, Integer> readHeaders(Sheet sheet, List<String> requiredHeaders)
    {
        String type = sheet.getSheetName();
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            throw new IllegalArgumentException("「" + type + "」缺少表头");
        }
        Map<String, Integer> hMap = new HashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            String h = getCellStr(headerRow, i);
            if ((VISIT.equals(type) || LEGACY_SHEET.equals(type)) && "回访邮件内容".equals(h)) h = "回访内容";
            if ((VISIT.equals(type) || LEGACY_SHEET.equals(type)) && "回访邮件反馈时间".equals(h)) h = "回访录音上传时间";
            if (h != null && !h.isEmpty() && hMap.putIfAbsent(h, i) != null)
                throw new IllegalArgumentException("「" + type + "」存在重复表头「" + h + "」");
        }
        for (String rh : requiredHeaders) {
            if (!hMap.containsKey(rh)) {
                throw new IllegalArgumentException("「" + type + "」缺少必需表头「" + rh + "」");
            }
        }
        return hMap;
    }

    private CrmCustomerServiceDone readImportRow(Row row, Map<String, Integer> headers, String type)
    {
        if (type == null || !SERVICE_TYPES.contains(type)) throw new IllegalArgumentException("请选择有效的服务类型");
        String customerName = getByHeaders(row, headers, "客户名称");
        if (customerName == null || customerName.isBlank()) throw new IllegalArgumentException("请填写客户名称");
        String responsible = getByHeaders(row, headers, "客户经理");
        if (responsible == null || responsible.isBlank()) throw new IllegalArgumentException("请填写客户经理");
        String recordedType = getByHeaders(row, headers, "服务类型");
        if (recordedType != null && !recordedType.isBlank() && !type.equals(recordedType))
            throw new IllegalArgumentException("服务类型与工作表名称不一致");
        CrmCustomerServiceDone done = new CrmCustomerServiceDone();
        done.setServiceType(type);
        done.setCustomerName(customerName);
        done.setResponsible(responsible);
        done.setFocus(getByHeaders(row, headers, "关注标识"));
        done.setPlanYear(getPositiveInteger(row, headers.get("计划年份"), "计划年份"));
        done.setPlanSequence(getPositiveInteger(row, headers.get("服务次数"), "服务次数"));
        if (headers.containsKey("预计完成时间"))
            done.setExpectedCompletionTime(getCellDate(row, headers.get("预计完成时间"), "预计完成时间"));
        done.setDispatchDate(getCellDate(row, headers.get("下发日期"), "下发日期"));
        done.setDeadlineDate(getCellDate(row, headers.get("截止日期"), "截止日期"));
        done.setCompletionTime(getCellDate(row, headers.get("完成时间"), "完成时间"));
        if (!VISIT.equals(type) || hasCellValue(row, headers.get("完成方式")))
            done.setCompletionMethod(getByHeaders(row, headers, "完成方式"));
        done.setContact(getByHeaders(row, headers, "客户对接人"));
        done.setRemainingIssues(getByHeaders(row, headers, "遗留事项"));
        if (hasCellValue(row, headers.get("回访录音上传时间")))
            done.setVisitEmailFeedbackTime(getCellDate(row, headers.get("回访录音上传时间"), "回访录音上传时间"));
        if (VISIT.equals(type)) {
            if (hasCellValue(row, headers.get("接触人员"))) done.setVisitContactPerson(getByHeaders(row, headers, "接触人员"));
            if (hasCellValue(row, headers.get("级别"))) done.setVisitContactLevel(getByHeaders(row, headers, "级别"));
            if (hasCellValue(row, headers.get("部门"))) done.setVisitContactDepartment(getByHeaders(row, headers, "部门"));
            if (hasCellValue(row, headers.get("接触形式"))) done.setVisitContactMethod(getByHeaders(row, headers, "接触形式"));
            if (hasCellValue(row, headers.get("回访内容"))) done.setVisitEmailContent(getByHeaders(row, headers, "回访内容"));
        }
        return done;
    }

    private void addDropdown(Sheet sheet, String[] options, int column)
    {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidationConstraint constraint = helper.createExplicitListConstraint(options);
        DataValidation validation = helper.createValidation(constraint, new CellRangeAddressList(1, 1000, column, column));
        validation.setShowErrorBox(true);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validation.createErrorBox("输入错误", "请从下拉列表中选择");
        sheet.addValidationData(validation);
    }

    private void addCompletionDateValidation(Sheet sheet, int column)
    {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        String cell = org.apache.poi.ss.util.CellReference.convertNumToColString(column) + "2";
        DataValidationConstraint constraint = helper.createCustomConstraint("OR(AND(ISNUMBER(" + cell + "),"
            + cell + "<TODAY()+1),AND(ISTEXT(" + cell + "),LEN(TRIM(" + cell + "))>0))");
        DataValidation validation = helper.createValidation(constraint, new CellRangeAddressList(1, 1000, column, column));
        validation.setShowErrorBox(true);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validation.createErrorBox("输入错误", "完成时间不能晚于今天；支持常见日期格式及带时分秒，文本日期将在导入时校验");
        sheet.addValidationData(validation);
    }

    private Integer getPositiveInteger(Row row, int col, String fieldName)
    {
        String value = new DataFormatter().formatCellValue(row.getCell(col)).trim();
        try
        {
            int number = new java.math.BigDecimal(value).intValueExact();
            if (number > 0) return number;
        }
        catch (ArithmeticException | NumberFormatException ignored) { }
        throw new IllegalArgumentException(fieldName + "必须为正整数");
    }

    private String getByHeaders(Row row, Map<String, Integer> hMap, String header)
    {
        Integer col = hMap.get(header);
        return col == null ? null : getCellStr(row, col);
    }

    private String getCellStr(Row row, int col)
    {
        return row == null ? null : CrmImportUtils.cellText(row.getCell(col), null);
    }

    private java.util.Date getCellDate(Row row, Integer col, String fieldName)
    {
        if (col == null) return null;
        return CrmImportUtils.cellDate(row.getCell(col), fieldName);
    }

    private boolean hasCellValue(Row row, Integer col)
    {
        if (col == null) return false;
        Cell cell = row.getCell(col, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        return cell != null && (cell.getCellType() != CellType.STRING || !cell.getStringCellValue().isBlank());
    }
}
