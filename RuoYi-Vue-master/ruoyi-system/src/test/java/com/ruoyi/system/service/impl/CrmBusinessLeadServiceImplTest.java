package com.ruoyi.system.service.impl;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmBusinessLead;

/** 无测试框架依赖的线索跟进周五计算规则测试。 */
public class CrmBusinessLeadServiceImplTest
{
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDate FRIDAY = LocalDate.of(2026, 8, 7);

    public static void main(String[] args)
    {
        calculatesEveryStageCycle();
        distinguishesOverdueEqualAndFuture();
        clearsTerminalAndMissingPrerequisites();
        preservesImportedValuesOutsideFriday();
        validatesImportOnlyRequiresPrimaryKey();
        fillsLegacyNotNullColumnsWithoutAddingBusinessRequirements();
    }

    private static void calculatesEveryStageCycle()
    {
        Map<String, Integer> expected = new LinkedHashMap<>();
        expected.put("立项", 28);
        expected.put("交流", 28);
        expected.put("预算", 28);
        expected.put("报价", 56);
        expected.put("投标", 14);
        expected.put("投果-中标", 42);
        for (Map.Entry<String, Integer> entry : expected.entrySet())
        {
            CrmBusinessLead row = row(entry.getKey(), FRIDAY.minusDays(entry.getValue()));
            CrmBusinessLeadServiceImpl.applyFridayCalculation(row, FRIDAY);
            assertEquals(entry.getValue(), row.getCycleDays(), entry.getKey() + "周期");
            assertEquals(FRIDAY, local(row.getExpectedCompletionDate()), entry.getKey() + "应完成时间");
            assertEquals("否", row.getNeedChange(), entry.getKey() + "到期当天");
        }
    }

    private static void distinguishesOverdueEqualAndFuture()
    {
        CrmBusinessLead overdue = row("立项", FRIDAY.minusDays(29));
        CrmBusinessLead equal = row("立项", FRIDAY.minusDays(28));
        CrmBusinessLead future = row("立项", FRIDAY.minusDays(27));
        CrmBusinessLeadServiceImpl.applyFridayCalculation(overdue, FRIDAY);
        CrmBusinessLeadServiceImpl.applyFridayCalculation(equal, FRIDAY);
        CrmBusinessLeadServiceImpl.applyFridayCalculation(future, FRIDAY);
        assertEquals("是", overdue.getNeedChange(), "严格超期");
        assertEquals("否", equal.getNeedChange(), "到期当天");
        assertEquals("否", future.getNeedChange(), "未来到期");
    }

    private static void clearsTerminalAndMissingPrerequisites()
    {
        CrmBusinessLead lost = row("投果-败标", FRIDAY.minusDays(20));
        lost.setCycleDays(99);
        lost.setExpectedCompletionDate(date(FRIDAY.plusDays(1)));
        lost.setNeedChange("是");
        CrmBusinessLeadServiceImpl.applyFridayCalculation(lost, FRIDAY);
        assertEquals(null, lost.getCycleDays(), "败标周期");
        assertEquals(null, lost.getExpectedCompletionDate(), "败标应完成时间");
        assertEquals("否", lost.getNeedChange(), "败标变更标识");

        CrmBusinessLead missingDate = row("投标", null);
        CrmBusinessLeadServiceImpl.applyFridayCalculation(missingDate, FRIDAY);
        assertEquals(14, missingDate.getCycleDays(), "缺日期仍计算周期");
        assertEquals(null, missingDate.getExpectedCompletionDate(), "缺日期清空应完成时间");
        assertEquals("否", missingDate.getNeedChange(), "缺日期不标记变更");

        CrmBusinessLead missingStage = row(null, FRIDAY.minusDays(20));
        missingStage.setCycleDays(28);
        missingStage.setExpectedCompletionDate(date(FRIDAY));
        missingStage.setNeedChange("是");
        CrmBusinessLeadServiceImpl.applyFridayCalculation(missingStage, FRIDAY);
        assertEquals(null, missingStage.getCycleDays(), "缺节点清空周期");
        assertEquals(null, missingStage.getExpectedCompletionDate(), "缺节点清空应完成时间");
        assertEquals("否", missingStage.getNeedChange(), "缺节点不标记变更");
    }

    private static void preservesImportedValuesOutsideFriday()
    {
        CrmBusinessLead row = row("立项", FRIDAY.minusDays(40));
        row.setCycleDays(77);
        row.setExpectedCompletionDate(date(FRIDAY.plusDays(9)));
        row.setNeedChange("原值");
        CrmBusinessLeadServiceImpl.applyFridayCalculation(row, FRIDAY.minusDays(1));
        assertEquals(77, row.getCycleDays(), "非周五周期");
        assertEquals(FRIDAY.plusDays(9), local(row.getExpectedCompletionDate()), "非周五应完成时间");
        assertEquals("原值", row.getNeedChange(), "非周五变更标识");
    }

    private static void validatesImportOnlyRequiresPrimaryKey()
    {
        CrmBusinessLeadServiceImpl service = new CrmBusinessLeadServiceImpl();
        CrmBusinessLead row = new CrmBusinessLead();
        row.setLeadNumber("L-001");
        row.setCustomerRelationOwner("张三、李四");
        row.setCurrentStage("源数据自定义节点");
        row.setNeedChange("是");
        service.validateImport(row);

        CrmBusinessLead missingNumber = new CrmBusinessLead();
        expectFailure(() -> service.validateImport(missingNumber), "线索编号");
    }

    private static void fillsLegacyNotNullColumnsWithoutAddingBusinessRequirements()
    {
        CrmBusinessLead row = new CrmBusinessLead();
        CrmBusinessLeadServiceImpl.fillDatabaseRequiredText(row);
        assertEquals("", row.getCustomerName(), "空客户名称落库值");
        assertEquals("", row.getCustomerRelationOwner(), "空客户关系负责人落库值");

        row.setCustomerName("客户甲");
        row.setCustomerRelationOwner("张三、李四");
        CrmBusinessLeadServiceImpl.fillDatabaseRequiredText(row);
        assertEquals("客户甲", row.getCustomerName(), "已有客户名称");
        assertEquals("张三、李四", row.getCustomerRelationOwner(), "多人负责人文本");
    }

    private static void expectFailure(Runnable action, String expected)
    {
        try
        {
            action.run();
            throw new AssertionError("预期校验失败：" + expected);
        }
        catch (ServiceException e)
        {
            if (e.getMessage() == null || !e.getMessage().contains(expected))
                throw new AssertionError("预期包含“" + expected + "”，实际为：" + e.getMessage());
        }
    }

    private static CrmBusinessLead row(String stage, LocalDate stakeDate)
    {
        CrmBusinessLead row = new CrmBusinessLead();
        row.setCurrentStage(stage);
        row.setStakeDate(stakeDate == null ? null : date(stakeDate));
        return row;
    }

    private static Date date(LocalDate value)
    {
        return Date.from(value.atStartOfDay(ZONE).toInstant());
    }

    private static LocalDate local(Date value)
    {
        if (value == null) return null;
        if (value instanceof java.sql.Date) return ((java.sql.Date) value).toLocalDate();
        return value.toInstant().atZone(ZONE).toLocalDate();
    }

    private static void assertEquals(Object expected, Object actual, String label)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(label + "预期=" + expected + "，实际=" + actual);
    }
}
