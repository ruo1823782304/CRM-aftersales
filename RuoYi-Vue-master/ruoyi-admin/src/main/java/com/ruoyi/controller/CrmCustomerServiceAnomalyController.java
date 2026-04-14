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
import com.ruoyi.system.domain.CrmCustomerServiceAnomaly;
import com.ruoyi.system.service.ICrmCustomerServiceAnomalyService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 客户服务异常Controller
 */
@RestController
@RequestMapping("/crm/customerServiceAnomaly")
public class CrmCustomerServiceAnomalyController extends BaseController
{
    @Autowired
    private ICrmCustomerServiceAnomalyService anomalyService;

    @PreAuthorize("@ss.hasPermi('system:customerServiceAnomaly:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmCustomerServiceAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        startPage();
        List<CrmCustomerServiceAnomaly> list = anomalyService.selectAnomalyList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceAnomaly:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(anomalyService.selectAnomalyById(id));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceAnomaly:progress')")
    @PutMapping("/progress")
    public AjaxResult submitProgress(@RequestBody CrmCustomerServiceAnomaly anomaly)
    {
        return toAjax(anomalyService.submitProgress(anomaly));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceAnomaly:note')")
    @PutMapping("/note")
    public AjaxResult submitNote(@RequestBody CrmCustomerServiceAnomaly anomaly)
    {
        return toAjax(anomalyService.submitNote(anomaly));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceAnomaly:conclude')")
    @PutMapping("/conclude/{id}")
    public AjaxResult conclude(@PathVariable Long id)
    {
        return toAjax(anomalyService.conclude(id));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceAnomaly:note')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatch(@PathVariable Long id, @RequestBody CrmCustomerServiceAnomaly anomaly)
    {
        return toAjax(anomalyService.dispatch(id, anomaly.getLeaderNote()));
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceAnomaly:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmCustomerServiceAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        List<CrmCustomerServiceAnomaly> list = anomalyService.selectAnomalyList(query);
        ExcelUtil<CrmCustomerServiceAnomaly> util = new ExcelUtil<>(CrmCustomerServiceAnomaly.class);
        util.exportExcel(response, list, "客户服务异常数据");
    }

    @PreAuthorize("@ss.hasPermi('system:customerServiceAnomaly:list')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        anomalyService.generateAnomalies();
        return success("客户服务异常记录生成完成");
    }
}
