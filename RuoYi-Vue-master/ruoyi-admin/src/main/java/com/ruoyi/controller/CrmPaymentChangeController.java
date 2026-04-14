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
import com.ruoyi.system.domain.CrmPaymentChange;
import com.ruoyi.system.service.ICrmPaymentChangeService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

@RestController
@RequestMapping("/crm/paymentChange")
public class CrmPaymentChangeController extends BaseController
{
    @Autowired
    private ICrmPaymentChangeService changeService;

    @PreAuthorize("@ss.hasPermi('system:paymentChange:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmPaymentChange query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        startPage();
        List<CrmPaymentChange> list = changeService.selectChangeList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:paymentChange:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(changeService.selectChangeById(id));
    }

    @PreAuthorize("@ss.hasPermi('system:paymentChange:submit')")
    @PutMapping("/submit")
    public AjaxResult submitChange(@RequestBody CrmPaymentChange change)
    {
        return toAjax(changeService.submitChange(change));
    }

    @PreAuthorize("@ss.hasPermi('system:paymentChange:approve')")
    @PutMapping("/conclude/{id}")
    public AjaxResult concludeChange(@PathVariable Long id, @RequestBody CrmPaymentChange change)
    {
        return toAjax(changeService.approveAndConclude(id, change.getApprovalResult()));
    }

    @PreAuthorize("@ss.hasPermi('system:paymentChange:approve')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatchChange(@PathVariable Long id, @RequestBody CrmPaymentChange change)
    {
        return toAjax(changeService.approveAndDispatch(id, change.getApprovalResult()));
    }

    @PreAuthorize("@ss.hasPermi('system:paymentChange:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmPaymentChange query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        List<CrmPaymentChange> list = changeService.selectChangeList(query);
        ExcelUtil<CrmPaymentChange> util = new ExcelUtil<>(CrmPaymentChange.class);
        util.exportExcel(response, list, "回款变更数据");
    }

    @PreAuthorize("@ss.hasPermi('system:paymentChange:list')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        changeService.generateChanges();
        return success("回款变更记录生成完成");
    }
}
