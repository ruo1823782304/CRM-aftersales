package com.ruoyi.system.service.impl;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.system.domain.CrmForecastData;
import com.ruoyi.system.mapper.SysUserMapper;

/** 无测试框架依赖的预测导入业务主键回归测试。 */
public class CrmForecastImportKeyTest
{
    public static void main(String[] args) throws Exception
    {
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("customers", Proxy.newProxyInstance(
            com.ruoyi.system.mapper.CrmCustomerMapper.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.CrmCustomerMapper.class},
            (proxy, method, values) -> "selectNamesByNameOrShortName".equals(method.getName()) ? java.util.List.of(values[0]) : null));
        new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
        CrmForecastServiceImpl service = new CrmForecastServiceImpl();
        SysUser owner = new SysUser();
        owner.setUserId(108L);
        owner.setDeptId(303L);
        owner.setNickName("颜悦");
        owner.setStatus("0");
        owner.setDelFlag("0");
        SysUserMapper userMapper = (SysUserMapper) Proxy.newProxyInstance(
                SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class},
                (proxy, method, methodArgs) -> "selectRetainedUserByNickName".equals(method.getName()) ? owner : null);
        Field mapperField = CrmForecastServiceImpl.class.getDeclaredField("userMapper");
        mapperField.setAccessible(true);
        mapperField.set(service, userMapper);

        Method fill = CrmForecastServiceImpl.class.getDeclaredMethod("fillDenormalized",
                String.class, Map.class, CrmForecastData.class, int.class,
                Set.class, Set.class, String.class);
        fill.setAccessible(true);

        Map<String, Object> xinqian = row("客户A", "产品B", "维护合同", "第1笔");
        xinqian.put("预测维护金额", "100.00");
        assertKey(service, fill, CrmForecastServiceImpl.SHEET_XINQIAN,
                xinqian, "客户A||产品B||维护合同||100");
        for (Object amount : java.util.List.of("100", "100.00", 100, new java.math.BigDecimal("100.000"))) {
            xinqian.put("预测维护金额", amount);
            xinqian.put("合同编号", "不同合同编号");
            assertKey(service, fill, CrmForecastServiceImpl.SHEET_XINQIAN, xinqian, "客户A||产品B||维护合同||100");
        }
        xinqian.put("预测维护金额", "1,000.00");
        assertKey(service, fill, CrmForecastServiceImpl.SHEET_XINQIAN, xinqian, "客户A||产品B||维护合同||1000");
        xinqian.put("预测维护金额", "0");
        assertKey(service, fill, CrmForecastServiceImpl.SHEET_XINQIAN, xinqian, "客户A||产品B||维护合同||0");
        xinqian.put("预测维护金额", "101");
        assertKey(service, fill, CrmForecastServiceImpl.SHEET_XINQIAN, xinqian, "客户A||产品B||维护合同||101");
        for (String field : java.util.List.of("客户名称", "产品模块", "合同类型", "预测维护金额")) {
            var invalid = new LinkedHashMap<String, Object>(xinqian); invalid.put(field, "");
            try { assertKey(service, fill, CrmForecastServiceImpl.SHEET_XINQIAN, invalid, ""); throw new AssertionError(field + "必须填写"); }
            catch (java.lang.reflect.InvocationTargetException error) {
                if (!error.getCause().getMessage().contains(field)) throw error;
            }
        }
        assertKey(service, fill, CrmForecastServiceImpl.SHEET_KAIPIAO,
                row("客户A", "", "维护合同", "第1笔"), "客户A||第1笔");
        assertKey(service, fill, CrmForecastServiceImpl.SHEET_HUIKUAN,
                row("客户A", "", "维护合同", "第1笔"), "客户A||第1笔");
        verifyRepeatedImports(service, fill);
        System.out.println("PASS: forecast signing key uses customer/product/contract type/maintenance amount; numeric formats, zero, required fields and financial keys.");
    }

    private static void verifyRepeatedImports(CrmForecastServiceImpl service, Method fill) throws Exception
    {
        Map<String, CrmForecastData> saved = new LinkedHashMap<>();
        var mapper = Proxy.newProxyInstance(com.ruoyi.system.mapper.CrmForecastDataMapper.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.CrmForecastDataMapper.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "selectByBusinessKey": return saved.get(args[0] + ":" + args[1] + ":" + args[2]);
                    case "batchInsert":
                        for (Object item : (java.util.List<?>)args[0]) {
                            CrmForecastData data = (CrmForecastData)item; data.setId((long)saved.size() + 1);
                            saved.put(data.getForecastMonth() + ":" + data.getSheetType() + ":" + data.getBusinessKey(), data);
                        }
                        return 1;
                    case "updateByBusinessKey", "deleteDuplicatesByBusinessKey": return 1;
                    default: throw new AssertionError(method.getName());
                }
            });
        Field field = CrmForecastServiceImpl.class.getDeclaredField("dataMapper"); field.setAccessible(true); field.set(service, mapper);
        Method save = CrmForecastServiceImpl.class.getDeclaredMethod("saveImportedRows", java.util.List.class, boolean.class, Set.class);
        save.setAccessible(true);
        for (int i = 0; i < 4; i++) {
            Map<String,Object> values = row("客户A", "产品B", "维护合同", "第1笔");
            values.put("预测维护金额", i == 2 ? "101" : i == 1 ? "100.00" : "100");
            values.put("合同编号", "每次改变合同编号" + i);
            CrmForecastData data = new CrmForecastData(); data.setSheetType(CrmForecastServiceImpl.SHEET_XINQIAN);
            data.setForecastMonth(i == 3 ? "2027-01" : "2026-12");
            fill.invoke(service, data.getSheetType(), values, data, 2, Set.of(108L), Set.of("客户A"), "客户A");
            int[] result = (int[])save.invoke(service, java.util.List.of(data), false, Set.of(108L));
            if (result[0] != (i == 1 ? 0 : 1) || result[1] != (i == 1 ? 1 : 0))
                throw new AssertionError("同月同键覆盖、不同金额和月份独立：" + i);
        }
        if (saved.size() != 3) throw new AssertionError("重复导入不能新增记录");
    }

    private static void assertKey(CrmForecastServiceImpl service, Method fill, String sheetType,
                                  Map<String, Object> row, String expected) throws Exception
    {
        CrmForecastData data = new CrmForecastData();
        fill.invoke(service, sheetType, row, data, 2, Set.of(108L), Set.of("客户A"), "客户A");
        if (!expected.equals(data.getBusinessKey()))
        {
            throw new AssertionError(sheetType + " 主键期望 " + expected + "，实际 " + data.getBusinessKey());
        }
    }

    private static Map<String, Object> row(String customer, String product, String category, String round)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("客户经理", "颜悦");
        row.put("客户名称", customer);
        row.put("产品模块", product);
        row.put("合同类型", category);
        row.put("回款笔次", round);
        row.put("款项类型", "维护合同".equals(category) ? "维护" : category);
        row.put("预计开票金额", "0");
        row.put("预测维护金额", "0");
        row.put("全年可确认收入", "0");
        row.put("应付金额", "0");
        row.put("收入", "0");
        return row;
    }
}
