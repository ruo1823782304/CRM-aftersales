package com.ruoyi.framework.web.service;

import java.lang.reflect.Type;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.filter.RepeatedlyRequestWrapper;
import com.ruoyi.common.utils.http.HttpHelper;
import tools.jackson.databind.json.JsonMapper;

/** CRM 业务日期共用导入解析器；从原始 JSON 识别显式清空，保留局部更新语义。 */
@ControllerAdvice
public class CrmEditBodyAdvice extends RequestBodyAdviceAdapter
{
    private static final JsonMapper JSON = JsonMapper.builder()
        .enable(tools.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType)
    {
        return BaseEntity.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter parameter,
                                          Type targetType, Class<? extends HttpMessageConverter<?>> converterType)
            throws java.io.IOException
    {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) return input;
        var request = servlet.getRequest();
        if (!request.getServletPath().startsWith("/crm/")
            || !("POST".equals(request.getMethod()) || "PUT".equals(request.getMethod()))) return input;
        java.util.Map<String, Object> fields = JSON.readValue(input.getBody(),
            new tools.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
        if (fields == null) throw new IllegalArgumentException("请求数据不能为空");
        // 只处理明确声明的业务日期；审计时间、文本、编号及原始请求中的清空标记保持原样。
        for (Class<?> type = parameter.getParameterType(); type != BaseEntity.class && type != Object.class; type = type.getSuperclass())
            for (var field : type.getDeclaredFields())
            {
                var excel = field.getAnnotation(com.ruoyi.common.annotation.Excel.class);
                if (excel == null || excel.dateFormat().isBlank() || !java.util.Date.class.isAssignableFrom(field.getType())) continue;
                if (fields.get(field.getName()) instanceof String text)
                {
                    var date = com.ruoyi.common.utils.poi.CrmExcelDates.parse(text, excel.name());
                    // 数字时间戳不受实体 JsonFormat 的单一文本格式限制，也不丢失毫秒和上海时区。
                    fields.put(field.getName(), date == null ? null : date.getTime());
                }
            }
        byte[] body = JSON.writeValueAsBytes(fields);
        var headers = new org.springframework.http.HttpHeaders();
        headers.putAll(input.getHeaders());
        headers.setContentLength(body.length);
        return new HttpInputMessage() {
            public java.io.InputStream getBody() { return new java.io.ByteArrayInputStream(body); }
            public org.springframework.http.HttpHeaders getHeaders() { return headers; }
        };
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage input, MethodParameter parameter,
                                Type targetType, Class<? extends HttpMessageConverter<?>> converterType)
    {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) return body;
        var request = servlet.getRequest();
        if (!request.getServletPath().startsWith("/crm/")) return body;
        if ("PUT".equals(request.getMethod()) || "POST".equals(request.getMethod())) validateExpectedDates(body);
        if (!"PUT".equals(request.getMethod())) return body;
        // 项目 RepeatableFilter 已缓存 JSON；复用它，不再增加过滤器或修改消息转换器。
        var cached = org.springframework.web.util.WebUtils.getNativeRequest(request, RepeatedlyRequestWrapper.class);
        if (cached == null) throw new IllegalStateException("CRM 编辑请求缺少可重复读取的 JSON");
        java.util.Map<?, ?> fields = JSON.readValue(HttpHelper.getBodyString(cached), java.util.Map.class);
        fields.forEach((name, value) -> {
            if (value == null || value instanceof String text && text.isBlank())
                ((BaseEntity) body).markFieldCleared(String.valueOf(name));
        });
        return body;
    }
    static void validateExpectedDates(Object body)
    {
        for (var field : body.getClass().getDeclaredFields())
        {
            var excel = field.getAnnotation(com.ruoyi.common.annotation.Excel.class);
            if (excel == null || !excel.name().startsWith("预计") || !java.util.Date.class.isAssignableFrom(field.getType())) continue;
            try {
                field.setAccessible(true);
                com.ruoyi.common.utils.poi.CrmExcelDates.requireNotPast((java.util.Date) field.get(body), excel.name());
            } catch (IllegalAccessException error) { throw new IllegalStateException(error); }
        }
    }

}
