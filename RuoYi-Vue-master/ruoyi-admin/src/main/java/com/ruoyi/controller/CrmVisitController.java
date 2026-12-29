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
import com.ruoyi.system.domain.CrmVisit;
import com.ruoyi.system.service.ICrmVisitService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 回访管理Controller
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
@RestController
@RequestMapping("/crm/visit")
public class CrmVisitController extends BaseController
{
    @Autowired
    private ICrmVisitService crmVisitService;

    /**
     * 查询回访管理列表
     */
    @PreAuthorize("@ss.hasPermi('system:visit:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmVisit crmVisit)
    {
        CrmDataScopeUtils.setResponsibleScope(crmVisit, true);
        startPage();
        List<CrmVisit> list = crmVisitService.selectCrmVisitList(crmVisit);
        return getDataTable(list);
    }

    /**
     * 导出回访管理列表
     */
    @PreAuthorize("@ss.hasPermi('system:visit:export')")
    @Log(title = "回访管理", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, CrmVisit crmVisit)
    {
        CrmDataScopeUtils.setResponsibleScope(crmVisit, true);
        List<CrmVisit> list = crmVisitService.selectCrmVisitList(crmVisit);
        ExcelUtil<CrmVisit> util = new ExcelUtil<CrmVisit>(CrmVisit.class);
        util.exportExcel(response, list, "回访管理数据");
    }

    /**
     * 获取回访管理详细信息
     */
    @PreAuthorize("@ss.hasPermi('system:visit:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        CrmVisit row = crmVisitService.selectCrmVisitById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        return success(row);
    }

    /**
     * 新增回访管理
     */
    @PreAuthorize("@ss.hasPermi('system:visit:add')")
    @Log(title = "回访管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmVisit crmVisit)
    {
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(crmVisit.getResponsibleUserId(), crmVisit.getResponsible()));
        return toAjax(crmVisitService.insertCrmVisit(crmVisit));
    }

    /**
     * 修改回访管理
     */
    @PreAuthorize("@ss.hasPermi('system:visit:edit')")
    @Log(title = "回访管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmVisit crmVisit)
    {
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(crmVisit.getResponsibleUserId(), crmVisit.getResponsible()));
        CrmVisit current = crmVisitService.selectCrmVisitById(crmVisit.getId());
        if (current != null) CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(current.getResponsibleUserId(), current.getResponsible()));
        return toAjax(crmVisitService.updateCrmVisit(crmVisit));
    }

    /**
     * 删除回访管理
     */
    @PreAuthorize("@ss.hasPermi('system:visit:remove')")
    @Log(title = "回访管理", businessType = BusinessType.DELETE)
	@DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        // 数据权限：非超管只能删除自身可操作范围内（本人/本部门及以下）的记录
        java.util.Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        if (operableUserIds != null) {
            for (Long id : ids) {
                CrmVisit t = crmVisitService.selectCrmVisitById(id);
                if (t != null && !CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) {
                    return AjaxResult.error("无权删除他人数据");
                }
            }
        }
        return toAjax(crmVisitService.deleteCrmVisitByIds(ids));
    }
}
