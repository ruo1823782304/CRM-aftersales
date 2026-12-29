package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmBusinessPromotionTask;
import com.ruoyi.system.domain.CrmBusinessPromotionTaskDetail;
import com.ruoyi.system.service.ICrmBusinessPromotionTaskService;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

@RestController
@RequestMapping("/crm/businessPromotionTask")
public class CrmBusinessPromotionTaskController extends BaseController
{
    @Autowired private ICrmBusinessPromotionTaskService service;

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmBusinessPromotionTask query)
    {
        ensureLeader();
        CrmRecordSort.startPage("promotionTask");
        return getDataTable(service.selectList(query));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) { ensureLeader(); return success(service.selectById(id)); }

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:add')")
    @PostMapping
    public AjaxResult add(@RequestBody CrmBusinessPromotionTask task)
    {
        ensureLeader();
        int count = service.createTask(task);
        return success("已创建，共生成 " + count + " 条未下发待办");
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:list')")
    @GetMapping("/options")
    public AjaxResult options() { ensureLeader(); return success(service.getOptions()); }

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:list')")
    @GetMapping("/details/{taskId}")
    public TableDataInfo details(@PathVariable Long taskId)
    {
        ensureLeader();
        startPage();
        return getDataTable(service.selectDetails(taskId));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:list')")
    @GetMapping("/myTasks")
    public TableDataInfo myTasks(CrmBusinessPromotionTaskDetail query)
    {
        ensureLeader();
        com.ruoyi.system.utils.CrmDataScopeUtils.setResponsibleScope(query);
        CrmRecordSort.startPage("promotionTaskDetail");
        return getDataTable(service.selectMyTasks(query));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:edit')")
    @PutMapping("/dispatch")
    public AjaxResult dispatch(@RequestBody Map<String, Object> params)
    {
        ensureLeader();
        Long[] ids = ids(params);
        int count = service.dispatch(ids);
        return success("已下发 " + count + " 条记录，数据已同步到商务推广");
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:remove')")
    @DeleteMapping("/details/{ids}")
    public AjaxResult deleteDetails(@PathVariable Long[] ids)
    {
        ensureLeader();
        return success("已删除 " + service.deleteDetails(ids) + " 条待办");
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotionTask:edit')")
    @PutMapping("/discard")
    public AjaxResult discard(@RequestBody Map<String, Object> params)
    {
        ensureLeader();
        String reason = params.get("reason") == null ? null : params.get("reason").toString();
        int count = service.discard(ids(params), reason);
        return success("已废弃 " + count + " 条待办");
    }

    @SuppressWarnings("unchecked")
    private Long[] ids(Map<String, Object> params)
    {
        List<Number> values = (List<Number>) params.get("detailIds");
        if (values == null || values.isEmpty()) throw new ServiceException("请选择待办数据");
        return values.stream().map(Number::longValue).toArray(Long[]::new);
    }

    private void ensureLeader()
    {
        if (!CrmRoleLevelUtils.isLeader()) throw new ServiceException("仅组长及以上或部门管理员可以操作商务推广任务下发");
    }
}
