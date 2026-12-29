package com.ruoyi.system.utils;

import java.util.*;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.mapper.SysUserMapper;

/** 新签看板专用只读范围；不改变业务列表和其它看板的权限。 */
public final class CrmContractDashboardScope implements AutoCloseable
{
    private final CrmDashboardYearScope yearScope;
    private static final ThreadLocal<CrmContractDashboardScope> CURRENT = new ThreadLocal<>();
    private final Set<Long> ids;
    private final List<String> terms;
    private final boolean unrestricted;
    private final List<String> names;

    public CrmContractDashboardScope(Map<String, String> filters)
    {
        if (active()) throw new IllegalStateException("新签范围不允许嵌套");
        Map<String, String> query = filters == null ? Map.of() : filters;
        SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        boolean admin = admin(user);
        ids = admin && CrmDepartmentReportScope.active() ? CrmDepartmentReportScope.userIds() : maximum(user);
        SysUserMapper users = SpringUtils.getBean(SysUserMapper.class);
        if (CrmDepartmentReportScope.active()) ids.retainAll(CrmDepartmentReportScope.userIds());
        String dept = query.get("dashboardDeptId"), owner = query.get("dashboardUserId");
        unrestricted = admin
            && !CrmDepartmentReportScope.active() && (dept == null || dept.isBlank()) && (owner == null || owner.isBlank());
        if (dept != null && !dept.isBlank()) ids.retainAll(users.selectUserIdsByDeptIdAndChildren(id(dept)));
        if (owner != null && !owner.isBlank()) ids.retainAll(Set.of(id(owner)));
        terms = Arrays.stream(Objects.toString(query.get("dashboardKeyword"), "").split(","))
            .map(String::trim).filter(value -> !value.isEmpty()).map(value -> value.toLowerCase(Locale.ROOT)).toList();
        // 无 ID 的历史归属只允许使用能明确落在授权人员集合内的姓名，重名不能跨范围兜底。
        Map<String, Set<Long>> byName = new LinkedHashMap<>();
        if (!unrestricted) for (Map<String, Object> person : users.selectAllRetainedUserBriefs())
            byName.computeIfAbsent(Objects.toString(person.get("nickName"), "").trim(), key -> new LinkedHashSet<>())
                .add(((Number) person.get("userId")).longValue());
        List<String> allowedNames = byName.entrySet().stream().filter(entry -> !entry.getKey().isBlank() && ids.containsAll(entry.getValue()))
            .map(Map.Entry::getKey).toList();
        names = allowedNames.isEmpty() ? List.of("__IMPOSSIBLE__") : allowedNames;
        yearScope = new CrmDashboardYearScope(query);
        CURRENT.set(this);
    }

    private static long id(String raw)
    {
        try { long value = Long.parseLong(raw); if (value > 0) return value; }
        catch (NumberFormatException ignored) { }
        throw new ServiceException("部门或人员筛选无效");
    }

    public static Set<Long> maximum(SysUser viewer)
    {
        if (viewer == null) return new LinkedHashSet<>();
        SysUserMapper users = SpringUtils.getBean(SysUserMapper.class);
        Set<Long> result = new LinkedHashSet<>();
        if (admin(viewer))
        {
            users.selectAllRetainedUserBriefs().forEach(row -> result.add(((Number) row.get("userId")).longValue()));
            return result;
        }
        if (CrmRoleLevelUtils.isDataEntry(viewer)) return new LinkedHashSet<>(CrmDataScopeUtils.getBusinessUnitUserIds(viewer));
        result.add(viewer.getUserId());
        int rank = rank(viewer);
        if (viewer.getDeptId() != null && rank < 4)
        {
            for (Long uid : users.selectUserIdsByDeptIdAndChildren(viewer.getDeptId()))
            {
                SysUser target = users.selectUserById(uid);
                if (target != null && rank(target) > rank) result.add(uid);
            }
        }
        // 现有实名代理保留，但不展开被代理人的下属。
        if (CrmNamedDataExemption.YAN_YUE_ID.equals(viewer.getUserId())) result.add(CrmNamedDataExemption.ZHANG_YAO_YAO_ID);
        return result;
    }

    private static int rank(SysUser user)
    {
        if (admin(user)) return 0;
        return switch (CrmRoleLevelUtils.getRoleLevel(user)) {
            case "admin", "sysadmin" -> 0;
            case "director" -> 1;
            case "manager" -> 2;
            case "team_lead" -> 3;
            default -> 4;
        };
    }

    private static boolean admin(SysUser user)
    {
        return user != null && (user.isAdmin() || user.getRoles() != null && user.getRoles().stream()
            .anyMatch(role -> "0".equals(role.getStatus()) && "admin".equals(role.getRoleKey())));
    }

    public static Map<String, Object> options()
    {
        SysUserMapper users = SpringUtils.getBean(SysUserMapper.class);
        Set<Long> maximum = maximum(CrmRoleLevelUtils.getCurrentResolvedUser());
        List<Map<String, Object>> people = maximum.isEmpty() ? List.of() : users.selectUserBriefsByUserIds(new ArrayList<>(maximum));
        List<Map<String, Object>> departments = new ArrayList<>();
        for (SysDept dept : SpringUtils.getBean(SysDeptMapper.class).selectDeptList(new SysDept()))
        {
            List<Long> members = users.selectUserIdsByDeptIdAndChildren(dept.getDeptId());
            List<Long> visible = members.stream().filter(maximum::contains).toList();
            if (!visible.isEmpty()) departments.add(Map.of("value", dept.getDeptId(),
                "label", dept.getDeptName() + (visible.size() < members.size() ? "（仅授权人员）" : ""), "userIds", visible));
        }
        return CrmDashboardYearScope.options(Map.of("people", people, "departments", departments));
    }

    public static boolean active() { return CURRENT.get() != null; }
    public static Set<Long> userIds() { return CURRENT.get().unrestricted ? null : new LinkedHashSet<>(CURRENT.get().ids); }
    public static List<String> terms() { return active() ? CURRENT.get().terms : List.of(); }
    public static boolean matches(Object... values)
    {
        return terms().stream().allMatch(term -> Arrays.stream(values)
            .anyMatch(value -> Objects.toString(value, "").toLowerCase(Locale.ROOT).contains(term)));
    }

    public static boolean apply(BaseEntity query)
    {
        if (!active()) return false;
        if (CURRENT.get().unrestricted)
        {
            query.getParams().remove("responsibleUserIdScope");
            query.getParams().remove("responsibleScope");
            return true;
        }
        List<Long> selected = new ArrayList<>(CURRENT.get().ids);
        if (selected.isEmpty()) selected.add(-1L);
        query.getParams().put("responsibleUserIdScope", selected);
        query.getParams().put("responsibleScope", CURRENT.get().names);
        return true;
    }

    @Override public void close() { CURRENT.remove(); yearScope.close(); }
}
