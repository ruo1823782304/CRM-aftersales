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
import com.ruoyi.system.domain.CrmProjectHandoverAnomaly;
import com.ruoyi.system.service.ICrmProjectHandoverAnomalyService;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 结项转售后异常Controller
 */
@RestController
@RequestMapping("/crm/projectHandoverAnomaly")
public class CrmProjectHandoverAnomalyController extends BaseController
{
    @Autowired
    private ICrmProjectHandoverAnomalyService anomalyService;

    /**
     * 查询结项转售后异常列表
     */
    @PreAuthorize("@ss.hasPermi('system:projectHandoverAnomaly:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmProjectHandoverAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        startPage();
        List<CrmProjectHandoverAnomaly> list = anomalyService.selectAnomalyList(query);
        return getDataTable(list);
    }

    /**
     * 获取异常详情
     */
    @PreAuthorize("@ss.hasPermi('system:projectHandoverAnomaly:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(anomalyService.selectAnomalyById(id));
    }

    /**
     * 下属提交进度
     */
    @PreAuthorize("@ss.hasPermi('system:projectHandoverAnomaly:progress')")
    @PutMapping("/progress")
    public AjaxResult submitProgress(@RequestBody CrmProjectHandoverAnomaly anomaly)
    {
        return toAjax(anomalyService.submitProgress(anomaly));
    }

    /**
     * 领导提交批注
     */
    @PreAuthorize("@ss.hasPermi('system:projectHandoverAnomaly:note')")
    @PutMapping("/note")
    public AjaxResult submitNote(@RequestBody CrmProjectHandoverAnomaly anomaly)
    {
        return toAjax(anomalyService.submitNote(anomaly));
    }

    /**
     * 领导下发（状态回到待提交，用户继续处理）
     */
    @PreAuthorize("@ss.hasPermi('system:projectHandoverAnomaly:note')")
    @PutMapping("/dispatch/{id}")
    public AjaxResult dispatch(@PathVariable Long id, @RequestBody CrmProjectHandoverAnomaly anomaly)
    {
        return toAjax(anomalyService.dispatch(id, anomaly.getLeaderNote()));
    }

    /**
     * 导出结项转售后异常列表
     */
    @PreAuthorize("@ss.hasPermi('system:projectHandoverAnomaly:list')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmProjectHandoverAnomaly query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        List<CrmProjectHandoverAnomaly> list = anomalyService.selectAnomalyList(query);
        ExcelUtil<CrmProjectHandoverAnomaly> util = new ExcelUtil<>(CrmProjectHandoverAnomaly.class);
        util.exportExcel(response, list, "结项转售后异常数据");
    }

    /**
     * 手动触发异常生成
     */
    @PreAuthorize("@ss.hasPermi('system:projectHandoverAnomaly:generate')")
    @GetMapping("/generate")
    public AjaxResult generate()
    {
        anomalyService.generateAnomalies();
        return success("异常记录生成完成");
    }
}
