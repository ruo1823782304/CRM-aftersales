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
        SysUser user = userMapper.selectRetainedUserByNickName(nickName.trim());
        if (user == null || !"0".equals(user.getDelFlag()))
        {
            return null;
        }
        return user.getUserId();
    }

    /** 将负责人文本中的多个姓名映射为全部未删除用户ID；停用账号仍保留业务数据归属。 */
    public static List<Long> resolveUserIdsByOwnerText(String ownerText)
    {
        if (StringUtils.isEmpty(ownerText)) return Collections.emptyList();
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        return resolveUserIds(ownerText, userMapper.selectAllRetainedUserBriefs());
    }

    /** 将多个负责人字段合并解析为一个去重、有序的用户ID集合。 */
    public static List<Long> resolveUserIdsByOwnerTexts(String... ownerTexts)
    {
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        return resolveUserIds(userMapper.selectAllRetainedUserBriefs(), ownerTexts);
    }

    /** 使用已加载的用户列表解析多个负责人字段，便于批量处理时避免逐行查询用户表。 */
    public static List<Long> resolveUserIds(List<Map<String, Object>> retainedUsers, String... ownerTexts)
    {
        if (ownerTexts == null || ownerTexts.length == 0) return Collections.emptyList();
        Set<Long> resolved = new LinkedHashSet<>();
        for (String ownerText : ownerTexts)
        {
            resolved.addAll(resolveUserIds(ownerText, retainedUsers));
        }
        return new ArrayList<>(resolved);
    }

    static List<Long> resolveUserIds(String ownerText, List<Map<String, Object>> retainedUsers)
    {
        if (StringUtils.isEmpty(ownerText) || retainedUsers == null || retainedUsers.isEmpty())
            return Collections.emptyList();
        Map<String, Long> userIdsByName = new LinkedHashMap<>();
        for (Map<String, Object> user : retainedUsers)
        {
            Object id = user.get("userId");
            Object name = user.get("nickName");
            if (id instanceof Number && name != null && !name.toString().trim().isEmpty())
            {
                String owner = name.toString().trim();
                Long userId = ((Number)id).longValue();
                userIdsByName.put(owner, userIdsByName.containsKey(owner)
                    && !java.util.Objects.equals(userIdsByName.get(owner), userId) ? null : userId);
            }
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

    /** 判断给定姓名集合是否精确出现在任一多人负责人字段中。 */
    public static boolean isAnyOwnerNameInScope(Collection<String> scopeNames, String... ownerTexts)
    {
        if (scopeNames == null || scopeNames.isEmpty() || ownerTexts == null) return false;
        Set<String> normalizedScope = scopeNames.stream()
            .filter(java.util.Objects::nonNull)
            .map(String::trim)
            .filter(name -> !name.isEmpty())
            .collect(Collectors.toSet());
        if (normalizedScope.isEmpty()) return false;
        for (String ownerText : ownerTexts)
        {
            if (StringUtils.isEmpty(ownerText)) continue;
            String trimmed = ownerText.trim();
            if (normalizedScope.contains(trimmed)) return true;
            for (String name : trimmed.split("[\\s,，、;；/|]+"))
            {
                if (normalizedScope.contains(name.trim())) return true;
            }
        }
        return false;
    }
}
