package com.ruoyi.system.controller;

import java.io.IOException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.domain.vo.CrmDataQueryRequest;
import com.ruoyi.system.service.ICrmDataQueryService;

/**
 * CRM 数据查询 Controller。
 */
@RestController
@RequestMapping("/crm/dataQuery")
public class CrmDataQueryController extends BaseController
{
    @Autowired
    private ICrmDataQueryService dataQueryService;

    /** 查询可用 CRM 数据表及字段元数据 */
    @PreAuthorize("@ss.hasPermi('system:dataQuery:list')")
    @GetMapping("/tables")
    public AjaxResult tables()
    {
        return success(dataQueryService.listTables());
    }

    /** 分页查询所选 CRM 数据表 */
    @PreAuthorize("@ss.hasPermi('system:dataQuery:list')")
    @GetMapping("/list")
    public AjaxResult list(CrmDataQueryRequest request)
    {
        return success(dataQueryService.query(request, true));
    }

    /** 按当前筛选条件导出全部命中数据 */
    @PreAuthorize("@ss.hasPermi('system:dataQuery:export')")
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmDataQueryRequest request) throws IOException
    {
        dataQueryService.export(response, request);
    }
}
