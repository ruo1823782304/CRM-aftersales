package com.ruoyi.system.controller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.framework.web.service.SysPermissionService;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils;
import com.ruoyi.system.utils.CrmBusinessPromotionPermissionUtils;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/**
 * CRM 数据范围元数据接口
 * <p>
 * 返回当前用户的角色级别、权限标识、可选数据范围下拉选项，
 * 供前端统一使用。
 * </p>
 */
@RestController
@RequestMapping("/crm/scope")
public class CrmScopeController
{
    @Autowired
    private SysDeptMapper deptMapper;
    @Autowired
    private SysUserMapper userMapper;
    @Autowired
    private SysPermissionService permissions;

    /**
     * 获取当前用户的可见客户经理列表 [{userId, nickName}]
     */
    @GetMapping("/managers")
    public AjaxResult managers(@RequestParam(required = false) String module)
    {
        if (CrmNamedDataExemption.MODULE_BUSINESS_LEAD.equals(module))
        {
            return AjaxResult.success(CrmDataScopeUtils.filterManagerOptions(CrmBusinessLeadPermissionUtils.resolveVisibleOwners()));
        }
        if (CrmBusinessPromotionPermissionUtils.MODULE.equals(module))
        {
            return AjaxResult.success(CrmDataScopeUtils.filterManagerOptions(CrmBusinessPromotionPermissionUtils.resolveVisibleManagers()));
        }
        if ("bid_info".equals(module))
        {
            Set<Long> ids = CrmDataScopeUtils.getBidInfoTeamLeadUserIds();
            if (ids != null) return AjaxResult.success(ids.isEmpty() ? java.util.Collections.emptyList()
                : userMapper.selectManagerFilterOptions(new ArrayList<>(ids)));
        }
        return AjaxResult.success(CrmDataScopeUtils.filterManagerOptions(CrmNamedDataExemption.extendManagerOptions(
                module, CrmDataScopeUtils.resolveVisibleManagers())));
    }

    /** 手工新增责任人选项；不改变列表筛选、编辑或导入的数据范围。 */
    @GetMapping("/createOwners")
    public AjaxResult createOwners(@RequestParam(required = false) String module)
    {
        Set<Long> writable = CrmNamedDataExemption.extendCurrentUserIds(module, CrmDataScopeUtils.getRoleTierWritableUserIds());
        return AjaxResult.success(writable == null ? userMapper.selectAllRetainedUserBriefs()
                : writable.isEmpty() ? List.of() : userMapper.selectUserBriefsByUserIds(new ArrayList<>(writable)));
    }

    /**
     * 获取当前用户的角色级别与可选数据范围
     */
    @GetMapping("/info")
    public AjaxResult info()
    {
        SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (user == null)
        {
            return AjaxResult.success(new HashMap<>());
        }
        String roleLevel = CrmRoleLevelUtils.getCurrentRoleLevel();

        Map<String, Object> data = new HashMap<>();
        data.put("roleLevel", roleLevel);
        data.put("canTableSettings", "admin".equals(user.getUserName()) || CrmRoleLevelUtils.isDataEntry(user));
        data.put("canImportCompleted", CrmRoleLevelUtils.canImportCompleted());
        data.put("namedPersonnelScope", CrmNamedDataExemption.usesNamedScope(user));
        data.put("isLeader", CrmRoleLevelUtils.isLeader());
        data.put("canDelete", CrmRoleLevelUtils.canDelete());
        data.put("canNote", CrmRoleLevelUtils.canNote());
        data.put("canConclude", CrmRoleLevelUtils.canConclude());
        data.put("canImportAnnualTask", CrmRoleLevelUtils.canImportAnnualTask());
        data.put("canSystemSettings", CrmRoleLevelUtils.canSystemSettings());
        data.put("canViewUserSettings", CrmRoleLevelUtils.canViewUserSettings());
        data.put("canViewUserRoleSettings", CrmRoleLevelUtils.canViewUserRoleSettings());
        data.put("canProjectForecast", true);
        boolean aiAgentAdmin = user.isAdmin() || CrmRoleLevelUtils.isDataEntry(user);
        data.put("canDepartmentReport", CrmRoleLevelUtils.isLeader() && (SecurityUtils.hasPermi("system:departmentReport:view")
            || SecurityUtils.hasPermi("system:departmentReport:export") || SecurityUtils.hasPermi("system:departmentReport:archive")));
        data.put("canAiAgent", CrmRoleLevelUtils.isLeader() && (aiAgentAdmin || permissions.getMenuPermission(user).contains("crm:agent:use")));
        data.put("canAiAgentManage", aiAgentAdmin);
        data.put("canAiAgentSchedule", aiAgentAdmin);
        data.put("deptId", user.getDeptId());
        data.put("currentUserId", user.getUserId());

        // 写入范围（前端按行隐藏编辑/导入按钮用）：writableAll=true 表示不受限（admin/sysadmin）
        java.util.Set<Long> writable = CrmDataScopeUtils.getRoleTierWritableUserIds();
        data.put("writableAll", writable == null);
        data.put("writableUserIds", writable == null ? new ArrayList<Long>() : new ArrayList<>(writable));
        data.put("moduleWritableUserIds", CrmNamedDataExemption.currentModuleWritableUserIds());
        data.put("delegatedOwnerNames", CrmNamedDataExemption.currentDelegatedSubmitUsers("contract")
                .stream().map(SysUser::getNickName).collect(java.util.stream.Collectors.toList()));

        // 构建 scopeOptions
        List<Map<String, String>> scopeOptions = buildScopeOptions(roleLevel, user);
        data.put("scopeOptions", scopeOptions);
        data.put("defaultScope", getDefaultScope(roleLevel));

        return AjaxResult.success(data);
    }

    private List<Map<String, String>> buildScopeOptions(String roleLevel, SysUser user)
    {
        List<Map<String, String>> options = new ArrayList<>();

        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(roleLevel))
        {
            // 下属只能看自己，不显示下拉
            options.add(option("self", "仅本人"));
            return options;
        }

        // 组长及以上都有"全部"和"仅本人"
        options.add(option("all", "全部"));

        Long deptId = user.getDeptId();
        if (deptId == null)
        {
            options.add(option("self", "仅本人"));
            return options;
        }

        SysDept currentDept = deptMapper.selectDeptById(deptId);
        if (currentDept == null)
        {
            options.add(option("self", "仅本人"));
            return options;
        }

        // 根据角色级别构建层级选项
        switch (roleLevel)
        {
            case CrmRoleLevelUtils.LEVEL_ADMIN:
            case CrmRoleLevelUtils.LEVEL_SYSADMIN:
            case CrmRoleLevelUtils.LEVEL_DIRECTOR:
                // 总监/管理员：可看到二级部门、三级部门
                addChildDeptOptions(options, deptId);
                break;
            case CrmRoleLevelUtils.LEVEL_MANAGER:
            case CrmRoleLevelUtils.LEVEL_DATA_ENTRY:
                // 经理：可看到三级部门（本部门下的组）
                addChildDeptOptions(options, deptId);
                break;
            case CrmRoleLevelUtils.LEVEL_TEAM_LEAD:
                // 组长：只有全部（本组）和仅本人
                break;
            default:
                break;
        }

        options.add(option("self", "仅本人"));
        return options;
    }

    /**
     * 递归添加子部门选项
     */
    private void addChildDeptOptions(List<Map<String, String>> options, Long parentDeptId)
    {
        List<SysDept> children = deptMapper.selectChildrenDeptById(parentDeptId);
        if (children == null || children.isEmpty())
        {
            return;
        }
        for (SysDept child : children)
        {
            if (child.getDeptId().equals(parentDeptId))
            {
                continue; // 跳过自身
            }
            if ("0".equals(child.getStatus()))
            {
                options.add(option("dept:" + child.getDeptId(), child.getDeptName()));
            }
        }
    }

    private String getDefaultScope(String roleLevel)
    {
        // 管理员默认不限制责任人，其他角色默认本人。
        return Set.of(CrmRoleLevelUtils.LEVEL_ADMIN, CrmRoleLevelUtils.LEVEL_SYSADMIN, CrmRoleLevelUtils.LEVEL_DATA_ENTRY).contains(roleLevel) ? "all" : "self";
    }

    private Map<String, String> option(String value, String label)
    {
        Map<String, String> opt = new HashMap<>();
        opt.put("value", value);
        opt.put("label", label);
        return opt;
    }
}
