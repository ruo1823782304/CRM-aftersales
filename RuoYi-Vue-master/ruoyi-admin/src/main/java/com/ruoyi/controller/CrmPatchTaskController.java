package com.ruoyi.system.controller;

import java.util.ArrayList;
import java.util.HashMap;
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
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.SecurityUtils;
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
    @PreAuthorize("@ss.hasPermi('system:patchTask:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmPatchTask query)
    {
        startPage();
        List<CrmPatchTask> list = patchTaskService.selectCrmPatchTaskList(query);
        return getDataTable(list);
    }

    /** 查询单个任务详情 */
    @PreAuthorize("@ss.hasPermi('system:patchTask:list')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(patchTaskService.selectCrmPatchTaskById(id));
    }

    /** 创建并下发补丁任务 */
    @PreAuthorize("@ss.hasPermi('system:patchTask:add')")
    @PostMapping
    public AjaxResult add(@RequestBody CrmPatchTask task)
    {
        int count = patchTaskService.createAndDispatch(task);
        return success("已下发，共生成 " + count + " 条代办明细");
    }

    /** 查询任务的明细列表 */
    @PreAuthorize("@ss.hasPermi('system:patchTask:list')")
    @GetMapping("/details/{taskId}")
    public TableDataInfo details(@PathVariable Long taskId)
    {
        startPage();
        List<CrmPatchTaskDetail> list = patchTaskService.selectDetailsByTaskId(taskId);
        return getDataTable(list);
    }

    /** 查询当前用户的代办明细 */
    @PreAuthorize("@ss.hasPermi('system:patchTask:list')")
    @GetMapping("/myTasks")
    public TableDataInfo myTasks(CrmPatchTaskDetail query)
    {
        Long userId = SecurityUtils.getUserId();
        SysUser user = sysUserService.selectUserById(userId);
        String nickName = user != null ? user.getNickName() : "";
        startPage();
        List<CrmPatchTaskDetail> list = patchTaskService.selectMyTaskDetails(nickName, query);
        return getDataTable(list);
    }

    /** 确认代办明细 */
    @PreAuthorize("@ss.hasPermi('system:patchTask:edit')")
    @PutMapping("/confirm")
    public AjaxResult confirm(@RequestBody Map<String, Object> params)
    {
        @SuppressWarnings("unchecked")
        List<Number> idList = (List<Number>) params.get("detailIds");
        if (idList == null || idList.isEmpty())
        {
            return error("请选择要确认的明细");
        }
        Long[] ids = idList.stream().map(Number::longValue).toArray(Long[]::new);
        int count = patchTaskService.confirmDetails(ids);
        return success("已确认 " + count + " 条记录，数据已流转到补丁信息");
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
    @PreAuthorize("@ss.hasPermi('system:patchTask:list')")
    @GetMapping("/deptUserTree")
    public AjaxResult deptUserTree()
    {
        // 获取所有正常状态的部门
        SysDept deptQuery = new SysDept();
        deptQuery.setStatus("0");
        List<SysDept> depts = sysDeptService.selectDeptList(deptQuery);

        // 构建树形数据
        List<Map<String, Object>> tree = new ArrayList<>();
        for (SysDept dept : depts)
        {
            // 查询该部门下的正常用户
            SysUser userQuery = new SysUser();
            userQuery.setDeptId(dept.getDeptId());
            userQuery.setStatus("0");
            List<SysUser> users = sysUserService.selectUserList(userQuery);

            if (users.isEmpty())
            {
                continue;
            }

            Map<String, Object> deptNode = new HashMap<>();
            deptNode.put("id", "dept_" + dept.getDeptId());
            deptNode.put("pId", dept.getParentId() != null ? "dept_" + dept.getParentId() : "0");
            deptNode.put("label", dept.getDeptName());
            deptNode.put("value", "dept_" + dept.getDeptId());
            deptNode.put("isLeaf", false);

            List<Map<String, Object>> children = new ArrayList<>();
            for (SysUser user : users)
            {
                Map<String, Object> userNode = new HashMap<>();
                userNode.put("id", user.getUserId());
                userNode.put("label", user.getNickName());
                userNode.put("value", user.getUserId());
                userNode.put("isLeaf", true);
                children.add(userNode);
            }
            deptNode.put("children", children);
            tree.add(deptNode);
        }

        return success(tree);
    }
}
