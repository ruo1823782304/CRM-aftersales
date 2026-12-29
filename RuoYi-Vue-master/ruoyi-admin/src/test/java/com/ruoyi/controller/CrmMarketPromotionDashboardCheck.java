package com.ruoyi.system.controller;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import com.ruoyi.system.domain.CrmMarketPromotion;
import com.ruoyi.system.mapper.CrmMarketPromotionMapper;
import com.ruoyi.system.service.CrmMarketPromotionService;
import com.ruoyi.system.service.impl.CrmDashboardDetailServiceImpl;
import com.ruoyi.system.utils.CrmDashboardQueryScope;
import com.ruoyi.system.utils.CrmDashboardYearScope;
import static com.ruoyi.system.controller.CrmContractWorkspaceCheck.*;

/** Real overview -> classification -> detail paths, no server or business database writes. */
public class CrmMarketPromotionDashboardCheck
{
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception
    {
        CrmContractWorkspaceCheck.main(new String[0]);
        LocalDate today = CrmDashboardYearScope.today();
        LocalDate friday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        List<CrmMarketPromotion> rows = new ArrayList<>(List.of(
            row(1, "产品A", "客户甲", "有意向", 4L, friday.minusDays(7) + " 00:00:00.000\n" + friday.minusDays(1) + " 23:59:59.999"),
            row(2, "产品B", "客户甲", "无意向", 4L, null),
            row(3, "产品A", "客户乙", null, 5L, friday + " 00:00:00.000"),
            row(4, "产品外", "外部门客户", "有意向", 8L, today + "\n" + today),
            row(5, "产品C", "本月客户", "不确定", 4L, today.withDayOfMonth(1) + "\n" + today.withDayOfMonth(1)),
            row(6, "产品历史", "闰年客户", "有意向", 4L, "2024-02-29 15:30:00.123")
        ));
        var service = new CrmMarketPromotionService();
        set(service, "mapper", proxy(CrmMarketPromotionMapper.class, (p,m,a) -> {
            require(m.getName().equals("selectList"), "reuse market list source only");
            var query = (CrmMarketPromotion)a[0];
            var owners = (Collection<Long>)query.getParams().get("responsibleUserIdScope");
            return rows.stream().filter(row -> owners == null || owners.contains(row.getResponsibleUserId())).toList();
        }));
        var details = new CrmDashboardDetailServiceImpl(); set(details, "marketPromotionService", service);
        var controller = new CrmDashboardController(); set(controller, "marketPromotionService", service); set(controller, "dashboardDetailService", details);
        login(1);
        var overview = (Map<String,Object>)controller.overview("market_promotion", Map.of()).get("data");
        var periods = (List<Map<String,Object>>)overview.get("periodStats");
        eq(((Map<?,?>)overview.get("keyMetrics")).get("customerCount"), 5, "customers deduplicate across products, including rows without dates");
        eq(((Map<?,?>)overview.get("keyMetrics")).get("recordCount"), 6, "all market records included");
        for (String period : List.of("all", "week", "month", "year"))
        {
            var filters = Map.of("period", period);
            var selected = details.getDetailRows("market_promotion", "market_promotion_followup", filters);
            var total = periods.stream().filter(row -> period.equals(row.get("period"))).findFirst().orElseThrow();
            var classified = (Map<?,?>)controller.classification("market_promotion", "market_promotion_followup", filters).get("data");
            require(total.get("recordCount").equals(((Map<?,?>)classified.get("total")).get("recordCount")), "overview/classification record totals reconcile");
            eq(total.get("recordCount"), selected.size(), "overview/detail records reconcile");
            eq(total.get("followUpCount"), selected.stream().mapToLong(row -> ((Number)row.get("followUpCount")).longValue()).sum(), "period follow-up counts reconcile");
            for (var group : (List<Map<String,Object>>)classified.get("rows")) {
                var drill = new HashMap<>(filters); drill.put("drillField", "promotionProduct"); drill.put("drillValue", group.get("value").toString());
                eq(group.get("recordCount"), details.getDetailRows("market_promotion", "market_promotion_followup", drill).size(), "product drill stays in the same period");
            }
        }
        var week = details.getDetailRows("market_promotion", "market_promotion_followup", Map.of("period", "week"));
        require(week.stream().anyMatch(row -> row.get("id").equals(1L)), "Friday start included, previous Thursday 23:59 included");
        require(week.stream().noneMatch(row -> row.get("id").equals(3L)), "Friday end excluded");
        eq(week.stream().filter(row -> row.get("id").equals(1L)).findFirst().orElseThrow().get("followUpCount"), 2, "all paired dates counted, not just the latest");
        var month = details.getDetailRows("market_promotion", "market_promotion_followup", Map.of("period", "month"));
        eq(month.stream().filter(row -> row.get("id").equals(5L)).findFirst().orElseThrow().get("followUpCount"), 2, "same-date follow-ups count as separate entries");
        require(month.stream().noneMatch(row -> row.get("id").equals(2L)), "undated rows excluded from period follow-ups");
        eq(details.getDetailRows("market_promotion", "market_promotion_followup", Map.of("period", "year", "dashboardYear", "2024")).size(), 1, "selected historical year includes leap day");
        eq(details.getDetailRows("market_promotion", "market_promotion_followup", Map.of("promotionProduct", "产品A", "customerIntention", "有意向", "customerName", "客户甲")).size(), 1, "product/intention/customer filters combine");
        require(details.getDetailColumns("market_promotion", "market_promotion_followup", Map.of()).containsKey("followDates"), "export columns come from market data");
        require(!details.getDetailColumns("market_promotion", "market_promotion_followup", Map.of()).containsKey("dealPrice"), "no invented deal price");
        var json = new tools.jackson.databind.ObjectMapper().writeValueAsString(overview);
        require(json.contains("analysisStats") && !json.contains("publicationName"), "actual HTTP Jackson 3 response uses plain values and market fields");
        for (long actorId : new long[]{3, 4, 7})
        {
            login(actorId);
            var visible = details.getDetailRows("market_promotion", "market_promotion_customers", Map.of());
            require(visible.stream().allMatch(row -> actorId == 7 ? row.get("id").equals(4L) : !row.get("id").equals(4L)), "same group/department scope as market list");
            var forged = details.getDetailRows("market_promotion", "market_promotion_customers", Map.of("dashboardUserId", actorId == 7 ? "4" : "8"));
            require(forged.isEmpty(), "forged external owner cannot widen permissions");
        }
        login(1);
        eq(details.getDetailRows("market_promotion", "market_promotion_customers", Map.of("dashboardUserId", "4", "dashboardKeyword", "客户甲")).size(), 2, "selected owner and customer search preserved");
        try { details.getDetailRows("market_promotion", "market_promotion_followup", Map.of("period", "invalid")); throw new AssertionError("invalid period accepted"); }
        catch (com.ruoyi.common.exception.ServiceException expected) { }
        rows.get(0).setFollowDates("2026-02-30");
        try { details.getDetailRows("market_promotion", "market_promotion_customers", Map.of()); throw new AssertionError("invalid date silently counted"); }
        catch (com.ruoyi.common.exception.ServiceException expected) { require(expected.getMessage().contains("客户甲"), "invalid date identifies source record"); }
        require(!CrmDashboardQueryScope.active(), "query scope released after errors");
        System.out.println("PASS: market table overview/classification/detail/export schema; real follow-up periods, deduplication, permissions, filters and Jackson 3.");
    }

    private static CrmMarketPromotion row(long id, String product, String customer, String intention, Long owner, String dates)
    {
        var row = new CrmMarketPromotion(); row.setId(id); row.setPromotionProduct(product); row.setInstitutionName(customer);
        row.setCustomerIntention(intention); row.setResponsibleUserId(owner); row.setServiceManager("人员" + owner);
        row.setFollowDates(dates); row.setFollowProgress(dates == null ? null : "实际跟进记录"); return row;
    }
}
