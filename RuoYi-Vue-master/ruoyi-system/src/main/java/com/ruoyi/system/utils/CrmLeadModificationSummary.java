package com.ruoyi.system.utils;

import com.alibaba.fastjson2.JSON;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.domain.CrmBusinessLead;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 线索逐次修改提醒；所有可读责任人查看相同的近10天记录。 */
public final class CrmLeadModificationSummary
{
    private static final Set<String> LEVELS = Set.of("admin", "sysadmin", "data_entry", "director", "manager", "team_lead", "staff");
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");
    private CrmLeadModificationSummary() {}

    public static String currentLevel()
    {
        return level(CrmRoleLevelUtils.getCurrentResolvedUser());
    }

    public static String level(SysUser user)
    {
        if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag())) return "";
        if (user.isAdmin()) return "admin";
        if (user.getRoles() == null || user.getRoles().stream().noneMatch(role -> "0".equals(role.getStatus())
            && LEVELS.contains(Objects.toString(role.getRoleKey(), "")))) return "";
        return CrmRoleLevelUtils.getRoleLevel(user);
    }

    public static Map<String, Object> visible(String json, String viewer)
    {
        return visible(json, viewer, LocalDate.now(CRM_ZONE));
    }

    public static Map<String, Object> visible(String json, String viewer, LocalDate today)
    {
        Map<String, Object> stored = read(json);
        Map<String, Object> result = new LinkedHashMap<>();
        if (!LEVELS.contains(viewer)) return result;
        stored.forEach((key, value) -> {
            if (!(value instanceof Map<?, ?> summary)) return;
            String modifiedAt = Objects.toString(summary.get("modifiedAt"), "");
            if (modifiedAt.length() < 10) return;
            try {
                LocalDate date = LocalDate.parse(modifiedAt.substring(0, 10));
                if (!date.isAfter(today) && !date.isBefore(today.minusDays(9))) result.put(key, value);
            } catch (java.time.format.DateTimeParseException ignored) { /* 无法确定日期的旧摘要不冒充近期改动。 */ }
        });
        return result;
    }

    public static String version(Map<String, Object> summaries)
    {
        if (summaries.isEmpty()) return null;
        // 过期旧记录退出窗口不算新改动；只有最新一次修改决定未读版本。
        var latest = summaries.entrySet().stream().max(Comparator
            .comparingLong((Map.Entry<String, Object> entry) -> revision(entry.getValue()))
            .thenComparing(entry -> Objects.toString(((Map<?, ?>) entry.getValue()).get("modifiedAt"), ""))
            .thenComparing(Map.Entry::getKey)).orElseThrow();
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(
                JSON.toJSONBytes(Map.of(latest.getKey(), latest.getValue()), com.alibaba.fastjson2.JSONWriter.Feature.SortMapEntriesByKeys)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** null 表示无实际业务变化；调用者须持有该线索行锁并使用持久化后的记录。 */
    public static String merge(CrmBusinessLead before, CrmBusinessLead after, String level, SysUser actor, String... automaticFields)
    {
        if (before == null || after == null || actor == null || !LEVELS.contains(level) || "admin".equals(level)
            || ("data_entry".equals(level) && Long.valueOf(201L).equals(CrmDataScopeUtils.businessUnitDeptId(actor.getDeptId())))) return null;
        List<Map<String, Object>> changes = changes(before, after, automaticFields);
        if (changes.isEmpty()) return null;
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("version", UUID.randomUUID().toString());
        summary.put("userId", actor.getUserId());
        summary.put("userName", actor.getNickName() == null ? actor.getUserName() : actor.getNickName());
        summary.put("roleLevel", level);
        summary.put("modifiedAt", LocalDateTime.now(CRM_ZONE).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        summary.put("changes", changes);
        Map<String, Object> stored = visible(before.getLeaderSummaryJson(), level);
        summary.put("revision", stored.values().stream().mapToLong(CrmLeadModificationSummary::revision).max().orElse(0) + 1);
        stored.put((String) summary.get("version"), summary);
        return JSON.toJSONString(stored);
    }

    private static long revision(Object value)
    {
        Object revision = value instanceof Map<?, ?> summary ? summary.get("revision") : null;
        return revision instanceof Number number ? number.longValue() : 0;
    }

    public static List<Map<String, Object>> changes(CrmBusinessLead before, CrmBusinessLead after, String... automaticFields)
    {
        Set<String> ignored = Set.of(automaticFields);
        List<Map<String, Object>> changes = new ArrayList<>();
        try
        {
            for (Field field : CrmBusinessLead.class.getDeclaredFields())
            {
                Excel excel = field.getAnnotation(Excel.class);
                String label = excel == null ? switch (field.getName()) {
                    case "contractSigned" -> "是否签署合同";
                    case "contractCustomer" -> "合同客户";
                    case "contractProduct" -> "合同产品";
                    default -> null;
                } : excel.name();
                if (label == null || ignored.contains(field.getName())
                    || Set.of("signingDeadline", "signingRemainingDays").contains(field.getName())) continue;
                field.setAccessible(true);
                String oldValue = before == null ? null : value(field.get(before)), newValue = value(field.get(after));
                if (Objects.equals(oldValue, newValue)) continue;
                Map<String, Object> change = new LinkedHashMap<>();
                change.put("field", field.getName());
                change.put("label", label);
                change.put("before", oldValue);
                change.put("after", newValue);
                changes.add(change);
            }
        }
        catch (IllegalAccessException e) { throw new IllegalStateException("无法读取线索修改字段", e); }
        return changes;
    }

    private static Map<String, Object> read(String json)
    {
        return json == null || json.isBlank() ? new LinkedHashMap<>() : new LinkedHashMap<>(JSON.parseObject(json));
    }

    private static String value(Object value)
    {
        if (value == null) return null;
        if (value instanceof BigDecimal amount) return amount.stripTrailingZeros().toPlainString();
        if (value instanceof Date date) return CrmExcelDates.format(date);
        String text = value.toString().trim();
        return text.isEmpty() ? null : text;
    }
}
