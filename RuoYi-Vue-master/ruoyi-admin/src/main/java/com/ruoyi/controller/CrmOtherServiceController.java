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
import com.ruoyi.system.domain.CrmOtherService;
import com.ruoyi.system.service.ICrmOtherServiceService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 其他服务Controller
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
@RestController
@RequestMapping("/crm/otherservice")
public class CrmOtherServiceController extends BaseController
{
    @Autowired
    private ICrmOtherServiceService crmOtherServiceService;

    /**
     * 查询其他服务列表
     */
    @PreAuthorize("@ss.hasPermi('system:service:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmOtherService crmOtherService)
    {
        CrmDataScopeUtils.setResponsibleScope(crmOtherService, true);
        startPage();
        List<CrmOtherService> list = crmOtherServiceService.selectCrmOtherServiceList(crmOtherService);
        return getDataTable(list);
    }

    /**
     * 导出其他服务列表
     */
    @PreAuthorize("@ss.hasPermi('system:service:export')")
    @Log(title = "其他服务", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, CrmOtherService crmOtherService)
    {
        CrmDataScopeUtils.setResponsibleScope(crmOtherService, true);
        List<CrmOtherService> list = crmOtherServiceService.selectCrmOtherServiceList(crmOtherService);
        ExcelUtil<CrmOtherService> util = new ExcelUtil<CrmOtherService>(CrmOtherService.class);
        util.exportExcel(response, list, "其他服务数据");
    }

    /**
     * 获取其他服务详细信息
     */
    @PreAuthorize("@ss.hasPermi('system:service:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        CrmOtherService row = crmOtherServiceService.selectCrmOtherServiceById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getResponsible()));
        return success(row);
    }

    /**
     * 新增其他服务
     */
    @PreAuthorize("@ss.hasPermi('system:service:add')")
    @Log(title = "其他服务", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmOtherService crmOtherService)
    {
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(crmOtherService.getResponsibleUserId(), crmOtherService.getResponsible()));
        return toAjax(crmOtherServiceService.insertCrmOtherService(crmOtherService));
    }

    /**
     * 修改其他服务
     */
    @PreAuthorize("@ss.hasPermi('system:service:edit')")
    @Log(title = "其他服务", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmOtherService crmOtherService)
    {
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(crmOtherService.getResponsibleUserId(), crmOtherService.getResponsible()));
        CrmOtherService current = crmOtherServiceService.selectCrmOtherServiceById(crmOtherService.getId());
        if (current != null) CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(current.getResponsibleUserId(), current.getResponsible()));
        return toAjax(crmOtherServiceService.updateCrmOtherService(crmOtherService));
    }

    /**
     * 删除其他服务
     */
    @PreAuthorize("@ss.hasPermi('system:service:remove')")
    @Log(title = "其他服务", businessType = BusinessType.DELETE)
	@DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        // 数据权限：非超管只能删除自身可操作范围内（本人/本部门及以下）的记录
        java.util.Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        if (operableUserIds != null) {
            for (Long id : ids) {
                CrmOtherService t = crmOtherServiceService.selectCrmOtherServiceById(id);
                if (t != null && !CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId())) {
                    return AjaxResult.error("无权删除他人数据");
                }
            }
        }
        return toAjax(crmOtherServiceService.deleteCrmOtherServiceByIds(ids));
    }
}
