package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.mapper.SysUserMapper;

/**
 * CRM 数据权限工具类（V2 — 基于 user_id）
 * <p>
 * 根据当前登录用户的角色和部门层级，结合前端传入的 dataScope 参数，
 * 计算出可见的 user_id 列表，写入 BaseEntity.params["responsibleUserIdScope"]。
 * 同时保留 params["responsibleScope"]（昵称列表）作为兼容回退。
 * </p>
 */
public class CrmDataScopeUtils
{
    /** 全部数据权限 */
    private static final String DATA_SCOPE_ALL = "1";
    /** 自定数据权限 */
    private static final String DATA_SCOPE_CUSTOM = "2";
    /** 本部门数据权限 */
    private static final String DATA_SCOPE_DEPT = "3";
    /** 本部门及以下数据权限 */
    private static final String DATA_SCOPE_DEPT_AND_CHILD = "4";
    /** 仅本人数据权限 */
    private static final String DATA_SCOPE_SELF = "5";

    /**
     * 为查询实体注入数据权限过滤参数。
     * <p>
     * 从 entity.getParams().get("dataScope") 读取前端传入的筛选范围：
     * <ul>
     *   <li>"all" — 查看所有可见数据（不超过角色允许范围）</li>
     *   <li>"self" — 仅本人</li>
     *   <li>"dept:123" — 指定部门ID及其下属</li>
     *   <li>"user:456" — 指定用户</li>
     *   <li>null/空 — 使用角色默认范围</li>
     * </ul>
     * </p>
     */
    public static void setResponsibleScope(BaseEntity entity)
    {
        setResponsibleScope(entity, false);
    }

    /**
     * 同 {@link #setResponsibleScope(BaseEntity)}，但可指定「无 dataScope 参数时」的默认范围。
     * <p>
     * V5.4：业务模块列表/导出/异常页传 {@code defaultSelf=true}，实现「默认只显示本人数据」，
     * 用户经「客服经理」筛选（user:&lt;id&gt;）查看他人；汇总分析/看板/同步等团队视角调用方
     * 沿用 {@code defaultSelf=false}（角色默认最大范围），行为不变。
     * </p>
     * @param defaultSelf 非 admin 且未传 dataScope 时，true=仅本人，false=角色默认最大范围
     */
    public static void setResponsibleScope(BaseEntity entity, boolean defaultSelf)
    {
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null)
        {
            entity.getParams().put("responsibleUserIdScope", Collections.singletonList(-1L));
            entity.getParams().put("responsibleScope", Collections.singletonList("__IMPOSSIBLE__"));
            return;
        }

        // 读取前端传入的 dataScope 参数（提前读取，admin 也需根据它判断是否要过滤）
        Object earlyDataScopeObj = entity.getParams().get("dataScope");
        String earlyRequestedScope = (earlyDataScopeObj != null) ? earlyDataScopeObj.toString().trim() : "";

        // 超级管理员（userId=1）：仅在请求范围为空或 "all" 时不过滤；
        // 若显式传入 self / user:<id> / dept:<id>，按请求范围过滤。
        if (currentUser.isAdmin())
        {
            if (earlyRequestedScope.isEmpty() || "all".equals(earlyRequestedScope))
            {
                return;
            }
            SysUserMapper adminUserMapper = SpringUtils.getBean(SysUserMapper.class);
            List<Long> adminUserIds;
            if ("self".equals(earlyRequestedScope))
            {
                adminUserIds = Collections.singletonList(currentUser.getUserId());
            }
            else if (earlyRequestedScope.startsWith("user:"))
            {
                adminUserIds = Collections.singletonList(Long.parseLong(earlyRequestedScope.substring(5)));
            }
            else if (earlyRequestedScope.startsWith("dept:"))
            {
                adminUserIds = adminUserMapper.selectUserIdsByDeptIdAndChildren(Long.parseLong(earlyRequestedScope.substring(5)));
            }
            else
            {
                return;
            }
            if (adminUserIds == null || adminUserIds.isEmpty())
            {
                adminUserIds = Collections.singletonList(-1L);
            }
            entity.getParams().put("responsibleUserIdScope", adminUserIds);
            List<String> adminNames = adminUserMapper.selectNickNamesByUserIds(adminUserIds);
            if (adminNames == null || adminNames.isEmpty())
            {
                adminNames = Collections.singletonList("__IMPOSSIBLE__");
            }
            entity.getParams().put("responsibleScope", adminNames);
            return;
        }

        // 角色含「全部数据」（系统管理员 sysadmin）→ 不过滤
        if (DATA_SCOPE_ALL.equals(broadestRoleDataScope(currentUser)))
        {
            return;
        }

        // 无角色 → 看不到任何数据
        if (currentUser.getRoles() == null || currentUser.getRoles().isEmpty())
        {
            entity.getParams().put("responsibleUserIdScope", Collections.singletonList(-1L));
            entity.getParams().put("responsibleScope", Collections.singletonList("__IMPOSSIBLE__"));
            return;
        }

        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        Long deptId = currentUser.getDeptId();

        // 读取前端传入的 dataScope 参数
        Object dataScopeObj = entity.getParams().get("dataScope");
        String requestedScope = (dataScopeObj != null) ? dataScopeObj.toString().trim() : "";

        // 视图可见集合（按部门垂直隔离：本组下属 ∪ 同部管理层 ∪ 总监；总监看全部）
        List<Long> viewable = getViewableUserIds(currentUser, deptId);
        Set<Long> viewableSet = new HashSet<>(viewable);

        List<Long> userIds;

        if ("self".equals(requestedScope))
        {
            // 前端请求仅本人，任何角色都允许
            userIds = Collections.singletonList(currentUser.getUserId());
        }
        else if (requestedScope.startsWith("dept:"))
        {
            // 前端请求指定部门：取该部门子树 ∩ 当前用户可见集合（跨部被自然隔离）
            Long requestedDeptId = Long.parseLong(requestedScope.substring(5));
            userIds = new ArrayList<>();
            for (Long uid : userMapper.selectUserIdsByDeptIdAndChildren(requestedDeptId))
            {
                if (viewableSet.contains(uid)) { userIds.add(uid); }
            }
            if (userIds.isEmpty()) { userIds = Collections.singletonList(-1L); }
        }
        else if (requestedScope.startsWith("user:"))
        {
            // 前端请求指定用户：必须在可见集合内
            Long requestedUserId = Long.parseLong(requestedScope.substring(5));
            userIds = viewableSet.contains(requestedUserId)
                    ? Collections.singletonList(requestedUserId)
                    : Collections.singletonList(-1L);
        }
        else if ("all".equals(requestedScope))
        {
            // 显式请求"全部" → 当前用户可见集合
            userIds = viewable;
        }
        else if (defaultSelf)
        {
            // 业务列表默认仅本人（未传 dataScope）
            userIds = Collections.singletonList(currentUser.getUserId());
        }
        else
        {
            // 空值 → 当前用户可见集合（团队视角调用方：汇总/看板/同步等）
            userIds = viewable;
        }

        if (userIds != null && !userIds.isEmpty())
        {
            entity.getParams().put("responsibleUserIdScope", userIds);
            // 兼容旧数据：部分导入记录只有负责人姓名，没有 responsible_user_id。
            List<String> names = userMapper.selectNickNamesByUserIds(userIds);
            if (names == null || names.isEmpty())
            {
                names = Collections.singletonList(currentUser.getNickName());
            }
            entity.getParams().put("responsibleScope", names);
        }
        else
        {
            entity.getParams().put("responsibleUserIdScope", Collections.singletonList(-1L));
            entity.getParams().put("responsibleScope", Collections.singletonList("__IMPOSSIBLE__"));
        }
    }

    /**
     * 根据角色的最宽 data_scope 获取允许查看的全部 user_id 列表。
     * 返回 null 表示不限制（全部可见）。
     */
    private static List<Long> getAllowedUserIds(SysUserMapper userMapper, SysUser currentUser,
                                                 Long deptId, String broadestScope)
    {
        switch (broadestScope)
        {
            case DATA_SCOPE_CUSTOM:
                // 自定义权限暂按"本部门及以下"处理
            case DATA_SCOPE_DEPT_AND_CHILD:
                if (deptId != null)
                {
                    return userMapper.selectUserIdsByDeptIdAndChildren(deptId);
                }
                return Collections.singletonList(currentUser.getUserId());
            case DATA_SCOPE_DEPT:
                if (deptId != null)
                {
                    return userMapper.selectUserIdsByDeptId(deptId);
                }
                return Collections.singletonList(currentUser.getUserId());
            case DATA_SCOPE_SELF:
            default:
                return Collections.singletonList(currentUser.getUserId());
        }
    }

    /**
     * 解析当前登录用户的"可见客户经理"列表（按其角色最宽 data_scope 计算），
     * 返回 [{userId, nickName}, ...]。前端用于"客户经理"筛选下拉。
     * <ul>
     *   <li>admin / data_scope=1 → 全部启用用户</li>
     *   <li>data_scope=4/2 → 本部门及以下</li>
     *   <li>data_scope=3 → 本部门</li>
     *   <li>data_scope=5（仅本人）→ 仅当前用户</li>
     * </ul>
     */
    public static List<Map<String, Object>> resolveVisibleManagers()
    {
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null)
        {
            return Collections.emptyList();
        }

        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);

        // admin / sysadmin 不过滤，返回全部用户
        if (currentUser.isAdmin() || DATA_SCOPE_ALL.equals(broadestRoleDataScope(currentUser)))
        {
            return userMapper.selectAllActiveUserBriefs();
        }

        // 其余角色：下拉范围 = 视图可见集合（按部门垂直隔离，与列表过滤一致）
        List<Long> userIds = getViewableUserIds(currentUser, currentUser.getDeptId());
        if (userIds == null || userIds.isEmpty())
        {
            return userMapper.selectUserBriefsByUserIds(Collections.singletonList(currentUser.getUserId()));
        }
        return userMapper.selectUserBriefsByUserIds(userIds);
    }

    /** 取用户所有启用角色中最宽（数字最小）的 data_scope；无则返回"仅本人"。 */
    private static String broadestRoleDataScope(SysUser user)
    {
        String broadest = DATA_SCOPE_SELF;
        if (user.getRoles() != null)
        {
            for (SysRole role : user.getRoles())
            {
                if ("0".equals(role.getStatus()) && role.getDataScope() != null
                        && role.getDataScope().compareTo(broadest) < 0)
                {
                    broadest = role.getDataScope();
                }
            }
        }
        return broadest;
    }

    /**
     * 计算当前登录用户「可操作」的 user_id 集合（用于导入 / 删除 / 导出选中行的服务端硬校验）。
     * <p>
     * 与 {@link #setResponsibleScope} 不同：本方法不读取前端传入的 dataScope 参数，
     * 始终按角色允许的最大范围计算，作为写操作的服务端硬边界（前端传参不能绕过）。
     * <ul>
     *   <li>返回 {@code null} —— 不受限（超管 / data_scope=1 全部权限）</li>
     *   <li>staff（data_scope=5 仅本人）—— 仅当前用户 user_id</li>
     *   <li>leader（data_scope=4/2 本部门及以下、3 本部门）—— 对应部门成员 user_id 集合</li>
     *   <li>无登录用户 / 无角色 —— 返回空集合（不允许操作任何数据）</li>
     * </ul>
     * </p>
     */
    public static Set<Long> getOperableUserIds()
    {
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null)
        {
            return Collections.emptySet();
        }
        if (currentUser.isAdmin())
        {
            return null;
        }
        // 取角色中最宽的 data_scope（数字越小范围越大）
        String broadestScope = DATA_SCOPE_SELF;
        if (currentUser.getRoles() != null)
        {
            for (SysRole role : currentUser.getRoles())
            {
                if ("0".equals(role.getStatus()) && role.getDataScope() != null)
                {
                    if (DATA_SCOPE_ALL.equals(role.getDataScope()))
                    {
                        return null;
                    }
                    if (role.getDataScope().compareTo(broadestScope) < 0)
                    {
                        broadestScope = role.getDataScope();
                    }
                }
            }
        }
        if (currentUser.getRoles() == null || currentUser.getRoles().isEmpty())
        {
            return Collections.emptySet();
        }
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        Long deptId = currentUser.getDeptId();
        if (deptId == null)
        {
            broadestScope = DATA_SCOPE_SELF;
        }
        List<Long> ids = getAllowedUserIds(userMapper, currentUser, deptId, broadestScope);
        if (ids == null || ids.isEmpty())
        {
            return Collections.singleton(currentUser.getUserId());
        }
        return new HashSet<>(ids);
    }

    /**
     * 判断某条记录的责任人 user_id 是否在给定可操作范围内。
     * @param operableUserIds {@link #getOperableUserIds} 的返回值；{@code null} 表示不受限
     * @param responsibleUserId 记录的责任人 user_id
     */
    public static boolean isOperable(Set<Long> operableUserIds, Long responsibleUserId)
    {
        if (operableUserIds == null)
        {
            return true;
        }
        return responsibleUserId != null && operableUserIds.contains(responsibleUserId);
    }

    /** 顶层根部门ID（客户服务中心）。其直接下级即各「部」（客服一部 200 / 客服二部 201），是部门隔离边界。 */
    private static final Long ROOT_DEPT_ID = 100L;

    /**
     * 计算当前登录用户「可导入 / 可修改 / 可新增」的 user_id 集合（按角色分层 + 部门垂直隔离）。
     * <p>
     * 写入边界按「部」（客服一部 / 客服二部）隔离，<strong>不是全局管理层互通</strong>：
     * <ul>
     *   <li>返回 {@code null} —— 不受限（admin / sysadmin）</li>
     *   <li>总监 director —— 本人 + 全部在职管理层（跨部，三者互相可写）</li>
     *   <li>经理 manager / 组长 team_lead —— 本人 + <strong>同部</strong>管理层 + 全部总监；<strong>不含任何普通员工</strong>，<strong>不含其它部</strong></li>
     *   <li>普通员工 staff —— 仅本人</li>
     *   <li>无登录用户 / 无角色 —— 空集合（不允许写任何数据）</li>
     * </ul>
     * 用于各业务模块 importData / edit / add 端点的服务端写入硬校验。
     * </p>
     */
    public static Set<Long> getRoleTierWritableUserIds()
    {
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null)
        {
            return Collections.emptySet();
        }
        if (CrmRoleLevelUtils.isAdmin())
        {
            return null;
        }
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        // 普通员工：仅本人
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(level))
        {
            return Collections.singleton(currentUser.getUserId());
        }
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        // 总监：跨部，全部在职管理层互相可写
        if (CrmRoleLevelUtils.LEVEL_DIRECTOR.equals(level))
        {
            List<Long> allMgmt = userMapper.selectActiveUserIdsByRoleKeys(Arrays.asList(
                    CrmRoleLevelUtils.LEVEL_DIRECTOR,
                    CrmRoleLevelUtils.LEVEL_MANAGER,
                    CrmRoleLevelUtils.LEVEL_TEAM_LEAD));
            Set<Long> writable = (allMgmt == null) ? new HashSet<>() : new HashSet<>(allMgmt);
            writable.add(currentUser.getUserId());
            return writable;
        }
        // 经理 / 组长：本部管理层 + 全部总监
        Set<Long> writable = deptScopedWritableManagement(currentUser.getDeptId());
        writable.add(currentUser.getUserId());
        return writable;
    }

    /**
     * 经理 / 组长可写的管理层 user_id 集合 = 「本人所在『部』子树内的管理层」 ∪ 「全部总监（跨部）」。
     * 不含普通员工。deptId 为空时返回空集合（由调用方补本人）。
     */
    private static Set<Long> deptScopedWritableManagement(Long deptId)
    {
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        Set<Long> result = new HashSet<>();
        List<Long> directors = userMapper.selectActiveUserIdsByRoleKeys(
                Collections.singletonList(CrmRoleLevelUtils.LEVEL_DIRECTOR));
        if (directors != null) { result.addAll(directors); }    // 总监跨部，与各部管理层互写
        Long buDeptId = businessUnitDeptId(deptId);
        if (buDeptId == null) { return result; }
        Set<Long> allMgmt = new HashSet<>();
        List<Long> mgmt = userMapper.selectActiveUserIdsByRoleKeys(Arrays.asList(
                CrmRoleLevelUtils.LEVEL_DIRECTOR,
                CrmRoleLevelUtils.LEVEL_MANAGER,
                CrmRoleLevelUtils.LEVEL_TEAM_LEAD));
        if (mgmt != null) { allMgmt.addAll(mgmt); }
        // 本『部』子树内的管理层
        for (Long uid : userMapper.selectUserIdsByDeptIdAndChildren(buDeptId))
        {
            if (allMgmt.contains(uid)) { result.add(uid); }
        }
        return result;
    }

    /**
     * 求 deptId 所属的「部」部门ID（根 {@link #ROOT_DEPT_ID} 的直接下级，如客服一部 200 / 客服二部 201）。
     * 用作部门隔离边界。deptId 在根或更高、或无法判定时返回 {@code null}。
     */
    private static Long businessUnitDeptId(Long deptId)
    {
        if (deptId == null || ROOT_DEPT_ID.equals(deptId))
        {
            return null;
        }
        SysDeptMapper deptMapper = SpringUtils.getBean(SysDeptMapper.class);
        SysDept dept = deptMapper.selectDeptById(deptId);
        if (dept == null || dept.getAncestors() == null || dept.getAncestors().isEmpty())
        {
            return deptId;
        }
        String[] parts = dept.getAncestors().split(",");
        for (int i = 0; i < parts.length; i++)
        {
            if (String.valueOf(ROOT_DEPT_ID).equals(parts[i].trim()))
            {
                // 『部』= 根的下一级；若 dept 本身就是根的直接子级，则 dept 即为『部』
                return (i + 1 < parts.length) ? Long.parseLong(parts[i + 1].trim()) : deptId;
            }
        }
        return deptId;
    }

    /**
     * 计算当前登录用户「可见」的 user_id 列表（视图范围，按部门垂直隔离）。
     * <ul>
     *   <li>总监 —— 全部在职用户（跨部看全部）</li>
     *   <li>经理 / 组长 —— 本人及本组下属（含员工） ∪ 同部管理层 ∪ 全部总监</li>
     *   <li>普通员工 / 无部门 —— 仅本人</li>
     * </ul>
     */
    private static List<Long> getViewableUserIds(SysUser currentUser, Long deptId)
    {
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        String level = CrmRoleLevelUtils.getRoleLevel(currentUser);
        if (CrmRoleLevelUtils.LEVEL_DIRECTOR.equals(level))
        {
            List<Long> all = new ArrayList<>();
            for (Map<String, Object> b : userMapper.selectAllActiveUserBriefs())
            {
                Object uid = b.get("userId");
                if (uid instanceof Number) { all.add(((Number) uid).longValue()); }
            }
            return all.isEmpty() ? Collections.singletonList(currentUser.getUserId()) : all;
        }
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(level) || deptId == null)
        {
            return Collections.singletonList(currentUser.getUserId());
        }
        // 经理 / 组长：本组下属 ∪ 同部管理层(+总监)
        Set<Long> view = new HashSet<>(userMapper.selectUserIdsByDeptIdAndChildren(deptId));
        view.addAll(deptScopedWritableManagement(deptId));
        view.add(currentUser.getUserId());
        return new ArrayList<>(view);
    }

    /** 客服二部部门ID（含子部门 303/304，由 selectUserIdsByDeptIdAndChildren 递归覆盖） */
    private static final Long CUSTOMER_SERVICE_2_DEPT_ID = 201L;

    /**
     * 获取客服二部（dept_id=201 及其所有子部门）全部成员的 user_id 集合。
     * 供模块 G 源数据导入做"责任人是否属客服二部"的行筛选。
     * 返回空集合表示无成员或查询失败。
     */
    public static Set<Long> getCustomerService2UserIds()
    {
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        List<Long> ids = userMapper.selectUserIdsByDeptIdAndChildren(CUSTOMER_SERVICE_2_DEPT_ID);
        return (ids == null || ids.isEmpty()) ? Collections.emptySet() : new HashSet<>(ids);
    }
}
