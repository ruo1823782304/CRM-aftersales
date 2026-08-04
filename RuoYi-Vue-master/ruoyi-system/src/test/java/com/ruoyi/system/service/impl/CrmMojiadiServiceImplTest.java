package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import com.ruoyi.system.domain.CrmMojiadi;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.CrmMojiadiMapper;

/** 无测试框架依赖的摸家底版本同步规则测试。 */
public class CrmMojiadiServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        versionAdjustmentUpdatesBothFields();
        blankVersionFieldKeepsCustomerValue();
        nonVersionAdjustmentDoesNotUpdateCustomer();
    }

    private static void versionAdjustmentUpdatesBothFields() throws Exception
    {
        Invocation captured = invokeImport(versionAdjustment("客户A", "产品A", "UPS", "P-2026"));
        assertEquals(1, captured.count.get(), "版本调整应同步客户管理");
        assertEquals("客户A", captured.customerName.get(), "应按调整后客户名称匹配");
        assertEquals("产品A", captured.productName.get(), "应按调整后产品名称匹配");
        assertEquals("UPS", captured.version.get(), "大版本应同步到版本字段");
        assertEquals("P-2026", captured.patch.get(), "小版本应同步到目前补丁字段");
    }

    private static void blankVersionFieldKeepsCustomerValue() throws Exception
    {
        CrmMojiadi mojiadi = versionAdjustment(null, null, "  ", "P-ONLY");
        mojiadi.setBeforeCustomerName("客户B");
        mojiadi.setBeforeProductName("产品B");

        Invocation captured = invokeImport(mojiadi);
        assertEquals(1, captured.count.get(), "仅小版本有值时仍应同步");
        assertEquals("客户B", captured.customerName.get(), "调整后名称为空时应使用调整前客户名称");
        assertEquals("产品B", captured.productName.get(), "调整后名称为空时应使用调整前产品名称");
        assertEquals(null, captured.version.get(), "空大版本不得覆盖客户管理原值");
        assertEquals("P-ONLY", captured.patch.get(), "非空小版本应同步");
    }

    private static void nonVersionAdjustmentDoesNotUpdateCustomer() throws Exception
    {
        CrmMojiadi mojiadi = versionAdjustment("客户C", "产品C", "UPRR", "P-C");
        mojiadi.setAdjustContent("备注说明调整");
        Invocation captured = invokeImport(mojiadi);
        assertEquals(0, captured.count.get(), "非版本调整不得同步版本信息");
    }

    private static CrmMojiadi versionAdjustment(
            String customerName, String productName, String majorVersion, String minorVersion)
    {
        CrmMojiadi mojiadi = new CrmMojiadi();
        mojiadi.setAdjustContent("版本调整");
        mojiadi.setAfterCustomerName(customerName);
        mojiadi.setAfterProductName(productName);
        mojiadi.setAfterMajorVersion(majorVersion);
        mojiadi.setAfterMinorVersion(minorVersion);
        return mojiadi;
    }

    private static Invocation invokeImport(CrmMojiadi mojiadi) throws Exception
    {
        CrmMojiadiServiceImpl service = new CrmMojiadiServiceImpl();
        CrmMojiadiMapper mojiadiMapper = (CrmMojiadiMapper) Proxy.newProxyInstance(
                CrmMojiadiMapper.class.getClassLoader(), new Class<?>[]{CrmMojiadiMapper.class},
                (proxy, method, args) -> "insertMojiadi".equals(method.getName()) ? 1 : defaultValue(method.getReturnType()));
        setField(service, "mojiadiMapper", mojiadiMapper);

        Invocation captured = new Invocation();
        CrmCustomerMapper customerMapper = (CrmCustomerMapper) Proxy.newProxyInstance(
                CrmCustomerMapper.class.getClassLoader(), new Class<?>[]{CrmCustomerMapper.class},
                (proxy, method, args) -> {
                    if ("updateVersionAndPatchByCustomerAndProduct".equals(method.getName()))
                    {
                        captured.count.incrementAndGet();
                        captured.customerName.set((String) args[0]);
                        captured.productName.set((String) args[1]);
                        captured.version.set((String) args[2]);
                        captured.patch.set((String) args[3]);
                        return 1;
                    }
                    return defaultValue(method.getReturnType());
                });
        setField(service, "customerMapper", customerMapper);

        service.importInsert(mojiadi);
        return captured;
    }

    private static Object defaultValue(Class<?> type)
    {
        if (type.equals(int.class)) return 0;
        if (type.equals(long.class)) return 0L;
        if (type.equals(boolean.class)) return false;
        return null;
    }

    private static void setField(Object target, String name, Object value) throws Exception
    {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void assertEquals(Object expected, Object actual, String message)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError(message + "，期望=" + expected + "，实际=" + actual);
        }
    }

    private static class Invocation
    {
        private final AtomicInteger count = new AtomicInteger();
        private final AtomicReference<String> customerName = new AtomicReference<>();
        private final AtomicReference<String> productName = new AtomicReference<>();
        private final AtomicReference<String> version = new AtomicReference<>();
        private final AtomicReference<String> patch = new AtomicReference<>();
    }
}
