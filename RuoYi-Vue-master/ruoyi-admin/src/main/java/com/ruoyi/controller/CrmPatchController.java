package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import com.ruoyi.system.utils.CrmRecordSort;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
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
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.CrmPatch;
import com.ruoyi.system.service.ICrmPatchService;
import com.ruoyi.system.service.ICrmPatchTaskService;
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
    // 导出、模板和导入校验共用实体中的表头，避免字段变更后各自维护一份。
    private static final String[] EXCEL_HEADERS = new ExcelUtil<>(CrmPatch.class).getFields().stream()
            .map(field -> (Excel) field[1]).sorted(Comparator.comparingInt(Excel::sort))
            .map(Excel::name).toArray(String[]::new);

    @Autowired
    private ICrmPatchService crmPatchService;

    @Autowired
    private ICrmPatchTaskService crmPatchTaskService;

    @Autowired
    private com.ruoyi.system.service.ICrmContractService crmContractService;

    /** 查询补丁管理列表 */
    @PreAuthorize("@ss.hasPermi('system:patch:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmPatch crmPatch)
    {
        CrmDataScopeUtils.setResponsibleScope(crmPatch, true);
        CrmRecordSort.startPage("patch");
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
            for (CrmPatch selected : list) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(selected.getServiceManagerUserId(), selected.getServiceManager()));
        } else {
            CrmRecordSort.startExport("patch");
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

        String[] headers = EXCEL_HEADERS;
        int[] colWidths = {
            3500, 4000, 3500, 3000, 4000,
            5000, 4500, 5000, 4000,
            7000, 3000, 4500, 4500, 3500, 8000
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
        addDropdown(sheet, dvHelper, new String[]{CrmPatch.PUSHED, CrmPatch.NOT_PUSHED, CrmPatch.NO_PUSH}, 1, maxRows, 8, 8);
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 11, 11);
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 13, 13);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("补丁信息导入模板.xlsx", "UTF-8"));
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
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
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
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

        // 旧模板仍可导入，缺少的推送状态由用户后续补填。
        for (String rh : EXCEL_HEADERS) {
            if ("推送状态".equals(rh) || "不推送原因".equals(rh)) continue;
            if (!hMap.containsKey(rh)) {
                wb.close();
                return AjaxResult.error("表样不一致 导入失败，缺少表头：" + rh);
            }
        }

        // 数据权限门禁：仅允许导入客服经理在当前用户可写范围内的行
        // （staff=仅本人 / 管理层=本人+全部管理层、不含员工 / admin=不限）
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int skipNoPermission = 0;

        int successCount = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();
        Set<String> seenBusinessKeys = new HashSet<>();

        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String customerName = getByHeaders(row, hMap, "客户名称");
            if (isRowEmpty(row, headerRow.getLastCellNum())) continue;

            try {
                CrmPatch p = new CrmPatch();
                p.setServiceManager(getByHeaders(row, hMap, "客服经理"));
                p.setCustomerName(customerName);
                p.setPatchVersion(getByHeaders(row, hMap, "补丁版本编号"));
                if (customerName != null && !customerName.trim().isEmpty()
                        && p.getPatchVersion() != null && !p.getPatchVersion().trim().isEmpty()) {
                    String businessKey = customerName.trim() + "\u0000" + p.getPatchVersion().trim();
                    if (!seenBusinessKeys.add(businessKey)) {
                        throw new IllegalArgumentException("客户名称+补丁版本编号在导入文件内重复");
                    }
                }
                // 客服经理须在当前用户可写范围内，否则跳过（不允许导入他人/员工数据）
                if (writableUserIds != null) {
                    Long respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(p.getServiceManager());
                    if (!CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) { skipNoPermission++; continue; }
                }
                p.setProductModule(getByHeaders(row, hMap, "产品模块"));
                p.setVersion(getByHeaders(row, hMap, "版本"));
                p.setPatchNotifyTime(getDateByHeaders(row, hMap, "补丁通知时间"));
                p.setPatchPushTime(getDateByHeaders(row, hMap, "补丁推送时间"));
                p.setPushStatusLabel(getByHeaders(row, hMap, "推送状态"));
                if (hMap.containsKey("推送状态") && (p.getPushStatusLabel() == null || p.getPushStatusLabel().isBlank())) {
                    throw new IllegalArgumentException("推送状态必填");
                }
                p.setNoPushReason(getByHeaders(row, hMap, "不推送原因"));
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
                fail.put("msg", CrmImportUtils.toFriendlyImportMsg(e));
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
        CrmPatch row = crmPatchService.selectCrmPatchById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getServiceManagerUserId(), row.getServiceManager()));
        return success(row);
    }

    /** 获取建议更新时间是否被下发值锁定。 */
    @PreAuthorize("@ss.hasPermi('system:patch:query')")
    @GetMapping(value = "/{id}/suggestUpdateLock")
    public AjaxResult getSuggestUpdateLock(@PathVariable("id") Long id)
    {
        CrmPatch patch = crmPatchService.selectCrmPatchById(id);
        boolean locked = patch != null && crmPatchTaskService.isSuggestUpdateLocked(
                patch.getCustomerName(), patch.getPatchVersion());
        return success(java.util.Map.of("locked", locked));
    }

    /** 新增补丁管理 */
    @PreAuthorize("@ss.hasPermi('system:patch:add')")
    @Log(title = "补丁管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmPatch crmPatch)
    {
        CrmNamedDataExemption.checkWrite((crmPatch.getServiceManager() != null && !crmPatch.getServiceManager().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, crmPatch.getServiceManager()) : crmPatch.getServiceManagerUserId()));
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
        CrmPatch cur = crmPatch.getId() == null ? null : crmPatchService.selectCrmPatchById(crmPatch.getId());
        if (writableUserIds != null && cur != null) {
            if (!CrmDataScopeUtils.isOperable(writableUserIds, cur.getServiceManagerUserId())) {
                return AjaxResult.error("无权修改该数据");
            }
        }
        if (cur != null && !CrmRoleLevelUtils.canSystemSettings()
                && crmPatchTaskService.isSuggestUpdateLocked(cur.getCustomerName(), cur.getPatchVersion())
                && !isSameDate(cur.getSuggestUpdateTime(), crmPatch.getSuggestUpdateTime())) {
            return AjaxResult.error("下发时已填写的建议更新时间仅管理员可修改");
        }
        if (CrmRoleLevelUtils.isDataEntry(CrmRoleLevelUtils.getCurrentResolvedUser()) && crmPatch.getServiceManager() != null)
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, crmPatch.getServiceManager()));
        applyEditFieldRules(crmPatch, cur, CrmRoleLevelUtils.canSystemSettings());
        return toAjax(crmPatchService.updateCrmPatch(crmPatch));
    }

    /** 客服经理仅管理员可改，用户ID由服务端按姓名解析。 */
    static void applyEditFieldRules(CrmPatch incoming, CrmPatch current, boolean admin)
    {
        if (incoming == null || current == null) return;
        if (admin && !java.util.Objects.equals(incoming.getServiceManager(), current.getServiceManager()))
        {
            String name = incoming.getServiceManager() == null ? null : incoming.getServiceManager().trim();
            Long userId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(name);
            if (userId == null) throw new IllegalArgumentException("请选择有效的客服经理");
            incoming.setServiceManager(name);
            incoming.setServiceManagerUserId(userId);
        }
        else
        {
            incoming.setServiceManager(current.getServiceManager());
            incoming.setServiceManagerUserId(current.getServiceManagerUserId());
        }
    }

    private boolean isSameDate(java.util.Date left, java.util.Date right)
    {
        if (left == null || right == null) return left == right;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd");
        return format.format(left).equals(format.format(right));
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

    private boolean isRowEmpty(Row row, int columnCount)
    {
        for (int col = 0; col < columnCount; col++) {
            String value = getCellStr(row, col);
            if (value != null && !value.trim().isEmpty()) return false;
        }
        return true;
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
        return row == null ? null : CrmImportUtils.cellText(row.getCell(col), null);
    }

    private java.util.Date getCellDate(Row row, int col, String fieldName)
    {
        return CrmImportUtils.cellDate(row.getCell(col), fieldName);
    }

}
