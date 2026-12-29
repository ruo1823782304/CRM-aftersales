package com.ruoyi.system.utils;

import java.util.Collections;

import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;

/** 无 Spring 环境验证商务推广启用本组范围的角色边界。 */
public class CrmBusinessPromotionPermissionUtilsTest
{
    public static void main(String[] args)
    {
        SysUser teamLead = user(108L, 303L, CrmRoleLevelUtils.LEVEL_TEAM_LEAD);
        if (!CrmBusinessPromotionPermissionUtils.usesOwnGroupScope(teamLead))
            throw new AssertionError("组长应使用本人及本组范围");

        SysUser manager = user(115L, 201L, CrmRoleLevelUtils.LEVEL_MANAGER);
        if (CrmBusinessPromotionPermissionUtils.usesOwnGroupScope(manager))
            throw new AssertionError("经理应继续沿用原有管理范围");

        teamLead.setDeptId(null);
        if (CrmBusinessPromotionPermissionUtils.usesOwnGroupScope(teamLead))
            throw new AssertionError("无部门账号不能扩展本组范围");
    }

    private static SysUser user(Long userId, Long deptId, String roleKey)
    {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setDeptId(deptId);
        SysRole role = new SysRole();
        role.setRoleKey(roleKey);
        role.setStatus("0");
        user.setRoles(Collections.singletonList(role));
        return user;
    }
}
