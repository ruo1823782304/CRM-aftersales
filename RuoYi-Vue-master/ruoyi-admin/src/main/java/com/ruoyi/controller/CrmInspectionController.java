package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.CrmInspection;
import com.ruoyi.system.service.ICrmInspectionService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 走访巡检Controller
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
@RestController
@RequestMapping("/crm/inspection")
public class CrmInspectionController extends BaseController
{
    @Autowired
    private ICrmInspectionService crmInspectionService;

    /**
     * 查询走访巡检列表
     */
    @PreAuthorize("@ss.hasPermi('system:inspection:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmInspection crmInspection)
    {
        CrmDataScopeUtils.setResponsibleScope(crmInspection, true);
        startPage();
        List<CrmInspection> list = crmInspectionService.selectCrmInspectionList(crmInspection);
        return getDataTable(list);
    }

    /**
     * 导出走访巡检列表
     */
    @PreAuthorize("@ss.hasPermi('system:inspection:export')")
    @Log(title = "走访巡检", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, CrmInspection crmInspection)
    {
        CrmDataScopeUtils.setResponsibleScope(crmInspection, true);
        List<CrmInspection> list = crmInspectionService.selectCrmInspectionList(crmInspection);
        ExcelUtil<CrmInspection> util = new ExcelUtil<CrmInspection>(CrmInspection.class);
        util.exportExcel(response, list, "走访巡检数据");
    }

    /**
     * 获取走访巡检详细信息
     */
    @PreAuthorize("@ss.hasPermi('system:inspection:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        CrmInspection row = crmInspectionService.selectCrmInspectionById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        return success(row);
    }

    /**
     * 新增走访巡检
     */
    @PreAuthorize("@ss.hasPermi('system:inspection:add')")
    @Log(title = "走访巡检", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmInspection crmInspection)
    {
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(crmInspection.getResponsibleUserId(), crmInspection.getResponsible()));
        return toAjax(crmInspectionService.insertCrmInspection(crmInspection));
    }

    /**
     * 修改走访巡检
     */
    @PreAuthorize("@ss.hasPermi('system:inspection:edit')")
    @Log(title = "走访巡检", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmInspection crmInspection)
    {
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(crmInspection.getResponsibleUserId(), crmInspection.getResponsible()));
        CrmInspection current = crmInspectionService.selectCrmInspectionById(crmInspection.getId());
        if (current != null) CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(current.getResponsibleUserId(), current.getResponsible()));
        return toAjax(crmInspectionService.updateCrmInspection(crmInspection));
    }

    /**
     * 删除走访巡检
     */
    @PreAuthorize("@ss.hasPermi('system:inspection:remove')")
    @Log(title = "走访巡检", businessType = BusinessType.DELETE)
	@DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        // 数据权限：非超管只能删除自身可操作范围内（本人/本部门及以下）的记录
        java.util.Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        if (operableUserIds != null) {
            for (Long id : ids) {
                CrmInspection t = crmInspectionService.selectCrmInspectionById(id);
                if (t != null && !CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) {
                    return AjaxResult.error("无权删除他人数据");
                }
            }
        }
        return toAjax(crmInspectionService.deleteCrmInspectionByIds(ids));
    }
}
