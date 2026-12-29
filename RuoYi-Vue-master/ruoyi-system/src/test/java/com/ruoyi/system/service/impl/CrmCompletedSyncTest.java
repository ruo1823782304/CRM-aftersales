package com.ruoyi.system.service.impl;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;

/** Real synchronization and MyBatis statements, no server or database. */
public class CrmCompletedSyncTest
{
    public static void main(String[] args) throws Exception
    {
        SysUser admin = new SysUser(); admin.setUserId(1L); admin.setUserName("admin");
        admin.setStatus("0"); admin.setDelFlag("0");
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", proxy(SysUserMapper.class, (method, values) -> admin));
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new LoginUser(1L, 201L, admin, Set.of("*:*:*")), null, List.of()));
        try {
            List<CrmCompletedData> rows = new ArrayList<>();
            for (Map<String,String> data : List.of(Map.of("回款笔次", "R1"), Map.of("客户名称", "不同客户", "回款笔次", "R1"),
                    Map.of("回款笔次", " R2 ", "开票金额", "不应读取", "实回款时间", "不应读取"), Map.of("客户名称", "没有笔次"))) {
                var row = new CrmCompletedData(); row.setDataJson(new ObjectMapper().writeValueAsString(data)); rows.add(row);
            }
            var service = new CrmCompletedServiceImpl() {
                @Override public List<CrmCompletedData> getSheetData(Long uploadId, String sheet) {
                    assert uploadId.equals(42L); return rows;
                }
            };
            var upload = new CrmCompletedUpload(); upload.setId(42L);
            inject(service, "uploadMapper", proxy(CrmCompletedUploadMapper.class, (method, values) -> upload));
            checkContractSync(upload);
            for (boolean invoice : List.of(true, false)) {
                List<String> rounds = new ArrayList<>(); Set<String> updated = new HashSet<>();
                Call update = (method, values) -> {
                    assert method.equals("markCompletedByPaymentRoundsAndScope") : method;
                    assert values.length==2 && values[1]==null : "No customer, amount or date participates";
                    String round = ((List<?>)values[0]).get(0).toString(); rounds.add(round);
                    return updated.add(round) ? 1 : 0;
                };
                if (invoice) inject(service, "invoiceMapper", proxy(CrmInvoiceMapper.class, update));
                else inject(service, "paymentMapper", proxy(CrmPaymentMapper.class, update));
                var result = service.syncCompleted(invoice ? "invoice" : "payment", 1L);
                assert rounds.equals(List.of("R1", "R1", "R2")) : rounds;
                assert result.get("totalRows").equals(3) && result.get("updatedRows").equals(2) : result;
            }
            var config = new org.apache.ibatis.session.Configuration();
            for (String name : List.of("CrmInvoice", "CrmPayment")) {
                config.getTypeAliasRegistry().registerAlias(name, Class.forName("com.ruoyi.system.domain." + name));
                String resource = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/" + name + "Mapper.xml";
                try (var input = Files.newInputStream(Path.of(resource))) {
                    new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
                }
                String sql = config.getMappedStatement("com.ruoyi.system.mapper." + name + "Mapper.markCompletedByPaymentRoundsAndScope")
                    .getBoundSql(Map.of("paymentRounds", List.of("R1", "R2"), "responsibleUserIdScope", List.of(108L)))
                    .getSql().replaceAll("\\s+", " ");
                assert sql.contains("where payment_round in") && sql.contains("responsible_user_id in") : sql;
                assert sql.contains("focus <> '已完成'") && sql.contains("focus = '已完成'") : sql;
                assert !sql.contains("customer_name") && !sql.contains("amount") && !sql.contains("_date") : sql;
            }
            System.out.println("PASS: invoice/payment synchronize by round alone, blank rounds skipped, focus-only SQL, repeat safety and retained scope");
        } finally { SecurityContextHolder.clearContext(); }
    }
    private static void checkContractSync(CrmCompletedUpload upload) throws Exception
    {
        Map<String,List<CrmCompletedData>> sheets = new LinkedHashMap<>();
        List<CrmCompletedData> maintenance = new ArrayList<>();
        for (Map<String,String> values : List.of(
                Map.of("客户名称", "客户甲", "产品编码", "12", "产品名称", "产品甲", "维护开始日期", "2026/1/1", "维护金额", "1,200.50", "合同编号", "新合同", "签署时间", "2026-02-01"),
                Map.of("客户名称", "客户甲", "产品编码", "012", "产品名称", "012-产品甲", "维护开始日期", "2026-01-02", "维护金额", "0", "合同编号", "另一个日期"),
                Map.of("实际客户名称", "历史客户", "产品编码", "012", "产品名称", "产品甲", "维护开始日期", "2026-01-03", "维护金额", "200"),
                Map.of("客户名称", "客户甲", "产品编码", "12", "产品名称", "产品甲", "合同编号", "缺维护日期"),
                Map.of("客户名称", "客户甲", "产品编码", "12", "产品名称", "产品甲", "维护开始日期", "2026-02-30"),
                Map.of("产品名称", "产品甲", "维护开始日期", "2026-01-01"),
                Map.of("客户名称", "客户甲", "维护开始日期", "2026-01-01"))) {
            maintenance.add(completed(values));
        }
        sheets.put("xinqian_standard", maintenance);
        for (String sheet : List.of("xinqian_product", "xinqian_work_order", "xinqian_commerce"))
            sheets.put(sheet, List.of(completed(Map.of("客户名称", sheet, "产品编码", "12", "产品名称", "产品甲",
                "合同编号", "原合同", "售卖金额", "50", "签署时间", "2026-03-01", "合同签署时间", "2026-04-01"))));
        var service = new CrmCompletedServiceImpl() {
            @Override public List<CrmCompletedData> getSheetData(Long uploadId, String sheet) {
                assert uploadId.equals(upload.getId()); return sheets.get(sheet);
            }
        };
        inject(service, "uploadMapper", proxy(CrmCompletedUploadMapper.class, (method, values) -> upload));
        List<Object[]> updated = new ArrayList<>();
        inject(service, "contractMapper", proxy(CrmContractMapper.class, (method, values) -> {
            assert values[5]==null : "Admin uses global scope";
            if (method.equals("markCompletedByMaintenanceKey")) {
                assert values[1].equals("012-产品甲") : "Products reuse normalized code-name matching";
                assert values[2] instanceof java.util.Date : "Maintenance date is parsed before matching";
                updated.add(values); return 1;
            }
            assert method.equals("markCompletedByContractKey") : method;
            assert values[1].equals("012-产品甲") && values[2].equals("原合同");
            assert new java.math.BigDecimal("50").compareTo((java.math.BigDecimal)values[3])==0;
            String date = com.ruoyi.common.utils.poi.CrmExcelDates.format((java.util.Date)values[4]);
            assert date.equals(values[0].equals("xinqian_work_order") ? "2026-03-01" : "2026-04-01");
            return 1;
        }));
        var result = service.syncCompleted("contract", 1L);
        assert result.get("totalRows").equals(6) && result.get("updatedRows").equals(6) : result;
        assert updated.size()==3;
        assert updated.get(0)[0].equals("客户甲") && updated.get(0)[4].equals("新合同");
        assert new java.math.BigDecimal("1200.50").compareTo((java.math.BigDecimal)updated.get(0)[3])==0;
        assert com.ruoyi.common.utils.poi.CrmExcelDates.format((java.util.Date)updated.get(0)[2]).equals("2026-01-01");
        assert ((java.math.BigDecimal)updated.get(1)[3]).signum()==0 : "Zero maintenance amount must be written";
        assert com.ruoyi.common.utils.poi.CrmExcelDates.format((java.util.Date)updated.get(1)[2]).equals("2026-01-02");
        assert updated.get(2)[0].equals("历史客户") && updated.get(2)[4].equals("") : "Blank contract number does not block matching";

        var config = new org.apache.ibatis.session.Configuration();
        config.getTypeAliasRegistry().registerAlias("CrmContract", CrmContract.class);
        String resource = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmContractMapper.xml";
        try (var input = Files.newInputStream(Path.of(resource))) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
        }
        Map<String,Object> parameters = new HashMap<>();
        parameters.put("customerName", "客户甲"); parameters.put("productMode", "012-产品甲");
        parameters.put("maintainStart", updated.get(0)[2]); parameters.put("actualAmount", updated.get(0)[3]);
        parameters.put("contractNo", "新合同"); parameters.put("responsibleUserIdScope", List.of(108L));
        var statement = config.getMappedStatement("com.ruoyi.system.mapper.CrmContractMapper.markCompletedByMaintenanceKey");
        String sql = statement.getBoundSql(parameters).getSql().replaceAll("\\s+", " ");
        String where = sql.substring(sql.indexOf("where"));
        assert where.contains("customer_name = ?") && where.contains("product_mode = ?") && where.contains("maintain_start = ?");
        assert where.contains("responsible_user_id in") && !where.contains("contract_no") && !where.contains("responsible =");
        assert sql.contains("actual_amount = ?") && sql.contains("contract_no = ?") && sql.contains("focus = '已完成'");
        assert !sql.contains("sign_date") && !where.contains("focus") : "Update only requested fields regardless of old status";
        parameters.put("actualAmount", null); parameters.put("contractNo", "");
        sql = statement.getBoundSql(parameters).getSql();
        assert !sql.contains("actual_amount") && !sql.contains("contract_no") : "Missing source values preserve stored amount/contract";
        parameters.put("responsibleUserIdScope", null);
        assert !statement.getBoundSql(parameters).getSql().contains("responsible_user_id in");
        parameters.put("signDate", null);
        for (String method : List.of("markCompletedByMaintenanceKey", "markCompletedByContractKey")) {
            String completionSql = config.getMappedStatement("com.ruoyi.system.mapper.CrmContractMapper." + method)
                .getBoundSql(parameters).getSql();
            for (String node : List.of("90", "60", "30", "0"))
                assert completionSql.contains("task" + node + "d = '是'") : completionSql;
        }
        config.getTypeAliasRegistry().registerAlias("CrmDispatchContract", CrmDispatchContract.class);
        String dispatchResource = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmDispatchContractMapper.xml";
        try (var input = Files.newInputStream(Path.of(dispatchResource))) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, dispatchResource, config.getSqlFragments()).parse();
        }
        for (String node : List.of("90D", "60D", "30D", "0D")) {
            String feedbackSql = config.getMappedStatement("com.ruoyi.system.mapper.CrmDispatchContractMapper.updateContractTaskFlagByKey")
                .getBoundSql(Map.of("node", node, "flag", "否", "customerName", "客户甲", "productMode", "012-产品甲", "contractNo", ""))
                .getSql().replaceAll("\\s+", " ");
            assert feedbackSql.contains("task" + node.toLowerCase() + " = ?") : feedbackSql;
            assert feedbackSql.contains("and (focus is null or focus <> '已完成')") : feedbackSql;
        }
        System.out.println("PASS: standard maintenance matches customer/product/start date, fills amount/contract/focus, preserves other sheets and scope");
    }
    private static CrmCompletedData completed(Map<String,String> values) throws Exception
    {
        var row = new CrmCompletedData(); row.setDataJson(new ObjectMapper().writeValueAsString(values)); return row;
    }
    interface Call { Object run(String method, Object[] values) throws Throwable; }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type, Call call) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p,m,a) -> call.run(m.getName(), a));
    }
    private static void inject(Object target, String name, Object value) throws Exception {
        var field = CrmCompletedServiceImpl.class.getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
}
