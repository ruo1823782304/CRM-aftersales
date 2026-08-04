package com.ruoyi.system.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysUserMapper;

/**
 * CRM 负责人与用户映射工具。
 */
public class CrmResponsibleUserUtils
{
    private CrmResponsibleUserUtils()
    {
    }

    public static Long resolveUserIdByNickName(String nickName)
    {
        if (StringUtils.isEmpty(nickName))
        {
            return null;
        }
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        SysUser user = userMapper.selectUserByNickName(nickName.trim());
        if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag()))
        {
            return null;
        }
        return user.getUserId();
    }

    /** 将负责人文本中的多个姓名映射为全部有效用户ID；不存在的用户直接忽略。 */
    public static List<Long> resolveUserIdsByOwnerText(String ownerText)
    {
        if (StringUtils.isEmpty(ownerText)) return Collections.emptyList();
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        return resolveUserIds(ownerText, userMapper.selectAllActiveUserBriefs());
    }

    static List<Long> resolveUserIds(String ownerText, List<Map<String, Object>> activeUsers)
    {
        if (StringUtils.isEmpty(ownerText) || activeUsers == null || activeUsers.isEmpty())
            return Collections.emptyList();
        Map<String, Long> userIdsByName = new LinkedHashMap<>();
        for (Map<String, Object> user : activeUsers)
        {
            Object id = user.get("userId");
            Object name = user.get("nickName");
            if (id instanceof Number && name != null && !name.toString().trim().isEmpty())
                userIdsByName.put(name.toString().trim(), ((Number) id).longValue());
        }
        String trimmed = ownerText.trim();
        Long exactUserId = userIdsByName.get(trimmed);
        if (exactUserId != null) return Collections.singletonList(exactUserId);

        Set<Long> resolved = new LinkedHashSet<>();
        for (String name : trimmed.split("[\\s,，、;；/|]+"))
        {
            Long userId = userIdsByName.get(name.trim());
            if (userId != null) resolved.add(userId);
        }
        return new ArrayList<>(resolved);
    }

    public static String joinUserIds(Collection<Long> userIds)
    {
        if (userIds == null || userIds.isEmpty()) return null;
        return userIds.stream().filter(java.util.Objects::nonNull).distinct()
            .map(String::valueOf).collect(Collectors.joining(","));
    }

    public static Set<Long> parseUserIds(String value)
    {
        Set<Long> result = new LinkedHashSet<>();
        if (StringUtils.isEmpty(value)) return result;
        for (String part : value.split(","))
        {
            try { result.add(Long.valueOf(part.trim())); }
            catch (NumberFormatException ignored) { }
        }
        return result;
    }

    public static boolean isAnyUserInScope(Set<Long> scope, String userIds, Long legacyUserId)
    {
        if (scope == null) return true;
        Set<Long> owners = parseUserIds(userIds);
        if (owners.isEmpty() && legacyUserId != null) owners.add(legacyUserId);
        return owners.stream().anyMatch(scope::contains);
    }
}
