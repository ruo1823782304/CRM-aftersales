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
import com.ruoyi.system.domain.CrmContractAnomaly;
import com.ruoyi.system.service.ICrmContractAnomalyService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 新签异常Controller
 */
@RestController
@RequestMapping("/crm/contractAnomaly")
public class CrmContractAnomalyController extends BaseController
{
    @Autowired
    private ICrmContractAnomalyService anomalyService;

    /**
     * 查询新签异常列表
     */
    @PreAuthorize("@ss.hasPermi('system:contractAnomaly:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmContractAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startPage("contractAnomaly");
        List<CrmContractAnomaly> list = anomalyService.selectAnomalyList(query);
        return getDataTable(list);
    }

    /**
     * 获取异常详情
     */
    @PreAuthorize("@ss.hasPermi('system:contractAnomaly:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmContractAnomaly current = anomalyService.selectAnomalyById(id);
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return success(anomalyService.selectAnomalyById(id));
    }

    /**
     * 下属提交进度（含异常类别、异常明细、目前进度）
     */
    @PreAuthorize("@ss.hasPermi('system:contractAnomaly:progress')")
    @PutMapping("/progress")
    public AjaxResult submitProgress(@RequestBody CrmContractAnomaly anomaly)
    {
        CrmContractAnomaly current = anomalyService.selectAnomalyById(anomaly.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return toAjax(anomalyService.submitProgress(anomaly));
    }

    /**
     * 领导提交批注
     */
    @PreAuthorize("@ss.hasPermi('system:contractAnomaly:note')")
    @PutMapping("/note")
    public AjaxResult submitNote(@RequestBody CrmContractAnomaly anomaly)
    {
        CrmContractAnomaly current = anomalyService.selectAnomalyById(anomaly.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return toAjax(anomalyService.submitNote(anomaly));
    }

    /**
     * 领导下发（状态回到待提交，用户继续处理）
     */
    @PreAuthorize("@ss.hasPermi('system:contractAnomaly:note')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatch(@PathVariable Long id, @RequestBody CrmContractAnomaly anomaly)
    {
        CrmContractAnomaly current = anomalyService.selectAnomalyById(id);
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return toAjax(anomalyService.dispatch(id, anomaly.getLeaderNote()));
    }

    /**
     * 领导确认特殊异常（C-2 选项 b）：合同「特殊异常确认」置已确认，当前异常收口为已办结
     */
    @PreAuthorize("@ss.hasPermi('system:contractAnomaly:note')")
    @PutMapping("/confirmSpecial/{id}")
    public AjaxResult confirmSpecial(@PathVariable Long id)
    {
        CrmContractAnomaly current = anomalyService.selectAnomalyById(id);
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(null, current.getResponsible()));
        return toAjax(anomalyService.confirmSpecial(id));
    }

    /**
     * 导出新签异常列表
     */
    @PreAuthorize("@ss.hasPermi('system:contractAnomaly:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmContractAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startExport("contractAnomaly");
        List<CrmContractAnomaly> list = anomalyService.selectAnomalyList(query);
        ExcelUtil<CrmContractAnomaly> util = new ExcelUtil<>(CrmContractAnomaly.class);
        util.exportExcel(response, list, "新签异常数据");
    }

    /**
     * 手动触发异常生成（供测试用）
     */
    @PreAuthorize("@ss.hasPermi('system:contractAnomaly:list')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        anomalyService.generateAnomalies();
        return success("异常记录生成完成");
    }
}
