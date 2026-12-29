package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.List;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysUserMapper;

/** 开票、回款变更共用的记录级提交和审批判定。 */
public final class CrmChangeApprovalUtils
{
    public static final String CONCLUSION_APPROVED = "通过";
    public static final String CONCLUSION_REJECTED = "不通过";

    private CrmChangeApprovalUtils() {}

    public static String requireConclusion(String conclusion)
    {
        String normalized = conclusion == null ? "" : conclusion.trim();
        if (!CONCLUSION_APPROVED.equals(normalized) && !CONCLUSION_REJECTED.equals(normalized))
        {
            throw new ServiceException("审批结论只能为通过或不通过");
        }
        return normalized;
    }

    public static boolean canSubmit(Long responsibleUserId, String status)
    {
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        return current != null
            && current.getUserId().equals(responsibleUserId)
            && "待提交".equals(status);
    }

    public static boolean canApprove(Long responsibleUserId, String status)
    {
        if (!"待审批".equals(status) || responsibleUserId == null)
        {
            return false;
        }
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (current == null)
        {
            return false;
        }
        if (CrmRoleLevelUtils.isDataEntry(current))
            return CrmDataScopeUtils.canCurrentUserViewResponsible(responsibleUserId);
        if (current.isAdmin())
        {
            return true;
        }
        if (current.getUserId().equals(responsibleUserId))
        {
            return !hasEffectiveSuperior(responsibleUserId);
        }

        SysUser owner = SpringUtils.getBean(SysUserMapper.class).selectUserById(responsibleUserId);
        return owner != null
            && rolePriority(current) < rolePriority(owner)
            && CrmDataScopeUtils.canCurrentUserViewResponsible(responsibleUserId);
    }

    public static boolean canSelfApprove(Long responsibleUserId, String status)
    {
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        return current != null
            && current.getUserId().equals(responsibleUserId)
            && "待审批".equals(status)
            && !hasEffectiveSuperior(responsibleUserId);
    }

    /** 是否存在角色更高且数据范围覆盖该责任人的在职业务审批人。 */
    public static boolean hasEffectiveSuperior(Long responsibleUserId)
    {
        if (responsibleUserId == null)
        {
            return false;
        }
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        SysUser owner = userMapper.selectUserById(responsibleUserId);
        if (owner == null)
        {
            return false;
        }
        int ownerPriority = rolePriority(owner);
        if (ownerPriority <= 2)
        {
            return false;
        }

        List<String> higherRoleKeys = new ArrayList<>();
        if (ownerPriority > 2) higherRoleKeys.add(CrmRoleLevelUtils.LEVEL_DIRECTOR);
        if (ownerPriority > 3) higherRoleKeys.add(CrmRoleLevelUtils.LEVEL_MANAGER);
        if (ownerPriority > 4) higherRoleKeys.add(CrmRoleLevelUtils.LEVEL_TEAM_LEAD);
        List<Long> candidateIds = userMapper.selectActiveUserIdsByRoleKeys(higherRoleKeys);
        if (candidateIds == null)
        {
            return false;
        }
        for (Long candidateId : candidateIds)
        {
            if (responsibleUserId.equals(candidateId)) continue;
            SysUser candidate = userMapper.selectUserById(candidateId);
            if (candidate != null
                && rolePriority(candidate) < ownerPriority
                && CrmDataScopeUtils.canUserViewResponsible(candidate, responsibleUserId))
            {
                return true;
            }
        }
        return false;
    }

    private static int rolePriority(SysUser user)
    {
        String level = CrmRoleLevelUtils.getRoleLevel(user);
        if (CrmRoleLevelUtils.LEVEL_ADMIN.equals(level)) return 0;
        if (CrmRoleLevelUtils.LEVEL_SYSADMIN.equals(level)) return 1;
        if (CrmRoleLevelUtils.LEVEL_DIRECTOR.equals(level)) return 2;
        if (CrmRoleLevelUtils.LEVEL_MANAGER.equals(level)) return 3;
        if (CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level)) return 4;
        return 5;
    }
}
