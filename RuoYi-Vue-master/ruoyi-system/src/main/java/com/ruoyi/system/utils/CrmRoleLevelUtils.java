package com.ruoyi.system.utils;

import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.SecurityUtils;

/**
 * CRM 角色级别工具类
 * <p>
 * 根据当前登录用户的 role_key 判断角色级别，提供统一的权限判断方法。
 * 角色级别从高到低：admin/sysadmin > director > manager > team_lead > staff
 * </p>
 */
public class CrmRoleLevelUtils
{
    public static final String LEVEL_ADMIN     = "admin";
    public static final String LEVEL_SYSADMIN  = "sysadmin";
    public static final String LEVEL_DIRECTOR  = "director";
    public static final String LEVEL_MANAGER   = "manager";
    public static final String LEVEL_TEAM_LEAD = "team_lead";
    public static final String LEVEL_STAFF     = "staff";

    /**
     * 获取当前登录用户的最高角色级别
     */
    public static String getCurrentRoleLevel()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (loginUser == null)
        {
            return LEVEL_STAFF;
        }
        SysUser user = loginUser.getUser();
        if (user.isAdmin())
        {
            return LEVEL_ADMIN;
        }
        return getRoleLevel(user);
    }

    /**
     * 根据用户角色列表获取最高角色级别
     */
    public static String getRoleLevel(SysUser user)
    {
        if (user.getRoles() == null || user.getRoles().isEmpty())
        {
            return LEVEL_STAFF;
        }
        int highestPriority = 99;
        for (SysRole role : user.getRoles())
        {
            if (!"0".equals(role.getStatus()))
            {
                continue;
            }
            int p = rolePriority(role.getRoleKey());
            if (p < highestPriority)
            {
                highestPriority = p;
            }
        }
        return priorityToLevel(highestPriority);
    }

    /** 组长及以上（含 admin/sysadmin/director/manager/team_lead） */
    public static boolean isLeader()
    {
        String level = getCurrentRoleLevel();
        return !LEVEL_STAFF.equals(level);
    }

    /** 组长及以上可删除 */
    public static boolean canDelete()
    {
        return isLeader();
    }

    /** 组长及以上可批注 */
    public static boolean canNote()
    {
        return isLeader();
    }

    /** 组长及以上可办结 */
    public static boolean canConclude()
    {
        return isLeader();
    }

    /** 总监+经理+管理员可导入年度任务 */
    public static boolean canImportAnnualTask()
    {
        String level = getCurrentRoleLevel();
        return LEVEL_ADMIN.equals(level) || LEVEL_SYSADMIN.equals(level)
                || LEVEL_DIRECTOR.equals(level) || LEVEL_MANAGER.equals(level);
    }

    /** 仅管理员可进行系统设置 */
    public static boolean canSystemSettings()
    {
        String level = getCurrentRoleLevel();
        return LEVEL_ADMIN.equals(level) || LEVEL_SYSADMIN.equals(level);
    }

    private static int rolePriority(String roleKey)
    {
        if (roleKey == null) return 99;
        switch (roleKey)
        {
            case "admin":     return 0;
            case "sysadmin":  return 1;
            case "director":  return 2;
            case "manager":   return 3;
            case "team_lead": return 4;
            case "staff":     return 5;
            default:          return 99;
        }
    }

    private static String priorityToLevel(int priority)
    {
        switch (priority)
        {
            case 0:  return LEVEL_ADMIN;
            case 1:  return LEVEL_SYSADMIN;
            case 2:  return LEVEL_DIRECTOR;
            case 3:  return LEVEL_MANAGER;
            case 4:  return LEVEL_TEAM_LEAD;
            case 5:  return LEVEL_STAFF;
            default: return LEVEL_STAFF;
        }
    }
}
