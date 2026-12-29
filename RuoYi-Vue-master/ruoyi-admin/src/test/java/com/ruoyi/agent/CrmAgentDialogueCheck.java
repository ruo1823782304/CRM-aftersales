package com.ruoyi.agent;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Targeted offline check: no real CRM database, model request, build or restart. Run with -ea. */
public final class CrmAgentDialogueCheck {
    public static void main(String[] args) throws Exception {
        if (!CrmAgentDialogueCheck.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
        var evidence = new LinkedHashMap<String, Map<String, Object>>();
        var records = new ArrayList<JSONObject>();
        for (int i = 1; i <= 100; i++) records.add(JSONObject.of("记录编号", i, "合同编号", "WH-02513-" + i,
            "客户名称", "合成客户" + i, "金额（元）", new BigDecimal("100.01")));
        for (int p = 0; p < 5; p++) {
            var page = JSONObject.of("rows", records.subList(p * 20, (p + 1) * 20), "complete", true);
            CrmAgentEvidence.cite(evidence, page, "已完成开票", "100条命中", null, JSONObject.of("year", 2026, "offset", p * 20), new JSONObject(page));
            assert "E1".equals(page.getString("evidence_ref"));
        }
        JSONObject saved = (JSONObject) evidence.get("E1").get("result");
        assert evidence.size() == 1 && saved.getJSONArray("rows").size() == 100 : "pages must share one complete evidence";
        saved.put("row_count", 100);
        saved.put("evidence_ref", "E1");
        String preview = CrmAgentService.toolPreview(saved);
        JSONObject compact = JSON.parseObject(preview);
        assert compact.getJSONArray("rows").size() == 3 && compact.getBooleanValue("complete") && !compact.getBooleanValue("truncated");
        assert saved.getJSONArray("rows").size() == 100 : "preview must not mutate stored evidence";
        System.out.println("100-row synthetic payload: full=" + JSON.toJSONBytes(saved).length + " bytes, model preview=" + JSON.toJSONBytes(compact).length + " bytes");
        var changed = new ArrayList<JSONObject>();
        for (var row : records) changed.add(new JSONObject(row));
        changed.get(89).put("金额（元）", new BigDecimal("99.99"));
        put(evidence, "已完成回款", changed);
        JSONObject compareArgs = JSONObject.of("left_ref", "E1", "right_ref", "E2",
            "keys", List.of(JSONObject.of("left", "合同编号", "right", "合同编号")),
            "fields", List.of(JSONObject.of("left", "金额（元）", "right", "金额（元）", "type", "amount")));
        JSONObject compared = CrmAgentEvidence.compare(evidence, compareArgs);
        assert compared.getIntValue("符合核对条件业务项数") == 99 && compared.getJSONArray("rows").size() == 1;
        assert compared.getJSONArray("rows").getJSONObject(0).getBigDecimal("差额（对照减基准，元）").compareTo(new BigDecimal("-0.02")) == 0 : "must compare record 90 outside model preview with exact decimal";
        assert compared.getJSONArray("差异分类").getJSONObject(0).getBigDecimal("减少合计（元）").compareTo(new BigDecimal("0.02")) == 0;
        changed.add(JSONObject.of("合同编号", "only-right", "金额（元）", 1));
        put(evidence, "仅对照", changed);
        compareArgs.put("right_ref", "E3");
        assert CrmAgentEvidence.compare(evidence, compareArgs).getIntValue("差异及待核实项数") == 2 : "must compare both directions";
        put(evidence, "产品分摊", List.of(JSONObject.of("合同编号", "A", "金额（元）", "0.10"), JSONObject.of("合同编号", "A", "金额（元）", "0.20")));
        put(evidence, "重复展示总额", List.of(JSONObject.of("合同编号", "A", "金额（元）", "0.30"), JSONObject.of("合同编号", "A", "金额（元）", "0.30")));
        compareArgs.put("left_ref", "E4"); compareArgs.put("right_ref", "E5");
        assert CrmAgentEvidence.compare(evidence, compareArgs).getIntValue("待核实字段或业务项数") == 1;
        compareArgs.put("left_aggregate", "sum"); compareArgs.put("right_aggregate", "unique");
        assert CrmAgentEvidence.compare(evidence, compareArgs).getIntValue("符合核对条件业务项数") == 1 : "sum product allocation, count repeated contract total once";
        ((JSONObject) evidence.get("E5").get("result")).put("truncated", true);
        reject(() -> CrmAgentEvidence.compare(evidence, compareArgs));
        CrmAgentEvidence.cite(evidence, JSONObject.of("rows", List.of()), "已完成开票", "另一个范围", null, JSONObject.of("year", 2025), JSONObject.of("rows", List.of()));
        assert evidence.size() == 5 && ((JSONObject) evidence.get("E1").get("result")).getJSONArray("groups").size() == 2;
        evidence.get("E1").put("historical", true);
        put(evidence, "已完成开票", List.of());
        assert evidence.size() == 6 : "new evidence must not overwrite historical revision evidence";
        var attachmentEvidence = new LinkedHashMap<String, Map<String, Object>>();
        for (int offset : List.of(0, 3000)) {
            var excerpt = JSONObject.of("text", "附件片段" + offset, "offset", offset);
            CrmAgentEvidence.cite(attachmentEvidence, excerpt, "附件.txt", "分段读取", null, JSONObject.of("附件编号", 1, "offset", offset), new JSONObject(excerpt));
            assert excerpt.getIntValue("evidence_group") == (offset == 0 ? 1 : 2);
        }
        assert attachmentEvidence.size() == 1 && ((JSONObject) attachmentEvidence.get("E1").get("result")).getJSONArray("groups").size() == 2 : "attachment segments must be preserved under one evidence";
        var ruleEvidence = new LinkedHashMap<String, Map<String, Object>>();
        put(ruleEvidence, "维护任务", List.of(JSONObject.of("合同编号", "A", "日期", "2026-01-03", "金额", "100"), JSONObject.of("合同编号", "B", "日期", "2026-01-03", "金额", "100")));
        put(ruleEvidence, "实际签署", List.of(JSONObject.of("合同编号", "A", "日期", "2026/1/2", "金额", "110"), JSONObject.of("合同编号", "B", "日期", "2026-01-04", "金额", "90")));
        var ruleArgs = JSONObject.of("left_ref", "E1", "right_ref", "E2", "keys", List.of(JSONObject.of("left", "合同编号", "right", "合同编号")),
            "fields", List.of(JSONObject.of("left", "日期", "right", "日期", "type", "date", "op", "lte"), JSONObject.of("left", "金额", "right", "金额", "type", "amount", "op", "gte")));
        var ruleResult = CrmAgentEvidence.compare(ruleEvidence, ruleArgs);
        assert ruleResult.getIntValue("符合核对条件业务项数") == 1 && ruleResult.getJSONArray("rows").size() == 2 : "early completion and higher amount must not be anomalies";
        assert ruleResult.getJSONArray("rows").getJSONObject(0).getLongValue("日期差（对照减基准，天）") == 1;
        JSONObject ruleLeft = (JSONObject) ruleEvidence.get("E1").get("result"), ruleRight = (JSONObject) ruleEvidence.get("E2").get("result");
        ruleLeft.put("snapshot_id", 1); ruleLeft.put("year", 2026); ruleRight.put("snapshot_id", 2); ruleRight.put("year", 2026);
        reject(() -> CrmAgentEvidence.compare(ruleEvidence, ruleArgs));
        var snapshots = new LinkedHashMap<String, Map<String, Object>>();
        for (int id : List.of(1, 2)) {
            var batch = JSONObject.of("rows", List.of(JSONObject.of("记录编号", id)), "snapshot_id", id, "complete", true);
            CrmAgentEvidence.cite(snapshots, batch, "已完成新签", "一条记录", null, JSONObject.of("year", 2026), new JSONObject(batch));
        }
        assert snapshots.size() == 1 && ((JSONObject) snapshots.get("E1").get("result")).getJSONArray("groups").size() == 2 : "different snapshots must not be unioned into one scope";

        var source = new ArrayList<JSONObject>();
        source.add(CrmAgentBusinessData.normalize(1, "xinqian_standard", JSONObject.of("合同编号", "WH-02513-01", "客户名称", "客户甲", "客服专员", "其他经理", "签署时间", "2026-10-01", "维护金额", "100"), 3));
        source.add(CrmAgentBusinessData.normalize(2, "kaipiao", JSONObject.of("合同编号", "WH-02513-01", "回款笔次", "WH-02513-01-1", "客户经理", "张经理", "客户名称", "客户甲", "开票类型", "新签维护", "实开票时间", "2026-01-02", "开票金额", "0.1"), 3));
        source.add(CrmAgentBusinessData.normalize(3, "kaipiao", JSONObject.of("合同编号", "B", "回款笔次", "B-2", "客户经理", "张经理", "开票类型", "存量工单", "实开票时间", "2026-01-03", "开票金额", "0.2"), 4));
        source.add(CrmAgentBusinessData.normalize(4, "kaipiao", JSONObject.of("合同编号", "C", "回款笔次", "C-1", "客户经理", "张经理", "开票类型", "项目尾款", "实开票时间", "2026-01-03", "开票金额", "5"), 5));
        source.add(CrmAgentBusinessData.normalize(5, "kaipiao", JSONObject.of("合同编号", "D", "回款笔次", "WRONG-1", "客户经理", "张经理", "开票类型", "存量维护", "实开票时间", "2026-01-03", "开票金额", "invalid"), 6));
        source.add(CrmAgentBusinessData.normalize(6, "kaipiao", JSONObject.of("合同编号", "E", "回款笔次", "E-1", "客户经理", "张经理", "开票类型", "存量维护", "实开票时间", "2026-02-30", "开票金额", "10000"), 7));
        var filter = JSONObject.of("metric", "invoice", "person", "张经理");
        var result = CrmAgentBusinessData.filter(source, filter, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), false);
        assert result.getIntValue("period_rows") == 4 && result.getIntValue("unknown_dates") == 1 && result.getIntValue("unknown_amounts") == 1;
        assert result.getBigDecimal("amount").compareTo(new BigDecimal("5.3")) == 0 : "undated and invalid amount must not silently contribute zero";
        var selected = result.getJSONArray("rows");
        assert "增量".equals(selected.getJSONObject(0).getString("增量／存量")) : "full-year contract and all signers must be used before month/person filtering";
        assert "存量".equals(selected.getJSONObject(1).getString("增量／存量"));
        assert "不区分".equals(selected.getJSONObject(2).getString("增量／存量"));
        assert "待核实".equals(selected.getJSONObject(3).getString("增量／存量"));
        filter.put("category", "维护");
        var maintenance = CrmAgentBusinessData.filter(source, filter, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), false);
        assert maintenance.getIntValue("row_count") == 3 : "business maintenance filter must include both new/stock raw types";
        filter.remove("category");
        var masked = CrmAgentBusinessData.filter(source, filter, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), true);
        assert !masked.toJSONString().contains("张经理") && !masked.toJSONString().contains("WH-02513-01") && masked.getBigDecimal("amount").compareTo(new BigDecimal("5.3")) == 0;

        var data = mockData(100);
        var table = new CrmAgentData.Table("业务", new LinkedHashMap<>(Map.of("id", new CrmAgentData.Column("bigint", "记录编号"), "amount", new CrmAgentData.Column("decimal", "金额"))));
        var catalog = Map.of("crm_test", table);
        var scope = new CrmAgentData.Scope(true, Map.of(), "synthetic");
        var allRows = data.query(scope, catalog, JSONObject.of("table", "crm_test", "fields", List.of("id", "amount"), "limit", 20, "offset", 20), false);
        assert allRows.getJSONArray("rows").size() == 100 && allRows.getBooleanValue("complete");
        reject(() -> data.query(scope, catalog, JSONObject.of("table", "crm_test;DELETE"), false));
        reject(() -> data.query(scope, catalog, JSONObject.of("table", "crm_test", "fields", List.of("password")), false));
        reject(() -> mockData(20001).query(scope, catalog, JSONObject.of("table", "crm_test"), false));
        var count = mockCompletedData().countCompleted(scope, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), true);
        assert count.getLongValue("row_count") == 2 && count.getJSONArray("rows").size() == 2 && count.getBooleanValue("complete");
        assert !count.toJSONString().contains("测试经理") : "count evidence must respect model masking";
        var queried = CrmAgentBusinessData.query(mockCompletedData(), scope,
            JSONObject.of("metric", "invoice", "from", "2026-01-01", "until", "2026-02-01", "person", "测试经理"), false);
        assert queried.getLongValue("row_count") == 1 && "增量".equals(queried.getJSONArray("rows").getJSONObject(0).getString("增量／存量"));
        checkWorkbook();
        System.out.println("PASS: complete evidence and grouping, bounded preview, full comparison, allocation, year classification, masking, query limits and workbook dates.");
    }

    private static void checkWorkbook() throws Exception {
        byte[] bytes;
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("外部对账");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("合同编号"); header.createCell(1).setCellValue("金额"); header.createCell(2).setCellValue("签署时间");
            sheet.createRow(1).createCell(0).setCellValue("填写说明，不是数据");
            for (int i = 0; i < 100; i++) {
                var row = sheet.createRow(i + 2); row.createCell(0).setCellValue("A-" + i); row.createCell(1).setCellValue(12.3456);
                row.createCell(2).setCellValue(i == 1 ? "2024/2/29 12:30:00" : "2026.1.2");
            }
            var formula = sheet.getRow(2).getCell(1); formula.setCellFormula("0.1+0.2"); book.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(formula);
            sheet.getRow(4).getCell(2).setCellValue(46024);
            book.write(output); bytes = output.toByteArray();
        }
        var assets = new CrmAgentAssets();
        assert assets.readWorkbook("test.xlsx", bytes, new JSONObject()).getJSONArray("sheets").size() == 1;
        var args = JSONObject.of("sheet", "外部对账", "header_row", 1, "data_row", 3);
        var records = assets.readWorkbook("test.xlsx", bytes, args).getJSONArray("rows");
        assert records.size() == 100 && records.getJSONObject(0).getIntValue("附件实际行号") == 3;
        assert "2024-02-29".equals(records.getJSONObject(1).getString("签署时间"));
        assert "12.3456".equals(records.getJSONObject(1).getString("金额")) : "display formatting must not round amounts";
        assert records.getJSONObject(0).getBigDecimal("金额").compareTo(new BigDecimal("0.3")) == 0;
        assert records.getJSONObject(2).getString("签署时间").matches("2026-[0-9]{2}-[0-9]{2}");
        try (var book = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes)); var output = new ByteArrayOutputStream()) {
            book.getSheetAt(0).getRow(2).getCell(2).setCellValue("2026-02-30"); book.write(output);
            try { assets.readWorkbook("test.xlsx", output.toByteArray(), args); throw new AssertionError("invalid date accepted"); }
            catch (ServiceException ex) { assert ex.getMessage().contains("外部对账") && ex.getMessage().contains("3") && ex.getMessage().contains("签署时间"); }
        }
    }

    private static void put(Map<String, Map<String, Object>> evidence, String source, List<JSONObject> rows) {
        var result = JSONObject.of("rows", rows, "row_count", rows.size(), "complete", true);
        CrmAgentEvidence.cite(evidence, result, source, "完整数据", null, new JSONObject(), new JSONObject(result));
    }
    private static void reject(Runnable action) { try { action.run(); throw new AssertionError("expected rejection"); } catch (ServiceException expected) { } }

    private static CrmAgentData mockData(int count) {
        return new CrmAgentData() {
            @Override Connection connection() {
                ResultSetMetaData metadata = (ResultSetMetaData) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSetMetaData.class}, (p, method, args) -> switch (method.getName()) {
                    case "getColumnCount" -> 2;
                    case "getColumnLabel" -> (int) args[0] == 1 ? "id" : "amount";
                    default -> null;
                });
                int[] cursor = {0};
                ResultSet rows = (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class}, (p, method, args) -> switch (method.getName()) {
                    case "next" -> ++cursor[0] <= count;
                    case "getMetaData" -> metadata;
                    case "getObject" -> (int) args[0] == 1 ? cursor[0] : new BigDecimal("0.01");
                    default -> null;
                });
                Map<Integer, Object> parameters = new HashMap<>();
                PreparedStatement statement = (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class}, (p, method, args) -> {
                    if (method.getName().equals("setInt")) parameters.put((int) args[0], args[1]);
                    if (method.getName().equals("executeQuery")) { assert parameters.get(1).equals(20001) && parameters.get(2).equals(0); return rows; }
                    return null;
                });
                return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class}, (p, method, args) -> {
                    if (method.getName().equals("prepareStatement")) { assert ((String) args[0]).contains("LIMIT ? OFFSET ?"); return statement; }
                    return null;
                });
            }
        };
    }

    private static CrmAgentData mockCompletedData() {
        return new CrmAgentData() {
            @Override Connection connection() {
                var source = List.of(
                    JSONObject.of("sheet_type", "xinqian_standard", "business_date", "2026-01-02", "data_json", JSONObject.of("合同编号", "A", "客户名称", "客户甲", "客服专员", "其他经理", "签署时间", "2026-01-02", "维护金额", "100").toJSONString()),
                    JSONObject.of("sheet_type", "kaipiao", "business_date", "2026-01-03", "data_json", JSONObject.of("合同编号", "A", "回款笔次", "A-1", "客户名称", "客户甲", "客户经理", "测试经理", "开票类型", "新签维护", "实开票时间", "2026-01-03", "开票金额", "50").toJSONString()));
                int[] cursor = {-1};
                ResultSet rows = (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class}, (p, method, args) -> switch (method.getName()) {
                    case "next" -> ++cursor[0] < source.size();
                    case "getString" -> {
                        assert args[0] instanceof String : "use named business-date columns, not shifting column positions";
                        yield args[0].equals("create_time") ? "2026-01-10 10:00:00" : source.get(cursor[0]).getString(args[0].toString());
                    }
                    case "getLong" -> args[0].equals("record_id") ? (long) cursor[0] + 10 : 1L;
                    case "getInt" -> cursor[0] + 3;
                    case "getObject" -> (long) cursor[0] + 10;
                    default -> null;
                });
                PreparedStatement statement = (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class}, (p, method, args) -> method.getName().equals("executeQuery") ? rows : null);
                return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class}, (p, method, args) -> method.getName().equals("prepareStatement") ? statement : null);
            }
        };
    }
}
