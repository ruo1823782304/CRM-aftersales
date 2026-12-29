package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import com.ruoyi.system.utils.CrmRecordSort;
import java.net.URLEncoder;
import java.util.*;
import java.time.Year;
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
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.service.ICrmCustomerServiceService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 客户服务要求Controller
 */
@RestController
@RequestMapping("/crm/customerService")
public class CrmCustomerServiceController extends BaseController
{
    @Autowired
    private ICrmCustomerServiceService customerServiceService;

    /** 正式生成前预览当年新增、可关联和无法关联数量。 */
    @PreAuthorize("@ss.hasPermi('system:customerService:list')")
    @GetMapping("/taskPreview")
    public AjaxResult taskPreview(@RequestParam(required = false) Integer year)
    {
        if (!CrmRoleLevelUtils.canSystemSettings())
        {
            return AjaxResult.error("仅管理员可预览年度客户服务任务");
        }
        int targetYear = year == null ? Year.now().getValue() : year;
        return success(customerServiceService.previewAnnualTasks(targetYear));
    }

    /** 经业务确认后正式生成年度任务并关联唯一匹配的历史完成记录。 */
    @PreAuthorize("@ss.hasPermi('system:customerService:edit')")
    @PostMapping("/generateTasks")
    public AjaxResult generateTasks(@RequestParam(required = false) Integer year)
    {
        if (!CrmRoleLevelUtils.canSystemSettings())
        {
            return AjaxResult.error("仅管理员可正式生成年度客户服务任务");
        }
        int targetYear = year == null ? Year.now().getValue() : year;
        return success(customerServiceService.generateAnnualTasks(targetYear));
    }

    @PreAuthorize("@ss.hasPermi('system:customerService:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmCustomerService query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startPage("customerService");
        List<CrmCustomerService> list = customerServiceService.selectList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:customerService:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmCustomerService row = customerServiceService.selectById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        return success(row);
    }

    @PreAuthorize("@ss.hasPermi('system:customerService:add')")
    @Log(title = "客户服务", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmCustomerService service)
    {
        CrmNamedDataExemption.checkWrite((service.getResponsible() != null && !service.getResponsible().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, service.getResponsible()) : service.getResponsibleUserId()));
        if (!CrmRoleLevelUtils.canSystemSettings()) { return AjaxResult.error("无操作权限"); }
        // 写入范围校验：员工仅本人，管理层同部互写、不含员工
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null) {
            Long respUserId = service.getResponsibleUserId();
            if (respUserId == null) respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(service.getResponsible());
            if (respUserId != null && !CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) {
                return AjaxResult.error("无权新增该责任人的数据");
            }
        }
        return toAjax(customerServiceService.insert(service));
    }

    @PreAuthorize("@ss.hasPermi('system:customerService:edit')")
    @Log(title = "客户服务", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmCustomerService service)
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) { return AjaxResult.error("仅管理员可修改客户服务要求"); }
        if (service.getResponsibleUserId() != null || service.getResponsible() != null)
            CrmNamedDataExemption.checkWrite((service.getResponsible() != null && !service.getResponsible().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, service.getResponsible()) : service.getResponsibleUserId()));
        // 写入范围校验：员工仅本人，管理层（总监/经理/组长）互相可写、不含员工
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null && service.getId() != null) {
            CrmCustomerService cur = customerServiceService.selectById(service.getId());
            if (cur != null && !CrmDataScopeUtils.isOperable(writableUserIds, cur.getResponsibleUserId())) {
                return AjaxResult.error("无权修改该数据");
            }
        }
        return toAjax(customerServiceService.update(service));
    }

    @PreAuthorize("@ss.hasPermi('system:customerService:remove')")
    @Log(title = "客户服务", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) { return AjaxResult.error("无操作权限"); }
        // 数据权限：非超管只能删除自身可操作范围内（本人/本部门及以下）的记录
        Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        if (operableUserIds != null) {
            for (CrmCustomerService t : customerServiceService.selectByIds(ids)) {
                if (!CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) {
                    return AjaxResult.error("无权删除他人数据");
                }
            }
        }
        return toAjax(customerServiceService.deleteByIds(ids));
    }

    @PreAuthorize("@ss.hasPermi('system:customerService:export')")
    @Log(title = "客户服务", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmCustomerService query,
                       @RequestParam(required = false) String ids)
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        CrmDataScopeUtils.setResponsibleScope(query, true);
        List<CrmCustomerService> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = customerServiceService.selectByIds(idArr);
            for (CrmCustomerService selected : list) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(selected.getResponsibleUserId(), selected.getResponsible()));
            // 选中行导出同样受数据权限约束：剔除超出当前用户可操作范围的记录
            Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
            if (operableUserIds != null) {
                list = list.stream()
                        .filter(r -> CrmDataScopeUtils.isOperable(operableUserIds, r.getResponsibleUserId()))
                        .collect(java.util.stream.Collectors.toList());
            }
        } else {
            CrmRecordSort.startExport("customerService");
            list = customerServiceService.selectList(query);
        }
        ExcelUtil<CrmCustomerService> util = new ExcelUtil<>(CrmCustomerService.class);
        util.exportExcel(response, list, "客户服务数据");
    }

    @PreAuthorize("@ss.hasPermi('system:customerService:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("客户服务导入");

        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        String[] headers = {
            "客户经理", "客户名称", "客户分级", "回访频率", "巡检频率",
            "问题追踪记录表", "服务报告(年)", "备注"
        };
        int[] colWidths = {
            3000, 5000, 3000, 3000, 3000, 4500, 3500, 5000
        };

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, colWidths[i]);
        }

        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        addDropdown(sheet, dvHelper, new String[]{"标准级", "重要级", "核心级"}, 1, 1000, 2, 2);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("客户服务导入模板.xlsx", "UTF-8"));
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
        wb.write(response.getOutputStream());
        wb.close();
    }

    @PreAuthorize("@ss.hasPermi('system:customerService:add')")
    @Log(title = "客户服务", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) { return AjaxResult.error("无操作权限"); }
        Workbook wbk = WorkbookFactory.create(file.getInputStream());
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wbk);
        Sheet sheet = wbk.getSheetAt(0);

        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            wbk.close();
            return AjaxResult.error("表样不一致 导入失败");
        }
        Map<String, Integer> hMap = new HashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            String h = getCellStr(headerRow, i);
            if (h != null && !h.isEmpty()) hMap.put(h, i);
        }

        String[] requiredHeaders = {
            "客户经理", "客户名称", "客户分级", "回访频率", "巡检频率",
            "问题追踪记录表", "服务报告(年)", "备注"
        };
        for (String rh : requiredHeaders) {
            if (!hMap.containsKey(rh)) {
                wbk.close();
                return AjaxResult.error("表样不一致 导入失败");
            }
        }

        // 数据权限门禁：仅允许导入客户经理在当前用户可写范围内的行
        // （staff=仅本人 / 管理层=本人+全部管理层、不含员工 / admin=不限）
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int skipNoPermission = 0;

        int currentYear = Calendar.getInstance().get(Calendar.YEAR);
        int successCount = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();

        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String customerName = getByHeaders(row, hMap, "客户名称");
            if (customerName == null || customerName.isEmpty()) continue;

            try {
                CrmCustomerService svc = new CrmCustomerService();
                svc.setCustomerName(customerName);
                svc.setResponsible(getByHeaders(row, hMap, "客户经理"));
                // 客户经理须在当前用户可写范围内，否则跳过（不允许导入他人/员工数据）
                if (writableUserIds != null) {
                    Long respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(svc.getResponsible());
                    if (!CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) { skipNoPermission++; continue; }
                }
                svc.setCustomerGrade(getByHeaders(row, hMap, "客户分级"));
                svc.setVisitFreq(getIntByHeaders(row, hMap, "回访频率"));
                svc.setInspectionFreq(getIntByHeaders(row, hMap, "巡检频率"));
                svc.setIssueTrackingFreq(getIntByHeaders(row, hMap, "问题追踪记录表"));
                svc.setServiceReportFreq(getIntByHeaders(row, hMap, "服务报告(年)"));
                svc.setRemark(getByHeaders(row, hMap, "备注"));
                svc.setServiceYear(currentYear);

                customerServiceService.upsert(svc);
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

    private Integer getIntByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                Cell cell = row.getCell(col);
                if (cell == null) continue;
                if (cell.getCellType() == CellType.NUMERIC) {
                    return (int) cell.getNumericCellValue();
                }
                if (cell.getCellType() == CellType.STRING) {
                    String s = cell.getStringCellValue().trim();
                    if (!s.isEmpty()) {
                        try { return Integer.parseInt(s); } catch (Exception ignored) {}
                    }
                }
            }
        }
        return 0;
    }

    private String getCellStr(Row row, int col)
    {
        return row == null ? null : CrmImportUtils.cellText(row.getCell(col), null);
    }
}
