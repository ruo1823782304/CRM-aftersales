package com.ruoyi.system.utils;

import java.util.ArrayList;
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
                        // 全部权限（系统管理员 sysadmin），不过滤
                        return;
                    }
                    if (role.getDataScope().compareTo(broadestScope) < 0)
                    {
                        broadestScope = role.getDataScope();
                    }
                }
            }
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

        // dept_id 为空时退化为仅本人
        if (deptId == null)
        {
            broadestScope = DATA_SCOPE_SELF;
        }

        // 读取前端传入的 dataScope 参数
        Object dataScopeObj = entity.getParams().get("dataScope");
        String requestedScope = (dataScopeObj != null) ? dataScopeObj.toString().trim() : "";

        List<Long> userIds;

        if ("self".equals(requestedScope))
        {
            // 前端请求仅本人，任何角色都允许
            userIds = Collections.singletonList(currentUser.getUserId());
        }
        else if (requestedScope.startsWith("dept:"))
        {
            // 前端请求指定部门
            Long requestedDeptId = Long.parseLong(requestedScope.substring(5));
            // 权限钳制：请求的部门必须在当前用户可见范围内
            if (isDeptWithinScope(deptId, requestedDeptId, broadestScope))
            {
                userIds = userMapper.selectUserIdsByDeptIdAndChildren(requestedDeptId);
            }
            else
            {
                // 无权限，返回空
                userIds = Collections.singletonList(-1L);
            }
        }
        else if (requestedScope.startsWith("user:"))
        {
            // 前端请求指定用户
            Long requestedUserId = Long.parseLong(requestedScope.substring(5));
            // 权限钳制：指定的用户必须在可见范围内
            List<Long> allowedIds = getAllowedUserIds(userMapper, currentUser, deptId, broadestScope);
            if (allowedIds == null || allowedIds.contains(requestedUserId))
            {
                userIds = Collections.singletonList(requestedUserId);
            }
            else
            {
                userIds = Collections.singletonList(-1L);
            }
        }
        else
        {
            // "all" 或空值 → 使用角色默认最大范围
            userIds = getAllowedUserIds(userMapper, currentUser, deptId, broadestScope);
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

        // admin 不过滤，返回全部用户
        if (currentUser.isAdmin())
        {
            return userMapper.selectAllActiveUserBriefs();
        }

        // 取最宽 data_scope
        String broadestScope = DATA_SCOPE_SELF;
        boolean hasAllScope = false;
        if (currentUser.getRoles() != null)
        {
            for (SysRole role : currentUser.getRoles())
            {
                if ("0".equals(role.getStatus()) && role.getDataScope() != null)
                {
                    if (DATA_SCOPE_ALL.equals(role.getDataScope()))
                    {
                        hasAllScope = true;
                        break;
                    }
                    if (role.getDataScope().compareTo(broadestScope) < 0)
                    {
                        broadestScope = role.getDataScope();
                    }
                }
            }
        }

        if (hasAllScope)
        {
            return userMapper.selectAllActiveUserBriefs();
        }

        // 仅本人 / 无角色 → 仅当前用户
        if (DATA_SCOPE_SELF.equals(broadestScope) || currentUser.getRoles() == null || currentUser.getRoles().isEmpty())
        {
            return userMapper.selectUserBriefsByUserIds(Collections.singletonList(currentUser.getUserId()));
        }

        Long deptId = currentUser.getDeptId();
        if (deptId == null)
        {
            return userMapper.selectUserBriefsByUserIds(Collections.singletonList(currentUser.getUserId()));
        }

        List<Long> userIds;
        switch (broadestScope)
        {
            case DATA_SCOPE_CUSTOM:
            case DATA_SCOPE_DEPT_AND_CHILD:
                userIds = userMapper.selectUserIdsByDeptIdAndChildren(deptId);
                break;
            case DATA_SCOPE_DEPT:
                userIds = userMapper.selectUserIdsByDeptId(deptId);
                break;
            default:
                userIds = Collections.singletonList(currentUser.getUserId());
        }

        if (userIds == null || userIds.isEmpty())
        {
            return Collections.emptyList();
        }
        return userMapper.selectUserBriefsByUserIds(userIds);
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

    /**
     * 检查请求的部门是否在当前用户的可见范围内
     */
    private static boolean isDeptWithinScope(Long userDeptId, Long requestedDeptId, String broadestScope)
    {
        if (userDeptId == null)
        {
            return false;
        }
        if (DATA_SCOPE_SELF.equals(broadestScope))
        {
            return false; // 仅本人不能按部门筛选
        }
        if (userDeptId.equals(requestedDeptId))
        {
            return true; // 本部门
        }
        // 检查 requestedDeptId 是否是 userDeptId 的子部门
        SysDeptMapper deptMapper = SpringUtils.getBean(SysDeptMapper.class);
        SysDept requestedDept = deptMapper.selectDeptById(requestedDeptId);
        if (requestedDept != null && requestedDept.getAncestors() != null)
        {
            return requestedDept.getAncestors().contains(String.valueOf(userDeptId));
        }
        return false;
    }
}
