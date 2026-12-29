package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmForecastData;
import com.ruoyi.system.mapper.CrmForecastDataMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** 直接运行 main；验证月度/累计下钻的实际金额匹配，不连接数据库。 */
public class CrmForecastDiffDetailTest
{
    public static void main(String[] args) throws Exception
    {
        SysUser admin = new SysUser();
        admin.setUserId(1L);
        admin.setUserName("admin");
        admin.setStatus("0");
        admin.setDelFlag("0");
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", proxy(SysUserMapper.class, (method, values) -> admin));
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new LoginUser(1L, 1L, admin, Set.of("*:*:*")), null, List.of()));
        try
        {
            CrmForecastData secondProduct = forecast(6, "已完成", "维护合同", "A", "50");
            secondProduct.setProductModule("产品A2");
            CrmCompletedData secondActual = completed(15, "A", "2026-11-01", "维护金额", "25");
            secondActual.setDataJson(secondActual.getDataJson().replace("产品A", "产品A2"));
            List<CrmForecastData> forecasts = List.of(
                forecast(1, "预测本月完成", "维护合同", "A", "300"),
                forecast(2, "已完成", "维护合同", "A", "100"),
                forecast(3, "已完成", "制度合同", "B", "200"),
                forecast(4, "已完成", "维护合同", "未匹配", "400"),
                forecast(5, "已完成", "维护合同", "零金额", "500"), secondProduct,
                forecast(7, "本月不可完成", "商务合同", "不可完成", "12.34"),
                forecast(8, null, "工单合同", "空状态", "-0.25"),
                forecast(9, "已完成", "未分类", "忽略类别", "999"),
                forecast(10, "预测本月完成", "制度包", "旧类别", "7.66"));
            CrmCompletedUpload current = upload(10, "共享快照");
            CrmCompletedUpload history = upload(20, "历史导入-2025");
            CrmForecastServiceImpl service = new CrmForecastServiceImpl();
            field(service, "dataMapper", proxy(CrmForecastDataMapper.class, (method, values) -> forecasts));
            field(service, "completedService", proxy(ICrmCompletedService.class, (method, values) -> switch (method) {
                case "getLatestCurrentUpload" -> current;
                case "getUploadList" -> List.of(current, history);
                case "getSheetData" -> {
                    boolean old = Long.valueOf(20).equals(values[0]);
                    yield switch ((String) values[1]) {
                        case "xinqian_standard" -> old
                            ? List.of(completed(21, "A", "2025-11-01", "维护金额", "70"),
                                completed(22, "上月", "2025-01-01", "维护金额", "20"))
                            : List.of(completed(11, "A", "2026-11-01", "维护金额", "85"),
                                completed(12, "上月", "2026-01-01", "维护金额", "40"),
                                completed(13, "零金额", "2026-11-01", "维护金额", "0"), secondActual);
                        case "xinqian_product" -> List.of(completed(old ? 23 : 14, "B",
                            old ? "2025/11/1 09:30:00" : "2026年11月1日", "售卖金额", old ? "90" : "180"));
                        case "xinqian_work_order" -> old
                            ? List.of(completed(24, "工单", "2025-11-30", "售卖金额", "30")) : List.of();
                        default -> List.of();
                    };
                }
                default -> null;
            }));
            for (String metric : List.of("monthForecast", "yearToDateForecast", "monthDiff", "diff"))
            {
                List<Map<String, Object>> rows = service.getDiffDetails(1L, "2026-11", null, metric, null, null);
                amount(row(rows, "forecast-1"), "predictedAmount", "300");
                if (row(rows, "forecast-1").get("actualAmount") != null) throw new AssertionError("未完成不能填实际金额");
                amount(row(rows, "forecast-2"), "actualAmount", "85");
                amount(row(rows, "forecast-3"), "actualAmount", "180");
                if (row(rows, "forecast-4").get("actualAmount") != null) throw new AssertionError("未匹配不能用预测金额兜底");
                amount(row(rows, "forecast-5"), "actualAmount", "0");
                amount(row(rows, "forecast-6"), "actualAmount", "25");
                if (metric.equals("yearToDateForecast") || metric.equals("diff"))
                    amount(row(rows, "history-xinqian_standard-12"), "actualAmount", "40");
            }
            for (String metric : List.of("lastYearMonthCompleted", "lastYearCompleted"))
            {
                List<Map<String, Object>> rows = service.getDiffDetails(1L, "2026-11", null, metric, null, null);
                amount(row(rows, "history-xinqian_standard-21"), "actualAmount", "70");
                amount(row(rows, "history-xinqian_product-23"), "actualAmount", "90");
                amount(row(rows, "history-xinqian_work_order-24"), "actualAmount", "30");
                if (rows.size() != (metric.equals("lastYearCompleted") ? 4 : 3)) throw new AssertionError("同期范围错误");
            }
            Map<String, Object> diff = service.getDiff(1L, "2026-11", null, null);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> categories = (List<Map<String, Object>>) diff.get("rows");
            List<?> total = (List<?>) diff.get("total");
            if (total.size() != 8 || !"2026年11月预测".equals(diff.get("monthForecastLabel")))
                throw new AssertionError("月份或列顺序错误");
            amount(Map.of("value", total.get(0)), "value", "1569.75");
            amount(Map.of("value", total.get(1)), "value", "1250");
            amount(Map.of("value", total.get(2)), "value", "319.75");
            amount(categories.stream().filter(row -> "制度包".equals(row.get("category"))).findFirst().orElseThrow(),
                "monthForecast", "207.66");
            amount(Map.of("value", total.get(3)), "value", "190");
            amount(Map.of("value", total.get(6)), "value", "210");
            List<String> metrics = List.of("monthForecast", "monthForecastDone", "monthForecastPending",
                "lastYearMonthCompleted", "monthDiff", "yearToDateForecast", "lastYearCompleted", "diff");
            for (String category : List.of("", "维护合同", "工单合同", "商务合同", "制度包"))
            {
                for (String metric : metrics)
                {
                    List<Map<String, Object>> details = service.getDiffDetails(1L, "2026-11", category, metric, null, null);
                    BigDecimal sum = details.stream().map(row -> (BigDecimal) row.get("amount"))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                    Object expected = category.isEmpty() ? total.get(metrics.indexOf(metric))
                        : categories.stream().filter(row -> category.equals(row.get("category"))).findFirst().orElseThrow().get(metric);
                    if (sum.compareTo((BigDecimal) expected) != 0) throw new AssertionError("汇总与下钻不一致: " + category + metric);
                    for (Map<String, Object> detail : details)
                    {
                        boolean done = "已完成".equals(detail.get("completeStatus"));
                        if (metric.equals("monthForecastDone") && !done || metric.equals("monthForecastPending") && done)
                            throw new AssertionError("完成状态筛选错误");
                    }
                }
            }
            for (String selectedMonth : List.of("2026-01", "2027-12"))
            {
                Map<String, Object> selected = service.getDiff(1L, selectedMonth, null, null);
                if (!selectedMonth.equals(selected.get("forecastMonth"))) throw new AssertionError("月份未传递");
            }
            var dateOf = CrmForecastServiceImpl.class.getDeclaredMethod("dateOf", String.class);
            dateOf.setAccessible(true);
            for (String date : List.of("2024/2/29", "2024.2.29", "20240229", "2024年2月29日", "2024-02-29 23:59:59"))
                if (!java.time.LocalDate.of(2024, 2, 29).equals(dateOf.invoke(null, date)))
                    throw new AssertionError("合法历史日期漏数：" + date);
            if (dateOf.invoke(null, " ") != null) throw new AssertionError("空白日期应保留空值");
            for (String date : List.of("2025/2/29", "2025-11-31", "2025-11-01 25:00:00"))
            {
                try { dateOf.invoke(null, date); throw new AssertionError("无效日期不能静默漏数：" + date); }
                catch (java.lang.reflect.InvocationTargetException error)
                {
                    if (!(error.getCause() instanceof IllegalArgumentException)) throw error;
                }
            }
            System.out.println("PASS: monthly split totals/details, cannot/blank/negative status, actual amounts and history");
        }
        finally { SecurityContextHolder.clearContext(); }
    }

    private static CrmForecastData forecast(long id, String status, String category, String contract, String amount)
    {
        CrmForecastData row = new CrmForecastData();
        row.setId(id); row.setSheetType("xinqian"); row.setCompleteStatus(status);
        row.setCategory(category); row.setContractNo(contract); row.setCustomerName("客户" + contract);
        row.setProductModule("产品" + contract); row.setDataJson("{\"预测维护金额\":\"" + amount
            + "\",\"关注标识\":\"" + ("已完成".equals(status) ? "本月不可完成" : "已完成") + "\"}");
        return row;
    }

    private static CrmCompletedData completed(long id, String contract, String date, String amountKey, String amount)
    {
        CrmCompletedData row = new CrmCompletedData(); row.setId(id);
        row.setDataJson("{\"合同编号\":\"%s\",\"客户名称\":\"客户%s\",\"产品名称\":\"产品%s\",\"签署时间\":\"%s\",\"%s\":\"%s\"}"
            .formatted(contract, contract, contract, date, amountKey, amount));
        return row;
    }

    private static CrmCompletedUpload upload(long id, String status)
    {
        CrmCompletedUpload upload = new CrmCompletedUpload(); upload.setId(id); upload.setStatus(status); return upload;
    }

    private static Map<String, Object> row(List<Map<String, Object>> rows, String id)
    {
        return rows.stream().filter(row -> id.equals(row.get("id"))).findFirst().orElseThrow();
    }

    private static void amount(Map<String, Object> row, String key, String expected)
    {
        if (!(row.get(key) instanceof BigDecimal actual) || actual.compareTo(new BigDecimal(expected)) != 0)
            throw new AssertionError(row.get("id") + "/" + key + ": " + row.get(key));
    }

    private static void field(Object target, String name, Object value) throws Exception
    {
        Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }

    private interface Handler { Object call(String method, Object[] args); }
    private static <T> T proxy(Class<T> type, Handler handler)
    {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
            (proxy, method, values) -> handler.call(method.getName(), values)));
    }
}
