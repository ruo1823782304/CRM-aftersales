package com.ruoyi.framework.web.service;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.ruoyi.common.filter.RepeatedlyRequestWrapper;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmProjectHandover;
import tools.jackson.databind.json.JsonMapper;

/** 直接运行 main；验证真实 HTTP 转换器前的日期边界，不连接服务或数据库。 */
public class CrmHttpBusinessDateCheck
{
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final CrmEditBodyAdvice ADVICE = new CrmEditBodyAdvice();
    public void handover(CrmProjectHandover row) {}
    public void contract(CrmContract row) {}

    public static void main(String[] args) throws Exception
    {
        for (String method : new String[]{"POST", "PUT"})
        {
            for (String text : new String[]{"2026-12-19", "2026/12/19", "2026.12.19", "20261219",
                "2026年12月19日", "２０２６－１２－１９", " 2026 / 12 / 19 ", "2026-12-19 12:34:56",
                "2026/12/19 12:34", "2026-12-19T12:34:56", "2026-12-19 12:34:56.123",
                "2026-12-19T04:34:56.123Z", "2026-12-19T12:34:56.123+08:00", "2024-2-29", "2026-1-2"})
            {
                var row = (CrmProjectHandover) read(method, "handover", JSON.writeValueAsString(Map.of(
                    "flowArriveTime", text, "flowHandleTime", text, "projectNo", "00123", "projectName", "2026/12/19")));
                var expected = CrmExcelDates.parse(text, "流程到达时间");
                check(expected.equals(row.getFlowArriveTime()) && expected.equals(row.getFlowHandleTime()), text);
                check("00123".equals(row.getProjectNo()) && "2026/12/19".equals(row.getProjectName()), "文字和编号原样保留");
            }
            var empty = (CrmProjectHandover) read(method, "handover", "{\"flowArriveTime\":null,\"flowHandleTime\":\"  \"}");
            check(empty.getFlowArriveTime() == null && empty.getFlowHandleTime() == null, "空日期不增加必填限制");
            check(empty.isFieldCleared("flowArriveTime") == method.equals("PUT"), "显式清空仍仅用于编辑");
            check(empty.isFieldCleared("flowHandleTime") == method.equals("PUT"), "空白日期保留清空语义");
            check(!empty.isFieldCleared("projectName"), "未提交字段不能被清空");
            long timestamp = CrmExcelDates.parse("2026-12-19 12:34:56.123", "日期").getTime();
            var numeric = (CrmProjectHandover) read(method, "handover", "{\"flowArriveTime\":" + timestamp + "}");
            check(numeric.getFlowArriveTime().getTime() == timestamp, "原有 JSON 数字时间戳保持原样");
            var contract = (CrmContract) read(method, "contract", "{\"maintainStart\":\"2026/12/19 12:34:56.123\","
                + "\"actualAmount\":123456789012345.123456789,\"createTime\":\"2026-12-19 01:02:03\"}");
            check(CrmExcelDates.parse("2026-12-19 12:34:56.123", "日期").equals(contract.getMaintainStart()), "兄弟模块保留时分秒及毫秒");
            check("123456789012345.123456789".equals(contract.getActualAmount().toPlainString()), "重写 JSON 不损失金额精度");
            for (String invalid : new String[]{"2026-2-29", "2026-11-31", "2026-13-1", "2026-12-19 25:30",
                "2026-12-19 12:60:00", "2026-12-19 extra", "2026-02-29T12:00:00Z"})
            {
                try {
                    read(method, "handover", JSON.writeValueAsString(Map.of("flowArriveTime", invalid)));
                    throw new AssertionError("应拒绝无效日期：" + invalid);
                } catch (IllegalArgumentException error) {
                    check(error.getMessage().contains("流程到达时间") && error.getMessage().contains(invalid), error.getMessage());
                }
            }
            String yesterday = java.time.LocalDate.now(CrmExcelDates.ZONE).minusDays(1).toString().replace('-', '/');
            try {
                read(method, "contract", JSON.writeValueAsString(Map.of("signDate", yesterday)));
                throw new AssertionError("预计日期仍应拒绝昨天");
            } catch (IllegalArgumentException error) { check(error.getMessage().contains("不能早于当天"), error.getMessage()); }
        }
        System.out.println("PASS: POST/PUT HTTP dates, both handover fields, shared formats, Shanghai precision, strict errors, clears, amounts and expected-date limits.");
    }

    private static Object read(String method, String endpoint, String raw) throws Exception
    {
        var bytes = new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8));
        var stream = new jakarta.servlet.ServletInputStream() {
            public int read() { return bytes.read(); }
            public boolean isFinished() { return bytes.available() == 0; }
            public boolean isReady() { return true; }
            public void setReadListener(jakarta.servlet.ReadListener listener) {}
        };
        var request = (jakarta.servlet.http.HttpServletRequest) Proxy.newProxyInstance(
            CrmHttpBusinessDateCheck.class.getClassLoader(), new Class<?>[]{jakarta.servlet.http.HttpServletRequest.class},
            (proxy, called, values) -> switch (called.getName()) {
                case "getInputStream" -> stream; case "getMethod" -> method;
                case "getServletPath" -> "/crm/" + endpoint; default -> null;
            });
        var response = (jakarta.servlet.http.HttpServletResponse) Proxy.newProxyInstance(
            CrmHttpBusinessDateCheck.class.getClassLoader(), new Class<?>[]{jakarta.servlet.http.HttpServletResponse.class},
            (proxy, called, values) -> null);
        var cached = new RepeatedlyRequestWrapper(request, response);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(cached));
        try {
            Class<?> type = endpoint.equals("handover") ? CrmProjectHandover.class : CrmContract.class;
            var parameter = new MethodParameter(CrmHttpBusinessDateCheck.class.getMethod(endpoint, type), 0);
            var input = new HttpInputMessage() {
                public java.io.InputStream getBody() throws java.io.IOException { return cached.getInputStream(); }
                public HttpHeaders getHeaders() { var headers = new HttpHeaders(); headers.setContentType(MediaType.APPLICATION_JSON); return headers; }
            };
            var converter = new JacksonJsonHttpMessageConverter(JSON);
            check(ADVICE.supports(parameter, type, converter.getClass()), "CRM 实体接入公共入口");
            var normalized = ADVICE.beforeBodyRead(input, parameter, type, converter.getClass());
            byte[] normalizedBytes = normalized.getBody().readAllBytes();
            check(normalized.getHeaders().getContentLength() == normalizedBytes.length, "请求长度与日期转换后内容一致");
            var values = JSON.readValue(normalizedBytes, Map.class);
            if (values.containsKey("createTime")) check("2026-12-19 01:02:03".equals(values.get("createTime")), "审计时间不参与业务日期转换");
            if (type == CrmProjectHandover.class)
                com.alibaba.fastjson2.JSON.parseObject(new String(normalizedBytes, StandardCharsets.UTF_8), CrmProjectHandover.class);
            Object row = converter.read(type, normalized);
            return ADVICE.afterBodyRead(row, normalized, parameter, type, converter.getClass());
        } finally { RequestContextHolder.resetRequestAttributes(); }
    }

    private static void check(boolean valid, String message)
    {
        if (!valid) throw new AssertionError(message);
    }
}
