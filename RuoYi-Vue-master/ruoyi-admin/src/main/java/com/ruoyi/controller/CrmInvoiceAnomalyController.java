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
import com.ruoyi.system.domain.CrmInvoiceAnomaly;
import com.ruoyi.system.service.ICrmInvoiceAnomalyService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 开票异常Controller
 */
@RestController
@RequestMapping("/crm/invoiceAnomaly")
public class CrmInvoiceAnomalyController extends BaseController
{
    @Autowired
    private ICrmInvoiceAnomalyService anomalyService;

    /**
     * 查询开票异常列表
     */
    @PreAuthorize("@ss.hasPermi('system:invoiceAnomaly:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmInvoiceAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        startPage();
        List<CrmInvoiceAnomaly> list = anomalyService.selectAnomalyList(query);
        return getDataTable(list);
    }

    /**
     * 获取异常详情
     */
    @PreAuthorize("@ss.hasPermi('system:invoiceAnomaly:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(anomalyService.selectAnomalyById(id));
    }

    /**
     * 下属提交进度（含异常类别、异常明细、目前进度）
     */
    @PreAuthorize("@ss.hasPermi('system:invoiceAnomaly:progress')")
    @PutMapping("/progress")
    public AjaxResult submitProgress(@RequestBody CrmInvoiceAnomaly anomaly)
    {
        return toAjax(anomalyService.submitProgress(anomaly));
    }

    /**
     * 领导提交批注
     */
    @PreAuthorize("@ss.hasPermi('system:invoiceAnomaly:note')")
    @PutMapping("/note")
    public AjaxResult submitNote(@RequestBody CrmInvoiceAnomaly anomaly)
    {
        return toAjax(anomalyService.submitNote(anomaly));
    }

    /**
     * 领导办结
     */
    @PreAuthorize("@ss.hasPermi('system:invoiceAnomaly:conclude')")
    @PutMapping("/conclude/{id}")
    public AjaxResult conclude(@PathVariable Long id)
    {
        return toAjax(anomalyService.conclude(id));
    }

    /**
     * 领导下发
     */
    @PreAuthorize("@ss.hasPermi('system:invoiceAnomaly:note')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatch(@PathVariable Long id, @RequestBody CrmInvoiceAnomaly anomaly)
    {
        return toAjax(anomalyService.dispatch(id, anomaly.getLeaderNote()));
    }

    /**
     * 导出开票异常列表
     */
    @PreAuthorize("@ss.hasPermi('system:invoiceAnomaly:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmInvoiceAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        List<CrmInvoiceAnomaly> list = anomalyService.selectAnomalyList(query);
        ExcelUtil<CrmInvoiceAnomaly> util = new ExcelUtil<>(CrmInvoiceAnomaly.class);
        util.exportExcel(response, list, "开票异常数据");
    }

    /**
     * 手动触发异常生成
     */
    @PreAuthorize("@ss.hasPermi('system:invoiceAnomaly:list')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        anomalyService.generateAnomalies();
        return success("开票异常记录生成完成");
    }
}
