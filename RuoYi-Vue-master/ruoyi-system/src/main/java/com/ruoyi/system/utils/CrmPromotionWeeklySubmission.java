package com.ruoyi.system.utils;

import com.alibaba.fastjson2.JSON;
import com.ruoyi.system.domain.CrmBusinessPromotion;
import com.ruoyi.system.domain.CrmMarketPromotion;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.util.*;

/** 使用相邻报告周最近一次成功提交的状态，缺报时不跨周比较。 */
public final class CrmPromotionWeeklySubmission
{
    private CrmPromotionWeeklySubmission() {}

    public static String previousWeek(String weekKey)
    {
        LocalDate monday = LocalDate.parse(weekKey + "-1", DateTimeFormatter.ISO_WEEK_DATE).minusWeeks(1);
        return String.format("%d-W%02d", monday.get(IsoFields.WEEK_BASED_YEAR), monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }

    public static String snapshot(List<CrmBusinessPromotion> rows)
    {
        Map<String, String> states = new TreeMap<>();
        for (CrmBusinessPromotion row : rows) states.put(row.getId().toString(), Objects.toString(row.getFollowStatus(), ""));
        return JSON.toJSONString(states);
    }

    public static List<Map<String, Object>> reminders(List<CrmBusinessPromotion> rows, String previousSnapshot)
    {
        List<Map<String, Object>> result = new ArrayList<>();
        if (previousSnapshot == null || previousSnapshot.isBlank()) return result;
        Map<String, Object> previous = JSON.parseObject(previousSnapshot);
        for (CrmBusinessPromotion row : rows)
        {
            String status = Objects.toString(row.getFollowStatus(), "");
            if ("客服跟进".equals(status) && status.equals(previous.get(row.getId().toString())))
                result.add(Map.of("id", row.getId(), "publicationName", Objects.toString(row.getPublicationName(), ""),
                    "customerName", Objects.toString(row.getCustomerName(), ""), "productName", Objects.toString(row.getProductName(), ""), "followStatus", status));
        }
        result.sort(Comparator.comparing(row -> (Long) row.get("id")));
        return result;
    }

    public static List<Map<String, Object>> marketReminders(List<CrmMarketPromotion> rows, java.util.function.Predicate<String> leadExists)
    {
        List<Map<String, Object>> result = new ArrayList<>();
        Map<String, Boolean> checked = new HashMap<>();
        // ponytail: 每个不同编号一次查询；提交中编号达到数千个时改为批量存在性查询。
        for (CrmMarketPromotion row : rows)
        {
            String number = Objects.toString(row.getLeadNumber(), "").trim();
            if (number.isEmpty() || checked.computeIfAbsent(number, leadExists::test)) continue;
            result.add(Map.of("id", row.getId(), "publicationName", "市场推广",
                "customerName", Objects.toString(row.getInstitutionName(), ""), "productName", Objects.toString(row.getPromotionProduct(), ""),
                "message", "线索编号【" + number + "】在线索跟进中不存在，请核对；确认后仍可继续提交"));
        }
        return result;
    }
}
