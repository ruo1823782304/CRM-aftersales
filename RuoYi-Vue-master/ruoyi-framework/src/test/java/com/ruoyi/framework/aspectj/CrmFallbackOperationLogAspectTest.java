package com.ruoyi.framework.aspectj;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.ruoyi.common.annotation.Log;

/** 无服务、数据库或异步写入；检查真实切面的读取/变更分类。 */
public class CrmFallbackOperationLogAspectTest
{
    public static class TestController
    {
        public void read() {}
        @Log(title = "显式审计") public void audited() {}
    }

    public static void main(String[] args) throws Exception
    {
        assert skipped("POST", "/crm/departmentReport/read/test-id", "", "read");
        assert skipped("POST", "/api/crm/departmentReport/read/test-id", "/api", "read");
        for (String uri : new String[] { "/crm/departmentReport/generate", "/crm/departmentReport/archive/test-id",
                "/crm/contract", "/crm/departmentReport/readOther/test-id" })
            assert !skipped("POST", uri, "", "read") : uri;
        assert !skipped("DELETE", "/crm/contract/1", "", "read");
        assert !skipped("PUT", "/crm/contract", "", "read");
        assert !skipped("PUT", "/crm/departmentReport/read/test-id", "", "read");
        assert skipped("GET", "/crm/dashboard/overview", "", "read");
        assert skipped("POST", "/crm/contract", "", "audited") : "显式 @Log 继续由 LogAspect 处理";
        System.out.println("PASS: report reads skip fallback writes; generation/archive/business changes retain logging; context paths and explicit audit remain correct");
    }

    private static boolean skipped(String verb, String uri, String context, String action) throws Exception
    {
        HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
            new Class<?>[] { HttpServletRequest.class }, (proxy, method, args) -> switch (method.getName()) {
                case "getMethod" -> verb;
                case "getRequestURI" -> uri;
                case "getContextPath" -> context;
                default -> null;
            });
        Method target = TestController.class.getMethod(action);
        MethodSignature signature = (MethodSignature) Proxy.newProxyInstance(MethodSignature.class.getClassLoader(),
            new Class<?>[] { MethodSignature.class }, (proxy, method, args) -> method.getName().equals("getMethod") ? target : null);
        JoinPoint point = (JoinPoint) Proxy.newProxyInstance(JoinPoint.class.getClassLoader(), new Class<?>[] { JoinPoint.class },
            (proxy, method, args) -> switch (method.getName()) {
                case "getSignature" -> signature;
                case "getTarget" -> new TestController();
                default -> null;
            });
        Method skip = CrmFallbackOperationLogAspect.class.getDeclaredMethod("shouldSkip", JoinPoint.class);
        skip.setAccessible(true);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try { return (boolean) skip.invoke(new CrmFallbackOperationLogAspect(), point); }
        finally { RequestContextHolder.resetRequestAttributes(); }
    }
}
