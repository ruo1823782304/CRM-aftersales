package com.ruoyi.system.service.impl;

import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/** 无测试框架依赖的开票/回款再次生成变更回归检查。 */
public class CrmChangeRegenerationPolicyTest
{
    public static void main(String[] args) throws Exception
    {
        assertModule("Invoice", "i");
        assertModule("Payment", "p");
        assertPrefill("Invoice");
        assertPrefill("Payment");
        System.out.println("PASS: change generation policy, source defaults, timestamp precision, empty values and manual-edit preservation");
    }

    private static void assertPrefill(String module) throws Exception
    {
        Class<?> sourceType = Class.forName("com.ruoyi.system.domain.Crm" + module);
        Class<?> sourceMapperType = Class.forName("com.ruoyi.system.mapper.Crm" + module + "Mapper");
        Class<?> changeMapperType = Class.forName("com.ruoyi.system.mapper.Crm" + module + "ChangeMapper");
        Object source = sourceType.getConstructor().newInstance();
        sourceType.getMethod("setId", Long.class).invoke(source, 1L);
        Date expected = Date.from(Instant.parse("2026-12-15T03:45:12.123Z"));
        sourceType.getMethod("setExpectedChangeTime", Date.class).invoke(source, expected);
        sourceType.getMethod("setChangeReason", String.class).invoke(source, "原记录原因\n第二行");
        Object[] open = { null };
        Object sourceMapper = Proxy.newProxyInstance(sourceType.getClassLoader(), new Class<?>[] { sourceMapperType },
            (proxy, method, args) -> {
                if (method.getName().equals("selectCrm" + module + "ById")) return source;
                if (method.getName().equals("selectChangeInvoices") || method.getName().equals("selectChangePayments")) return List.of(source);
                throw new AssertionError("Unexpected source mapper call: " + method.getName());
            });
        Object changeMapper = Proxy.newProxyInstance(sourceType.getClassLoader(), new Class<?>[] { changeMapperType },
            (proxy, method, args) -> switch (method.getName()) {
                case "deleteIneligibleOpenChanges", "deleteDuplicateOpenByBusinessKey" -> 0;
                case "selectOpenByBusinessKey" -> open[0];
                case "selectMaxCompletedChangeCountByBusinessKey" -> 0;
                case "insertChange" -> { require(open[0] == null, "Must not insert a second open change"); open[0] = args[0]; yield 1; }
                default -> throw new AssertionError("Unexpected change mapper call: " + method.getName());
            });
        Object service = Class.forName("com.ruoyi.system.service.impl.Crm" + module + "ChangeServiceImpl").getConstructor().newInstance();
        for (var field : service.getClass().getDeclaredFields()) {
            field.setAccessible(true);
            if (field.getType() == sourceMapperType) field.set(service, sourceMapper);
            if (field.getType() == changeMapperType) field.set(service, changeMapper);
        }
        var generate = service.getClass().getMethod("generateChanges");
        require(generate.invoke(service).equals(1), module + " generates a record");
        assertDefaults(open[0], expected, "原记录原因\n第二行");
        Date manual = Date.from(Instant.parse("2026-12-20T08:30:00Z"));
        open[0].getClass().getMethod("setChangedTime", Date.class).invoke(open[0], manual);
        open[0].getClass().getMethod("setChangeReason", String.class).invoke(open[0], "人工修改原因");
        sourceType.getMethod("setExpectedChangeTime", Date.class).invoke(source, new Date(0));
        sourceType.getMethod("setChangeReason", String.class).invoke(source, "源记录已更新");
        for (String status : List.of("待提交", "待审批")) {
            open[0].getClass().getMethod("setStatus", String.class).invoke(open[0], status);
            require(generate.invoke(service).equals(0), module + " does not regenerate an open record");
            assertDefaults(open[0], manual, "人工修改原因");
        }
        open[0] = null;
        require(generate.invoke(service).equals(1), module + " can generate the next change");
        assertDefaults(open[0], new Date(0), "源记录已更新");
        open[0] = null;
        sourceType.getMethod("setExpectedChangeTime", Date.class).invoke(source, new Object[] { null });
        sourceType.getMethod("setChangeReason", String.class).invoke(source, new Object[] { null });
        require(generate.invoke(service).equals(1), module + " keeps existing generation rules when source defaults are blank");
        assertDefaults(open[0], null, null);
    }

    private static void assertDefaults(Object change, Date expected, String reason) throws Exception
    {
        require(Objects.equals(expected, change.getClass().getMethod("getChangedTime").invoke(change)), "Changed time must match without losing time precision");
        require(Objects.equals(reason, change.getClass().getMethod("getChangeReason").invoke(change)), "Change reason must match in full");
    }

    private static void assertModule(String module, String alias) throws Exception
    {
        String root = "ruoyi-system/src/main/";
        String sourceMapper = Files.readString(Path.of(root + "resources/mapper/system/Crm" + module + "Mapper.xml"))
                .replaceAll("\\s+", " ");
        String sourceService = Files.readString(Path.of(root + "java/com/ruoyi/system/service/impl/Crm" + module + "ServiceImpl.java"));
        String changeMapper = Files.readString(Path.of(root + "resources/mapper/system/Crm" + module + "ChangeMapper.xml"))
                .replaceAll("\\s+", " ");
        String changeService = Files.readString(Path.of(root + "java/com/ruoyi/system/service/impl/Crm" + module + "ChangeServiceImpl.java"));

        require(sourceMapper.contains(alias + ".need_change, " + alias + ".generate_change"), module + " must retain generate flag");
        require(sourceMapper.contains("cx.status IN ('待提交', '待审批')"), module + " must only lock on open changes");
        require(!sourceService.contains("triggerChange(saved.getId())"), module + " source save must not generate");
        require(!sourceService.contains("updateGenerateChange"), module + " generate flag must not reset");
        require(sourceService.contains("cleanupChangeDraftOnSave"), module + " must clean ineligible drafts");
        require(changeMapper.contains("customer_name = #{customerName} and change_round = #{changeRound}"),
                module + " count must use customer and round");
        require(changeMapper.contains("approvalConclusion == '不通过'\">change_count = NULL"),
                module + " rejection must release the count");
        require(changeService.contains("selectMaxCompletedChangeCountByBusinessKey"),
                module + " count must use approved history");
        String backfill = module.equals("Invoice") ? "updateInvoiceDueDate" : "updatePaymentDueDate";
        require(changeService.contains("\"通过\".equals(conclusion)") && changeService.contains(backfill),
                module + " approval must backfill due date");
    }

    private static void require(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }
}
