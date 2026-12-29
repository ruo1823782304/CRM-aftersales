package com.ruoyi.system.controller;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmSigningChange;
import com.ruoyi.system.service.ICrmSigningChangeService;
import com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils;
import com.ruoyi.system.utils.CrmRecordSort;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

@RestController
@RequestMapping("/crm/signingChange")
public class CrmSigningChangeController extends BaseController
{
    @Autowired private ICrmSigningChangeService changeService;
    private static final String[] HEADERS = {"客户经理", "客户名称", "线索名称", "线索编号", "变更类型", "变更金额（万元）", "变更次数",
        "首次截止时间", "当前截止时间", "变更后时间", "累计变更时间", "变更原因", "审批时间", "审批结果", "状态",
        "审批人", "审批方式", "审批操作人", "审批结论"};

    @GetMapping("/list") @PreAuthorize("@ss.hasPermi('system:signingChange:list')")
    public TableDataInfo list(CrmSigningChange query)
    {
        applyDefaultScope(query);
        CrmBusinessLeadPermissionUtils.applyReadScope(query);
        CrmRecordSort.startPage("signingChange");
        return getDataTable(changeService.selectChangeList(query));
    }

    @GetMapping("/{id}") @PreAuthorize("@ss.hasPermi('system:signingChange:list')")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmSigningChange query = new CrmSigningChange(); query.setId(id);
        CrmBusinessLeadPermissionUtils.applyReadScope(query);
        return success(changeService.selectChangeList(query).stream().findFirst().orElse(null));
    }

    @PutMapping("/save") @PreAuthorize("@ss.hasPermi('system:signingChange:list')")
    public AjaxResult save(@RequestBody CrmSigningChange change) { return toAjax(changeService.saveDraft(change)); }

    @PutMapping("/submit") @PreAuthorize("@ss.hasPermi('system:signingChange:submit')")
    public AjaxResult submit(@RequestBody CrmSigningChange change) { return toAjax(changeService.submitChange(change)); }

    @PutMapping("/dispatch/{id}") @PreAuthorize("@ss.hasPermi('system:signingChange:approve')")
    public AjaxResult dispatch(@PathVariable Long id, @RequestBody CrmSigningChange change)
    {
        return toAjax(changeService.approveAndDispatch(id, change.getApprovalConclusion(), change.getApprovalResult()));
    }

    @GetMapping("/export") @PreAuthorize("@ss.hasPermi('system:signingChange:list')")
    public void export(HttpServletResponse response, CrmSigningChange query, @RequestParam(required = false) String ids)
    {
        applyDefaultScope(query);
        CrmBusinessLeadPermissionUtils.applyReadScope(query);
        if (ids != null && !ids.isBlank()) query.getParams().put("selectedIds", Arrays.stream(ids.split(",")).map(String::trim).map(Long::valueOf).toList());
        CrmRecordSort.startExport("signingChange");
        new ExcelUtil<>(CrmSigningChange.class).exportExcel(response, changeService.selectChangeList(query), "线索变更数据");
    }

    /** 与回款变更一致：经理/组长默认本部门；组长只显示本人待提交草稿。 */
    private void applyDefaultScope(CrmSigningChange query)
    {
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        var user = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (user == null) return;
        if (CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level)) query.getParams().put("draftOwnerUserId", user.getUserId());
        Object requested = query.getParams().get("dataScope");
        if (requested != null && !requested.toString().isBlank()) return;
        if (query.getResponsible() != null && !query.getResponsible().isBlank()) return;
        if ((CrmRoleLevelUtils.LEVEL_MANAGER.equals(level) || CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level)) && user.getDeptId() != null)
            query.getParams().put("dataScope", "dept:" + user.getDeptId());
    }

    @GetMapping("/generate") @PreAuthorize("@ss.hasPermi('system:signingChange:list')")
    public AjaxResult generate()
    {
        int count = changeService.generateChanges();
        return AjaxResult.success("线索变更记录生成完成，共生成 " + count + " 条", count);
    }

    @DeleteMapping("/{ids}") @PreAuthorize("@ss.hasPermi('system:signingChange:list')")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) return AjaxResult.error("仅管理员可删除线索变更");
        return toAjax(changeService.deleteChanges(ids));
    }

    @GetMapping("/importTemplate") @PreAuthorize("@ss.hasPermi('system:signingChange:import')")
    public void template(HttpServletResponse response)
    {
        new ExcelUtil<>(CrmSigningChange.class).importTemplateExcel(response, "线索变更导入模板");
    }

    @PostMapping("/importData") @PreAuthorize("@ss.hasPermi('system:signingChange:import')")
    @Log(title = "线索变更", businessType = BusinessType.IMPORT)
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        if (!CrmRoleLevelUtils.canSystemSettings()) return AjaxResult.error("仅管理员可导入历史线索变更");
        java.io.ByteArrayOutputStream normalized = new java.io.ByteArrayOutputStream();
        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(workbook);
            Row row = workbook.getNumberOfSheets() == 0 ? null : workbook.getSheetAt(0).getRow(0);
            if (row == null) return AjaxResult.error("模板有误，请重新下载导入模板后重试");
            Set<String> actual = new HashSet<>(); DataFormatter formatter = new DataFormatter();
            row.forEach(cell -> actual.add(formatter.formatCellValue(cell).trim()));
            if (!actual.containsAll(Arrays.asList(HEADERS))) return AjaxResult.error("模板有误，请重新下载导入模板后重试");
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            for (Cell header : row) {
                if (!"累计变更时间".equals(formatter.formatCellValue(header).trim())) continue;
                for (Row data : workbook.getSheetAt(0)) {
                    if (data.getRowNum() == 0) continue;
                    Cell cell = data.getCell(header.getColumnIndex());
                    if (cell != null && cell.getCellType() == CellType.FORMULA) {
                        String value = CrmImportUtils.cellText(cell, evaluator);
                        cell.setCellFormula(null); cell.setCellValue(value);
                    }
                }
            }
            workbook.write(normalized);
        }
        List<CrmSigningChange> rows = new ExcelUtil<>(CrmSigningChange.class).importExcel(new java.io.ByteArrayInputStream(normalized.toByteArray()));
        return success(java.util.Map.of("successCount", changeService.importChanges(rows)));
    }
}
