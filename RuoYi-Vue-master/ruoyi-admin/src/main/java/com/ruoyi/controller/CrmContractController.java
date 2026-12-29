package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import com.ruoyi.system.utils.CrmRecordSort;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.Arrays;
import java.util.stream.Collectors;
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
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.service.ICrmContractService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 合同管理Controller
 */
@RestController
@RequestMapping("/crm/contract")
public class CrmContractController extends BaseController
{
    @Autowired
    private ICrmContractService crmContractService;

    /** 查询合同管理列表 */
    @PreAuthorize("@ss.hasPermi('system:contract:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmContract crmContract)
    {
        CrmDataScopeUtils.setResponsibleScope(crmContract, true);
        CrmRecordSort.startPage("contract");
        List<CrmContract> list = crmContractService.selectCrmContractList(crmContract);
        return getDataTable(list);
    }

    /** 导出合同管理列表（ids 有值时只导出选中行，否则按过滤条件导出全部） */
    @PreAuthorize("@ss.hasPermi('system:contract:export')")
    @Log(title = "合同管理", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmContract crmContract,
                       @RequestParam(required = false) String ids)
    {
        CrmDataScopeUtils.setResponsibleScope(crmContract, true);
        List<CrmContract> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = crmContractService.selectCrmContractByIds(idArr);
            for (CrmContract selected : list) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(selected.getResponsibleUserId(), selected.getResponsible()));
            // 选中行导出同样受数据权限约束：剔除超出当前用户可操作范围的记录
            java.util.Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
            if (operableUserIds != null) {
                list = list.stream()
                        .filter(r -> CrmDataScopeUtils.isOperable(operableUserIds, r.getResponsibleUserId()))
                        .collect(java.util.stream.Collectors.toList());
            }
        } else {
            CrmRecordSort.startExport("contract");
            list = crmContractService.selectCrmContractList(crmContract);
        }
        ExcelUtil<CrmContract> util = new ExcelUtil<>(CrmContract.class);
        util.exportExcel(response, list, "合同管理数据");
    }

    /** 下载导入模板（含下拉验证） */
    @PreAuthorize("@ss.hasPermi('system:contract:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("合同新签导入");

        // 表头样式
        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        // 表头与导出字段名保持一致（与 @Excel 注解同名）
        String[] headers = {
            "关注标识", "客户经理", "客户名称", "产品模块", "是否能正常签署",
            "预计签署时间", "预测维护金额", "预计/实际签署金额", "差异金额", "本年预计开票金额",
            "维护开始时间", "维护结束时间",
            "90D 任务是否完成", "60D 任务是否完成", "30D 任务是否完成", "0D 任务是否完成",
            "目前进度", "合同编号", "签署金额变更方向", "签署金额变更原因"
        };
        int[] colWidths = {
            3000, 3000, 4000, 5000, 3500, 4000, 4000, 4000, 3500, 5000,
            4000, 4000, 5000, 5000, 5000, 5000, 4000, 4000, 4000, 6000
        };

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, colWidths[i]);
        }

        // 下拉验证（仅对明确枚举值的列加验证）
        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        int maxRows = 1000;

        addDropdown(sheet, dvHelper, new String[]{"已超期", "不能签署", "2周", "4周", "6周", "60天内", "90天内", "大于90天"}, 1, maxRows, 0, 0);
        // 是否能正常签署(col 4) 是/否
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 4, 4);
        // 90D/60D/30D/0D 任务(col 12-15) 是/否
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 12, 15);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("合同新签导入模板.xlsx", "UTF-8"));
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
        wb.write(response.getOutputStream());
        wb.close();
    }

    /**
     * 导入合同数据
     * 按新表头名称匹配列（与列顺序无关，不兼容历史字段名）
     */
    @PreAuthorize("@ss.hasPermi('system:contract:add')")
    @Log(title = "合同管理", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Workbook wb = WorkbookFactory.create(file.getInputStream());
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
        Sheet sheet = wb.getSheetAt(0);

        // 读取表头行，建立 列名→列索引 映射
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

        // 校验表头：系统表头必须存在，否则提示表样不一致
        String[] requiredHeaders = {
            "关注标识", "客户经理", "客户名称", "产品模块", "是否能正常签署",
            "预计签署时间", "预测维护金额", "预计/实际签署金额", "差异金额", "本年预计开票金额",
            "维护开始时间", "维护结束时间",
            "90D 任务是否完成", "60D 任务是否完成", "30D 任务是否完成", "0D 任务是否完成",
            "目前进度", "合同编号"
        };
        for (String rh : requiredHeaders) {
            if (!hMap.containsKey(rh)) {
                wb.close();
                return AjaxResult.error("模板有误，请重新下载新签导入模板后重试（仅支持新表头）");
            }
        }

        // 数据权限门禁：仅允许导入责任人在当前用户可写范围内的行
        // （staff=仅本人 / 管理层=本人+全部管理层、不含员工 / admin=不限）
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int skipNoPermission = 0;

        int successCount = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();

        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            // 客户名称为必填项，空行跳过
            String customerName = getByHeaders(row, hMap, "客户名称");
            if (customerName == null || customerName.isEmpty()) continue;

            try {
                CrmContract c = new CrmContract();

                // 周五 01:00 后由 service 按当天重算；其他时间保留 Excel 值。
                c.setFocus(getByHeaders(row, hMap, "关注标识"));
                c.setResponsible(getByHeaders(row, hMap, "客户经理"));
                // 责任人须在当前用户可写范围内，否则跳过（不允许导入他人/员工数据）
                if (writableUserIds != null) {
                    Long respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(c.getResponsible());
                    if (!CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) { skipNoPermission++; continue; }
                }
                c.setCustomerName(customerName);
                c.setProductMode(getByHeaders(row, hMap, "产品模块"));
                c.setCanSign(getByHeaders(row, hMap, "是否能正常签署"));
                c.setSignDate(getDateByHeaders(row, hMap, "预计签署时间"));
                c.setEstimatedAmount(getDecimalByHeaders(row, hMap, "预测维护金额"));
                c.setActualAmount(getDecimalByHeaders(row, hMap, "预计/实际签署金额"));
                c.setDiffAmount(getDecimalByHeaders(row, hMap, "差异金额"));
                c.setAnnualInvoiceAmount(getDecimalByHeaders(row, hMap, "本年预计开票金额"));
                if (c.getAnnualInvoiceAmount() == null) c.markFieldCleared("annualInvoiceAmount");
                c.setMaintainStart(getDateByHeaders(row, hMap, "维护开始时间"));
                c.setMaintainEnd(getDateByHeaders(row, hMap, "维护结束时间"));
                c.setTask90d(getByHeaders(row, hMap, "90D 任务是否完成"));
                c.setTask60d(getByHeaders(row, hMap, "60D 任务是否完成"));
                c.setTask30d(getByHeaders(row, hMap, "30D 任务是否完成"));
                c.setTask0d(getByHeaders(row, hMap,  "0D 任务是否完成"));
                c.setCurrentStatus(getByHeaders(row, hMap, "目前进度"));
                c.setContractNo(getByHeaders(row, hMap, "合同编号"));
                // 签署金额变更方向由 service 自动计算，导入时不取；变更原因可选回填（年底对账用）
                c.setAmountChangeReason(getByHeaders(row, hMap, "签署金额变更原因"));

                crmContractService.upsertCrmContract(c);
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
            resultData.put("skipSummary", "责任人非本人/超出可操作范围 " + skipNoPermission + " 条");
        }
        return AjaxResult.success("导入完成", resultData);
    }

    /** 获取合同管理详细信息 */
    @PreAuthorize("@ss.hasPermi('system:contract:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        CrmContract row = crmContractService.selectCrmContractById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        return success(row);
    }

    /** 新增合同管理 */
    @PreAuthorize("@ss.hasPermi('system:contract:add')")
    @Log(title = "合同管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmContract crmContract)
    {
        CrmNamedDataExemption.checkWrite((crmContract.getResponsible() != null && !crmContract.getResponsible().trim().isEmpty() ? CrmNamedDataExemption.ownerId(null, crmContract.getResponsible()) : crmContract.getResponsibleUserId()));
        // 写入范围校验：员工仅本人，管理层同部互写、不含员工
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null) {
            Long respUserId = crmContract.getResponsibleUserId();
            if (respUserId == null) respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(crmContract.getResponsible());
            if (respUserId != null && !CrmDataScopeUtils.isOperable(writableUserIds, respUserId)) {
                return AjaxResult.error("无权新增该责任人的数据");
            }
        }
        return toAjax(crmContractService.insertCrmContract(crmContract));
    }

    /** 修改合同管理 */
    @PreAuthorize("@ss.hasPermi('system:contract:edit')")
    @Log(title = "合同管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmContract crmContract)
    {
        CrmContract cur = crmContract.getId() != null ? crmContractService.selectCrmContractById(crmContract.getId()) : null;
        // 写入范围校验：员工仅本人，管理层（总监/经理/组长）互相可写、不含员工
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null && cur != null
                && !CrmDataScopeUtils.isOperable(writableUserIds, cur.getResponsibleUserId())) {
            return AjaxResult.error("无权修改该数据");
        }
        if (CrmRoleLevelUtils.isDataEntry(CrmRoleLevelUtils.getCurrentResolvedUser()) && crmContract.getResponsible() != null)
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, crmContract.getResponsible()));
        applyEditFieldRules(crmContract, cur, CrmRoleLevelUtils.canSystemSettings());
        return toAjax(crmContractService.updateCrmContract(crmContract));
    }

    /** 页面修改规则：预计签署时间允许显式清空；客户经理、预测维护金额仅管理员可改。 */
    static void applyEditFieldRules(CrmContract incoming, CrmContract current, boolean admin)
    {
        if (incoming == null) return;
        if (!admin && current != null)
        {
            incoming.setEstimatedAmount(current.getEstimatedAmount());
        }
        if (current == null) return;
        if (admin && !java.util.Objects.equals(incoming.getResponsible(), current.getResponsible()))
        {
            String name = incoming.getResponsible() == null ? null : incoming.getResponsible().trim();
            Long userId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(name);
            if (userId == null) throw new IllegalArgumentException("请选择有效的客户经理");
            incoming.setResponsible(name);
            incoming.setResponsibleUserId(userId);
        }
        else
        {
            incoming.setResponsible(current.getResponsible());
            incoming.setResponsibleUserId(current.getResponsibleUserId());
        }
    }

    /** 删除合同管理 */
    @PreAuthorize("@ss.hasPermi('system:contract:remove')")
    @Log(title = "合同管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        // 数据权限：非超管只能删除自身可操作范围内（本人/本部门及以下）的记录
        java.util.Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        if (operableUserIds != null) {
            for (CrmContract t : crmContractService.selectCrmContractByIds(ids)) {
                if (!CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) {
                    return AjaxResult.error("无权删除他人数据");
                }
            }
        }
        return toAjax(crmContractService.deleteCrmContractByIds(ids));
    }

    /** 查询所有不重复的产品模块（供下拉选择） */
    @GetMapping("/productModes")
    public AjaxResult productModes()
    {
        return success(crmContractService.selectDistinctProductModes());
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

    /** 按多个候选表头名依次查找，返回第一个找到的列的值 */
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

    private BigDecimal getDecimalByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                BigDecimal d = getCellDecimal(row, col, h);
                if (d != null) return d;
            }
        }
        return null;
    }

    private String getCellStr(Row row, int col)
    {
        return row == null ? null : CrmImportUtils.cellText(row.getCell(col), null);
    }

    /** 解析日期单元格（统一委托 CrmImportUtils，避免与公共逻辑跑偏；空白/BLANK 视为未填写返回 null） */
    private java.util.Date getCellDate(Row row, int col, String fieldName)
    {
        return CrmImportUtils.cellDate(row.getCell(col), fieldName);
    }

    /** 解析金额单元格（统一委托 CrmImportUtils，避免与公共逻辑跑偏；空白/BLANK 视为未填写返回 null） */
    private BigDecimal getCellDecimal(Row row, int col, String fieldName)
    {
        return CrmImportUtils.cellDecimal(row.getCell(col), fieldName);
    }

}
