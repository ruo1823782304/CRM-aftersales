package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import com.ruoyi.system.domain.CrmContract;

/** 无测试框架依赖的新签信息业务规则回归测试。 */
public class CrmContractServiceImplTest
{
    public static void main(String[] args)
    {
        businessKeyRequiresAllThreeFields();
        changedAmountCanBeSavedWithoutReason();
        completedAndContractNumberAreBidirectional();
        completedMarksAllTaskNodes();
        urgentFocusCanBeSavedWithoutExpectedSignDate();
        fridayFocusCalculationIsDeterministic();
        expectedSignDateClearsAtThursdayNine();
    }

    private static void businessKeyRequiresAllThreeFields()
    {
        CrmContract contract = validContract();
        contract.setMaintainStart(null);
        assertRejected("请选择维护开始时间", () -> CrmContractServiceImpl.validateBusinessKey(contract));
    }

    private static void changedAmountCanBeSavedWithoutReason()
    {
        CrmContract contract = validContract();
        contract.setAmountChangeDirection("增加");
        contract.setAmountChangeReason(" ");
        CrmContractServiceImpl.validateBusinessRules(contract);
    }

    private static void completedAndContractNumberAreBidirectional()
    {
        CrmContract completedWithoutNumber = validContract();
        completedWithoutNumber.setFocus("已完成");
        assertRejected("关注标识为已完成时，请填写合同编号",
            () -> CrmContractServiceImpl.validateBusinessRules(completedWithoutNumber));

        CrmContract numberWithoutCompleted = validContract();
        numberWithoutCompleted.setFocus("60天内");
        numberWithoutCompleted.setContractNo("HT-001");
        assertRejected("填写合同编号后，关注标识必须为已完成",
            () -> CrmContractServiceImpl.validateBusinessRules(numberWithoutCompleted));
    }

    private static void urgentFocusCanBeSavedWithoutExpectedSignDate()
    {
        for (String focus : new String[]{"2周", "4周", "6周", "已超期"})
        {
            CrmContract contract = validContract();
            contract.setFocus(focus);
            CrmContractServiceImpl.validateBusinessRules(contract);
        }
    }

    private static void completedMarksAllTaskNodes()
    {
        CrmContract contract = validContract();
        contract.setTask60d("否");
        contract.setTask30d("");
        contract.setTask0d("是");
        contract.setFocus("6周");
        CrmContractServiceImpl.validateBusinessRules(contract);
        assertEquals(null, contract.getTask90d());
        assertEquals("否", contract.getTask60d());
        assertEquals("", contract.getTask30d());
        assertEquals("是", contract.getTask0d());

        contract.setFocus(" 已完成 ");
        contract.setContractNo("HT-001");
        CrmContractServiceImpl.validateBusinessRules(contract);
        assertEquals("是", contract.getTask90d());
        assertEquals("是", contract.getTask60d());
        assertEquals("是", contract.getTask30d());
        assertEquals("是", contract.getTask0d());
    }

    private static void fridayFocusCalculationIsDeterministic()
    {
        LocalDate friday = LocalDate.of(2026, 8, 28);
        Date start = Date.from(friday.plusDays(14).atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant());
        assertEquals("2周", CrmContractServiceImpl.calcFocus(start, null, "是", friday));
    }

    private static void expectedSignDateClearsAtThursdayNine()
    {
        assertEquals("0 0 9 ? * THU", CrmContractServiceImpl.EXPECTED_SIGN_CLEAR_CRON);
    }

    private static CrmContract validContract()
    {
        CrmContract contract = new CrmContract();
        contract.setCustomerName("测试客户");
        contract.setProductMode("测试模块");
        contract.setMaintainStart(new Date());
        contract.setEstimatedAmount(new BigDecimal("100"));
        contract.setActualAmount(new BigDecimal("100"));
        contract.setAmountChangeDirection("相等");
        return contract;
    }

    private static void assertRejected(String expectedMessage, Runnable action)
    {
        try
        {
            action.run();
            throw new AssertionError("预期拒绝：" + expectedMessage);
        }
        catch (IllegalArgumentException expected)
        {
            assertEquals(expectedMessage, expected.getMessage());
        }
    }

    private static void assertEquals(Object expected, Object actual)
    {
        if (expected == null ? actual != null : !expected.equals(actual))
        {
            throw new AssertionError("expected=" + expected + ", actual=" + actual);
        }
    }
}
