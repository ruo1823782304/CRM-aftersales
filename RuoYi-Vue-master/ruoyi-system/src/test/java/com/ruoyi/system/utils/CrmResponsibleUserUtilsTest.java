package com.ruoyi.system.utils;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** 无测试框架依赖的线索多人归属解析测试。 */
public class CrmResponsibleUserUtilsTest
{
    public static void main(String[] args)
    {
        resolvesAllExistingUsersAndIgnoresUnknownNames();
        preservesExactNicknameContainingSpaces();
        serializesAndChecksMultiUserScope();
    }

    private static void resolvesAllExistingUsersAndIgnoresUnknownNames()
    {
        List<Long> userIds = CrmResponsibleUserUtils.resolveUserIds(
            "张三、李四；暂不存在", Arrays.asList(user(11L, "张三"), user(12L, "李四")));
        assertEquals(Arrays.asList(11L, 12L), userIds, "多人负责人识别");
    }

    private static void preservesExactNicknameContainingSpaces()
    {
        List<Long> userIds = CrmResponsibleUserUtils.resolveUserIds(
            "Zhang San", Arrays.asList(user(21L, "Zhang San"), user(22L, "Zhang")));
        assertEquals(Arrays.asList(21L), userIds, "含空格昵称精确识别");
    }

    private static void serializesAndChecksMultiUserScope()
    {
        String value = CrmResponsibleUserUtils.joinUserIds(Arrays.asList(31L, 32L, 31L));
        assertEquals("31,32", value, "责任人ID序列化");
        assertEquals(true, CrmResponsibleUserUtils.isAnyUserInScope(
            new HashSet<>(Arrays.asList(32L, 99L)), value, null), "任一责任人命中范围");
        assertEquals(false, CrmResponsibleUserUtils.isAnyUserInScope(
            new HashSet<>(Arrays.asList(99L)), value, null), "无人命中范围");
        assertEquals(true, CrmResponsibleUserUtils.isAnyUserInScope(null, null, null), "管理员不受限");
    }

    private static Map<String, Object> user(Long userId, String nickName)
    {
        Map<String, Object> user = new HashMap<>();
        user.put("userId", userId);
        user.put("nickName", nickName);
        return user;
    }

    private static void assertEquals(Object expected, Object actual, String label)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(label + "预期=" + expected + "，实际=" + actual);
    }
}
