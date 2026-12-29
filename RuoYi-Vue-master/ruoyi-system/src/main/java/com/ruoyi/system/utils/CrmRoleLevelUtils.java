package com.ruoyi.system.utils;

import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysUserMapper;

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
    public static final String LEVEL_DATA_ENTRY = "data_entry";
    public static final String LEVEL_DIRECTOR  = "director";
    public static final String LEVEL_MANAGER   = "manager";
    public static final String LEVEL_TEAM_LEAD = "team_lead";
    public static final String LEVEL_STAFF     = "staff";

    /**
     * 获取当前登录用户的最高角色级别
     */
    public static String getCurrentRoleLevel()
    {
        SysUser user = getCurrentResolvedUser();
        if (user == null)
        {
            return LEVEL_STAFF;
        }
        if (user.isAdmin())
        {
            return LEVEL_ADMIN;
        }
        return getRoleLevel(user);
    }

    /**
     * 获取当前登录用户在数据库中的最新有效账号信息。
     * <p>
     * 优先按当前登录用户名反查，兼容旧 token 持有已删除 user_id 的情况；
     * 若用户名反查失败，再退回 token 内用户或按昵称兜底。
     * </p>
     */
    public static SysUser getCurrentResolvedUser()
    {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (loginUser == null)
        {
            return null;
        }

        SysUser tokenUser = loginUser.getUser();
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);

        String userName = loginUser.getUsername();
        if (StringUtils.isNotEmpty(userName))
        {
            SysUser byUserName = userMapper.selectUserByUserName(userName);
            if (isActiveUser(byUserName))
            {
                return byUserName;
            }
        }

        if (isActiveUser(tokenUser))
        {
            return tokenUser;
        }

        if (tokenUser != null && StringUtils.isNotEmpty(tokenUser.getNickName()))
        {
            SysUser byNickName = userMapper.selectUserByNickName(tokenUser.getNickName().trim());
            if (isActiveUser(byNickName))
            {
                return byNickName;
            }
        }

        return tokenUser;
    }

    /**
     * 根据用户角色列表获取最高角色级别
     */
    public static String getRoleLevel(SysUser user)
    {
        if (isDataEntry(user)) return LEVEL_DATA_ENTRY;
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

    /** 是否系统管理员级别（admin / sysadmin） */
    public static boolean isAdmin()
    {
        String level = getCurrentRoleLevel();
        return LEVEL_ADMIN.equals(level) || LEVEL_SYSADMIN.equals(level);
    }

    /** 删除权限：仅 admin/sysadmin（V5.4：删除收窄为仅 admin） */
    public static boolean canDelete()
    {
        return canSystemSettings();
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
                || LEVEL_DATA_ENTRY.equals(level)
                || LEVEL_DIRECTOR.equals(level) || LEVEL_MANAGER.equals(level);
    }

    /** 仅管理员可进行系统设置 */
    public static boolean canSystemSettings()
    {
        String level = getCurrentRoleLevel();
        return LEVEL_ADMIN.equals(level) || LEVEL_SYSADMIN.equals(level) || LEVEL_DATA_ENTRY.equals(level);
    }

    /** 页面操作权限与管理员一致，数据权限仍按账号所属部隔离。 */
    public static boolean isDataEntry(SysUser user)
    {
        return user != null && !user.isAdmin() && user.getRoles() != null
                && user.getRoles().stream().anyMatch(role -> "0".equals(role.getStatus())
                    && LEVEL_DATA_ENTRY.equals(role.getRoleKey()));
    }

    public static boolean canImportCompleted()
    {
        return isLeader();
    }

    /** 所有登录用户都可查看用户管理页（staff 仅本人） */
    public static boolean canViewUserSettings()
    {
        return true;
    }

    /** 组长及以上可查看用户管理和角色管理 */
    public static boolean canViewUserRoleSettings()
    {
        String level = getCurrentRoleLevel();
        return !LEVEL_STAFF.equals(level);
    }

    private static int rolePriority(String roleKey)
    {
        if (roleKey == null) return 99;
        switch (roleKey)
        {
            case "admin":     return 0;
            case "sysadmin":  return 2;
            case "data_entry": return 1;
            case "director":  return 3;
            case "manager":   return 4;
            case "team_lead": return 5;
            case "staff":     return 6;
            default:          return 99;
        }
    }

    private static String priorityToLevel(int priority)
    {
        switch (priority)
        {
            case 0:  return LEVEL_ADMIN;
            case 1:  return LEVEL_DATA_ENTRY;
            case 2:  return LEVEL_SYSADMIN;
            case 3:  return LEVEL_DIRECTOR;
            case 4:  return LEVEL_MANAGER;
            case 5:  return LEVEL_TEAM_LEAD;
            case 6:  return LEVEL_STAFF;
            default: return LEVEL_STAFF;
        }
    }

    private static boolean isActiveUser(SysUser user)
    {
        return user != null && "0".equals(user.getStatus()) && "0".equals(user.getDelFlag());
    }
}
