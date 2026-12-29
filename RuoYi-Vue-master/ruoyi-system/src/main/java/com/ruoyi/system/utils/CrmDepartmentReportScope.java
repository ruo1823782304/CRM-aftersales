package com.ruoyi.system.utils;

import java.util.*;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysUserMapper;

/** 仅供部门汇报读取使用，请求结束必须 close，不能扩大账号本身的数据权限。 */
public final class CrmDepartmentReportScope implements AutoCloseable
{
    private static final ThreadLocal<Set<Long>> USERS = new ThreadLocal<>();

    public CrmDepartmentReportScope(Set<Long> ids)
    {
        if (active()) throw new IllegalStateException("汇报范围不允许嵌套");
        USERS.set(Set.copyOf(ids));
    }

    public static boolean active() { return USERS.get() != null; }
    public static Set<Long> userIds() { return new HashSet<>(USERS.get()); }

    public static boolean apply(BaseEntity query)
    {
        if (!active()) return false;
        List<Long> ids = new ArrayList<>(USERS.get());
        if (ids.isEmpty()) ids.add(-1L);
        List<String> names = SpringUtils.getBean(SysUserMapper.class).selectNickNamesByUserIds(ids);
        query.getParams().put("responsibleUserIdScope", ids);
        query.getParams().put("responsibleScope", names == null || names.isEmpty() ? List.of("__IMPOSSIBLE__") : names);
        return true;
    }

    @Override public void close() { USERS.remove(); }
}
