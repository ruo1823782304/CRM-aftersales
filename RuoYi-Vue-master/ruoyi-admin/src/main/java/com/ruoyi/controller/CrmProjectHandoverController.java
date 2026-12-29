package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import com.ruoyi.system.utils.CrmRecordSort;
import java.net.URLEncoder;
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
import com.ruoyi.system.domain.CrmProjectHandover;
import com.ruoyi.system.service.ICrmProjectHandoverService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 结项转售后Controller
 */
@RestController
@RequestMapping("/crm/projectHandover")
public class CrmProjectHandoverController extends BaseController
{
    @Autowired
    private ICrmProjectHandoverService handoverService;

    @PreAuthorize("@ss.hasPermi('system:projectHandover:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmProjectHandover query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startPage("handover");
        List<CrmProjectHandover> list = handoverService.selectList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:projectHandover:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmProjectHandover row = handoverService.selectById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getServiceManager()));
        return success(row);
    }

    @PreAuthorize("@ss.hasPermi('system:projectHandover:add')")
    @Log(title = "结项转售后", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmProjectHandover handover)
    {
        CrmNamedDataExemption.checkWrite((handover.getServiceManager() != null && !handover.getServiceManager().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, handover.getServiceManager()) : handover.getResponsibleUserId()));
        String err = validateLegacy(handover);
        if (err != null) { return AjaxResult.error(err); }
        // 写入范围校验：员工仅本人，管理层同部互写、不含员工
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null) {
            Long respUserId = handover.getResponsibleUserId();
            if (respUserId == null) respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(handover.getServiceManager());
            if (respUserId != null && !CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) {
                return AjaxResult.error("无权新增该责任人的数据");
            }
        }
        return toAjax(handoverService.insert(handover));
    }

    @PreAuthorize("@ss.hasPermi('system:projectHandover:edit')")
    @Log(title = "结项转售后", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmProjectHandover handover)
    {
        if (handover.getResponsibleUserId() != null || handover.getServiceManager() != null)
            CrmNamedDataExemption.checkWrite((handover.getServiceManager() != null && !handover.getServiceManager().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, handover.getServiceManager()) : handover.getResponsibleUserId()));
        String err = validateLegacy(handover);
        if (err != null) { return AjaxResult.error(err); }
        // 历史完成数据除 admin 外不可修改 + 写入范围校验（员工仅本人，管理层互相可写、不含员工）
        if (handover.getId() != null && !isAdmin()) {
            CrmProjectHandover old = handoverService.selectById(handover.getId());
            if (old != null && "历史完成".equals(old.getAdjustType())) {
                return AjaxResult.error("历史完成数据不可修改");
            }
            java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
            if (writableUserIds != null && old != null
                    && !CrmDataScopeUtils.isOperable(writableUserIds, old.getResponsibleUserId())) {
                return AjaxResult.error("无权修改该数据");
            }
        }
        return toAjax(handoverService.update(handover));
    }

    /** 仅修改关注标识；历史完成记录也允许有写权限的用户操作。 */
    @PreAuthorize("@ss.hasPermi('system:projectHandover:edit')")
    @Log(title = "结项转售后关注标识", businessType = BusinessType.UPDATE)
    @PutMapping("/focus")
    public AjaxResult editFocus(@RequestBody CrmProjectHandover handover)
    {
        if (handover.getId() == null) { return AjaxResult.error("数据不存在"); }
        String focus = handover.getAdjustType() == null ? "" : handover.getAdjustType().trim();
        if (!focus.isEmpty() && !"本周新增".equals(focus) && !"历史完成".equals(focus)) {
            return AjaxResult.error("「关注标识」只能填写“本周新增”或“历史完成”");
        }
        CrmProjectHandover old = handoverService.selectById(handover.getId());
        if (old == null) { return AjaxResult.error("数据不存在"); }
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null && !CrmDataScopeUtils.isOperable(writableUserIds, old.getResponsibleUserId())) {
            return AjaxResult.error("无权修改该数据");
        }
        CrmProjectHandover update = new CrmProjectHandover();
        update.setId(handover.getId());
        update.setAdjustType(focus);
        return toAjax(handoverService.update(update));
    }

    /** 当前登录用户是否为管理员（admin/sysadmin） */
    private boolean isAdmin()
    {
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        return CrmRoleLevelUtils.canSystemSettings();
    }

    /**
     * 校验遗留问题字段联动规则：
     * - 「是否有遗留问题」为“否”时，「遗留问题处理方案」不能填写
     * - 「是否有遗留问题」为“是”时，「遗留问题处理方案」不能为空
     * @return 错误信息；校验通过返回 null
     */
    private String validateLegacy(CrmProjectHandover h)
    {
        if (h == null) { return null; }
        String has = h.getHasLegacyIssue() == null ? "" : h.getHasLegacyIssue().trim();
        String sol = h.getLegacyIssueSolution() == null ? "" : h.getLegacyIssueSolution().trim();
        if ("否".equals(has) && !sol.isEmpty()) {
            return "「是否有遗留问题」为“否”时，「遗留问题处理方案」不能填写";
        }
        if ("是".equals(has) && sol.isEmpty()) {
            return "「是否有遗留问题」为“是”时，「遗留问题处理方案」不能为空";
        }
        if (sol.length() > 1000) {
            return "「遗留问题处理方案」不能超过1000字";
        }
        String focus = h.getAdjustType() == null ? "" : h.getAdjustType().trim();
        if (!focus.isEmpty() && !"本周新增".equals(focus) && !"历史完成".equals(focus)) {
            return "「关注标识」只能填写“本周新增”或“历史完成”";
        }
        return null;
    }

    @PreAuthorize("@ss.hasPermi('system:projectHandover:remove')")
    @Log(title = "结项转售后", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        // 数据权限：非超管只能删除自身可操作范围内（本人/本部门及以下）的记录
        boolean admin = isAdmin();
        Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        for (CrmProjectHandover t : handoverService.selectByIds(ids)) {
            if (operableUserIds != null && !CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) {
                return AjaxResult.error("无权删除他人数据");
            }
            // 历史完成数据除 admin 外不可删除
            if (!admin && "历史完成".equals(t.getAdjustType())) {
                return AjaxResult.error("历史完成数据不可删除");
            }
        }
        return toAjax(handoverService.deleteByIds(ids));
    }

    @PreAuthorize("@ss.hasPermi('system:projectHandover:export')")
    @Log(title = "结项转售后", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmProjectHandover query,
                       @RequestParam(required = false) String ids)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        List<CrmProjectHandover> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = handoverService.selectByIds(idArr);
            for (CrmProjectHandover selected : list) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(selected.getResponsibleUserId(), selected.getServiceManager()));
            // 选中行导出同样受数据权限约束：剔除超出当前用户可操作范围的记录
            Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
            if (operableUserIds != null) {
                list = list.stream()
                        .filter(r -> CrmDataScopeUtils.isOperable(operableUserIds, r.getResponsibleUserId()))
                        .collect(java.util.stream.Collectors.toList());
            }
        } else {
            CrmRecordSort.startExport("handover");
            list = handoverService.selectList(query);
        }
        ExcelUtil<CrmProjectHandover> util = new ExcelUtil<>(CrmProjectHandover.class);
        util.exportExcel(response, list, "结项转售后数据");
    }

    private static final String[] HEADERS = {
        "客户经理", "客户名称", "项目编号", "项目名称", "项目经理",
        "流程到达时间", "流程处理时间", "流程状态", "是否有遗留问题", "遗留问题处理方案", "关注标识"
    };

    @PreAuthorize("@ss.hasPermi('system:projectHandover:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("结项转售后导入");

        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        int[] colWidths = { 3000, 6000, 5000, 6000, 3000, 5000, 5000, 3000, 4000, 12000, 4000 };

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < HEADERS.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(HEADERS[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, colWidths[i]);
        }

        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        addDropdown(sheet, dvHelper, new String[]{"已办结", "已打回", "待处理"}, 1, 1000, 7, 7);
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, 1000, 8, 8);
        addDropdown(sheet, dvHelper, new String[]{"本周新增", "历史完成"}, 1, 1000, 10, 10);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("结项转售后导入模板.xlsx", "UTF-8"));
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
        wb.write(response.getOutputStream());
        wb.close();
    }

    @PreAuthorize("@ss.hasPermi('system:projectHandover:import')")
    @Log(title = "结项转售后", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Workbook wbk = WorkbookFactory.create(file.getInputStream());
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wbk);
        Sheet sheet = wbk.getSheetAt(0);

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
        if (!hMap.containsKey("客户经理") && hMap.containsKey("客服经理")) {
            hMap.put("客户经理", hMap.get("客服经理"));
        }
        if (!hMap.containsKey("关注标识") && hMap.containsKey("调整类型")) {
            hMap.put("关注标识", hMap.get("调整类型"));
        }

        for (String rh : HEADERS) {
            if (!hMap.containsKey(rh)) {
                wbk.close();
                return AjaxResult.error("模板有误，请重新下载导入模板后重试");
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
            String projectNo = getByHeaders(row, hMap, "项目编号");
            if ((customerName == null || customerName.isEmpty())
                    && (projectNo == null || projectNo.isEmpty())) continue;

            try {
                CrmProjectHandover h = new CrmProjectHandover();
                h.setServiceManager(getByHeaders(row, hMap, "客户经理", "客服经理"));
                // 客户经理须在当前用户可写范围内，否则跳过（不允许导入他人/员工数据）
                if (writableUserIds != null) {
                    Long respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(h.getServiceManager());
                    if (!CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) { skipNoPermission++; continue; }
                }
                h.setCustomerName(customerName);
                h.setProjectNo(projectNo);
                h.setProjectName(getByHeaders(row, hMap, "项目名称"));
                h.setProjectManager(getByHeaders(row, hMap, "项目经理"));
                h.setFlowArriveTime(getDateByHeaders(row, hMap, "流程到达时间"));
                h.setFlowHandleTime(getDateByHeaders(row, hMap, "流程处理时间"));
                h.setFlowStatus(getByHeaders(row, hMap, "流程状态"));
                h.setHasLegacyIssue(getByHeaders(row, hMap, "是否有遗留问题"));
                h.setLegacyIssueSolution(getByHeaders(row, hMap, "遗留问题处理方案"));
                h.setAdjustType(getByHeaders(row, hMap, "关注标识", "调整类型"));

                String legacyErr = validateLegacy(h);
                if (legacyErr != null) { throw new IllegalArgumentException(legacyErr); }

                handoverService.upsert(h);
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

    private Date getDateByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String header : headers) {
            Integer column = hMap.get(header);
            if (column == null) continue;
            Date value = CrmImportUtils.cellDate(row.getCell(column), header);
            if (value != null) return value;
        }
        return null;
    }

    private String getCellStr(Row row, int col)
    {
        return row == null ? null : CrmImportUtils.cellText(row.getCell(col), null);
    }
}
