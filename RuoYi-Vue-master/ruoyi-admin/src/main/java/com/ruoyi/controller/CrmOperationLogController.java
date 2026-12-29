package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.domain.vo.CrmOperationLogQuery;
import com.ruoyi.system.domain.vo.CrmOperationLogVo;
import com.ruoyi.system.service.ICrmOperationLogService;

/**
 * CRM 日志查询Controller
 */
@RestController
@RequestMapping("/crm/operation-log")
public class CrmOperationLogController extends BaseController
{
    @Autowired
    private ICrmOperationLogService operationLogService;

    /**
     * 查询操作日志列表
     */
    @PreAuthorize("@ss.hasAnyRoles('admin,data_entry,sysadmin')")
    @GetMapping("/list")
    public TableDataInfo list(CrmOperationLogQuery query)
    {
        CrmRecordSort.startPage("operationLog");
        List<CrmOperationLogVo> list = operationLogService.selectOperationLogList(query);
        return getDataTable(list);
    }
}
