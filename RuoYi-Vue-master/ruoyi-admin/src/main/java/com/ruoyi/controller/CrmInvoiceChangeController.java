package com.ruoyi.system.controller;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmInvoiceChange;
import com.ruoyi.system.service.ICrmInvoiceChangeService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

@RestController
@RequestMapping("/crm/invoiceChange")
public class CrmInvoiceChangeController extends BaseController
{
    @Autowired
    private ICrmInvoiceChangeService changeService;

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmInvoiceChange query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        startPage();
        List<CrmInvoiceChange> list = changeService.selectChangeList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(changeService.selectChangeById(id));
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:submit')")
    @PutMapping("/submit")
    public AjaxResult submitChange(@RequestBody CrmInvoiceChange change)
    {
        return toAjax(changeService.submitChange(change));
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:approve')")
    @PutMapping("/conclude/{id}")
    public AjaxResult concludeChange(@PathVariable Long id, @RequestBody CrmInvoiceChange change)
    {
        return toAjax(changeService.approveAndConclude(id, change.getApprovalResult()));
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:approve')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatchChange(@PathVariable Long id, @RequestBody CrmInvoiceChange change)
    {
        return toAjax(changeService.approveAndDispatch(id, change.getApprovalResult()));
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmInvoiceChange query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        List<CrmInvoiceChange> list = changeService.selectChangeList(query);
        ExcelUtil<CrmInvoiceChange> util = new ExcelUtil<>(CrmInvoiceChange.class);
        util.exportExcel(response, list, "开票变更数据");
    }

    @PreAuthorize("@ss.hasPermi('system:invoiceChange:list')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        changeService.generateChanges();
        return success("开票变更记录生成完成");
    }
}
