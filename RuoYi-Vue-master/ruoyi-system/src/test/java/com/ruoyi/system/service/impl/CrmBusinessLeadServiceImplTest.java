package com.ruoyi.system.service.impl;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import java.time.ZoneId;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.domain.CrmBidInfo;
import com.ruoyi.system.domain.CrmCompletedData;

/** 无测试框架依赖的线索跟进周五计算规则测试。 */
public class CrmBusinessLeadServiceImplTest
{
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDate FRIDAY = LocalDate.of(2026, 8, 7);

    public static void main(String[] args) throws Exception
    {
        if (args.length > 0 && "--signed-follow-up".equals(args[0]))
        {
            validatesManualFollowUpStatus();
            preservesSignedFollowUpFields();
            System.out.println("PASS: signed leads use contract category and preserve readonly signing dates; unsigned drafts allow blank dates.");
            return;
        }
        if (args.length > 0 && "--bid-reconciliation".equals(args[0]))
        {
            matchesBidsByLeadNumber();
            matchesCompletedSalesBySignedContract();
            keepsLegacyRowsWhenListingAndExporting();
            System.out.println("PASS: customer aliases/ambiguity, issue-only reconciliation, currency precision, missing/invalid data and export with missing legacy lead numbers");
            return;
        }
        calculatesEveryStageCycle();
        distinguishesOverdueEqualAndFuture();
        clearsTerminalAndMissingPrerequisites();
        preservesImportedValuesOutsideFriday();
        validatesImportPrimaryKeyAndSharedFieldRules();
        validatesOverdueBidChangeFields();
        fillsLegacyNotNullColumnsWithoutAddingBusinessRequirements();
        acceptsManualContractNumberWithoutCompletedRecord();
        validatesManualFollowUpStatus();
        preservesSignedFollowUpFields();
        calculatesSigningDeadline();
        matchesBidsByLeadNumber();
        matchesCompletedSalesBySignedContract();
    }

    private static void calculatesSigningDeadline()
    {
        for (int remaining : new int[] {42, 29, 28, 15, 14, 0, -1})
        {
            CrmBusinessLead lead = new CrmBusinessLead();
            lead.setUnsignedAwardDate(FRIDAY.minusDays(42L - remaining));
            CrmBusinessLeadServiceImpl.applySigningWarning(lead, FRIDAY);
            assertEquals(remaining, lead.getSigningRemainingDays(), "签合剩余天数");
            assertEquals(FRIDAY.plusDays(remaining).toString(), lead.getSigningDeadline(), "签合截止日");
        }
        CrmBusinessLead future = new CrmBusinessLead();
        future.setUnsignedAwardDate(FRIDAY.plusDays(1));
        CrmBusinessLeadServiceImpl.applySigningWarning(future, FRIDAY);
        assertEquals(null, future.getSigningRemainingDays(), "未来中标日不计倒计时");
    }

    private static void matchesBidsByLeadNumber()
    {
        CrmBusinessLead lead = new CrmBusinessLead();
        lead.setLeadNumber(" 0012 ");
        lead.setLeadDisposition("中标");
        lead.setCustomerName("客户简称");
        lead.setOutputAmount(new BigDecimal("1.23"));
        CrmBidInfo bid = new CrmBidInfo();
        bid.setLeadNumber("0012");
        bid.setCustomerName("客户全称");
        bid.setBidAmount(new BigDecimal("12300.00"));
        CrmBidInfo differentNumber = new CrmBidInfo();
        differentNumber.setLeadNumber("12");
        differentNumber.setCustomerName("客户简称");
        var rows = CrmBidInfoServiceImpl.compareLeadBids(List.of(lead), List.of(bid, differentNumber), name -> List.of("客户全称"));
        assertEquals(1, rows.size(), "全称与简称匹配同一客户且金额一致时不显示");
        assertEquals("缺少线索跟进", rows.get(0).get("match"), "保留前导零，不按同名客户匹配");
        assertEquals(true, rows.get(0).get("suggestion").toString().contains("线索跟进"), "缺失记录提供处理入口说明");

        rows = CrmBidInfoServiceImpl.compareLeadBids(List.of(lead), List.of(bid), List::of);
        assertEquals("客户名称不一致：线索跟进为「客户简称」，中标信息为「客户全称」", rows.get(0).get("reason"), "未登记的简称不能猜测为同一客户");
        rows = CrmBidInfoServiceImpl.compareLeadBids(List.of(lead), List.of(bid),
            name -> name.equals("客户简称") ? List.of("客户全称", "其他客户") : List.of(name));
        assertEquals(1, rows.size(), "简称歧义时不能隐藏问题");
        lead.setCustomerName(null);
        rows = CrmBidInfoServiceImpl.compareLeadBids(List.of(lead), List.of(bid), name -> List.of("客户全称"));
        assertEquals(1, rows.size(), "客户名称未填不能匹配到客户主数据的空简称");
        lead.setCustomerName("客户简称");
        bid.setCustomerName(" 客户简称 ");
        rows = CrmBidInfoServiceImpl.compareLeadBids(List.of(lead), List.of(bid), name -> { throw new AssertionError("同名不需查询客户表"); });
        assertEquals(0, rows.size(), "同名正常记录不显示");
        lead.setCustomerRelationOwner("张三,李四"); bid.setCustomerRelationOwner("张三");
        rows = CrmBidInfoServiceImpl.compareLeadBids(List.of(lead), List.of(bid), List::of);
        assertEquals(true, rows.get(0).get("reason").toString().contains("客户关系责任人不一致"), "真实的多人负责人差异仍保留");
        assertEquals(true, rows.get(0).get("reason").toString().contains("线索跟进为「张三,李四」"), "两边值标明来源");
    }

    private static void keepsLegacyRowsWhenListingAndExporting() throws Exception
    {
        var signed = new CrmBidInfo(); signed.setId(1L); signed.setLeadNumber("L-001"); signed.setContractSigned("是");
        var legacy = new CrmBidInfo(); legacy.setId(2L); // 历史数据可能缺少线索编号，导出仍须保留。
        var link = new CrmBusinessLead(); link.setLeadNumber("L-001");
        List<CrmBidInfo> source = new java.util.ArrayList<>(List.of(signed, legacy));
        var completed = new java.util.ArrayList<com.ruoyi.system.service.ICrmCompletedService.LeadContract>();
        int[] lookups = {0};
        var service = new CrmBidInfoServiceImpl();
        Map<String, Object> dependencies = Map.of(
            "mapper", java.lang.reflect.Proxy.newProxyInstance(com.ruoyi.system.mapper.CrmBidInfoMapper.class.getClassLoader(),
                new Class<?>[]{com.ruoyi.system.mapper.CrmBidInfoMapper.class}, (p, m, a) -> source),
            "leadMapper", java.lang.reflect.Proxy.newProxyInstance(com.ruoyi.system.mapper.CrmBusinessLeadMapper.class.getClassLoader(),
                new Class<?>[]{com.ruoyi.system.mapper.CrmBusinessLeadMapper.class}, (p, m, a) -> {
                    lookups[0]++; assertEquals(List.of("L-001"), a[0], "仅查询有编号的中标记录"); return List.of(link);
                }),
            "completedService", java.lang.reflect.Proxy.newProxyInstance(com.ruoyi.system.service.ICrmCompletedService.class.getClassLoader(),
                new Class<?>[]{com.ruoyi.system.service.ICrmCompletedService.class}, (p, m, a) -> completed));
        for (var entry : dependencies.entrySet())
        {
            var field = CrmBidInfoServiceImpl.class.getDeclaredField(entry.getKey()); field.setAccessible(true); field.set(service, entry.getValue());
        }
        assertEquals(source, service.selectList(new CrmBidInfo()), "列表和整批导出保留无编号历史记录，不因空键崩溃");
        source.clear(); legacy.setContractSigned("是"); source.add(legacy);
        assertEquals(source, service.selectList(new CrmBidInfo()), "已签署但缺编号的历史记录仍能导出");
        legacy.setLeadNumber(" ");
        assertEquals(source, service.selectList(new CrmBidInfo()), "空白线索编号与未填编号保持一致");
        assertEquals(1, lookups[0], "没有有效线索编号时不发起关联查询");
        source.clear(); source.add(signed);
        signed.setContractNo("S-1"); signed.setContractSignDate(date(FRIDAY));
        link.setContractNo("S-1"); link.setCustomerName("客户甲");
        link.setContractCustomer("旧关联客户"); link.setContractProduct("旧关联产品");
        completed.add(new com.ruoyi.system.service.ICrmCompletedService.LeadContract("S-1", "客户甲", "产品1"));
        completed.add(new com.ruoyi.system.service.ICrmCompletedService.LeadContract("S-1", "客户甲", "产品2"));
        service.selectList(new CrmBidInfo());
        assertEquals(false, signed.isContractNeedsReview(), "列表合同待核对标记也使用合同编号和实际客户名称，不依赖隐藏字段");
        link.setCustomerName("其他客户");
        service.selectList(new CrmBidInfo());
        assertEquals(true, signed.isContractNeedsReview(), "同号合同不能跨客户匹配");
    }

    private static void matchesCompletedSalesBySignedContract()
    {
        CrmBusinessLead signed = new CrmBusinessLead();
        signed.setLeadDisposition("中标");
        signed.setContractSigned("是");
        signed.setContractNo(" A-001 ");
        signed.setLeadNumber("L-001");
        signed.setOutputAmount(new BigDecimal("1.23"));
        CrmBusinessLead unsigned = new CrmBusinessLead();
        unsigned.setLeadDisposition("中标");
        unsigned.setContractSigned("否");
        unsigned.setContractNo("B-002");
        unsigned.setOutputAmount(BigDecimal.ONE);
        CrmBusinessLead signedWithoutCompleted = new CrmBusinessLead();
        signedWithoutCompleted.setLeadDisposition("中标");
        signedWithoutCompleted.setContractSigned("是");
        signedWithoutCompleted.setContractNo("C-003");
        signedWithoutCompleted.setLeadNumber("L-003");

        var rows = CrmBidInfoServiceImpl.compareSignedAmounts(List.of(signed, unsigned, signedWithoutCompleted), List.of(
            completed(1L, "a-001", "10,000.05"), completed(2L, "A-001", "2299.95"),
            completed(3L, "B-002", "10000"), completed(4L, "", "100")));
        assertEquals(false, rows.stream().anyMatch(row -> "a-001".equalsIgnoreCase((String) row.get("contractNo"))),
            "金额一致不显示，忽略合同号大小写和首尾空格且合并同合同明细");
        assertEquals("未找到对应的已中标且已签署线索", rows.stream().filter(row -> "B-002".equals(row.get("contractNo")))
            .findFirst().orElseThrow().get("status"), "未签线索排除");
        assertEquals("已完成商务或工单缺合同编号", rows.get(0).get("status"), "保留缺合同号的明细");
        assertEquals("未找到对应的已完成商务或工单记录", rows.stream().filter(row -> "C-003".equals(row.get("contractNo")))
            .findFirst().orElseThrow().get("status"), "保留仅线索侧有合同的记录");
        for (String amount : List.of("12299.9999999993", "12300.0000000001"))
            assertEquals(0, CrmBidInfoServiceImpl.compareSignedAmounts(List.of(signed), List.of(completed(1L, "A-001", amount))).size(),
                "浮点尾差按金额精度归一后不误报");
        var difference = CrmBidInfoServiceImpl.compareSignedAmounts(List.of(signed), List.of(
            completed(1L, "A-001", "10000.05"), completed(2L, "A-001", "2299.96"))).get(0);
        assertEquals("合同签署金额不一致", difference.get("status"), "真实的一分钱差异仍显示");
        assertEquals(2, difference.get("completedCount"), "商务与工单合计");
        assertEquals("0.01", difference.get("difference").toString(), "差额为已完成减线索产出");
        assertEquals(true, difference.get("suggestion").toString().contains("差额＝"), "说明差额方向和单位");
        var invalid = CrmBidInfoServiceImpl.compareSignedAmounts(List.of(signed), List.of(completed(1L, "A-001", "无金额"))).get(0);
        assertEquals("金额未填写或不是有效数字", invalid.get("status"), "不能将无效金额当成零隐藏");
        assertEquals(null, invalid.get("difference"), "金额无法比较时不伪造差额");
    }

    private static CrmCompletedData completed(long id, String contract, String amount)
    {
        CrmCompletedData row = new CrmCompletedData();
        row.setId(id);
        row.setDataJson(String.format("{\"合同编号\":\"%s\",\"售卖金额\":\"%s\"}", contract, amount));
        return row;
    }

    private static void validatesManualFollowUpStatus()
    {
        CrmBusinessLeadServiceImpl service = new CrmBusinessLeadServiceImpl();
        CrmBusinessLead lead = new CrmBusinessLead();
        lead.setFollowUpStatus("中标未签署合同");
        lead.setOutputAmount(BigDecimal.ONE);
        service.prepareOutcome(lead, null);
        assertEquals("中标", lead.getLeadDisposition(), "中标状态");
        assertEquals("否", lead.getContractSigned(), "未签署");
        lead.setFollowUpStatus("中标已签署合同");
        expectFailure(() -> service.prepareOutcome(lead, null), "合同编号");
        lead.setFollowUpStatus("线索放弃");
        service.prepareOutcome(lead, null);
        assertEquals("放弃", lead.getLeadDisposition(), "放弃");
        lead.setFollowUpStatus("跟进中");
        service.prepareOutcome(lead, null);
        assertEquals(null, lead.getLeadDisposition(), "跟进中清除终结状态");
    }

    private static void preservesSignedFollowUpFields()
    {
        var service = new CrmBusinessLeadServiceImpl();
        var existing = new CrmBusinessLead();
        Date original = java.sql.Date.valueOf("2026-12-11");
        existing.setExpectedSignDate(original);
        existing.setLeadDisposition("中标");
        existing.setContractSigned("是");
        existing.setOutputAmount(BigDecimal.ONE);
        existing.setContractNo("CRM-001");
        for (boolean legacy : new boolean[]{false, true}) {
            var row = new CrmBusinessLead();
            if (!legacy) {
                row.setFollowUpStatus("中标已签署合同");
                row.setOutputAmount(BigDecimal.ONE);
                row.setContractNo("CRM-001");
            }
            row.setStatusCategory("意向沟通");
            row.setExpectedSignDate(java.sql.Date.valueOf("2026-12-31"));
            service.prepareOutcome(row, existing);
            assertEquals("合同签署", row.getStatusCategory(), "签署分类覆盖手填值及旧导入");
            assertEquals(original, row.getExpectedSignDate(), "只读日期保留已有值");
        }
        var row = new CrmBusinessLead();
        row.setFollowUpStatus("中标已签署合同");
        row.setContractNo("CRM-002");
        row.setOutputAmount(BigDecimal.ONE);
        row.setExpectedSignDate(java.sql.Date.valueOf("2026-12-31"));
        service.prepareOutcome(row, null);
        assertEquals(null, row.getExpectedSignDate(), "新增已签署线索不接受预计日期");
        assertEquals("合同签署", row.getStatusCategory(), "新增签署分类");
        row.setFollowUpStatus("中标未签署合同");
        service.prepareOutcome(row, null);
        assertEquals(null, row.getExpectedSignDate(), "未签署允许暂存空日期");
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

    private static void validatesOverdueBidChangeFields()
    {
        CrmBusinessLeadServiceImpl service = new CrmBusinessLeadServiceImpl();
        CrmBusinessLead lead = new CrmBusinessLead(); lead.setLeadNumber("BID-OVERDUE");
        lead.setCurrentStage("投标"); lead.setNeedChange("否");
        lead.setExpectedCompletionDate(date(LocalDate.now(ZONE).minusDays(1)));
        expectFailure(() -> service.validateImport(lead), "预计变更时间");
        lead.setExpectedChangeDate(new Date()); lead.setChangeCount(0); lead.setAnomalyReason("重新排期");
        service.validateImport(lead);
        lead.setExpectedChangeDate(null); lead.setChangeCount(null); lead.setAnomalyReason(null);
        lead.setCurrentStage("报价"); service.validateImport(lead);
        lead.setCurrentStage("投标"); lead.setExpectedCompletionDate(date(LocalDate.now(ZONE)));
        service.validateImport(lead);
    }

    private static void validatesImportPrimaryKeyAndSharedFieldRules()
    {
        CrmBusinessLeadServiceImpl service = new CrmBusinessLeadServiceImpl();
        CrmBusinessLead row = new CrmBusinessLead();
        row.setLeadNumber("L-001");
        row.setCustomerRelationOwner("张三、李四");
        row.setCurrentStage("立项");
        row.setCycleDays(28);
        row.setStakeStatus("预算获取");
        row.setNeedChange("是");
        row.setCustomerHasBudget("是");
        row.setOurCompanyIsIntendedVendor("否");
        row.setProjectHasHandshake("是");
        service.validateImport(row);

        CrmBusinessLead missingNumber = new CrmBusinessLead();
        expectFailure(() -> service.validateImport(missingNumber), "线索编号");

        CrmBusinessLead invalidStage = new CrmBusinessLead();
        invalidStage.setLeadNumber("L-002");
        invalidStage.setCurrentStage("源数据自定义节点");
        expectFailure(() -> service.validateImport(invalidStage), "当前节点");

        CrmBusinessLead invalidCycle = new CrmBusinessLead();
        invalidCycle.setLeadNumber("L-003");
        invalidCycle.setCycleDays(21);
        expectFailure(() -> service.validateImport(invalidCycle), "时间周期");

        CrmBusinessLead invalidStake = new CrmBusinessLead();
        invalidStake.setLeadNumber("L-004");
        invalidStake.setStakeStatus("预算获知");
        expectFailure(() -> service.validateImport(invalidStake), "打桩情况");
    }

    private static void acceptsManualContractNumberWithoutCompletedRecord()
    {
        CrmBusinessLeadServiceImpl service = new CrmBusinessLeadServiceImpl();
        CrmBusinessLead lead = new CrmBusinessLead();
        lead.setLeadDisposition("中标");
        expectFailure(() -> service.prepareOutcome(lead, null), "产出");
        lead.setOutputAmount(BigDecimal.ZERO);
        expectFailure(() -> service.prepareOutcome(lead, null), "是否签署合同");
        lead.setContractSigned("是");
        lead.setContractNo("A".repeat(101));
        expectFailure(() -> service.prepareOutcome(lead, null), "不能超过100个字符");
        lead.setContractNo(" 001-手填/2E+13 ");
        assertEquals(true, service.prepareOutcome(lead, null), "允许直接填写合同编号");
        assertEquals("001-手填/2E+13", lead.getContractNo(), "保留合同号文本");
        CrmBusinessLead legacyImport = new CrmBusinessLead();
        assertEquals(false, service.prepareOutcome(legacyImport, lead), "旧模板保持签署状态");
        assertEquals(lead.getContractNo(), legacyImport.getContractNo(), "旧模板保持合同编号");

        lead.setContractProduct("原关联合同产品");
        CrmBusinessLead edit = new CrmBusinessLead();
        edit.setFollowUpStatus("中标已签署合同");
        edit.setOutputAmount(BigDecimal.ONE);
        edit.setContractNo(lead.getContractNo());
        service.prepareOutcome(edit, lead);
        assertEquals(lead.getContractProduct(), edit.getContractProduct(), "同一合同保留原关联信息");
        edit.setContractNo("另一个合同编号");
        edit.setContractProduct(null);
        service.prepareOutcome(edit, lead);
        assertEquals(null, edit.getContractProduct(), "换合同编号时不沿用旧关联信息");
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
