package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.domain.vo.CrmTodoVo;
import com.ruoyi.system.domain.vo.CrmTodoQuery;
import com.ruoyi.system.service.ICrmTodoService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.common.utils.SecurityUtils;

/**
 * 我的待办Controller
 */
@RestController
@RequestMapping("/crm/todo")
@PreAuthorize("@ss.hasAnyRoles('admin,data_entry')")
public class CrmTodoController extends BaseController
{
    @Autowired
    private ICrmTodoService todoService;

    /**
     * 查询待办列表
     */
    @GetMapping("/list")
    public TableDataInfo list(CrmTodoQuery query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        query.setCurrentUserId(SecurityUtils.getUserId());
        try { query.setCurrentNickName(SecurityUtils.getLoginUser().getUser().getNickName()); } catch (Exception ignored) {}
        CrmRecordSort.startPage("todo");
        List<CrmTodoVo> list = todoService.selectTodoList(query);
        return getDataTable(list);
    }
}
