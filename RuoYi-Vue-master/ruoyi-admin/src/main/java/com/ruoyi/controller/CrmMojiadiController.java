package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import com.ruoyi.system.utils.CrmRecordSort;
import java.net.URLEncoder;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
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
import com.ruoyi.system.domain.CrmMojiadi;
import com.ruoyi.system.service.ICrmMojiadiService;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 摸家底Controller
 *
 * 导入/导出/模版采用与模版一致的「两行合并表头」（调整前/调整后 为上层分组）。
 * 导入为纯增量插入，无业务主键、不去重。
 */
@RestController
@RequestMapping("/crm/mojiadi")
public class CrmMojiadiController extends BaseController
{
    @Autowired
    private ICrmMojiadiService mojiadiService;

    // ===================== 两层表头布局（固定 24 列） =====================

    /** 第二行子字段名（按列 0..23）；列 0-3 为纵向合并的独立字段，子行留空 */
    private static final String[] SUB_HEADERS = {
        "", "", "", "",
        "客户名称", "产品名称", "大版本", "小版本", "在用状态", "确认日期", "我方确认人", "客户方确认人", "备注说明",
        "客户名称", "产品名称", "大版本", "小版本", "在用状态", "确认日期", "我方确认人", "客户方确认人", "备注说明",
        "维护开始时间", "维护结束时间"
    };

    /** 第一行：列 0-3 独立字段标题（其余列由分组合并覆盖） */
    private static final String[] TOP_STANDALONE = { "关注标识", "摸家底维护类型", "调整内容", "客户经理" };

    private static final int BEFORE_START = 4;   // 调整前 起始列
    private static final int BEFORE_END   = 12;  // 调整前 结束列
    private static final int AFTER_START  = 13;  // 调整后 起始列
    private static final int AFTER_END    = 23;  // 调整后 结束列
    private static final int COL_COUNT    = 24;
    private static final Set<Integer> DATE_COLUMNS = Set.of(9, 18, 22, 23);

    @PreAuthorize("@ss.hasPermi('system:mojiadi:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmMojiadi query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startPage("mojiadi");
        List<CrmMojiadi> list = mojiadiService.selectList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:mojiadi:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmMojiadi row = mojiadiService.selectById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getServiceManager()));
        return success(row);
    }

    @PreAuthorize("@ss.hasPermi('system:mojiadi:add')")
    @Log(title = "摸家底", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmMojiadi mojiadi)
    {
        CrmNamedDataExemption.checkWrite((mojiadi.getServiceManager() != null && !mojiadi.getServiceManager().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, mojiadi.getServiceManager()) : mojiadi.getResponsibleUserId()));
        String focusError = validateFocus(mojiadi.getFocusType());
        if (focusError != null) { return AjaxResult.error(focusError); }
        // 写入范围校验：员工仅本人，管理层同部互写、不含员工
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null) {
            Long respUserId = mojiadi.getResponsibleUserId();
            if (respUserId == null) respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(mojiadi.getServiceManager());
            if (respUserId != null && !CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) {
                return AjaxResult.error("无权新增该责任人的数据");
            }
        }
        return toAjax(mojiadiService.insert(mojiadi));
    }

    @PreAuthorize("@ss.hasPermi('system:mojiadi:edit')")
    @Log(title = "摸家底", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmMojiadi mojiadi)
    {
        if (mojiadi.getResponsibleUserId() != null || mojiadi.getServiceManager() != null)
            CrmNamedDataExemption.checkWrite((mojiadi.getServiceManager() != null && !mojiadi.getServiceManager().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, mojiadi.getServiceManager()) : mojiadi.getResponsibleUserId()));
        String focusError = validateFocus(mojiadi.getFocusType());
        if (focusError != null) { return AjaxResult.error(focusError); }
        // 历史完成数据除 admin 外不可修改 + 写入范围校验（员工仅本人，管理层互相可写、不含员工）
        if (mojiadi.getId() != null && !isAdmin()) {
            CrmMojiadi old = mojiadiService.selectById(mojiadi.getId());
            if (old != null && "历史完成".equals(old.getFocusType())) {
                return AjaxResult.error("历史完成数据不可修改");
            }
            java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
            if (writableUserIds != null && old != null
                    && !CrmDataScopeUtils.isOperable(writableUserIds, old.getResponsibleUserId())) {
                return AjaxResult.error("无权修改该数据");
            }
        }
        return toAjax(mojiadiService.update(mojiadi));
    }

    /** 仅修改关注标识；历史完成记录也允许有写权限的用户操作。 */
    @PreAuthorize("@ss.hasPermi('system:mojiadi:edit')")
    @Log(title = "摸家底关注标识", businessType = BusinessType.UPDATE)
    @PutMapping("/focus")
    public AjaxResult editFocus(@RequestBody CrmMojiadi mojiadi)
    {
        if (mojiadi.getId() == null) { return AjaxResult.error("数据不存在"); }
        String focusError = validateFocus(mojiadi.getFocusType());
        if (focusError != null) { return AjaxResult.error(focusError); }
        CrmMojiadi old = mojiadiService.selectById(mojiadi.getId());
        if (old == null) { return AjaxResult.error("数据不存在"); }
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null && !CrmDataScopeUtils.isOperable(writableUserIds, old.getResponsibleUserId())) {
            return AjaxResult.error("无权修改该数据");
        }
        CrmMojiadi update = new CrmMojiadi();
        update.setId(mojiadi.getId());
        update.setFocusType(mojiadi.getFocusType() == null ? "" : mojiadi.getFocusType().trim());
        return toAjax(mojiadiService.update(update));
    }

    @PreAuthorize("@ss.hasPermi('system:mojiadi:edit')")
    @Log(title = "摸家底一键修改为历史完成", businessType = BusinessType.UPDATE)
    @PutMapping("/completeOwn")
    public AjaxResult completeOwn()
    {
        int rows = mojiadiService.completeOwnNewRecords();
        return AjaxResult.success(rows == 0 ? "没有需要修改的本周新增记录" : "已将 " + rows + " 条记录修改为历史完成", rows);
    }

    /** 当前登录用户是否为管理员（admin/sysadmin） */
    private boolean isAdmin()
    {
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        return CrmRoleLevelUtils.canSystemSettings();
    }

    @PreAuthorize("@ss.hasPermi('system:mojiadi:remove')")
    @Log(title = "摸家底", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        boolean admin = isAdmin();
        Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        for (CrmMojiadi t : mojiadiService.selectByIds(ids)) {
            if (operableUserIds != null && !CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) {
                return AjaxResult.error("无权删除他人数据");
            }
            // 历史完成数据除 admin 外不可删除
            if (!admin && "历史完成".equals(t.getFocusType())) {
                return AjaxResult.error("历史完成数据不可删除");
            }
        }
        return toAjax(mojiadiService.deleteByIds(ids));
    }

    @PreAuthorize("@ss.hasPermi('system:mojiadi:export')")
    @Log(title = "摸家底", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmMojiadi query,
                       @RequestParam(required = false) String ids) throws Exception
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        List<CrmMojiadi> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = mojiadiService.selectByIds(idArr);
            for (CrmMojiadi selected : list) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(selected.getResponsibleUserId(), selected.getServiceManager()));
            Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
            if (operableUserIds != null) {
                list = list.stream()
                        .filter(r -> CrmDataScopeUtils.isOperable(operableUserIds, r.getResponsibleUserId()))
                        .collect(java.util.stream.Collectors.toList());
            }
        } else {
            CrmRecordSort.startExport("mojiadi");
            list = mojiadiService.selectList(query);
        }

        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("摸家底数据");
        writeTwoTierHeader(wb, sheet);

        CellStyle dateStyle = wb.createCellStyle();
        dateStyle.setDataFormat(wb.createDataFormat().getFormat("yyyy-mm-dd"));
        int rowIdx = 2;
        for (CrmMojiadi m : list) {
            Row row = sheet.createRow(rowIdx++);
            Object[] vals = rowValues(m);
            for (int c = 0; c < COL_COUNT; c++) {
                Cell cell = row.createCell(c);
                Object v = vals[c];
                if (DATE_COLUMNS.contains(c)) cell.setCellStyle(dateStyle);
                if (v == null) { cell.setCellValue(""); }
                else if (v instanceof Date) { com.ruoyi.common.utils.poi.CrmExcelDates.write(cell, (Date) v); cell.setCellStyle(dateStyle); }
                else { cell.setCellValue(v.toString()); }
            }
        }

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("摸家底数据.xlsx", "UTF-8"));
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
        wb.write(response.getOutputStream());
        wb.close();
    }

    @PreAuthorize("@ss.hasPermi('system:mojiadi:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("摸家底导入");
        writeTwoTierHeader(wb, sheet);

        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        // 下拉校验（数据行 2..1000）
        addDropdown(sheet, dvHelper, new String[]{"本周新增", "历史完成"}, 2, 1000, 0, 0);
        addDropdown(sheet, dvHelper, new String[]{"新增数据", "历史数据修正", "删除数据"}, 2, 1000, 1, 1);
        addDropdown(sheet, dvHelper, new String[]{"整条删除", "客户名称调整", "产品名称调整", "在用状态调整", "客户方确认人调整", "备注说明调整", "版本调整", "维护期调整"}, 2, 1000, 2, 2);
        String[] majorVer = {"UPRR", "UPS", "NUPS", "OA", "其他"};
        addDropdown(sheet, dvHelper, majorVer, 2, 1000, 6, 6);
        addDropdown(sheet, dvHelper, majorVer, 2, 1000, 15, 15);
        String[] usage = {"在用", "停用", "未维护"};
        addDropdown(sheet, dvHelper, usage, 2, 1000, 8, 8);
        addDropdown(sheet, dvHelper, usage, 2, 1000, 17, 17);
        String[] remarkOpts = {
            "停用-历史客户暂无法考证", "停用-与用户确认产品停用", "在用-有在建项目", "在用-免费维护期",
            "在用-正常签署有偿维保", "在用-仅签署驻场维保", "在用-正常签署有偿维保及驻场维保",
            "在用-既无在建项目也无维保，与用户确认产品在用"
        };
        addDropdown(sheet, dvHelper, remarkOpts, 2, 1000, 12, 12);
        addDropdown(sheet, dvHelper, remarkOpts, 2, 1000, 21, 21);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("摸家底导入模板.xlsx", "UTF-8"));
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
        wb.write(response.getOutputStream());
        wb.close();
    }

    @PreAuthorize("@ss.hasPermi('system:mojiadi:import')")
    @Log(title = "摸家底", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Workbook wbk = WorkbookFactory.create(file.getInputStream());
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wbk);
        Sheet sheet = wbk.getSheetAt(0);

        // 表头校验：第0行（分组+独立字段）+ 第1行（子字段名）需与模版布局一致
        Row top = sheet.getRow(0);
        Row sub = sheet.getRow(1);
        if (top == null || sub == null) {
            wbk.close();
            return AjaxResult.error("模板有误，请重新下载导入模板后重试");
        }
        if (!headerMatches(top, sub)) {
            wbk.close();
            return AjaxResult.error("模板有误，请重新下载导入模板后重试");
        }

        // 数据权限门禁：仅允许导入客户经理在当前用户可写范围内的行
        // （staff=仅本人 / 管理层=本人+全部管理层、不含员工 / admin=不限）
        Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int skipNoPermission = 0;

        int successCount = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();

        for (int i = 2; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String beforeCustomer = getCellStr(row, BEFORE_START);          // 列4 调整前_客户名称
            String afterCustomer = getCellStr(row, AFTER_START);            // 列13 调整后_客户名称
            String serviceManager = getCellStr(row, 3);
            // 整行空白（前后客户名称均空）则跳过
            if ((beforeCustomer == null || beforeCustomer.isEmpty())
                    && (afterCustomer == null || afterCustomer.isEmpty())) continue;

            try {
                if (writableUserIds != null) {
                    Long respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(serviceManager);
                    if (!CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) { skipNoPermission++; continue; }
                }

                CrmMojiadi m = new CrmMojiadi();
                m.setFocusType(getCellStr(row, 0));
                String importFocusError = validateFocus(m.getFocusType());
                if (importFocusError != null) { throw new IllegalArgumentException(importFocusError); }
                m.setMaintainType(getCellStr(row, 1));
                m.setAdjustContent(getCellStr(row, 2));
                m.setServiceManager(serviceManager);
                m.setBeforeCustomerName(beforeCustomer);
                m.setBeforeProductName(getCellStr(row, 5));
                m.setBeforeMajorVersion(getCellStr(row, 6));
                m.setBeforeMinorVersion(getCellStr(row, 7));
                m.setBeforeUsageStatus(getCellStr(row, 8));
                m.setBeforeConfirmDate(getDateByCol(row, 9, "调整前_确认日期"));
                m.setBeforeOurConfirmer(getCellStr(row, 10));
                m.setBeforeCustomerConfirmer(getCellStr(row, 11));
                m.setBeforeRemark(getCellStr(row, 12));
                m.setAfterCustomerName(afterCustomer);
                m.setAfterProductName(getCellStr(row, 14));
                m.setAfterMajorVersion(getCellStr(row, 15));
                m.setAfterMinorVersion(getCellStr(row, 16));
                m.setAfterUsageStatus(getCellStr(row, 17));
                m.setAfterConfirmDate(getDateByCol(row, 18, "调整后_确认日期"));
                m.setAfterOurConfirmer(getCellStr(row, 19));
                m.setAfterCustomerConfirmer(getCellStr(row, 20));
                m.setAfterRemark(getCellStr(row, 21));
                m.setMaintainStartTime(getDateByCol(row, 22, "维护开始时间"));
                m.setMaintainEndTime(getDateByCol(row, 23, "维护结束时间"));

                mojiadiService.importInsert(m);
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

    /** 按实体取出 24 列的值（顺序与 SUB_HEADERS 一致），日期保留 Date 由调用方格式化 */
    private Object[] rowValues(CrmMojiadi m)
    {
        return new Object[] {
            m.getFocusType(), m.getMaintainType(), m.getAdjustContent(), m.getServiceManager(),
            m.getBeforeCustomerName(), m.getBeforeProductName(), m.getBeforeMajorVersion(), m.getBeforeMinorVersion(),
            m.getBeforeUsageStatus(), m.getBeforeConfirmDate(), m.getBeforeOurConfirmer(), m.getBeforeCustomerConfirmer(), m.getBeforeRemark(),
            m.getAfterCustomerName(), m.getAfterProductName(), m.getAfterMajorVersion(), m.getAfterMinorVersion(),
            m.getAfterUsageStatus(), m.getAfterConfirmDate(), m.getAfterOurConfirmer(), m.getAfterCustomerConfirmer(), m.getAfterRemark(),
            m.getMaintainStartTime(), m.getMaintainEndTime()
        };
    }

    /** 写两行合并表头：第0行 独立字段(纵向合并)+调整前/调整后(横向合并)，第1行 子字段名 */
    private void writeTwoTierHeader(XSSFWorkbook wb, XSSFSheet sheet)
    {
        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);
        headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);

        Row row0 = sheet.createRow(0);
        Row row1 = sheet.createRow(1);
        // 预创建所有单元格并加样式（含合并区域内的非左上单元格）
        for (int c = 0; c < COL_COUNT; c++) {
            Cell c0 = row0.createCell(c); c0.setCellStyle(headerStyle);
            Cell c1 = row1.createCell(c); c1.setCellStyle(headerStyle);
        }

        // 独立字段：纵向合并 row0-row1
        for (int c = 0; c < TOP_STANDALONE.length; c++) {
            row0.getCell(c).setCellValue(TOP_STANDALONE[c]);
            sheet.addMergedRegion(new CellRangeAddress(0, 1, c, c));
        }
        // 调整前 / 调整后：横向合并 row0
        row0.getCell(BEFORE_START).setCellValue("调整前");
        sheet.addMergedRegion(new CellRangeAddress(0, 0, BEFORE_START, BEFORE_END));
        row0.getCell(AFTER_START).setCellValue("调整后");
        sheet.addMergedRegion(new CellRangeAddress(0, 0, AFTER_START, AFTER_END));
        // 第1行子字段名
        for (int c = BEFORE_START; c <= AFTER_END; c++) {
            row1.getCell(c).setCellValue(SUB_HEADERS[c]);
        }

        // 列宽
        int[] widths = {
            3500, 4500, 4500, 3500,
            6000, 5000, 3000, 3000, 3000, 4000, 3500, 4000, 8000,
            6000, 5000, 3000, 3000, 3000, 4000, 3500, 4000, 8000,
            4000, 4000
        };
        for (int c = 0; c < COL_COUNT; c++) sheet.setColumnWidth(c, widths[c]);
        for (int column = 0; column < COL_COUNT; column++)
            if (DATE_COLUMNS.contains(column)) com.ruoyi.common.utils.poi.CrmExcelDates.styleColumn(sheet, column, 1);
            else com.ruoyi.common.utils.poi.ExcelUtil.styleTextColumn(sheet, column, 1);
    }

    /** 校验上传文件表头与模版两行布局一致 */
    private boolean headerMatches(Row top, Row sub)
    {
        // 独立字段（第0行 列0-3）
        for (int c = 0; c < TOP_STANDALONE.length; c++) {
            String actual = getCellStr(top, c);
            if (c == 0 && "关注类型".equals(actual)) continue;
            if (c == 3 && "客服经理".equals(actual)) continue;
            if (!TOP_STANDALONE[c].equals(actual)) return false;
        }
        // 分组（第0行）
        if (!"调整前".equals(getCellStr(top, BEFORE_START))) return false;
        if (!"调整后".equals(getCellStr(top, AFTER_START))) return false;
        // 子字段（第1行 列4-23）
        for (int c = BEFORE_START; c <= AFTER_END; c++) {
            if (!SUB_HEADERS[c].equals(getCellStr(sub, c))) return false;
        }
        return true;
    }

    private String validateFocus(String focus)
    {
        String value = focus == null ? "" : focus.trim();
        if (value.isEmpty() || "本周新增".equals(value) || "历史完成".equals(value)) return null;
        return "「关注标识」只能填写“本周新增”或“历史完成”";
    }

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

    private Date getDateByCol(Row row, int col, String headerName)
    {
        return CrmImportUtils.cellDate(row.getCell(col), headerName);
    }

    private String getCellStr(Row row, int col)
    {
        return row == null ? null : CrmImportUtils.cellText(row.getCell(col), null);
    }
}
