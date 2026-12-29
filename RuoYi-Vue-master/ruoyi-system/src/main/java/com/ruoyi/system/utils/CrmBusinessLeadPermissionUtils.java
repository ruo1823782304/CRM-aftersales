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
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.mapper.SysUserMapper;

/** 线索跟进专用的“两层负责人 + 角色层级”数据权限。 */
public final class CrmBusinessLeadPermissionUtils
{
    private static final Long IMPOSSIBLE_USER_ID = -1L;
    private static final String IMPOSSIBLE_USER_NAME = "__IMPOSSIBLE__";

    private CrmBusinessLeadPermissionUtils()
    {
    }

    /**
     * 列表/导出范围统一受角色人员范围和所属部门边界限制。
     * 负责人命中由 Mapper 同时对业务负责人和客户关系负责人进行判断。
     */
    public static void applyReadScope(BaseEntity query)
    {
        if (query == null || CrmContractDashboardScope.apply(query) || CrmDepartmentReportScope.apply(query)) return;
        if (CrmNamedDataExemption.usesNamedScope(CrmRoleLevelUtils.getCurrentResolvedUser()))
        {
            CrmDataScopeUtils.setResponsibleScope(query);
            return;
        }
        query.getParams().remove("responsibleUserIdScope");
        query.getParams().remove("responsibleScope");

        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null)
        {
            setScope(query, Collections.singleton(IMPOSSIBLE_USER_ID));
            return;
        }

        Set<Long> maximum = maximumReadableUserIds(currentUser);
        String requested = stringParam(query, "dataScope");
        if ("self".equals(requested))
        {
            setScope(query, Collections.singleton(currentUser.getUserId()));
            return;
        }

        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        if (requested.startsWith("user:"))
        {
            setScope(query, CrmDataScopeUtils.requestedUserIds(requested, maximum));
            return;
        }
        if (requested.startsWith("dept:"))
        {
            Long deptId = parseId(requested.substring(5));
            if (deptId == null)
            {
                setScope(query, Collections.singleton(IMPOSSIBLE_USER_ID));
                return;
            }
            List<Long> deptUserIds = userMapper.selectUserIdsByDeptIdAndChildren(deptId);
            Set<Long> requestedIds = new LinkedHashSet<>(
                deptUserIds == null ? Collections.emptyList() : deptUserIds);
            if (maximum != null) requestedIds.retainAll(maximum);
            setScope(query, requestedIds);
            return;
        }

        // 空值和 all 都使用当前角色的最大范围；null 表示经理及以上不附加过滤。
        if (maximum != null) setScope(query, maximum);
    }

    /** 负责人筛选下拉与线索列表的最大可见范围保持一致。 */
    public static List<Map<String, Object>> resolveVisibleOwners()
    {
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null) return Collections.emptyList();
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        Set<Long> maximum = maximumReadableUserIds(currentUser);
        if (maximum == null) return userMapper.selectAllRetainedUserBriefs();
        if (maximum.isEmpty()) return Collections.emptyList();
        return userMapper.selectUserBriefsByUserIds(new ArrayList<>(maximum));
    }

    /** 线索修改边界：沿用角色写入边界，并叠加本模块实名豁免。 */
    public static Set<Long> currentWritableUserIds()
    {
        return CrmNamedDataExemption.extendCurrentUserIds(
            CrmNamedDataExemption.MODULE_BUSINESS_LEAD,
            CrmDataScopeUtils.getRoleTierWritableUserIds());
    }

    /** 当前用户是否命中该线索任一负责人，兼容尚未回填双负责人ID的历史数据。 */
    public static boolean canCurrentUserWrite(CrmBusinessLead row)
    {
        if (row == null) return false;
        Set<Long> writable = currentWritableUserIds();
        if (writable == null) return true;
        Set<Long> owners = resolveOwnerUserIds(row, retainedUsers());
        Set<Long> department = CrmDataScopeUtils.getBusinessUnitUserIds(CrmRoleLevelUtils.getCurrentResolvedUser());
        return department.containsAll(owners) && owners.stream().anyMatch(writable::contains);
    }

    /** 为返回前端的行补齐两列负责人合并后的ID，旧数据无需先做数据库迁移。 */
    public static void populateResolvedOwnerIds(List<CrmBusinessLead> rows)
    {
        if (rows == null || rows.isEmpty()) return;
        List<Map<String, Object>> retainedUsers = retainedUsers();
        for (CrmBusinessLead row : rows)
        {
            Set<Long> owners = resolveOwnerUserIds(row, retainedUsers);
            row.setResponsibleUserIds(CrmResponsibleUserUtils.joinUserIds(owners));
            row.setResponsibleUserId(owners.isEmpty() ? null : owners.iterator().next());
        }
    }

    static Set<Long> resolveOwnerUserIds(CrmBusinessLead row, List<Map<String, Object>> retainedUsers)
    {
        Set<Long> resolved = new LinkedHashSet<>(CrmResponsibleUserUtils.resolveUserIds(
            retainedUsers, row.getCustomerRelationOwner(), row.getBusinessOwner()));
        // 无法从姓名解析时才回退历史ID，避免已改名/已移除的旧责任人继续获得权限。
        if (resolved.isEmpty())
        {
            resolved.addAll(CrmResponsibleUserUtils.parseUserIds(row.getResponsibleUserIds()));
            if (resolved.isEmpty() && row.getResponsibleUserId() != null)
                resolved.add(row.getResponsibleUserId());
        }
        return resolved;
    }

    private static Set<Long> maximumReadableUserIds(SysUser currentUser)
    {
        return CrmDataScopeUtils.getReadableUserIds(currentUser);
    }

    private static void setScope(BaseEntity query, java.util.Collection<Long> requestedIds)
    {
        Set<Long> ids = requestedIds == null ? new LinkedHashSet<>() : new LinkedHashSet<>(requestedIds);
        ids.remove(null);
        if (ids.isEmpty()) ids.add(IMPOSSIBLE_USER_ID);
        query.getParams().put("responsibleUserIdScope", new ArrayList<>(ids));
        List<String> names = SpringUtils.getBean(SysUserMapper.class)
            .selectNickNamesByUserIds(new ArrayList<>(ids));
        query.getParams().put("responsibleScope",
            names == null || names.isEmpty() ? Collections.singletonList(IMPOSSIBLE_USER_NAME) : names);
    }

    private static List<Map<String, Object>> retainedUsers()
    {
        return SpringUtils.getBean(SysUserMapper.class).selectAllRetainedUserBriefs();
    }

    private static String stringParam(BaseEntity query, String key)
    {
        Object value = query.getParams().get(key);
        return value == null ? "" : value.toString().trim();
    }

    private static Long parseId(String value)
    {
        try { return Long.valueOf(value.trim()); }
        catch (Exception ignored) { return null; }
    }
}
