package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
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
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.domain.CrmPatchTask;
import com.ruoyi.system.domain.CrmPatchTaskDetail;
import com.ruoyi.system.service.ICrmPatchTaskService;
import com.ruoyi.system.service.ISysDeptService;
import com.ruoyi.system.service.ISysUserService;

/**
 * 补丁推送任务Controller
 */
@RestController
@RequestMapping("/crm/patchTask")
public class CrmPatchTaskController extends BaseController
{
    @Autowired
    private ICrmPatchTaskService patchTaskService;

    @Autowired
    private ISysDeptService sysDeptService;

    @Autowired
    private ISysUserService sysUserService;

    /** 查询补丁任务列表 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:list,system:patch:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmPatchTask query)
    {
        CrmRecordSort.startPage("patchTask");
        List<CrmPatchTask> list = patchTaskService.selectCrmPatchTaskList(query);
        return getDataTable(list);
    }

    /** 查询单个任务详情 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:list,system:patch:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(patchTaskService.selectCrmPatchTaskById(id));
    }

    /** 创建补丁任务 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:add,system:patch:list')")
    @PostMapping
    public AjaxResult add(@RequestBody CrmPatchTask task)
    {
        int count = patchTaskService.createTask(task);
        return success("已创建，共生成 " + count + " 条未下发代办");
    }

    /** 获取有效客户档案中的任务匹配选项。 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:list,system:patch:list')")
    @GetMapping("/options")
    public AjaxResult options()
    {
        return success(patchTaskService.getOptions());
    }

    /** 查询任务的明细列表 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:list,system:patch:list')")
    @GetMapping("/details/{taskId}")
    public TableDataInfo details(@PathVariable Long taskId)
    {
        startPage();
        List<CrmPatchTaskDetail> list = patchTaskService.selectDetailsByTaskId(taskId);
        return getDataTable(list);
    }

    /** 查询当前用户的代办明细 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:list,system:patch:list')")
    @GetMapping("/myTasks")
    public TableDataInfo myTasks(CrmPatchTaskDetail query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        CrmRecordSort.startPage("patchTaskDetail");
        List<CrmPatchTaskDetail> list = patchTaskService.selectMyTaskDetails(query);
        return getDataTable(list);
    }

    /** 下发代办明细 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:edit,system:patch:list')")
    @PutMapping("/dispatch")
    public AjaxResult dispatch(@RequestBody Map<String, Object> params)
    {
        @SuppressWarnings("unchecked")
        List<Number> idList = (List<Number>) params.get("detailIds");
        if (idList == null || idList.isEmpty())
        {
            return error("请选择要下发的明细");
        }
        Long[] ids = idList.stream().map(Number::longValue).toArray(Long[]::new);
        int count = patchTaskService.dispatchDetails(ids, getAllowedServiceManagers());
        return success("已下发 " + count + " 条记录，数据已流转到补丁信息");
    }

    /** 删除选中的代办明细 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:edit,system:patch:list')")
    @DeleteMapping("/details/{ids}")
    public AjaxResult removeDetails(@PathVariable Long[] ids)
    {
        int count = patchTaskService.deleteDetails(ids, getAllowedServiceManagers());
        return success("已删除 " + count + " 条记录");
    }

    /** 废弃未下发的代办明细 */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:edit,system:patch:list')")
    @PutMapping("/discard")
    public AjaxResult discard(@RequestBody Map<String, Object> params)
    {
        @SuppressWarnings("unchecked")
        List<Number> idList = (List<Number>) params.get("detailIds");
        String reason = params.get("reason") == null ? "" : params.get("reason").toString().trim();
        if (idList == null || idList.isEmpty())
        {
            return error("请选择要废弃的明细");
        }
        if (reason.isEmpty())
        {
            return error("请输入废弃原因");
        }
        Long[] ids = idList.stream().map(Number::longValue).toArray(Long[]::new);
        int count = patchTaskService.discardDetails(ids, reason, getAllowedServiceManagers());
        return success("已废弃 " + count + " 条记录");
    }

    /** 删除补丁任务 */
    @PreAuthorize("@ss.hasPermi('system:patchTask:remove')")
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        return toAjax(patchTaskService.deleteCrmPatchTaskByIds(ids));
    }

    /** 获取部门-用户树（供推送对象选择器使用） */
    @PreAuthorize("@ss.hasAnyPermi('system:patchTask:list,system:patch:list')")
    @GetMapping("/deptUserTree")
    public AjaxResult deptUserTree()
    {
        // 1. 取所有正常状态部门
        SysDept deptQuery = new SysDept();
        deptQuery.setStatus("0");
        List<SysDept> depts = sysDeptService.selectDeptList(deptQuery);

        // 2. 一次性取所有正常用户，按 dept_id 分组（只挂直接所属，不级联子部门）
        SysUser userQuery = new SysUser();
        userQuery.setStatus("0");
        List<SysUser> allUsers = sysUserService.selectUserList(userQuery);
        Map<Long, List<SysUser>> usersByDept = new HashMap<>();
        for (SysUser u : allUsers)
        {
            if (u.getDeptId() == null) continue;
            usersByDept.computeIfAbsent(u.getDeptId(), k -> new ArrayList<>()).add(u);
        }

        // 3. 为每个部门建节点
        Map<Long, Map<String, Object>> nodeMap = new HashMap<>();
        for (SysDept dept : depts)
        {
            Map<String, Object> node = new HashMap<>();
            node.put("label", dept.getDeptName());
            node.put("value", "dept_" + dept.getDeptId());
            node.put("children", new ArrayList<Map<String, Object>>());
            nodeMap.put(dept.getDeptId(), node);
        }

        // 4. 把直接挂在该部门的用户作为子节点加入
        for (Map.Entry<Long, List<SysUser>> entry : usersByDept.entrySet())
        {
            Map<String, Object> deptNode = nodeMap.get(entry.getKey());
            if (deptNode == null) continue; // 用户所属部门不存在(脏数据)，跳过
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> children = (List<Map<String, Object>>) deptNode.get("children");
            for (SysUser u : entry.getValue())
            {
                Map<String, Object> userNode = new HashMap<>();
                userNode.put("label", u.getNickName());
                userNode.put("value", u.getUserId());
                children.add(userNode);
            }
        }

        // 5. 把子部门挂到父部门下，构建真正的层级树
        List<Map<String, Object>> tree = new ArrayList<>();
        for (SysDept dept : depts)
        {
            Map<String, Object> node = nodeMap.get(dept.getDeptId());
            Long parentId = dept.getParentId();
            if (parentId != null && nodeMap.containsKey(parentId))
            {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> parentChildren =
                        (List<Map<String, Object>>) nodeMap.get(parentId).get("children");
                parentChildren.add(node);
            }
            else
            {
                tree.add(node);
            }
        }

        // 6. 剪枝：删除整个子树都没用户的空部门
        pruneEmptyDepts(tree);
        return success(tree);
    }

    /** 递归剪枝：若部门节点 children 全为空（既无子部门也无用户），从父级中移除。 */
    @SuppressWarnings("unchecked")
    private void pruneEmptyDepts(List<Map<String, Object>> nodes)
    {
        Iterator<Map<String, Object>> it = nodes.iterator();
        while (it.hasNext())
        {
            Map<String, Object> node = it.next();
            List<Map<String, Object>> children = (List<Map<String, Object>>) node.get("children");
            if (children != null)
            {
                pruneEmptyDepts(children);
            }
            String value = String.valueOf(node.get("value"));
            if (value.startsWith("dept_") && (children == null || children.isEmpty()))
            {
                it.remove();
            }
        }
    }

    private List<String> getAllowedServiceManagers()
    {
        CrmPatchTaskDetail scopeQuery = new CrmPatchTaskDetail();
        CrmDataScopeUtils.setResponsibleScope(scopeQuery);
        Object scope = scopeQuery.getParams().get("responsibleScope");
        if (!(scope instanceof List<?>))
        {
            return null;
        }
        List<String> managers = new ArrayList<>();
        for (Object item : (List<?>) scope)
        {
            if (item != null)
            {
                managers.add(item.toString());
            }
        }
        return managers;
    }
}
