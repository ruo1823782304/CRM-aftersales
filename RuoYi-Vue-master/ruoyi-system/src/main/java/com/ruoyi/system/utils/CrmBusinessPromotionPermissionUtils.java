package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysUserMapper;

/** 商务推广专用数据权限：组长只看本人及本组成员。 */
public final class CrmBusinessPromotionPermissionUtils
{
    public static final String MODULE = "business_promotion";
    private static final Long IMPOSSIBLE_USER_ID = -1L;
    private static final String IMPOSSIBLE_USER_NAME = "__IMPOSSIBLE__";

    private CrmBusinessPromotionPermissionUtils()
    {
    }

    /** 列表、导出、详情及首页看板统一使用本模块的读取范围。 */
    public static void applyReadScope(BaseEntity query)
    {
        if (query == null || CrmDepartmentReportScope.apply(query)) return;
        if (CrmNamedDataExemption.usesNamedScope(CrmRoleLevelUtils.getCurrentResolvedUser()))
        {
            CrmDataScopeUtils.setResponsibleScope(query);
            return;
        }
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (!usesOwnGroupScope(currentUser))
        {
            CrmDataScopeUtils.setResponsibleScope(query, false);
            return;
        }

        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        Set<Long> maximum = ownGroupUserIds(currentUser, userMapper);
        String requested = stringParam(query, "dataScope");
        if ("self".equals(requested))
        {
            setScope(query, Collections.singleton(currentUser.getUserId()), userMapper);
            return;
        }
        if (requested.startsWith("user:"))
        {
            setScope(query, CrmDataScopeUtils.requestedUserIds(requested, maximum), userMapper);
            return;
        }
        if (requested.startsWith("dept:"))
        {
            Long requestedDeptId = parseId(requested.substring(5));
            Set<Long> requestedIds = new LinkedHashSet<>();
            if (requestedDeptId != null)
            {
                List<Long> deptUsers = userMapper.selectUserIdsByDeptIdAndChildren(requestedDeptId);
                if (deptUsers != null) requestedIds.addAll(deptUsers);
            }
            requestedIds.retainAll(maximum);
            setScope(query, requestedIds, userMapper);
            return;
        }
        setScope(query, maximum, userMapper);
    }

    /** 客户经理筛选项与商务推广列表可见范围保持一致。 */
    public static List<Map<String, Object>> resolveVisibleManagers()
    {
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (!usesOwnGroupScope(currentUser))
        {
            return CrmDataScopeUtils.resolveVisibleManagers();
        }
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        return userMapper.selectUserBriefsByUserIds(new ArrayList<>(ownGroupUserIds(currentUser, userMapper)));
    }

    static boolean usesOwnGroupScope(SysUser user)
    {
        return user != null && user.getDeptId() != null
            && CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(CrmRoleLevelUtils.getRoleLevel(user));
    }

    private static String stringParam(BaseEntity query, String key)
    {
        Object value = query.getParams().get(key);
        return value == null ? "" : value.toString().trim();
    }

    private static Set<Long> ownGroupUserIds(SysUser user, SysUserMapper userMapper)
    {
        if (CrmNamedDataExemption.usesNamedScope(user))
            return CrmNamedDataExemption.readableUserIds(user);
        List<Long> groupUsers = userMapper.selectUserIdsByDeptIdAndChildren(user.getDeptId());
        Set<Long> userIds = new LinkedHashSet<>(groupUsers == null ? Collections.emptyList() : groupUsers);
        userIds.add(user.getUserId());
        return userIds;
    }

    private static void setScope(BaseEntity query, java.util.Collection<Long> requestedIds,
                                 SysUserMapper userMapper)
    {
        Set<Long> ids = new LinkedHashSet<>(requestedIds == null ? Collections.emptyList() : requestedIds);
        ids.remove(null);
        if (ids.isEmpty()) ids.add(IMPOSSIBLE_USER_ID);
        List<Long> idList = new ArrayList<>(ids);
        query.getParams().put("responsibleUserIdScope", idList);
        List<String> names = userMapper.selectNickNamesByUserIds(idList);
        query.getParams().put("responsibleScope",
            names == null || names.isEmpty() ? Collections.singletonList(IMPOSSIBLE_USER_NAME) : names);
    }

    private static Long parseId(String value)
    {
        try { return Long.valueOf(value.trim()); }
        catch (Exception ignored) { return null; }
    }
}
