package com.ruoyi.agent;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;
import static com.ruoyi.agent.CrmDataCheckRules.*;

/** 最小可运行回归：真实固定判定与合成记录，不请求模型、不写业务表。 */
public final class CrmDataCheckTest {
    private static Rule rule(String source, String family) { return RULES.stream().filter(r -> r.source().equals(source) && r.family().equals(family)).findFirst().orElseThrow(); }
    private static Snapshot snapshot(Map<String, List<JSONObject>> rows) { return new Snapshot(rows, 2026, 0, LocalDate.of(2026, 12, 21)); }
    private static JSONArray findings(Snapshot snapshot, String source, String family) { return snapshot.run(rule(source, family)).getJSONArray("findings"); }
    private static JSONObject completed(long id, String customer, String product, String contract, String day, String amount) {
        return JSONObject.of("id", id, "data_json", JSON.toJSONString(JSONObject.of("客户名称", customer, "产品名称", product,
            "合同编号", contract, "签署时间", day, "维护开始日期", "2026-01-01", "维护金额", amount, "售卖金额", amount, "全年可开票金额", amount)), "batchStatus", "当前");
    }
    private static JSONObject contract(long id, String amount) { return JSONObject.of("id", id, "customer_name", "甲", "product_mode", "产品", "maintain_start", "2026-01-01", "contract_no", "A-2026-9", "actual_amount", amount, "sign_date", "2026-06-01", "focus", "已完成"); }
    private static void reject(Runnable action) { try { action.run(); throw new AssertionError("expected rejection"); } catch (ServiceException expected) { } }
    public static void main(String[] args) throws Exception {
        if (!CrmDataCheckTest.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
        assert RULES.stream().map(Rule::id).distinct().count() == RULES.size();
        assert RULES.stream().noneMatch(r -> Set.of("weekly", "annual", "market").contains(r.family())) : "do not duplicate existing form/import/submission checks";
        for (Rule r : RULES) {
            table(r.source()); if (!r.target().isEmpty()) table(r.target()); r.dependencies().forEach(CrmDataCheckRules::table);
            for (String jargon : List.of("实绩", "台账", "精确命中", "候选", "回写")) assert !r.description().contains(jargon) && !r.name().contains(jargon) : r.id();
            assert r.description().contains(name(r.source())) && r.description().contains("不会自动修改数据") : r.id();
        }
        maintenanceChecks();
        signingEvidenceChecks();
        workbookChecks();
        JSONObject oldFinding = JSONObject.of("ruleId", "old", "field", "关联记录", "left", "已找到", "right", "未匹配", "source", "已完成新签", "target", "新签信息", "leftField", "关联记录", "rightField", "校验条件");
        JSONObject oldResult = JSONObject.of("rules", List.of(JSONObject.of("ruleId", "old", "definition", JSONObject.of("matching", "历史匹配键", "fields", "历史比较字段", "reason", "历史判定说明"))), "findings", List.of(oldFinding));
        CrmDataCheckService.describeSavedResult(oldResult);
        assert oldFinding.getString("field").equals("未找到对应的新签信息记录");
        assert oldFinding.getString("ruleDescription").contains("历史匹配键") && !oldFinding.getString("ruleDescription").contains("维护开始日期");
        assert oldFinding.getString("rightField").isEmpty();
        oldFinding.put("ruleDescription", "已经保存的说明"); CrmDataCheckService.describeSavedResult(oldResult);
        assert oldFinding.getString("ruleDescription").equals("已经保存的说明");
        JSONObject validInput = JSONObject.of("tables", List.of("invoice"), "year", 2026, "month", 0, "asOf", "2026-12-21");
        assert CrmDataCheckService.input(validInput).tables().equals(List.of("invoice"));
        for (String code : List.of("patch", "handover", "mojiadi", "promotion", "market_research", "sign_forecast")) {
            assert !table(code).name().isBlank() : "retain table names for historical results";
            reject(() -> CrmDataCheckService.input(new JSONObject(validInput).fluentPut("tables", List.of(code))));
        }
        reject(() -> CrmDataCheckService.input(new JSONObject(validInput).fluentPut("tables", List.of("crm_user;delete"))));
        reject(() -> CrmDataCheckService.input(new JSONObject(validInput).fluentPut("month", 13)));
        reject(() -> CrmDataCheckService.input(new JSONObject(validInput).fluentPut("asOf", "2100-01-01")));

        JSONObject actual = completed(10, "甲", "产品", "A-2026-9", "2026-06-01", "100.10");
        JSONObject ledger = contract(20, "80.10");
        Snapshot s = snapshot(Map.of("completed_standard", List.of(actual), "contract", List.of(ledger)));
        JSONObject a = findings(s, "completed_standard", "ledger").getJSONObject(0), b = findings(s, "contract", "ledger").getJSONObject(0);
        assert a.getString("field").equals("实际金额（元）") && a.getString("left").equals("100.1") && a.getString("right").equals("80.1");
        assert a.getString("difference").equals("-20.0") && a.getString("reason").contains("两张业务表");
        assert a.getString("leftField").equals("维护金额") && a.getString("rightField").contains("签署金额") : "retain each business table's actual field name";
        assert a.getString("fingerprint").equals(b.getString("fingerprint")) : "opposite directions must share a finding fingerprint";
        JSONObject coded = completed(15, "甲", "产品", "A-2026-9", "2026-06-01", "80.10");
        JSONObject codedJson = JSON.parseObject(coded.getString("data_json")); codedJson.put("产品编码", "12"); coded.put("data_json", JSON.toJSONString(codedJson));
        JSONObject codedLedger = contract(20, "80.10"); codedLedger.put("product_mode", "012-产品");
        assert findings(snapshot(Map.of("completed_standard", List.of(coded), "contract", List.of(codedLedger))), "completed_standard", "ledger").isEmpty() : "reuse current product-code/name matching and leading-zero normalization";
        ledger.put("actual_amount", "100.1000"); assert findings(s, "completed_standard", "ledger").isEmpty() : "decimal trailing zero is not a difference";
        ledger.put("actual_amount", "0"); actual = completed(10, "甲", "产品", "A-2026-9", "2026-06-01", "0");
        assert findings(snapshot(Map.of("completed_standard", List.of(actual), "contract", List.of(ledger))), "completed_standard", "ledger").isEmpty() : "zero is a real amount";
        JSONObject part1 = completed(10, "甲", "产品", "A-2026-9", "2026-06-01", "0.1"), part2 = completed(11, "甲", "产品", "A-2026-9", "2026-06-01", "0.2");
        ledger.put("actual_amount", "0.30");
        assert findings(snapshot(Map.of("completed_commerce", List.of(part1, part2), "contract", List.of(ledger))), "completed_commerce", "ledger").isEmpty() : "sum allocated non-maintenance rows exactly";
        assert findings(snapshot(Map.of("completed_standard", List.of(part1, part2), "contract", List.of(ledger))), "completed_standard", "ledger").getJSONObject(0).getString("kind").equals("待核实") : "multiple maintenance candidates must not be summed";
        JSONArray duplicates = findings(snapshot(Map.of("completed_standard", List.of(part1), "contract", List.of(ledger, contract(21, "0.1")))), "completed_standard", "ledger");
        assert duplicates.getJSONObject(0).getString("kind").equals("待核实");
        JSONArray missing = findings(snapshot(Map.of("completed_standard", List.of(part1))), "completed_standard", "ledger");
        assert missing.getJSONObject(0).getString("reason").contains("权限");
        JSONObject invalid = completed(12, "甲", "产品", "A-2026-9", "2026-02-30", "不是金额");
        JSONArray bad = findings(snapshot(Map.of("completed_commerce", List.of(invalid), "contract", List.of(ledger))), "completed_commerce", "ledger");
        assert bad.stream().anyMatch(v -> ((JSONObject)v).getString("left").contains("不是金额"));
        assert bad.stream().anyMatch(v -> ((JSONObject)v).getString("left").contains("2026-02-30"));
        part2 = completed(11, "甲", "产品", "A-2026-9", "2026-06-02", "0.2");
        assert findings(snapshot(Map.of("completed_commerce", List.of(part1, part2), "contract", List.of(ledger))), "completed_commerce", "ledger").getJSONObject(0).getString("kind").equals("待核实") : "multiple actual dates must not pick the first";

        JSONObject predicted = JSONObject.of("id", 30, "forecast_month", "2026-06", "customer_name", "甲", "product_module", "产品", "contract_no", "A-2026-9", "category", "维护合同",
            "data_json", JSON.toJSONString(JSONObject.of("预计签署时间", "2026-07-01", "预测维护金额", "100", "预计开票金额", "100")));
        Snapshot monthly = new Snapshot(Map.of("forecast_sign", List.of(predicted), "completed_standard", List.of(completed(10, "甲", "产品", "A-2026-9", "2026-06-01", "100"))), 2026, 6, LocalDate.of(2026, 6, 30));
        JSONArray deviations = findings(monthly, "forecast_sign", "forecast");
        assert deviations.size() == 1 && deviations.getJSONObject(0).getString("kind").equals("预测偏差") : "forecast month is snapshot month, not the estimated date month";
        assert deviations.getJSONObject(0).getString("left").equals("2026-07-01");
        assert findings(new Snapshot(Map.of("forecast_sign", List.of(predicted)), 2026, 6, LocalDate.of(2026, 6, 30)), "forecast_sign", "forecast").getJSONObject(0).getString("kind").equals("正常状态") : "future forecast not overdue";

        JSONObject lead = JSONObject.of("id", 40, "lead_number", "L1", "lead_status", "中标", "current_stage", "投果-中标", "stake_date", "2026-11-09", "customer_name", "甲", "output_amount", "1", "contract_signed", "否");
        JSONObject bid = JSONObject.of("id", 41, "lead_number", "L1", "customer_name", "甲", "bid_date", "2026-11-09", "bid_amount", "10000.00", "contract_signed", "否", "bid_time_type", "本周中标");
        assert findings(snapshot(Map.of("lead", List.of(lead), "bid", List.of(bid))), "lead", "bid").isEmpty() : "use current lead_status mapping, convert ten-thousand yuan";
        lead.put("current_stage", "报价");
        assert findings(snapshot(Map.of("lead", List.of(lead), "bid", List.of(bid))), "lead", "bid").stream().noneMatch(v -> ((JSONObject)v).getString("field").equals("中标日期")) : "a different stage's stake date is not an award date";
        lead.put("current_stage", "投果-中标");
        bid.put("bid_amount", "9000");
        var leadBid = snapshot(Map.of("lead", List.of(lead), "bid", List.of(bid)));
        assert findings(leadBid, "lead", "bid").getJSONObject(0).getString("fingerprint").equals(findings(leadBid, "bid", "bid").getJSONObject(0).getString("fingerprint"));
        assert findings(leadBid, "lead", "deadline").isEmpty() : "day 42 not overdue";
        lead.put("stake_date", "2026-11-08"); bid.put("bid_date", "2026-11-08");
        assert findings(leadBid, "lead", "deadline").getJSONObject(0).getString("kind").equals("业务提醒") : "day 43 overdue";
        bid.put("bid_date", "2026-11-07");
        assert findings(leadBid, "lead", "deadline").getJSONObject(0).getString("kind").equals("待核实") : "date conflict precedes deadline verdict";

        JSONObject payment1 = JSONObject.of("id", 50, "customer_name", "甲", "contract_no", "A-2026-9", "payment_round", "A-2026-9-1", "contract_amount", "100", "paid_amount", "120", "payment_date", "2025-01-01");
        JSONObject payment2 = new JSONObject(payment1); payment2.put("id", 51); payment2.put("payment_round", "A-2026-9-2"); payment2.put("paid_amount", "-20"); payment2.put("payment_date", "2026-01-01");
        var settlement = snapshot(Map.of("payment", List.of(payment1, payment2)));
        JSONArray totals = findings(settlement, "payment", "totals");
        assert totals.size() == 1 && totals.getJSONObject(0).getString("kind").equals("正常状态") && totals.getJSONObject(0).getString("reason").contains("已终结");
        payment2.put("contract_amount", "200");
        assert findings(settlement, "payment", "totals").getJSONObject(0).getString("reason").contains("不同合同总额");
        JSONObject invoice = JSONObject.of("id", 60, "invoiced", "是", "invoice_due_date", "2026-12-21", "amount", "100", "invoice_amount", "0");
        assert findings(snapshot(Map.of("invoice", List.of(invoice))), "invoice", "overdue").isEmpty() : "due today is not overdue";
        invoice.put("invoice_due_date", "2026-12-20");
        assert findings(snapshot(Map.of("invoice", List.of(invoice))), "invoice", "overdue").size() == 2;
        JSONObject issue = JSONObject.of("id", 70, "submit_time", "2026-12-02", "resolve_time", "2026-12-01", "close_time", "2026-11-30");
        assert findings(snapshot(Map.of("issue", List.of(issue))), "issue", "issue").size() == 2 : "each wrong date has its own field finding";
        assert snapshot(Map.of()).run(rule("issue", "issue")).getString("status").equals("empty");
        JSONObject service = JSONObject.of("id", 71, "task_confirmed", 1, "dispatch_date", "2026-12-01", "deadline_date", "2026-12-20", "focus", "预计完成");
        assert findings(snapshot(Map.of("service", List.of(service))), "service", "service").getJSONObject(0).getString("kind").equals("业务提醒");
        service.put("task_confirmed", 0); assert findings(snapshot(Map.of("service", List.of(service))), "service", "service").isEmpty();

        var scope = new CrmAgentData.Scope(false, Map.of("crm_market_research_record", new CrmAgentData.Restriction(List.of("8"), List.of("甲"))), "scope");
        assert CrmAgentData.ownerSql(scope, "crm_market_research_record", "r").contains("r.service_manager");
        assert !CrmAgentData.ownerSql(scope, "crm_market_research_record", "r").contains("r.responsible IN");
        for (Rule r : RULES) assert snapshot(Map.of()).run(r).getString("status").equals("empty") : r.id();
        if (List.of(args).contains("--database")) database();
        System.out.println("PASS: " + TABLES.size() + " business tables, " + RULES.size() + " directional rules; field evidence, exact decimals, duplicate matching, snapshot months, date boundaries, refunds and current domain mappings.");
    }

    private static void signingEvidenceChecks() {
        JSONObject lead = JSONObject.of("id", 101, "lead_number", "L-SIGNED", "lead_status", "中标", "customer_name", "苏州信托有限公司",
            "contract_no", "SS-20261103-070", "contract_signed", "是", "promotion_product", "制度升级", "expected_sign_date", "2026-12-30",
            "current_stage", "投果-中标", "stake_date", "2026-10-01", "output_amount", "48.5");
        JSONObject actual = completed(201, "苏州信托有限公司", "金融基础数据报送", "SS-20261103-070", "2026-12-08", "485000");
        var rows = new HashMap<String, List<JSONObject>>(); rows.put("lead", List.of(lead)); rows.put("completed_commerce", List.of(actual));
        assert findings(snapshot(rows), "lead", "signed").isEmpty() : "manual contract number + visible customer must work without hidden association fields";
        lead.put("contract_customer", "旧关联客户"); lead.put("contract_product", "旧关联产品");
        assert findings(snapshot(rows), "lead", "signed").isEmpty() : "stale hidden metadata must not override visible business fields";
        JSONObject secondProduct = completed(202, "苏州信托有限公司", "另一产品", "SS-20261103-070", "2026-12-09", "0");
        rows.put("completed_commerce", List.of(actual, secondProduct));
        assert findings(snapshot(rows), "lead", "signed").isEmpty() : "one signed contract may contain multiple products, and leads have no actual signing date to compare";
        lead.put("customer_name", "其他客户");
        assert findings(snapshot(rows), "lead", "signed").size() == 1 : "same contract number must not match another customer";
        lead.put("customer_name", "苏州信托有限公司"); lead.put("contract_no", "");
        JSONArray missing = findings(snapshot(rows), "lead", "signed");
        assert missing.size() == 1 && missing.getJSONObject(0).getString("field").equals("合同编号") : "missing lookup fields must not produce a second false no-match finding";
        lead.put("contract_no", "SS-20261103-070");
        JSONObject bid = JSONObject.of("id", 301, "lead_number", "L-SIGNED", "customer_name", "苏州信托有限公司", "contract_no", "SS-20261103-070",
            "contract_signed", "是", "contract_sign_date", "2026-12-08", "bid_date", "2026-10-01", "bid_time_type", "本周中标");
        rows.put("bid", List.of(bid)); rows.put("completed_commerce", List.of(actual));
        assert findings(snapshot(rows), "bid", "signed").isEmpty();
        bid.put("contract_sign_date", "2026-12-10");
        JSONObject mismatch = findings(snapshot(rows), "bid", "signed").getJSONObject(0);
        assert mismatch.getString("kind").equals("字段差异") && mismatch.getString("source").equals("中标信息");
        assert mismatch.getString("target").equals(name("completed_commerce"));
        assert mismatch.getString("left").equals("2026-12-10") && mismatch.getString("right").equals("2026-12-08");
        assert mismatch.getString("leftField").equals("合同签署日期") && mismatch.getString("rightField").equals("签署时间");
        assert findings(snapshot(rows), "lead", "deadline").stream().noneMatch(v -> ((JSONObject)v).getString("field").equals("实际签署日期")) : "deadline checks cannot invent a lead signing-date field";
        bid.put("contract_sign_date", "");
        assert findings(snapshot(rows), "bid", "signed").getJSONObject(0).getString("kind").equals("待核实");
        bid.put("contract_sign_date", "2026-12-08"); rows.put("completed_commerce", List.of(actual, secondProduct));
        JSONObject conflicting = findings(snapshot(rows), "bid", "signed").getJSONObject(0);
        assert conflicting.getString("kind").equals("待核实") && conflicting.getString("right").contains("2026-12-09") : "retain conflicting completed dates rather than choosing one";
        rows.put("completed_commerce", List.of(actual));
        JSONObject late = findings(snapshot(rows), "lead", "deadline").getJSONObject(0);
        assert late.getString("kind").equals("业务提醒") && late.getString("target").equals(name("completed_commerce")) : "a late-signature reminder must cite the real dated evidence";
        bid.put("contract_sign_date", "2026-12-08");
        assert snapshot(rows).signedMatches(bid).size() == 1 : "the same contract/customer lookup also supports bid date checks";
        JSONObject foreign = completed(203, "其他客户", "同名产品", "SS-20261103-070", "2026-12-08", "1");
        rows.put("completed_commerce", List.of(actual, foreign));
        assert findings(snapshot(rows), "lead", "signed_amount").isEmpty() : "amount checks must not sum another customer's same-numbered contract";
    }

    private static void maintenanceChecks() {
        JSONObject actual = completed(101, "甲", "产品", "新合同", "2026-06-01", "100");
        JSONObject task = contract(201, "80"); task.put("contract_no", ""); task.put("focus", "2周");
        var rows = Map.of("completed_standard", List.of(actual), "contract", List.of(task));
        JSONObject pending = findings(snapshot(rows), "completed_standard", "ledger").getJSONObject(0);
        assert pending.getString("kind").equals("待对齐") && pending.getString("reason").contains("对齐未完成");
        assert pending.getString("right").contains("2周") && pending.getString("left").contains("新合同");
        assert pending.getString("ruleDescription").contains("不用合同编号查找");
        assert findings(snapshot(Map.of("contract", List.of(task))), "contract", "ledger").isEmpty() : "unfinished task does not require completion evidence";
        task.put("focus", "已完成"); task.put("actual_amount", "100"); task.put("contract_no", "新合同");
        task.put("sign_date", "2026-07-01");
        assert findings(snapshot(rows), "completed_standard", "ledger").isEmpty() : "standard sync does not replace or compare estimated signature date";
        assert findings(snapshot(rows), "contract", "ledger").isEmpty();
        task.put("contract_no", "其他合同");
        assert findings(snapshot(rows), "completed_standard", "ledger").getJSONObject(0).getString("field").equals("合同编号");
        for (int days : List.of(1, 7, 8)) {
            task.put("maintain_start", LocalDate.of(2026, 1, 1).plusDays(days).toString());
            JSONObject forward = findings(snapshot(rows), "completed_standard", "ledger").getJSONObject(0);
            JSONObject reverse = findings(snapshot(rows), "contract", "ledger").getJSONObject(0);
            if (days <= 7) {
                assert forward.getString("kind").equals("疑似同一业务");
                assert forward.getString("field").contains(days + "天") && forward.getString("right").contains("其他合同");
                assert forward.getString("fingerprint").equals(reverse.getString("fingerprint"));
            } else assert forward.getString("kind").equals("待核实") : "eight days must not be auto-matched";
        }
        task.put("maintain_start", "2026-01-01");
        JSONObject noDate = new JSONObject(actual); JSONObject data = JSON.parseObject(noDate.getString("data_json"));
        data.remove("维护开始日期"); noDate.put("data_json", data.toJSONString());
        assert findings(snapshot(Map.of("completed_standard", List.of(noDate), "contract", List.of(task))), "completed_standard", "ledger")
            .getJSONObject(0).getString("field").contains("匹配字段") : "contract number cannot replace missing maintenance date";
        data.put("维护开始日期", "2026-01-01"); data.put("维护金额", "无效金额"); noDate.put("data_json", data.toJSONString());
        task.put("focus", "2周");
        assert findings(snapshot(Map.of("completed_standard", List.of(noDate), "contract", List.of(task))), "completed_standard", "ledger")
            .getJSONObject(0).getString("kind").equals("待核实") : "invalid actual amount must not suggest syncing";
        JSONObject closeTask = new JSONObject(task); closeTask.put("id", 202); closeTask.put("maintain_start", "2026-01-04"); closeTask.put("focus", "4周");
        assert findings(snapshot(Map.of("contract", List.of(task, closeTask))), "contract", "maintenance_cycle").getJSONObject(0).getString("field").contains("3天");
        closeTask.put("maintain_start", "2026-07-01");
        assert findings(snapshot(Map.of("contract", List.of(task, closeTask))), "contract", "maintenance_cycle").isEmpty() : "half-year interval is not a duplicate";
        closeTask.put("maintain_start", "2027-01-01");
        assert findings(snapshot(Map.of("contract", List.of(task, closeTask))), "contract", "maintenance_cycle").isEmpty() : "annual interval is not a duplicate";
        closeTask.put("maintain_start", "2026-01-04"); closeTask.put("customer_name", "乙");
        assert findings(snapshot(Map.of("contract", List.of(task, closeTask))), "contract", "maintenance_cycle").isEmpty() : "customer boundary is exact";
        assert task.getString("contract_no").equals("其他合同") && task.getString("actual_amount").equals("100") : "checks never write back";
    }

    private static void workbookChecks() throws Exception {
        Rule r = rule("completed_standard", "ledger"); Check check = new Check(r);
        JSONObject a = JSONObject.of("id", "000123", "source", name(r.source()), "customer", "合成客户"), b = JSONObject.of("id", "0099", "source", name(r.target()));
        check.finding("字段差异", a, b, "合同编号", "000123", "0099", "合同编号填写不同");
        check.finding("字段差异", a, b, "实际金额（元）", "123.45", "80", "金额填写不同");
        check.finding("字段差异", a, b, "实际金额（元）", "100.12345678901234567890", "80", "金额填写不同");
        check.finding("字段差异", a, b, "实际业务日期", "2026-12-01", "2026-12-02", "日期填写不同");
        String longText = "完整原始资料".repeat(8000);
        check.finding("待核实", a, b, "原始资料", longText, "待确认", "请查看完整资料");
        JSONObject result = JSONObject.of("source", name(r.source()), "status", "succeeded", "year", 2026, "month", 12, "asOf", "2026-12-22",
            "rules", List.of(JSONObject.of("ruleId", r.id(), "name", r.name(), "status", "completed", "checked", 5, "findingCount", 5,
                "definition", CrmDataCheckService.definition(r, new CrmAgentData.Scope(true, Map.of(), "check")))), "findings", check.findings);
        try (var workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(CrmDataCheckService.workbook(1, result).bytes()))) {
            var sheet = workbook.getSheet("问题明细");
            var headers = List.of("类型", "校验规则说明", "业务表", "关联业务表", "客户", "业务匹配键", "核对事项", "本表字段名", "本表原值", "关联表字段名", "关联表原值/规则值", "关联值减本表值", "规则依据", "建议", "为什么需要核对");
            for (int i = 0; i < headers.size(); i++) assert sheet.getRow(0).getCell(i).getStringCellValue().equals(headers.get(i));
            assert sheet.getRow(1).getCell(8).getStringCellValue().equals("000123");
            assert sheet.getRow(1).getCell(8).getCellStyle().getDataFormatString().equals("@");
            assert sheet.getRow(1).getCell(12).getCellStyle().getDataFormatString().equals("General");
            assert sheet.getRow(2).getCell(8).getNumericCellValue() == 123.45;
            assert sheet.getRow(2).getCell(11).getNumericCellValue() == -43.45;
            assert sheet.getRow(3).getCell(8).getStringCellValue().equals("100.12345678901234567890");
            assert org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(sheet.getRow(4).getCell(8));
            assert sheet.getRow(4).getCell(8).getCellStyle().getDataFormatString().equals("yyyy-mm-dd");
            assert (sheet.getRow(5).getCell(8).getStringCellValue() + sheet.getRow(6).getCell(8).getStringCellValue()).equals(longText);
            var formula = sheet.createRow(8).createCell(0); formula.setCellFormula("SUM(I3,1)");
            assert workbook.getCreationHelper().createFormulaEvaluator().evaluate(formula).getNumberValue() == 124.45;
            formula.setCellFormula("VLOOKUP(I2,I2:K2,3,FALSE)");
            assert workbook.getCreationHelper().createFormulaEvaluator().evaluate(formula).getStringValue().equals("0099");
            assert sheet.getRow(1).getCell(1).getStringCellValue().equals(r.description());
        }
    }

    private static void tradeSigningChecks(org.springframework.jdbc.core.JdbcTemplate jdbc) throws Exception {
        var cteField = CrmAgentTradeAudit.class.getDeclaredField("CTE"); cteField.setAccessible(true);
        var candidateMethod = CrmAgentTradeAudit.class.getDeclaredMethod("candidates", String.class); candidateMethod.setAccessible(true);
        String cte = (String)cteField.get(null);
        assert !cte.contains("contract_customer") && !cte.contains("contract_product");
        // 用只读CTE遮蔽全部业务来源，不读写业务表，也避开MySQL临时表无法重复联查的限制。
        String sources = """
            WITH crm_contract AS (SELECT NULL AS id,'' AS customer_name,'' AS contract_no,0 AS actual_amount,'' AS focus WHERE FALSE),
            crm_completed_upload AS (SELECT 1 AS id,NULL AS status,NOW() AS update_time,NOW() AS create_time),
            crm_completed_data AS (
              SELECT 1 AS id,1 AS upload_id,'xinqian_commerce' AS sheet_type,
                JSON_OBJECT('客户名称','甲','合同编号','S-1','产品名称','产品1','合同签署时间','2026-12-08') AS data_json
              UNION ALL SELECT 2,1,'xinqian_commerce',
                JSON_OBJECT('实际客户名称','甲','合同编号','S-1','产品名称','产品2','合同签署时间','2026-12-09')
            ),
            crm_invoice AS (SELECT NULL AS id,'' AS customer_name,'' AS contract_no,0 AS contract_amount,'' AS payment_round,0 AS invoice_amount,CAST(NULL AS DATE) AS invoice_date WHERE FALSE),
            crm_payment AS (SELECT NULL AS id,'' AS customer_name,'' AS contract_no,0 AS contract_amount,'' AS payment_round,0 AS paid_amount,CAST(NULL AS DATE) AS payment_date WHERE FALSE),
            crm_business_lead AS (
              SELECT 1 AS id,'甲' AS customer_name,'S-1' AS contract_no,'L1' AS lead_number,'投果-中标' AS current_stage,
                CAST('2026-10-01' AS DATE) AS stake_date,'中标' AS lead_status,'是' AS contract_signed
              UNION ALL SELECT 2,'乙','S-1','L2','投果-中标','2026-10-01','中标','是'
              UNION ALL SELECT 3,'甲','','L3','投果-中标','2026-10-01','中标','是'
            ),
            crm_bid_info AS (SELECT 1 AS id,'甲' AS customer_name,'L1' AS lead_number,CAST('2026-10-01' AS DATE) AS bid_date,
              '本周中标' AS bid_time_type,'是' AS contract_signed,CAST('2026-12-08' AS DATE) AS contract_sign_date),
            """;
        String query = sources + cte.substring("WITH ".length());
        var rows = jdbc.queryForList(query + candidateMethod.invoke(null, "lead_without_contract") + ") SELECT * FROM candidates ORDER BY row_id", java.sql.Date.valueOf("2026-12-21"));
        assert rows.size() == 3;
        assert ((Number)rows.get(0).get("alert")).intValue() == 0 : "SQL accepts visible customer/manual contract and multiple products with conflicting dates";
        assert ((Number)rows.get(1).get("alert")).intValue() == 1 : "SQL must not match another customer";
        assert rows.get(2).get("reason").toString().contains("合同编号或客户名称");
        assert jdbc.queryForList(query + candidateMethod.invoke(null, "won_without_contract") + ") SELECT * FROM candidates", java.sql.Date.valueOf("2026-12-21")).isEmpty() : "conflicting dates must not assert a late signature";
        String otherStage = query.replace("'投果-中标' AS current_stage", "'报价' AS current_stage");
        assert jdbc.queryForList(otherStage + candidateMethod.invoke(null, "bid_date_consistency") + ") SELECT * FROM candidates WHERE row_id=1", java.sql.Date.valueOf("2026-12-21")).isEmpty() : "SQL also skips an inapplicable award stake date";
    }

    /** 只读业务库；任务元数据写入在外层事务回滚，财务样本只放连接级临时表。 */
    private static void database() throws Exception {
        var ds = new org.springframework.jdbc.datasource.DriverManagerDataSource(
            System.getenv().getOrDefault("CRM_CHECK_URL", "jdbc:mysql://127.0.0.1:3306/crm_db?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true"),
            System.getenv().getOrDefault("CRM_CHECK_USER", "root"), System.getenv().getOrDefault("CRM_CHECK_PASSWORD", "8888"));
        var manager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds);
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(ds);
        class ActorService extends CrmAgentService {
            long actorId = 1;
            String key = "data-check-rollback-test";
            ActorService() { super(ds, manager, null, null, null, null, null); }
            @Override Actor current() {
                var user = new com.ruoyi.common.core.domain.entity.SysUser(); user.setUserId(actorId); user.setUserName("admin");
                return new Actor(user, Set.of("crm:agent:use", "*:*:*"));
            }
            @Override CrmAgentData.Scope scope(Actor actor) { return new CrmAgentData.Scope(true, Map.of(), key); }
        }
        var actors = new ActorService(); var service = new CrmDataCheckService(ds, manager, actors, null);
        try {
            new org.springframework.transaction.support.TransactionTemplate(manager).execute(status -> {
                try {
                    Map<String, CrmAgentData.Restriction> restrictions = new HashMap<>();
                    for (Table table : TABLES) restrictions.put(table.table(), new CrmAgentData.Restriction(List.of("1"), List.of("合成用户")));
                    restrictions.put("crm_customer_service", new CrmAgentData.Restriction(List.of("1"), List.of("合成用户")));
                    var scoped = new CrmAgentData.Scope(false, restrictions, "sql-shape");
                    for (Table table : TABLES) {
                        jdbc.query(CrmDataCheckService.sourceSql(table.code(), actors.scope(actors.current())) + " LIMIT 0", (org.springframework.jdbc.core.RowCallbackHandler)rs -> {});
                        jdbc.query(CrmDataCheckService.sourceSql(table.code(), scoped) + " LIMIT 0", (org.springframework.jdbc.core.RowCallbackHandler)rs -> {});
                    }
                    if (jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_data_check WHERE active_key IS NOT NULL", Long.class) != 0)
                        throw new IllegalStateException("已有校验在执行，请任务结束后运行数据库专项");
                    JSONObject request = JSONObject.of("tables", List.of("contract"), "year", 2026, "month", 0, "asOf", "2026-12-21");
                    long first = service.submit(request).get(0);
                    reject(() -> service.submit(request));
                    long other = service.submit(new JSONObject(request).fluentPut("tables", List.of("invoice"))).get(0);
                    assert first != other : "other table may be queued independently";
                    reject(() -> service.export(first));
                    jdbc.update("UPDATE ai_agent_data_check SET status='failed',active_key=NULL WHERE id=?", first);
                    actors.actorId = 2;
                    long anotherOwner = service.submit(request).get(0);
                    jdbc.update("UPDATE ai_agent_data_check SET status='failed',active_key=NULL WHERE id=?", anotherOwner);
                    actors.actorId = 1;
                    // 外层回滚测试中submit加入已有事务；用保存点模拟真实请求失败时的独立事务回滚。
                    jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>)connection -> {
                        var savepoint = connection.setSavepoint();
                        try { reject(() -> service.submit(new JSONObject(request).fluentPut("tables", List.of("contract", "invoice")))); }
                        finally { connection.rollback(savepoint); connection.releaseSavepoint(savepoint); }
                        return null;
                    });
                    assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_data_check WHERE id=?", Long.class, first) == 1 : "failed multi-table submission preserves the previous result";
                    long second = service.submit(request).get(0); assert second != first;
                    assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_data_check WHERE id=?", Long.class, first) == 0 : "new task removes the previous result";
                    assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_data_check WHERE id=?", Long.class, anotherOwner) == 1 : "other accounts retain their own latest results";
                    reject(() -> service.detail(first));
                    JSONArray jobs = service.jobs().getJSONArray("jobs");
                    assert jobs.stream().anyMatch(v -> ((Map<?, ?>)v).get("id").toString().equals(Long.toString(second)));
                    assert jobs.stream().anyMatch(v -> ((Map<?, ?>)v).get("id").toString().equals(Long.toString(other)));
                    assert jobs.stream().map(v -> ((Map<?, ?>)v).get("source_code")).distinct().count() == jobs.size() : "one latest task per business table";
                    assert jobs.stream().noneMatch(v -> ((Map<?, ?>)v).get("id").toString().equals(Long.toString(anotherOwner))) : "all tables never exposes another account's tasks";
                    Rule r = rule("contract", "ledger");
                    JSONObject finding = JSONObject.of("fingerprint", "f", "ruleId", r.id(), "rule", r.name(), "kind", "字段差异", "source", "新签信息", "target", "已完成新签", "sourceId", "000123", "targetId", "0099", "businessKey", "测试键", "customer", "合成客户", "field", "实际金额（元）", "left", "100.12345678901234567890", "right", "80", "difference", "-20.12345678901234567890", "reason", "双方金额不同", "basis", r.reason(), "suggestion", "核对原始凭据");
                    JSONObject saved = JSONObject.of("rules", List.of(JSONObject.of("ruleId", r.id(), "name", r.name(), "checked", 1, "findingCount", 1, "status", "completed", "definition", CrmDataCheckService.definition(r, actors.scope(actors.current())))), "findings", List.of(finding), "references", new JSONObject());
                    jdbc.update("UPDATE ai_agent_data_check SET status='partial',active_key=NULL,result_json=? WHERE id=?", JSON.toJSONString(saved), second);
                    assert service.detail(second).getJSONArray("findings").getJSONObject(0).getString("left").equals("100.12345678901234567890");
                    try (var wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(service.export(second).bytes()))) {
                        assert wb.getNumberOfSheets() == 3;
                        assert wb.getSheet("问题明细").getRow(0).getCell(4).getStringCellValue().equals("客户");
                        assert wb.getSheet("问题明细").getRow(1).getCell(8).getStringCellValue().equals("100.12345678901234567890");
                    }
                    var longContent = new StringBuilder(); var random = new Random(42);
                    for (int i = 0; i < 40000; i++) longContent.append((char)(0x4e00 + random.nextInt(2000)));
                    finding.put("left", longContent.toString()); saved.put("findings", List.of(finding));
                    jdbc.update("UPDATE ai_agent_data_check SET result_json=? WHERE id=?", JSON.toJSONString(saved), second);
                    try (var wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(service.export(second).bytes()))) {
                        assert (wb.getSheet("问题明细").getRow(1).getCell(8).getStringCellValue() + wb.getSheet("问题明细").getRow(2).getCell(8).getStringCellValue()).equals(longContent.toString());
                    }
                    actors.actorId = 2; reject(() -> service.detail(second)); actors.actorId = 1;
                    actors.key = "changed-scope"; reject(() -> service.export(second)); actors.key = "data-check-rollback-test";
                    saved.put("references", JSONObject.of("contract", List.of("-999999999")));
                    jdbc.update("UPDATE ai_agent_data_check SET result_json=? WHERE id=?", JSON.toJSONString(saved), second);
                    reject(() -> service.detail(second));
                    financeScope(jdbc);
                    tradeSigningChecks(jdbc);
                    System.out.println("PASS: database active-key exclusion/release, independent tables, latest tasks only, owner/scope/reference checks, saved XLSX values and complete long text; all metadata writes rolled back.");
                } catch (Exception e) { throw new RuntimeException(e); }
                finally { status.setRollbackOnly(); }
                return null;
            });
        } finally { service.close(); actors.stop(); }
    }

    private static void financeScope(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        var users = jdbc.queryForList("SELECT MIN(user_id) AS id,TRIM(nick_name) AS name FROM sys_user WHERE del_flag='0' AND TRIM(nick_name)<>'' GROUP BY TRIM(nick_name) HAVING COUNT(*)=1 LIMIT 2");
        if (users.size() != 2) throw new IllegalStateException("财务归属专项需要两个不重名的现有用户");
        long a = ((Number)users.get(0).get("id")).longValue(), b = ((Number)users.get(1).get("id")).longValue();
        String an = users.get(0).get("name").toString(), bn = users.get(1).get("name").toString();
        jdbc.execute("CREATE TEMPORARY TABLE crm_data_check_finance_rows(id BIGINT,sheet_type VARCHAR(50),responsible VARCHAR(200),responsible_user_id BIGINT,data_json JSON)");
        try {
            jdbc.update("INSERT INTO crm_data_check_finance_rows VALUES (1,'kaipiao',?,?,?)", an, a, JSON.toJSONString(JSONObject.of("开票责任人", bn)));
            jdbc.update("INSERT INTO crm_data_check_finance_rows VALUES (2,'huikuan',?,?,?)", bn, b, JSON.toJSONString(JSONObject.of("回款责任人", bn)));
            jdbc.update("INSERT INTO crm_data_check_finance_rows VALUES (3,'kaipiao',?,?,?)", an, a, "{}");
            jdbc.update("INSERT INTO crm_data_check_finance_rows VALUES (4,'xinqian_standard',?,?,?)", an, a, "{}");
            jdbc.update("INSERT INTO crm_data_check_finance_rows VALUES (5,'huikuan',?,?,?)", bn, b, JSON.toJSONString(JSONObject.of("回款责任人", an)));
            var scope = new CrmAgentData.Scope(false, Map.of("crm_completed_data", new CrmAgentData.Restriction(List.of(Long.toString(a)), List.of(an))), "test");
            var ids = jdbc.queryForList("SELECT id FROM crm_data_check_finance_rows d WHERE " + CrmDataCheckService.sourceOwner(scope, "crm_completed_data", "d") + " ORDER BY id", Long.class);
            assert ids.equals(List.of(4L, 5L)) : "finance must follow actual invoice/payment owner, never stale customer manager";
        } finally { jdbc.execute("DROP TEMPORARY TABLE crm_data_check_finance_rows"); }
    }
}
