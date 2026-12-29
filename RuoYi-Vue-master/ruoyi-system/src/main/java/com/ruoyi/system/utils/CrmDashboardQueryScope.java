package com.ruoyi.system.utils;

import java.util.*;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.mapper.SysUserMapper;

/** 首页查询只收窄目标模块既有权限；不使用新签专用范围，不影响汇报及业务列表。 */
public final class CrmDashboardQueryScope implements AutoCloseable
{
    private final CrmDashboardYearScope yearScope;
    private static final ThreadLocal<CrmDashboardQueryScope> CURRENT = new ThreadLocal<>();
    private static final Set<String> MODULES = Set.of("invoice", "payment", "issue", "patch", "service", "handover", "mojiadi", "business_lead", "bid_info", "business_promotion", "market_promotion");
    private final Set<Long> selected;
    private final List<String> names;
    private final List<String> terms;

    public CrmDashboardQueryScope(String module, Map<String, String> filters)
    {
        if (!supports(module)) throw new ServiceException("看板模块无效");
        if (active()) throw new IllegalStateException("看板查询不允许嵌套");
        Map<String, String> query = filters == null ? Map.of() : filters;
        SysUserMapper users = SpringUtils.getBean(SysUserMapper.class);
        String dept = query.get("dashboardDeptId"), owner = query.get("dashboardUserId");
        selected = (dept == null || dept.isBlank()) && (owner == null || owner.isBlank()) ? null : maximum(module);
        if (dept != null && !dept.isBlank()) selected.retainAll(CrmNamedDataExemption.reportingDeptUserIds(id(dept)));
        if (owner != null && !owner.isBlank()) selected.retainAll(Set.of(id(owner)));
        // 姓名回退仅接受所有同名账号均在交集内的姓名，空交集始终拒绝全部记录。
        Map<String, Set<Long>> byName = new LinkedHashMap<>();
        if (selected != null) for (Map<String, Object> person : users.selectAllRetainedUserBriefs())
            byName.computeIfAbsent(Objects.toString(person.get("nickName"), "").trim(), key -> new LinkedHashSet<>())
                .add(((Number) person.get("userId")).longValue());
        names = byName.entrySet().stream().filter(entry -> !entry.getKey().isBlank() && selected.containsAll(entry.getValue()))
            .map(Map.Entry::getKey).toList();
        terms = Arrays.stream(Objects.toString(query.get("dashboardKeyword"), "").split(","))
            .map(String::trim).filter(value -> !value.isEmpty()).map(value -> value.toLowerCase(Locale.ROOT)).toList();
        yearScope = new CrmDashboardYearScope(query);
        CURRENT.set(this);
    }

    private static long id(String raw)
    {
        try { long value = Long.parseLong(raw); if (value > 0) return value; }
        catch (NumberFormatException ignored) { }
        throw new ServiceException("部门或人员筛选无效");
    }

    private static Set<Long> maximum(String module)
    {
        BaseEntity scope = new BaseEntity();
        if ("business_lead".equals(module)) CrmBusinessLeadPermissionUtils.applyReadScope(scope);
        else if (Set.of("business_promotion", "market_promotion").contains(module)) CrmBusinessPromotionPermissionUtils.applyReadScope(scope);
        else CrmDataScopeUtils.setResponsibleScope(scope);
        if (Set.of("invoice", "payment").contains(module)) CrmNamedDataExemption.applyReadScope(module, scope, true);
        Object ids = scope.getParams().get("responsibleUserIdScope");
        Set<Long> result = new LinkedHashSet<>();
        if (ids instanceof Collection<?> collection) collection.forEach(value -> result.add(((Number) value).longValue()));
        else SpringUtils.getBean(SysUserMapper.class).selectAllRetainedUserBriefs()
            .forEach(row -> result.add(((Number) row.get("userId")).longValue()));
        return result;
    }

    public static Map<String, Object> options(String module)
    {
        if (!supports(module)) throw new ServiceException("看板模块无效");
        Set<Long> maximum = maximum(module);
        SysUserMapper users = SpringUtils.getBean(SysUserMapper.class);
        List<Map<String, Object>> people = maximum.isEmpty() ? List.of() : users.selectUserBriefsByUserIds(new ArrayList<>(maximum));
        List<Map<String, Object>> departments = new ArrayList<>();
        for (SysDept dept : SpringUtils.getBean(SysDeptMapper.class).selectDeptList(new SysDept()))
        {
            List<Long> members = CrmNamedDataExemption.reportingDeptUserIds(dept.getDeptId());
            List<Long> visible = members.stream().filter(maximum::contains).toList();
            if (!visible.isEmpty()) departments.add(Map.of("value", dept.getDeptId(), "label", dept.getDeptName()
                + (visible.size() < members.size() ? "（仅授权人员）" : ""), "userIds", visible));
        }
        return CrmDashboardYearScope.options(Map.of("people", people, "departments", departments));
    }

    public static boolean supports(String module) { return module != null && MODULES.contains(module); }
    public static boolean active() { return CURRENT.get() != null; }

    public static Set<String> classificationFields(String module)
    {
        return switch (module) {
            case "invoice", "payment" -> Set.of("category", "focus", "responsible", "customerName");
            case "issue" -> Set.of("status", "primaryResponsible", "customerName", "productName", "retainNature");
            case "patch" -> Set.of("productModule", "patchVersion", "serviceManager", "customerName", "pushStatusLabel");
            case "service" -> Set.of("serviceType", "responsible", "customerName", "status");
            case "handover" -> Set.of("adjustType", "status", "serviceManager", "customerName", "projectName");
            case "mojiadi" -> Set.of("maintainType", "adjustContent", "serviceManager", "customerName", "productName");
            case "business_lead" -> Set.of("statusCategory", "followUpStatus", "customerRelationOwner", "customerName", "promotionProduct");
            case "bid_info" -> Set.of("customerName", "productName", "customerRelationOwner", "promotionProduct", "outlookSource");
            case "business_promotion" -> Set.of("publicationName", "followStatus", "productModule", "serviceManager", "customerName");
            case "market_promotion" -> Set.of("taskName", "customerName", "serviceManager");
            default -> Set.of();
        };
    }

    public static void apply(Map<String, Object> params)
    {
        CrmDashboardYearScope.apply(params);
        if (!active()) return;
        CrmDashboardQueryScope scope = CURRENT.get();
        if (scope.selected != null)
        {
            Set<Long> ids = new LinkedHashSet<>(scope.selected);
            if (params.get("userIds") instanceof Collection<?> allowed) ids.retainAll(allowed);
            params.put("userIds", ids.isEmpty() ? List.of(-1L) : new ArrayList<>(ids));
            List<String> allowedNames = scope.names.stream().filter(name -> !(params.get("names") instanceof Collection<?> allowed) || allowed.contains(name)).toList();
            params.put("names", allowedNames.isEmpty() ? List.of("__IMPOSSIBLE__") : allowedNames);
        }
        params.put("dashboardQueryTerms", scope.terms);
    }

    public static boolean matchesCompleted(Long owner, Map<String, String> data, String responsibleField)
    {
        if (!active()) return true;
        CrmDashboardQueryScope scope = CURRENT.get();
        if (scope.selected != null && (owner != null ? !scope.selected.contains(owner)
            : !scope.names.contains(Objects.toString(data.get(responsibleField), "").trim()))) return false;
        String customer = Objects.toString(CrmCompletedTemplateConfig.customerName(data), "").toLowerCase(Locale.ROOT);
        return scope.terms.stream().allMatch(customer::contains);
    }

    @Override public void close() { CURRENT.remove(); yearScope.close(); }
}
