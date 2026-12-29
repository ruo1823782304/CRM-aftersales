package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmPaymentAnomaly;
import com.ruoyi.system.service.ICrmPaymentAnomalyService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;

/**
 * 回款异常Controller
 */
@RestController
@RequestMapping("/crm/paymentAnomaly")
public class CrmPaymentAnomalyController extends BaseController
{
    @Autowired
    private ICrmPaymentAnomalyService anomalyService;

    /**
     * 查询回款异常列表
     */
    @PreAuthorize("@ss.hasPermi('system:paymentAnomaly:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmPaymentAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmNamedDataExemption.applyReadScope(CrmNamedDataExemption.MODULE_PAYMENT, query);
        CrmRecordSort.startPage("paymentAnomaly");
        List<CrmPaymentAnomaly> list = anomalyService.selectAnomalyList(query);
        return getDataTable(list);
    }

    /**
     * 获取异常详情
     */
    @PreAuthorize("@ss.hasPermi('system:paymentAnomaly:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmPaymentAnomaly current = anomalyService.selectAnomalyById(id);
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return success(anomalyService.selectAnomalyById(id));
    }

    /** 保存异常类别和明细，不提交进度、不改变流程状态。 */
    @PreAuthorize("@ss.hasPermi('system:paymentAnomaly:list')")
    @PutMapping("/save")
    public AjaxResult saveDraft(@RequestBody CrmPaymentAnomaly anomaly)
    {
        return toAjax(anomalyService.saveDraft(anomaly));
    }

    /**
     * 下属提交进度（含异常类别、异常明细、目前进度）
     */
    @PreAuthorize("@ss.hasPermi('system:paymentAnomaly:progress')")
    @PutMapping("/progress")
    public AjaxResult submitProgress(@RequestBody CrmPaymentAnomaly anomaly)
    {
        CrmPaymentAnomaly current = anomalyService.selectAnomalyById(anomaly.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return toAjax(anomalyService.submitProgress(anomaly));
    }

    /**
     * 领导提交批注
     */
    @PreAuthorize("@ss.hasPermi('system:paymentAnomaly:note')")
    @PutMapping("/note")
    public AjaxResult submitNote(@RequestBody CrmPaymentAnomaly anomaly)
    {
        CrmPaymentAnomaly current = anomalyService.selectAnomalyById(anomaly.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return toAjax(anomalyService.submitNote(anomaly));
    }

    /**
     * 领导下发
     */
    @PreAuthorize("@ss.hasPermi('system:paymentAnomaly:note')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatch(@PathVariable Long id, @RequestBody CrmPaymentAnomaly anomaly)
    {
        CrmPaymentAnomaly current = anomalyService.selectAnomalyById(id);
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return toAjax(anomalyService.dispatch(id, anomaly.getLeaderNote()));
    }

    /**
     * 导出回款异常列表
     */
    @PreAuthorize("@ss.hasPermi('system:paymentAnomaly:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmPaymentAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmNamedDataExemption.applyReadScope(CrmNamedDataExemption.MODULE_PAYMENT, query);
        CrmRecordSort.startExport("paymentAnomaly");
        List<CrmPaymentAnomaly> list = anomalyService.selectAnomalyList(query);
        ExcelUtil<CrmPaymentAnomaly> util = new ExcelUtil<>(CrmPaymentAnomaly.class);
        util.exportExcel(response, list, "回款异常数据");
    }

    /**
     * 手动触发异常生成
     */
    @PreAuthorize("@ss.hasPermi('system:paymentAnomaly:list')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        anomalyService.generateAnomalies();
        return success("回款异常记录生成完成");
    }
}
