package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysUserMapper;

/**
 * 按实名账号配置的业务数据豁免。
 *
 * <p>颜悦、谢明皓的读取和写入范围绑定人员ID，不修改通用角色规则。
 * 停用但未删除的下属仍参与业务汇总，周报监控另按有效账号筛选。</p>
 */
public final class CrmNamedDataExemption
{
    public static final String MODULE_COMPLETED = "completed";
    public static final String MODULE_FORECAST = "forecast";
    public static final String MODULE_INVOICE = "invoice";
    public static final String MODULE_PAYMENT = "payment";
    public static final String MODULE_BUSINESS_LEAD = "business_lead";

    private static final String VIEWER_YAN_YUE = "yanyue";
    private static final String TARGET_ZHANG_YAO_YAO = "zhangyaoyao";
    // 人员绑定，与角色无关；ID 与迁移包 04_user_dept_data.sql 中的有效账号一致。
    public static final Long YAN_YUE_ID = 108L;
    public static final Long XIE_MING_HAO_ID = 111L;
    public static final Long ZHANG_YAO_YAO_ID = 115L;
    private static final Set<String> YAN_YUE_MODULES = Set.of(
            MODULE_COMPLETED, MODULE_FORECAST, MODULE_INVOICE, MODULE_PAYMENT,
            MODULE_BUSINESS_LEAD, "contract", "issue", "patch", "customer_service",
            "handover", "mojiadi", "business_promotion", "market_research", "bid_info", "project_forecast",
            "customer", "visit", "inspection", "other_service");

    public static boolean usesNamedScope(SysUser user)
    {
        return user != null && (YAN_YUE_ID.equals(user.getUserId())
                || XIE_MING_HAO_ID.equals(user.getUserId()));
    }

    /** 只含本人和本组，含停用但未删除人员；代理只追加经理本人，不展开经理下属。 */
    public static Set<Long> readableUserIds(SysUser user)
    {
        SysUserMapper mapper = SpringUtils.getBean(SysUserMapper.class);
        Set<Long> ids = new LinkedHashSet<>();
        if (user.getDeptId() != null) ids.addAll(mapper.selectUserIdsByDeptIdAndChildren(user.getDeptId()));
        ids.addAll(writableUserIds(user));
        ids.retainAll(CrmDataScopeUtils.getBusinessUnitUserIds(user));
        return ids;
    }

    public static Set<Long> writableUserIds(SysUser user)
    {
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(user.getUserId());
        if (YAN_YUE_ID.equals(user.getUserId())) ids.add(ZHANG_YAO_YAO_ID);
        ids.retainAll(CrmDataScopeUtils.getBusinessUnitUserIds(user));
        return ids;
    }

    /** 统计组成员只在查询时映射，不修改原始组织关系。 */
    public static List<Long> reportingDeptUserIds(Long deptId)
    {
        SysUserMapper mapper = SpringUtils.getBean(SysUserMapper.class);
        Set<Long> ids = new LinkedHashSet<>(mapper.selectUserIdsByDeptIdAndChildren(deptId));
        SysUser delegate = mapper.selectUserById(YAN_YUE_ID);
        if (delegate != null && "0".equals(delegate.getDelFlag()) && ids.contains(delegate.getUserId())
            && CrmDataScopeUtils.getBusinessUnitUserIds(delegate).contains(ZHANG_YAO_YAO_ID))
            ids.add(ZHANG_YAO_YAO_ID);
        return new ArrayList<>(ids);
    }

    /** 仅约束指定人员，其他账号沿用原有接口行为。 */
    public static void checkRead(Long... ownerIds)
    {
        check(false, false, ownerIds);
    }

    public static Long ownerId(Long id, String name)
    {
        return id != null ? id : CrmResponsibleUserUtils.resolveUserIdByNickName(name);
    }

    public static void checkWrite(Long... ownerIds)
    {
        check(true, false, ownerIds);
    }

    public static void checkManagement(Long... ownerIds)
    {
        check(false, true, ownerIds);
    }

    private static void check(boolean write, boolean management, Long... ownerIds)
    {
        // 定时任务没有登录身份；这里只叠加指定人员约束，认证仍由安全过滤链负责。
        if (com.ruoyi.common.utils.SecurityUtils.getAuthentication() == null) return;
        SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (!CrmDataScopeUtils.hasGlobalDataAccess(user))
        {
            Set<Long> ids = !write && !management ? CrmDataScopeUtils.getReadableUserIds(user)
                : CrmDataScopeUtils.getBusinessUnitUserIds(user);
            boolean allowed = false;
            for (Long id : ownerIds) if (id != null && ids.contains(id)) allowed = true;
            if (!allowed) throw new com.ruoyi.common.exception.ServiceException("无权操作其他部门或未明确归属的数据", 403);
        }
        if (!usesNamedScope(user)) return;
        Set<Long> ids = write ? writableUserIds(user) : readableUserIds(user);
        for (Long id : ownerIds)
        {
            if (id != null && ids.contains(id)
                    && !(management && YAN_YUE_ID.equals(user.getUserId()) && ZHANG_YAO_YAO_ID.equals(id))) return;
        }
        throw new com.ruoyi.common.exception.ServiceException("无权操作该责任人的数据");
    }

    private CrmNamedDataExemption()
    {
    }

    /** 纯规则判断，保留为包级方法便于无 Spring 环境回归测试。 */
    static boolean grants(String module, String viewerUserName, String targetUserName)
    {
        return isSupportedModule(module)
                && VIEWER_YAN_YUE.equalsIgnoreCase(StringUtils.trim(viewerUserName))
                && TARGET_ZHANG_YAO_YAO.equalsIgnoreCase(StringUtils.trim(targetUserName));
    }

    /** 仅开票/回款变更允许颜悦代张瑶瑶提交申请。 */
    static boolean grantsChangeSubmission(String module, String viewerUserName, String targetUserName)
    {
        return isChangeModule(module) && grants(module, viewerUserName, targetUserName);
    }

    /** 仅开票/回款变更允许张瑶瑶审核本人名下的指定流程。 */
    static boolean grantsTargetSelfApproval(String module, String viewerUserName, String targetUserName)
    {
        return isChangeModule(module)
                && TARGET_ZHANG_YAO_YAO.equalsIgnoreCase(StringUtils.trim(viewerUserName))
                && TARGET_ZHANG_YAO_YAO.equalsIgnoreCase(StringUtils.trim(targetUserName));
    }

    /** Set.of(...).contains(null) 会抛 NPE，未指定或非豁免模块应按原权限处理。 */
    private static boolean isSupportedModule(String module)
    {
        return module != null && YAN_YUE_MODULES.contains(module);
    }

    private static boolean isChangeModule(String module)
    {
        return MODULE_INVOICE.equals(module) || MODULE_PAYMENT.equals(module);
    }

    /** 在指定模块的既有可见/可写集合上追加实名豁免；null 仍表示原本已不受限。 */
    public static Set<Long> extendCurrentUserIds(String module, Collection<Long> baseUserIds)
    {
        if (baseUserIds == null)
        {
            return null;
        }
        Set<Long> result = new LinkedHashSet<>(baseUserIds);
        for (SysUser target : currentTargets(module))
        {
            result.add(target.getUserId());
        }
        return result;
    }

    /** 为业务列表的 responsibleUserIdScope/responsibleScope 追加只读豁免。 */
    public static void applyReadScope(String module, BaseEntity query)
    {
        applyReadScope(module, query, false);
    }

    /**
     * @param extendRestrictedScope true 时允许在控制器内部生成的 self/dept 默认范围上追加豁免；
     *                              用户显式选择的范围仍应传 false。
     */
    public static void applyReadScope(String module, BaseEntity query, boolean extendRestrictedScope)
    {
        if (CrmContractDashboardScope.active() || CrmDepartmentReportScope.active() || query == null || usesNamedScope(CrmRoleLevelUtils.getCurrentResolvedUser()))
        {
            return;
        }
        List<SysUser> targets = currentTargets(module);
        if (targets.isEmpty())
        {
            return;
        }

        Object requestedObj = query.getParams().get("dataScope");
        String requested = requestedObj == null ? "" : requestedObj.toString().trim();
        if (!extendRestrictedScope && ("self".equals(requested) || requested.startsWith("dept:")))
        {
            return;
        }

        Set<Long> targetIds = new LinkedHashSet<>();
        Set<String> targetNames = new LinkedHashSet<>();
        for (SysUser target : targets)
        {
            targetIds.add(target.getUserId());
            targetNames.add(target.getNickName());
        }

        if (requested.startsWith("user:"))
        {
            Long requestedId;
            try
            {
                requestedId = Long.valueOf(requested.substring(5));
            }
            catch (NumberFormatException e)
            {
                return;
            }
            if (!targetIds.contains(requestedId))
            {
                return;
            }
            query.getParams().put("responsibleUserIdScope", new ArrayList<>(Collections.singleton(requestedId)));
            query.getParams().put("responsibleScope", new ArrayList<>(targetNames));
            return;
        }

        Set<Long> ids = new LinkedHashSet<>();
        Object idsObj = query.getParams().get("responsibleUserIdScope");
        if (idsObj instanceof Collection<?>)
        {
            for (Object value : (Collection<?>) idsObj)
            {
                if (value instanceof Number) ids.add(((Number) value).longValue());
            }
        }
        ids.addAll(targetIds);
        query.getParams().put("responsibleUserIdScope", new ArrayList<>(ids));

        Set<String> names = new LinkedHashSet<>();
        Object namesObj = query.getParams().get("responsibleScope");
        if (namesObj instanceof Collection<?>)
        {
            for (Object value : (Collection<?>) namesObj)
            {
                if (value != null) names.add(value.toString());
            }
        }
        names.addAll(targetNames);
        query.getParams().put("responsibleScope", new ArrayList<>(names));
    }

    /** 给指定模块的客户经理下拉追加豁免目标，不影响其它模块。 */
    public static List<Map<String, Object>> extendManagerOptions(String module,
                                                                  List<Map<String, Object>> baseOptions)
    {
        List<Map<String, Object>> result = new ArrayList<>();
        if (baseOptions != null) result.addAll(baseOptions);
        Set<Long> existingIds = new LinkedHashSet<>();
        for (Map<String, Object> option : result)
        {
            Object id = option.get("userId");
            if (id instanceof Number) existingIds.add(((Number) id).longValue());
        }
        for (SysUser target : currentTargets(module))
        {
            if (!existingIds.add(target.getUserId())) continue;
            Map<String, Object> option = new LinkedHashMap<>();
            option.put("userId", target.getUserId());
            option.put("nickName", target.getNickName());
            result.add(option);
        }
        return result;
    }

    /** 前端按模块显示编辑按钮所需的额外可写 user_id。 */
    public static Map<String, List<Long>> currentModuleWritableUserIds()
    {
        Map<String, List<Long>> result = new LinkedHashMap<>();
        for (String module : YAN_YUE_MODULES)
        {
            List<Long> ids = new ArrayList<>();
            for (SysUser target : currentTargets(module)) ids.add(target.getUserId());
            if (!ids.isEmpty()) result.put(module, ids);
        }
        return result;
    }

    /**
     * 当前用户是否仅因本实名豁免而命中目标用户。
     *
     * <p>代理可编辑、提交，但不能审批或领导处理目标的数据。</p>
     */
    public static boolean isCurrentDelegatedTarget(String module, Long targetUserId)
    {
        return targetUserId != null && currentDelegatedTargetUserIds(module).contains(targetUserId);
    }

    public static boolean canCurrentUserSubmitFor(String module, Long targetUserId)
    {
        return isChangeModule(module) && isCurrentDelegatedTarget(module, targetUserId);
    }

    public static boolean canCurrentUserApproveOwn(String module, Long ownerUserId)
    {
        if (!isChangeModule(module) || ownerUserId == null)
        {
            return false;
        }
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (current == null || !ownerUserId.equals(current.getUserId()))
        {
            return false;
        }
        return grantsTargetSelfApproval(module, current.getUserName(), current.getUserName());
    }

    /** 当前用户在指定模块的实名代理目标ID；列表权限计算应只获取一次，避免逐行查用户。 */
    public static Set<Long> currentDelegatedTargetUserIds(String module)
    {
        Set<Long> ids = new LinkedHashSet<>();
        for (SysUser target : currentTargets(module))
        {
            ids.add(target.getUserId());
        }
        return ids;
    }

    /** 颜悦提交业务周报时，一并提交张瑶瑶本人数据，不包含经理下属。 */
    public static List<SysUser> currentDelegatedSubmitUsers(String module)
    {
        return currentTargets(module);
    }

    private static List<SysUser> currentTargets(String module)
    {
        if (!isSupportedModule(module))
        {
            return Collections.emptyList();
        }
        SysUser viewer = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (viewer == null
                || !YAN_YUE_ID.equals(viewer.getUserId()))
        {
            return Collections.emptyList();
        }
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        SysUser target = userMapper.selectUserById(ZHANG_YAO_YAO_ID);
        if (target == null || !"0".equals(target.getDelFlag()))
        {
            return Collections.emptyList();
        }
        if (!CrmDataScopeUtils.getBusinessUnitUserIds(viewer).contains(target.getUserId()))
            return Collections.emptyList();
        return Collections.singletonList(target);
    }

}
