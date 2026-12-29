package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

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
import com.ruoyi.system.domain.CrmPatchAnomaly;
import com.ruoyi.system.service.ICrmPatchAnomalyService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 补丁异常Controller
 */
@RestController
@RequestMapping("/crm/patchAnomaly")
public class CrmPatchAnomalyController extends BaseController
{
    @Autowired
    private ICrmPatchAnomalyService anomalyService;

    /** 查询补丁异常列表 */
    @PreAuthorize("@ss.hasPermi('system:patchAnomaly:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmPatchAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startPage("patchAnomaly");
        List<CrmPatchAnomaly> list = anomalyService.selectAnomalyList(query);
        return getDataTable(list);
    }

    /** 获取异常详情 */
    @PreAuthorize("@ss.hasPermi('system:patchAnomaly:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmPatchAnomaly current = anomalyService.selectAnomalyById(id);
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(null, current.getServiceManager()));
        return success(anomalyService.selectAnomalyById(id));
    }

    /** 下属提交进度（含异常类别、异常明细、目前进度） */
    @PreAuthorize("@ss.hasPermi('system:patchAnomaly:progress')")
    @PutMapping("/progress")
    public AjaxResult submitProgress(@RequestBody CrmPatchAnomaly anomaly)
    {
        CrmPatchAnomaly current = anomalyService.selectAnomalyById(anomaly.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, current.getServiceManager()));
        return toAjax(anomalyService.submitProgress(anomaly));
    }

    /** 领导提交批注 */
    @PreAuthorize("@ss.hasPermi('system:patchAnomaly:note')")
    @PutMapping("/note")
    public AjaxResult submitNote(@RequestBody CrmPatchAnomaly anomaly)
    {
        CrmPatchAnomaly current = anomalyService.selectAnomalyById(anomaly.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(null, current.getServiceManager()));
        return toAjax(anomalyService.submitNote(anomaly));
    }

    /** 领导下发 */
    @PreAuthorize("@ss.hasPermi('system:patchAnomaly:note')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatch(@PathVariable Long id, @RequestBody CrmPatchAnomaly anomaly)
    {
        CrmPatchAnomaly current = anomalyService.selectAnomalyById(id);
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(null, current.getServiceManager()));
        return toAjax(anomalyService.dispatch(id, anomaly.getLeaderNote()));
    }

    /** 导出补丁异常列表 */
    @PreAuthorize("@ss.hasPermi('system:patchAnomaly:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmPatchAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startExport("patchAnomaly");
        List<CrmPatchAnomaly> list = anomalyService.selectAnomalyList(query);
        ExcelUtil<CrmPatchAnomaly> util = new ExcelUtil<>(CrmPatchAnomaly.class);
        util.exportExcel(response, list, "补丁异常数据");
    }

    /** 手动触发异常生成 */
    @PreAuthorize("@ss.hasPermi('system:patchAnomaly:list')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        anomalyService.generateAnomalies();
        return success("异常记录生成完成");
    }
}
