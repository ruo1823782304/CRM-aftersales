package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmInvoiceChange;
import com.ruoyi.system.service.ICrmInvoiceChangeService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

@RestController
@RequestMapping("/crm/invoiceChange")
public class CrmInvoiceChangeController extends BaseController
{
    @Autowired
    private ICrmInvoiceChangeService changeService;

    /** 导入模板表头（与导出 @Excel 列顺序一致，支持导出→编辑→导入往返） */
    private static final String[] HEADERS = {
        "开票责任人", "客户名称", "合同名称", "变更笔次", "变更金额", "变更次数",
        "第一次应开票时间", "当前系统时间", "变更后时间", "累计变更时间", "变更原因",
        "审批时间", "审批结果", "状态"
    };

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmInvoiceChange query)
    {
        boolean defaulted = applyDefaultChangeScope(query);
        CrmDataScopeUtils.setResponsibleScope(query);
        CrmNamedDataExemption.applyReadScope(
            CrmNamedDataExemption.MODULE_INVOICE, query, defaulted);
        CrmRecordSort.startPage("invoiceChange");
        List<CrmInvoiceChange> list = changeService.selectChangeList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmInvoiceChange row = changeService.selectChangeById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        return success(row);
    }

    /** 保存变更草稿，不提交审批。 */
    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @PutMapping("/save")
    public AjaxResult saveDraft(@RequestBody CrmInvoiceChange change)
    {
        return toAjax(changeService.saveDraft(change));
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:submit')")
    @PutMapping("/submit")
    public AjaxResult submitChange(@RequestBody CrmInvoiceChange change)
    {
        return toAjax(changeService.submitChange(change));
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:approve')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatchChange(@PathVariable Long id, @RequestBody CrmInvoiceChange change)
    {
        return toAjax(changeService.approveAndDispatch(
            id, change.getApprovalConclusion(), change.getApprovalResult()));
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmInvoiceChange query)
    {
        boolean defaulted = applyDefaultChangeScope(query);
        CrmDataScopeUtils.setResponsibleScope(query);
        CrmNamedDataExemption.applyReadScope(
            CrmNamedDataExemption.MODULE_INVOICE, query, defaulted);
        CrmRecordSort.startExport("invoiceChange");
        List<CrmInvoiceChange> list = changeService.selectChangeList(query);
        ExcelUtil<CrmInvoiceChange> util = new ExcelUtil<>(CrmInvoiceChange.class);
        util.exportExcel(response, list, "开票变更数据");
    }

    /** 管理层初始查看本人+本组；填写开票责任人查询时按角色最大可见范围检索。 */
    private boolean applyDefaultChangeScope(CrmInvoiceChange query)
    {
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        if (CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level)) {
            com.ruoyi.common.core.domain.entity.SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
            if (user != null && !CrmNamedDataExemption.usesNamedScope(user)) {
                query.getParams().put("draftOwnerUserId", user.getUserId());
                query.getParams().put("draftOwnerName", user.getNickName());
            }
        }
        Object requested = query.getParams().get("dataScope");
        if (requested != null && !requested.toString().trim().isEmpty()) { return false; }
        if (query.getResponsible() != null && !query.getResponsible().trim().isEmpty()) { return false; }
        if (!CrmRoleLevelUtils.LEVEL_MANAGER.equals(level) && !CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level)) { return false; }
        com.ruoyi.common.core.domain.entity.SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (user != null && user.getDeptId() != null) {
            query.getParams().put("dataScope", "dept:" + user.getDeptId());
            return true;
        }
        return false;
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        int generated = changeService.generateChanges();
        return AjaxResult.success("开票变更记录生成完成，共生成 " + generated + " 条", generated);
    }

    /** 删除开票变更记录（仅 admin/sysadmin 可删除，可删任意状态） */
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) { return AjaxResult.error("无操作权限"); }
        return toAjax(changeService.deleteChanges(ids));
    }

    /** 下载导入模板（历史变更铺底用） */
    @PreAuthorize("@ss.hasPermi('system:invoiceChange:import')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("开票变更导入");
        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < HEADERS.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(HEADERS[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, 4000);
        }

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("开票变更导入模板.xlsx", "UTF-8"));
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
        wb.write(response.getOutputStream());
        wb.close();
    }

    /** 导入历史变更（铺底）：校验表头 → 解析 → upsert(uk_change) */
    @PreAuthorize("@ss.hasPermi('system:invoiceChange:import')")
    @Log(title = "开票变更", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Workbook wb = WorkbookFactory.create(file.getInputStream());
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
        FormulaEvaluator formulaEvaluator = wb.getCreationHelper().createFormulaEvaluator();
        Sheet sheet = wb.getSheetAt(0);
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            wb.close();
            return AjaxResult.error("模板有误，请重新下载导入模板后重试");
        }
        Map<String, Integer> hMap = new HashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            String h = getCellStr(headerRow, i);
            if (h != null && !h.isEmpty()) hMap.put(h, i);
        }
        if (!hMap.containsKey("开票责任人") && hMap.containsKey("责任人")) {
            hMap.put("开票责任人", hMap.get("责任人"));
        }
        for (String rh : HEADERS) {
            if (!hMap.containsKey(rh)) {
                wb.close();
                return AjaxResult.error("模板有误，请重新下载导入模板后重试");
            }
        }

        List<CrmInvoiceChange> rows = new ArrayList<>();
        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;
            String customerName = getByHeaders(row, hMap, "客户名称");
            if (customerName == null || customerName.isEmpty()) continue;

            CrmInvoiceChange c = new CrmInvoiceChange();
            c.setCustomerName(customerName);
            c.setContractName(getByHeaders(row, hMap, "合同名称"));
            c.setResponsible(getByHeaders(row, hMap, "开票责任人", "责任人"));
            c.setChangeRound(getByHeaders(row, hMap, "变更笔次"));
            c.setChangeAmount(getDecimalByHeaders(row, hMap, "变更金额"));
            c.setChangeCount(getIntByHeaders(row, hMap, "变更次数"));
            c.setFirstInvoiceTime(getDateByHeaders(row, hMap, "第一次应开票时间"));
            c.setCurrentTime(getDateByHeaders(row, hMap, "当前系统时间"));
            c.setChangedTime(getDateByHeaders(row, hMap, "变更后时间"));
            c.setCumulativeChangeTime(getFormulaTextByHeaders(row, hMap, formulaEvaluator, "累计变更时间"));
            c.setChangeReason(getByHeaders(row, hMap, "变更原因"));
            c.setApprovalTime(getDateByHeaders(row, hMap, "审批时间"));
            c.setApprovalResult(getByHeaders(row, hMap, "审批结果"));
            c.setStatus(getByHeaders(row, hMap, "状态"));
            rows.add(c);
        }
        wb.close();

        int ok = changeService.importChanges(rows);
        Map<String, Object> resultData = new HashMap<>();
        resultData.put("successCount", ok);
        return AjaxResult.success("导入完成", resultData);
    }

    // ===================== Excel 辅助方法 =====================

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

    private String getFormulaTextByHeaders(Row row, Map<String, Integer> hMap,
                                           FormulaEvaluator evaluator, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                String val = CrmImportUtils.cellText(row.getCell(col), evaluator);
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
                java.util.Date d = CrmImportUtils.cellDate(row.getCell(col), h);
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
                BigDecimal d = CrmImportUtils.cellDecimal(row.getCell(col), h);
                if (d != null) return d;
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
        return null;
    }

    private String getCellStr(Row row, int col)
    {
        return row == null ? null : CrmImportUtils.cellText(row.getCell(col), null);
    }
}
