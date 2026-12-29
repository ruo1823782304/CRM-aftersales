package com.ruoyi.system.service;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Set;
import java.time.LocalDate;
import java.time.DayOfWeek;
import java.time.temporal.TemporalAdjusters;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.domain.CrmMarketPromotion;
import com.ruoyi.system.mapper.CrmMarketPromotionMapper;
import com.ruoyi.system.utils.CrmBusinessPromotionPermissionUtils;
import com.ruoyi.system.utils.CrmDashboardQueryScope;
import com.ruoyi.system.utils.CrmDashboardYearScope;

@Service
public class CrmMarketPromotionService
{
    @Autowired private CrmMarketPromotionMapper mapper;
    @Autowired(required = false) private CrmFieldMaintenanceService fieldMaintenance;

    /** 看板与明细复用列表的数据权限；期间只取真实跟进日期，不用导入/修改时间代替。 */
    public List<Map<String, Object>> dashboardRows(Map<String, String> filters)
    {
        Map<String, String> selected = filters == null ? Map.of() : filters;
        String period = selected.getOrDefault("period", "all");
        if (!Set.of("all", "week", "month", "year").contains(period)) throw new ServiceException("统计期间无效");
        var query = new CrmMarketPromotion();
        CrmBusinessPromotionPermissionUtils.applyReadScope(query);
        Map<String, Object> scope = new LinkedHashMap<>();
        if (query.getParams().containsKey("responsibleUserIdScope")) scope.put("userIds", query.getParams().get("responsibleUserIdScope"));
        if (query.getParams().containsKey("responsibleScope")) scope.put("names", query.getParams().get("responsibleScope"));
        CrmDashboardQueryScope.apply(scope);
        if (scope.containsKey("userIds")) query.getParams().put("responsibleUserIdScope", scope.get("userIds"));
        if (scope.containsKey("names")) query.getParams().put("responsibleScope", scope.get("names"));
        LocalDate today = CrmDashboardYearScope.today();
        LocalDate friday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        List<Map<String, Object>> result = new ArrayList<>();
        // ponytail: 授权范围内逐条解析多行跟进日期；单用户可见记录超过万条时改为独立跟进明细表并在数据库聚合。
        for (CrmMarketPromotion source : mapper.selectList(query))
        {
            if (!CrmDashboardQueryScope.matchesCompleted(source.getResponsibleUserId(), Map.of(
                    "客户名称", text(source.getInstitutionName()), "客户经理", text(source.getServiceManager())), "客户经理")) continue;
            var row = new LinkedHashMap<String, Object>();
            var bean = new BeanWrapperImpl(source);
            for (String key : CrmMarketPromotion.FIELDS) row.put(key, bean.getPropertyValue(key));
            row.put("id", source.getId());
            row.put("customerName", text(source.getInstitutionName()));
            row.put("customerIntention", text(source.getCustomerIntention()).isEmpty() ? "未填写" : source.getCustomerIntention().trim());
            row.put("promotionProduct", text(source.getPromotionProduct()));
            List<LocalDate> dates = new ArrayList<>();
            if (source.getFollowDates() != null && !source.getFollowDates().isBlank())
                for (String value : source.getFollowDates().split("\\R"))
                {
                    try { dates.add(CrmExcelDates.parse(value, "跟进时间").toInstant().atZone(CrmExcelDates.ZONE).toLocalDate()); }
                    catch (RuntimeException error) { throw new ServiceException("市场推广【" + source.getPromotionProduct() + " / " + source.getInstitutionName() + "】跟进时间无效：" + value); }
                }
            row.put("allFollowUpCount", dates.size());
            row.put("weekFollowUpCount", dates.stream().filter(date -> !date.isBefore(friday.minusDays(7)) && date.isBefore(friday)).count());
            row.put("monthFollowUpCount", dates.stream().filter(date -> date.getYear() == today.getYear() && date.getMonth() == today.getMonth()).count());
            row.put("yearFollowUpCount", dates.stream().filter(date -> date.getYear() == CrmDashboardYearScope.year()).count());
            row.put("followUpCount", row.get(period + "FollowUpCount"));
            if (!"all".equals(period) && ((Number)row.get("followUpCount")).longValue() == 0) continue;
            if (List.of("promotionProduct", "customerIntention", "customerName").stream().anyMatch(key -> selected.containsKey(key)
                    && !Objects.equals(row.get(key), selected.get(key)))) continue;
            result.add(row);
        }
        return result;
    }

    public Map<String, Object> dashboardOverview()
    {
        List<Map<String, Object>> rows = dashboardRows(Map.of());
        List<Map<String, Object>> periods = new ArrayList<>(), analysis = new ArrayList<>();
        List<String> dimensions = List.of("promotionProduct", "customerIntention", "customerName");
        for (String period : List.of("all", "week", "month", "year"))
        {
            Map<List<String>, List<Map<String, Object>>> groups = new LinkedHashMap<>();
            for (Map<String, Object> original : rows)
            {
                long count = ((Number) original.get(period + "FollowUpCount")).longValue();
                if (!"all".equals(period) && count == 0) continue;
                Map<String, Object> row = new LinkedHashMap<>(original); row.put("followUpCount", count);
                for (int depth = 0; depth <= dimensions.size(); depth++)
                {
                    List<String> key = dimensions.subList(0, depth).stream().map(field -> text(row.get(field))).toList();
                    groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
                }
            }
            Map<String, Object> total = summarizeDashboardRows(groups.getOrDefault(List.of(), List.of()));
            total.put("period", period); periods.add(total);
            groups.forEach((key, records) -> {
                if (key.isEmpty()) return;
                Map<String, Object> group = summarizeDashboardRows(records); group.put("period", period);
                for (int i = 0; i < key.size(); i++) group.put(dimensions.get(i), key.get(i));
                analysis.add(group);
            });
        }
        return Map.of("keyMetrics", periods.get(0), "periodStats", periods, "analysisStats", analysis,
                "generatedAt", java.time.LocalDateTime.now(CrmExcelDates.ZONE).toString());
    }

    public static Map<String, Object> summarizeDashboardRows(List<Map<String, Object>> rows)
    {
        Map<String, Object> total = new LinkedHashMap<>();
        total.put("recordCount", rows.size());
        total.put("customerCount", rows.stream().map(row -> text(row.get("customerName"))).filter(value -> !value.isEmpty()).distinct().count());
        total.put("productCount", rows.stream().map(row -> text(row.get("promotionProduct"))).filter(value -> !value.isEmpty()).distinct().count());
        total.put("followUpCount", rows.stream().mapToLong(row -> ((Number)row.get("followUpCount")).longValue()).sum());
        return total;
    }

    private static String text(Object value) { return Objects.toString(value, "").trim(); }

    @Transactional
    public int save(CrmMarketPromotion row)
    {
        throw new ServiceException("旧市场推广已停止写入，请使用市场调研推广");
    }

    @Transactional
    public int importUpsert(CrmMarketPromotion row)
    {
        throw new ServiceException("旧市场推广已停止写入，请使用市场调研推广");
    }

    @Transactional
    public int delete(Long[] ids)
    {
        throw new ServiceException("旧市场推广已停止写入，请使用市场调研推广");
    }

    public void validate(CrmMarketPromotion row)
    {
        var bean = new BeanWrapperImpl(row);
        int[] limits = {200, 200, 100, 200, 200, 200, 100, 200, 100, 20, 10000, 2000, 20, 200, 100, 2000, 2000, 0, 100};
        for (int i = 0; i < CrmMarketPromotion.FIELDS.length; i++)
        {
            String key = CrmMarketPromotion.FIELDS[i];
            if (!(bean.getPropertyValue(key) instanceof String text)) continue;
            text = text.trim();
            if (!List.of("followDates", "followProgress").contains(key)) bean.setPropertyValue(key, text.isEmpty() ? null : text);
            Excel excel = column(key);
            if (text.codePointCount(0, text.length()) > limits[i]) throw new ServiceException(excel.name() + "不能超过" + limits[i] + "个字符");
            if (excel.combo().length > 0 && !text.isEmpty()
                && !(fieldMaintenance != null && fieldMaintenance.validateConfigured("marketPromotion", key, text))
                && !Arrays.asList(excel.combo()).contains(text))
                throw new ServiceException(excel.name() + "请选择：" + String.join("、", excel.combo()));
        }
        if (row.getPromotionProduct() == null) throw new ServiceException("推广产品不能为空");
        if (row.getInstitutionName() == null) throw new ServiceException("机构名称不能为空");
        if (row.getCommunicationCount() != null)
        {
            try
            {
                int count = row.getCommunicationCount().intValueExact();
                if (count < 0) throw new ArithmeticException();
            }
            catch (ArithmeticException e) { throw new ServiceException("沟通次数必须为0至2147483647之间的整数"); }
        }
        normalizeFollowUps(row);
    }

    /** 一条业务记录内逐行配对；不裁掉进度末尾的空行，以免挪动日期对应关系。 */
    static void normalizeFollowUps(CrmMarketPromotion row)
    {
        String dates = row.getFollowDates();
        String progress = row.getFollowProgress();
        if (dates == null || dates.isBlank())
        {
            if (progress != null && !progress.isBlank()) throw new ServiceException("填写跟进进度时，请填写对应的跟进时间");
            row.setFollowDates(null); row.setFollowProgress(null); return;
        }
        String[] dateLines = dates.split("\\R", -1);
        String[] progressLines = progress == null || progress.isEmpty() ? new String[dateLines.length] : progress.split("\\R", -1);
        if (dateLines.length != progressLines.length) throw new ServiceException("跟进时间有" + dateLines.length
            + "行，跟进进度有" + progressLines.length + "行，请按每行一组对应填写");
        var format = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
        format.setTimeZone(java.util.TimeZone.getTimeZone(CrmExcelDates.ZONE));
        for (int i = 0; i < dateLines.length; i++)
        {
            Date date = CrmExcelDates.parse(dateLines[i], "跟进时间第" + (i + 1) + "项");
            if (date == null) throw new ServiceException("跟进时间第" + (i + 1) + "项不能为空");
            dateLines[i] = format.format(date);
            progressLines[i] = progressLines[i] == null ? "" : progressLines[i].trim();
        }
        row.setFollowDates(String.join("\n", dateLines));
        row.setFollowProgress(String.join("\n", progressLines));
    }

    public static Excel column(String key)
    {
        try { return CrmMarketPromotion.class.getDeclaredField(key).getAnnotation(Excel.class); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
