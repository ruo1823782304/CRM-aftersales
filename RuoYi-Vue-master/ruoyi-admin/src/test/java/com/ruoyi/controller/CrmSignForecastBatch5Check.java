package com.ruoyi.system.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;
import com.ruoyi.system.service.CrmSignForecastRules.Field;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static com.ruoyi.system.service.CrmSignForecastRules.*;

/** java -ea；数据库验证仅使用连接内临时表，不修改真实业务数据。 */
public class CrmSignForecastBatch5Check
{
    private static List<Field> fields;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static Map<String,Object> valid() {
        return new HashMap<>(Map.ofEntries(Map.entry("customerName", "客户甲"), Map.entry("productName", "产品甲"), Map.entry("serviceManager", "客服甲"),
            Map.entry("originalUsage", "在用-历史维护"), Map.entry("originalRemark", "在用-正常维护"), Map.entry("usageStatus", "在用"),
            Map.entry("signedLastYear", "是"), Map.entry("signedAmount", "100.10"), Map.entry("historyStart", "2026-01-01"), Map.entry("historyEnd", "2026-12-31"),
            Map.entry("forecastStatus", "27年肯定能签署"), Map.entry("maintainType", "延续性维护"), Map.entry("estimatedAmount", "100.30"),
            Map.entry("maintainStart", "2027-01-01"), Map.entry("maintainEnd", "2027-12-31"), Map.entry("signMonth", "2月"), Map.entry("invoiceMonth", "10月"),
            Map.entry("firstInvoiceAmount", "20"), Map.entry("annualInvoiceAmount", "100.30"), Map.entry("annualPaymentAmount", "100.30"), Map.entry("differenceReason", "增加-提升金额")));
    }
    private static Map<String,Object> change(Map<String,Object> row, String key, Object value) { var copy = new HashMap<>(row); copy.put(key, value); return copy; }
    private static void rule(Map<String,Object> row, int rule, String key, boolean expected) {
        var problems = check(row, fields);
        assert problems.stream().anyMatch(p -> p.rule().startsWith("规则" + rule + "：") && p.fieldKey().equals(key)) == expected : rule + ":" + key + " " + problems;
    }
    private static void rejected(Runnable action, String message) {
        try { action.run(); } catch (IllegalArgumentException | ServiceException e) { assert e.getMessage().contains(message) : e.getMessage(); return; }
        throw new AssertionError("应拒绝：" + message);
    }
    public static void main(String[] args) throws Exception {
        String sql = Files.readString(Path.of("03_crm_init_data.sql"));
        String line = sql.lines().filter(s -> s.startsWith("INSERT INTO crm_sign_forecast_settings")).findFirst().orElseThrow();
        var hex = java.util.regex.Pattern.compile("CONVERT\\(0x([0-9a-fA-F]+) USING utf8mb4\\)").matcher(line);
        String settings = hex.find() ? new String(HexFormat.of().parseHex(hex.group(1)), java.nio.charset.StandardCharsets.UTF_8)
            : line.substring(line.indexOf("VALUES (1,'") + 11, line.indexOf("',1)" )).replace("\\\\", "\\").replace("\\'", "'");
        fields = JSON.readValue(settings, new TypeReference<List<Field>>() {});
        rules(); formulas(); importExport(); importDiagnostics();
        if (Arrays.asList(args).contains("--database")) database(settings);
        System.out.println("PASS: batch5 deterministic rules, formula references, import atomic boundary, date roundtrip and snapshot downloads");
    }
    private static void rules() {
        var base = valid(); assert check(base, fields).isEmpty() : check(base, fields);
        for (String key : List.of("usageStatus", "signedLastYear", "forecastStatus", "maintainType", "signMonth", "invoiceMonth", "differenceReason")) {
            rule(base, 1, key, false); rule(change(base, key, "非法选项"), 1, key, true);
        }
        for (String key : List.of("forecastStatus", "maintainType")) for (String missing : List.of("", " ", "-")) {
            var found = check(change(base, key, missing), fields).stream().filter(p -> p.fieldKey().equals(key) && p.rule().startsWith("规则1：")).toList();
            assert found.size() == 1 : found;
        }
        rule(base, 2, "usageStatus", false); rule(change(base, "originalRemark", "停用-已下线"), 2, "usageStatus", true);
        rule(change(base, "originalUsage", "停用"), 2, "usageStatus", true);
        rule(base, 3, "signedAmount", false); rule(change(base, "signedAmount", null), 3, "signedAmount", true);
        rule(change(base, "historyStart", ""), 3, "historyStart", true);
        rule(change(base, "signedAmount", "-0.01"), 11, "signedAmount", true);
        var cannot = change(base, "forecastStatus", "一定不能签署"); cannot.put("maintainType", "不再签-连签多年"); cannot.put("estimatedAmount", "0");
        for (String key : List.of("maintainStart", "maintainEnd", "signMonth", "invoiceMonth", "firstInvoiceAmount", "annualInvoiceAmount", "annualPaymentAmount")) cannot.remove(key);
        cannot.put("differenceReason", "减少-连签多年"); assert check(cannot, fields).isEmpty() : check(cannot, fields);
        rule(cannot, 4, "firstInvoiceAmount", false); rule(change(cannot, "firstInvoiceAmount", 0), 4, "firstInvoiceAmount", true);
        rule(change(cannot, "estimatedAmount", "0.01"), 4, "estimatedAmount", true);
        rule(change(cannot, "maintainType", "延续性维护"), 4, "maintainType", true);
        rule(base, 5, "maintainType", false); rule(change(base, "maintainType", "不涉及-项目在建"), 5, "maintainType", true);
        rule(change(base, "estimatedAmount", null), 5, "estimatedAmount", true);
        rule(change(base, "forecastStatus", "27年可能能签署"), 5, "maintainType", false);
        rule(base, 6, "signedLastYear", false); var exemption = change(base, "signedLastYear", "否"); rule(exemption, 6, "signedLastYear", true);
        exemption.put("differenceReason", "增加-历史连签多年"); rule(exemption, 6, "signedLastYear", false);
        var added = change(base, "maintainType", "新增客户/产品维护-免维到期"); rule(added, 7, "signedLastYear", true); rule(added, 7, "signedAmount", true);
        added.put("signedLastYear", "否"); added.put("signedAmount", null); assert check(added, fields).isEmpty() : check(added, fields);
        rule(cannot, 8, "forecastStatus", false); rule(change(cannot, "forecastStatus", "27年可能能签署"), 8, "forecastStatus", true);
        rule(change(cannot, "estimatedAmount", "1"), 8, "estimatedAmount", true);
        for (String key : List.of("maintainStart", "maintainEnd", "signMonth", "invoiceMonth", "firstInvoiceAmount", "annualInvoiceAmount", "annualPaymentAmount")) {
            rule(base, 9, key, false); rule(change(base, key, null), 9, key, true);
        }
        rule(base, 10, "differenceReason", false); rule(change(base, "differenceReason", "减少-议价"), 10, "differenceReason", true);
        var equal = change(base, "estimatedAmount", "100.10"); equal.put("differenceReason", "不变-金额延续"); rule(equal, 10, "differenceReason", false);
        rule(change(equal, "differenceReason", "不变-金额为0"), 10, "differenceReason", true);
        var zero = change(cannot, "signedAmount", null); zero.put("signedLastYear", "否"); zero.put("differenceReason", "不变-金额为0"); rule(zero, 10, "differenceReason", false);
        rule(change(zero, "differenceReason", ""), 10, "differenceReason", false);
        for (String signed : List.of("是", "否", "")) for (Object history : Arrays.asList(null, "", "0", "0.00"))
            for (Object estimated : Arrays.asList(null, "", "0", "0.00")) for (Object reason : Arrays.asList(null, "", " ")) {
                var noDifference = change(zero, "signedLastYear", signed);
                noDifference.put("signedAmount", history); noDifference.put("estimatedAmount", estimated); noDifference.put("differenceReason", reason);
                var before = new HashMap<>(noDifference);
                assert check(noDifference, fields).stream().noneMatch(p -> p.fieldKey().equals("differenceReason")) : noDifference;
                assert noDifference.equals(before) : "校验不得改写原数据";
            }
        var continued = change(base, "signedAmount", "100.300");
        for (Object reason : Arrays.asList(null, "", " "))
            assert check(change(continued, "differenceReason", reason), fields).isEmpty() : check(change(continued, "differenceReason", reason), fields);
        rule(change(base, "differenceReason", null), 10, "differenceReason", true);
        rule(change(cannot, "differenceReason", " "), 10, "differenceReason", true);
        var exact = change(base, "signedAmount", "0.1"); exact.put("estimatedAmount", "0.3"); exact.put("differenceReason", "增加-提升金额");
        var problems = check(change(exact, "differenceReason", "减少-议价"), fields); assert problems.stream().anyMatch(p -> p.reason().contains("差异=0.2"));
        for (String[] pair : List.of(new String[]{"firstInvoiceAmount", "annualInvoiceAmount"}, new String[]{"annualInvoiceAmount", "estimatedAmount"}, new String[]{"annualPaymentAmount", "annualInvoiceAmount"})) {
            rule(base, 11, pair[0], false); rule(change(base, pair[0], "999"), 11, pair[0], true);
        }
        rule(base, 11, "historyEnd", false); rule(change(base, "historyEnd", base.get("historyStart")), 11, "historyEnd", true);
        rule(change(base, "maintainEnd", "2026-12-31"), 11, "maintainEnd", true);
        rule(change(base, "historyEnd", "2027-02-29"), 11, "historyEnd", true);
        rule(change(base, "historyEnd", "2028-02-29"), 11, "historyEnd", false);
        rule(base, 11, "invoiceMonth", false); rule(change(base, "signMonth", "12月"), 11, "invoiceMonth", true);
        var project = change(cannot, "originalRemark", "在用-有在建项目"); project.put("signedLastYear", "否"); project.put("maintainType", "不涉及-项目在建");
        rule(project, 12, "maintainType", false); rule(change(project, "productName", "制度产品"), 12, "maintainType", true);
        project.put("productName", "制度产品"); project.put("maintainType", "不涉及-产品制度"); rule(project, 12, "maintainType", false);
        var free = change(project, "originalRemark", "在用-免费维保期内"); rule(free, 13, "maintainType", false);
        rule(change(free, "maintainType", "不涉及-项目在建"), 13, "maintainType", true);
        added.put("originalRemark", "在用-免费维保期内"); rule(added, 13, "maintainType", false); rule(change(added, "maintainType", "新增客户/产品维护-历史不签署"), 13, "maintainType", true);
        rule(change(cannot, "originalRemark", "停用-系统替换"), 14, "forecastStatus", false); rule(change(base, "originalRemark", "停用-系统替换"), 14, "forecastStatus", true);
        for (String remark : List.of("免费维保期内", "在用-有在建项目", "在用-仅签署驻场维保")) {
            rule(change(added, "originalRemark", remark), 15, "signedLastYear", false); rule(change(base, "originalRemark", remark), 15, "signedLastYear", true);
        }
        assert base.get("signedAmount").equals("100.10"); assert added.get("signedAmount") == null;
        var renamed = fields.stream().map(f -> new Field(f.key(), "改名" + f.key(), f.type(), f.options(), f.editable())).toList();
        assert check(change(base, "usageStatus", "非法"), renamed).stream().anyMatch(p -> p.field().equals("改名usageStatus"));
        validate(change(base, "forecastStatus", "一定不能签署")); // 新增跨字段规则没有混入普通保存。
        System.out.println("PASS: all 15 rules, positive/negative pairs, blanks/zero/negative/decimal/enums/dates/months/exemption and renamed labels");
    }

    private static void formulas() throws Exception {
        for (Workbook wb : List.of(new XSSFWorkbook(), new HSSFWorkbook())) try (wb) {
            Sheet sheet = wb.createSheet("新签预测"); Row header = sheet.createRow(0);
            for (int c = 0; c < fields.size(); c++) header.createCell(c).setCellValue(fields.get(c).label());
            Row row = sheet.createRow(1); row.createCell(7).setCellValue(100); row.createCell(12).setCellValue(150);
            sheet.createRow(2).createCell(12).setCellValue(200);
            Sheet config = wb.createSheet("下拉选项"); config.createRow(0).createCell(0).setCellValue(5);
            Name constant = wb.createName(); constant.setNameName("fixedValue"); constant.setRefersToFormula("5");
            Name range = wb.createName(); range.setNameName("configValues"); range.setRefersToFormula("'下拉选项'!$A$1:$A$1");
            Name wrong = wb.createName(); wrong.setNameName("wrongRow"); wrong.setRefersToFormula("'新签预测'!$M$3");
            Name localWrong = wb.createName(); localWrong.setSheetIndex(0); localWrong.setNameName("fixedValue"); localWrong.setRefersToFormula("'新签预测'!$M$3");
            // 同名局部区域不得被同名全局常量掩盖。
            Cell namedCell = row.createCell(20); namedCell.setCellFormula("fixedValue");
            rejected(() -> new CrmSignForecastFormulaCheck(wb, fields, wb.getCreationHelper().createFormulaEvaluator()).check(row), "其他业务数据行");
            wb.removeName(localWrong);
            Sheet another = wb.createSheet("其他业务"); Row anotherHeader = another.createRow(0);
            for (int c = 0; c < fields.size(); c++) anotherHeader.createCell(c).setCellValue(fields.get(c).label());
            another.createRow(1).createCell(12).setCellValue(300);
            var evaluator = wb.getCreationHelper().createFormulaEvaluator();
            var checker = new CrmSignForecastFormulaCheck(wb, fields, evaluator);
            Cell cell = row.createCell(20);
            for (String formula : List.of("M2-H2", "SUM(H2:M2)", "'新签预测'!M2-H2", "M2-H2+fixedValue+SUM(configValues)", "M2-H2+'下拉选项'!A1", "IF(H2=100,0,1)", "LEN(A$1)")) { cell.setCellFormula(formula); checker.check(row); }
            for (String formula : List.of("M3-H2", "$M$3-H2", "SUM(H2:M3)", "'新签预测'!M3-H2", "wrongRow-H2", "'其他业务'!M2-H2")) {
                cell.setCellFormula(formula); rejected(() -> checker.check(row), "其他业务数据行");
            }
            cell.setCellFormula("INDIRECT(\"M3\")"); rejected(() -> checker.check(row), "动态或外部引用");
            cell.setCellFormula("OFFSET(M2,1,0)"); rejected(() -> checker.check(row), "动态或外部引用");
            config.getRow(0).getCell(0).setCellFormula("'新签预测'!M3"); cell.setCellFormula("SUM(configValues)"); rejected(() -> checker.check(row), "其他业务数据行");
            cell.setCellFormula("1/0"); evaluator.clearAllCachedResultValues(); rejected(() -> checker.check(row), "公式计算错误");
            cell.setCellFormula("M3-H2"); rejected(() -> checker.check(row), "单元格U2，原公式=M3-H2");
        }
        System.out.println("PASS: XLS/XLSX same-row/absolute/area/cross-sheet/named/constant/transitive/dynamic/error formulas, including U");
    }

    private static class CapturingService extends CrmSignForecastService {
        List<Map<String,Object>> imported;
        List<Map<String,Object>> exported = List.of(valid());
        CapturingService() { super(new org.springframework.jdbc.datasource.DriverManagerDataSource(), null, null); }
        @Override public boolean admin() { return true; }
        @Override public List<Field> fields() { return fields; }
        @Override public Map<String,Object> importRows(List<Map<String,Object>> rows) { imported = rows; return Map.of(); }
        @Override public Map<String,Object> importRows(List<Map<String,Object>> rows, List<Map<String,Object>> errors) {
            return errors.isEmpty() ? importRows(rows) : Map.of("failDetails", errors, "validationFailure", true);
        }
        @Override public Map<String,Object> list(Map<String,String> query, boolean export) { return Map.of("rows", exported); }
    }
    private static void importExport() throws Exception {
        var service = new CapturingService(); var controller = new CrmSignForecastController(service);
        // 生产导出amount为BigDecimal；用真实导出/再导入路径验证空白日期和多种单元格类型。
        Map<String,Object> exportRow = valid(); exportRow.remove("historyStart");
        for (Field f : fields) if (f.type().equals("amount") && exportRow.get(f.key()) != null) exportRow.put(f.key(), amount(exportRow.get(f.key())));
        service.exported = List.of(exportRow);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        var stream = new jakarta.servlet.ServletOutputStream() {
            public void write(int b) { bytes.write(b); }
            public boolean isReady() { return true; }
            public void setWriteListener(jakarta.servlet.WriteListener listener) {}
        };
        HttpServletResponse response = (HttpServletResponse) Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(), new Class[]{HttpServletResponse.class}, (p,m,a) -> m.getName().equals("getOutputStream") ? stream : null);
        controller.export(response, Map.of());
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
            Row row = wb.getSheetAt(0).getRow(1); Cell date = row.getCell(8);
            assert date.getCellStyle().getDataFormatString().equals("yyyy-mm-dd");
            Cell formula = row.createCell(20); formula.setCellFormula("M2-H2");
            row.getCell(7).setCellFormula("100+0.10");
            row.getCell(12).setCellFormula("H2+0.20");
            row.getCell(17).setCellFormula("M2/2");
            importWorkbook(controller, wb);
            assert ((BigDecimal)service.imported.get(0).get("signedAmount")).compareTo(new BigDecimal("100.10")) == 0;
            assert ((BigDecimal)service.imported.get(0).get("estimatedAmount")).compareTo(new BigDecimal("100.30")) == 0;
            assert ((BigDecimal)service.imported.get(0).get("firstInvoiceAmount")).compareTo(new BigDecimal("50.15")) == 0;
            for (String value : List.of("2028/2/29 13:45", "2028.2.29", "2028年2月29日")) {
                date.setCellValue(value); importWorkbook(controller, wb); assert service.imported.get(0).get("historyStart").equals("2028-02-29");
            }
            date.setCellValue(java.sql.Date.valueOf("2028-02-29")); importWorkbook(controller, wb); assert service.imported.get(0).get("historyStart").equals("2028-02-29");
            date.setCellFormula("DATE(2028,2,29)"); importWorkbook(controller, wb); assert service.imported.get(0).get("historyStart").equals("2028-02-29");
            date.setBlank(); importWorkbook(controller, wb); assert service.imported.get(0).get("historyStart") == null;
            date.setCellValue("2027-02-29"); rejectedImport(controller, wb, "日期");
            date.setBlank(); formula.setCellFormula("M3-H2"); service.imported = null;
            rejectedImport(controller, wb, "U2"); assert service.imported == null;
            formula.setCellFormula("M2-H2"); wb.getSheetAt(0).getRow(0).getCell(0).setCellValue("错误表头");
            assert !importWorkbook(controller, wb).get("code").equals(200);
        }
        System.out.println("PASS: actual export -> fill blank date -> edit with time -> import, text/numeric/formula/blank/leap/invalid date and header rejection");
    }
    private static com.ruoyi.common.core.domain.AjaxResult importWorkbook(CrmSignForecastController controller, Workbook workbook) {
        try {
            var bytes = new ByteArrayOutputStream(); workbook.write(bytes);
            MultipartFile file = (MultipartFile) Proxy.newProxyInstance(MultipartFile.class.getClassLoader(), new Class[]{MultipartFile.class}, (p,m,a) -> switch(m.getName()) { case "isEmpty" -> false; case "getInputStream" -> new ByteArrayInputStream(bytes.toByteArray()); default -> null; });
            return controller.importData(file);
        } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new AssertionError(e); }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String,Object>> rejectedImport(CrmSignForecastController controller, Workbook workbook, String message) {
        var result = importWorkbook(controller, workbook);
        assert result.isError() : result;
        var errors = (List<Map<String,Object>>)((Map<?,?>)result.get("data")).get("failDetails");
        assert errors.stream().anyMatch(error -> error.get("msg").toString().contains(message)) : errors;
        return errors;
    }

    private static void importDiagnostics() throws Exception {
        var admin = user(1, "admin"); admin.setUserName("admin");
        SysUserMapper mapper = (SysUserMapper)Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class[]{SysUserMapper.class},
            (p,m,a) -> switch(m.getName()) {
                case "selectUserById" -> admin;
                case "selectRetainedUserByNickName" -> "客服甲".equals(a[0]) ? admin : null;
                default -> throw new AssertionError(m.getName());
            });
        var service = new CrmSignForecastService(new org.springframework.jdbc.datasource.DriverManagerDataSource(), mapper, null) {
            @Override public List<Field> fields() { return fields; }
        };
        int[] writes = {0};
        boolean[] existing = {false};
        var stored = valid(); stored.put("id", 9L); stored.put("owner_id", 1L);
        var jdbc = new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(new org.springframework.jdbc.datasource.DriverManagerDataSource()) {
            @Override @SuppressWarnings("unchecked") public <T> T queryForObject(String sql, Map<String,?> params, Class<T> type) {
                assert sql.contains("for update"); return (T)Long.valueOf(1L);
            }
            @Override public <T> List<T> queryForList(String sql, Map<String,?> params, Class<T> type) {
                return existing[0] ? List.of(type.cast(9L)) : List.of();
            }
            @Override public List<Map<String,Object>> queryForList(String sql, Map<String,?> params) { return List.of(stored); }
            @Override public int update(String sql, Map<String,?> params) { writes[0]++; return 1; }
        };
        var field = CrmSignForecastService.class.getDeclaredField("jdbc"); field.setAccessible(true); field.set(service, jdbc);
        login(admin, Set.of("*:*:*"));
        try {
            var controller = new CrmSignForecastController(service);
            for (Workbook workbook : List.of(new XSSFWorkbook(), new HSSFWorkbook())) try (workbook) {
                Sheet sheet = workbook.createSheet("导入测试"); Row header = sheet.createRow(0);
                for (int c=0;c<fields.size();c++) header.createCell(c).setCellValue(fields.get(c).label());
                for (int n=1;n<=7;n++) {
                    Row row = sheet.createRow(n);
                    var data = valid(); data.put("customerName", "客户" + n);
                    if (n==2) { data.put("usageStatus", "非法枚举"); data.put("invoiceMonth", "非法月份"); }
                    if (n==3) { data.put("signedAmount", "非法金额"); data.put("historyStart", "2027-02-29"); }
                    if (n==4) data.put("customerName", "客户1");
                    if (n==5) data.put("serviceManager", "不存在SQL账号");
                    for (int c=0;c<fields.size();c++) if (data.get(fields.get(c).key()) != null)
                        row.createCell(c).setCellValue(data.get(fields.get(c).key()).toString());
                    if (n==6) {
                        row.createCell(20).setCellFormula("M2-H7");
                        row.getCell(12).setCellFormula("H2");
                    }
                    if (n==7) row.createCell(20).setCellFormula("1/0");
                }
                var errors = rejectedImport(controller, workbook, "下拉选项");
                assert errors.stream().map(error -> error.get("row")).distinct().count()==6 : errors;
                assert errors.stream().allMatch(error -> error.get("sheet").equals("导入测试"));
                assert errors.stream().anyMatch(error -> error.get("row").equals(3) && error.get("msg").toString().contains("在用状态") && error.get("msg").toString().contains("月份"));
                assert errors.stream().filter(error -> error.get("row").equals(4)).count()>=2 : errors;
                assert errors.stream().filter(error -> error.get("row").equals(7)).count()>=2 : errors;
                assert errors.stream().anyMatch(error -> error.get("msg").toString().contains("重复"));
                assert errors.stream().anyMatch(error -> error.get("msg").toString().contains("账号不存在"));
                assert writes[0]==0 : "Even the valid first row must remain unwritten";
            }
            var multiRule = valid(); multiRule.put("_row", 2);
            multiRule.put("annualInvoiceAmount", "200"); multiRule.put("annualPaymentAmount", "300"); multiRule.put("firstInvoiceAmount", "250");
            multiRule.put("maintainEnd", "2026-01-01");
            var errors = new ArrayList<Map<String,Object>>();
            service.importRows(List.of(multiRule), errors);
            String message = errors.get(0).get("msg").toString();
            assert message.contains("全年可开票") && message.contains("全年可回款") && message.contains("首次开票") && message.contains("维护结束日期");
            assert writes[0]==0;
            var first = valid(); first.put("_row", 2); first.put("customerName", "客户一");
            var second = valid(); second.put("_row", 3); second.put("customerName", "客户二");
            assert service.importRows(List.of(first, second)).get("inserted").equals(2);
            assert writes[0]==2 : "A wholly valid file still imports";
            rejected(() -> service.importRows(List.of(multiRule)), "本次导入全部未保存");
            assert writes[0]==2;
            existing[0] = true;
            assert service.importRows(List.of(first)).get("updated").equals(1);
            assert writes[0]==3;
            var before = new HashMap<>(stored);
            errors.clear(); service.importRows(List.of(first, multiRule), errors);
            assert !errors.isEmpty() && writes[0]==3 && stored.equals(before) : "Failed updates preserve existing data";
        } finally { SecurityContextHolder.clearContext(); }
        System.out.println("PASS: XLS/XLSX whole-file errors, multiple cell/formula/enum/rule failures, duplicate keys, missing owners, all-or-nothing preflight and retained successful import");
    }

    private static SysUser user(long id, String role) {
        var user = new SysUser(); user.setUserId(id); user.setUserName("check" + id); user.setNickName("客服" + id); user.setDeptId(201L);
        var r = new SysRole(); r.setRoleKey(role); r.setStatus("0"); user.setRoles(List.of(r)); return user;
    }
    private static void login(SysUser user, Set<String> permissions) { SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(user.getUserId(), user.getDeptId(), user, permissions), null, List.of())); }
    private static void database(String settings) throws Exception {
        String url = System.getenv().getOrDefault("CRM_CHECK_URL", "jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true");
        try (var ds = new SingleConnectionDataSource(url, System.getenv().getOrDefault("CRM_CHECK_USER", "root"), System.getenv("MYSQL_PWD"), true)) {
            var jdbc = new JdbcTemplate(ds);
            for (String table : List.of("crm_sign_forecast", "crm_sign_forecast_settings"))
                jdbc.execute(jdbc.queryForMap("SHOW CREATE TABLE " + table).get("Create Table").toString().replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            jdbc.update("insert into crm_sign_forecast_settings (id,fields_json,version) values (1,?,1)", settings);
            var staff = user(10, "staff"); var other = user(11, "staff"); var manager = user(12, "manager"); var admin = user(1, "admin");
            var users = Map.of(10L, staff, 11L, other, 12L, manager, 1L, admin);
            SysUserMapper mapper = (SysUserMapper) Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class[]{SysUserMapper.class}, (p,m,a) -> switch(m.getName()) {
                case "selectUserById" -> users.get(a[0]);
                case "selectUserByUserName" -> users.values().stream().filter(u -> u.getUserName().equals(a[0])).findFirst().orElse(null);
                case "selectUserIdsByDeptIdAndChildren" -> List.of(10L,11L,12L);
                case "selectRetainedUserIdsByRoleKeys" -> ((Collection<?>)a[0]).contains("manager") ? List.of(12L) : List.of();
                default -> throw new AssertionError(m.getName());
            });
            SysDeptMapper departments = (SysDeptMapper) Proxy.newProxyInstance(SysDeptMapper.class.getClassLoader(), new Class[]{SysDeptMapper.class}, (p,m,a) -> { var dept = new SysDept(); dept.setDeptId(201L); dept.setAncestors("0,100"); return dept; });
            var beans = new DefaultListableBeanFactory(); beans.registerSingleton("users", mapper); beans.registerSingleton("departments", departments); new SpringUtils().postProcessBeanFactory(beans);
            var service = new CrmSignForecastService(ds, mapper, null);
            for (int i = 0; i < 505; i++) jdbc.update("insert into crm_sign_forecast (id,owner_id,customerName,productName,serviceManager) values (?,?,?,?,?)", i + 1, i == 504 ? 11L : 10L, "客户" + i, "产品", "客服");
            jdbc.update("update crm_sign_forecast set customerName=? where id=1", "=HYPERLINK(\"unsafe\")\n客户");
            login(staff, Set.of("system:signForecast:list", "system:signForecast:export"));
            var result = service.check(); assert result.get("checkedRecords").equals(504); assert result.get("problemRecords").equals(504); assert ((Integer)result.get("problemCount")) >= 1008;
            assert ((List<?>)service.list(Map.of("pageSize", "20", "customerName", "不存在", "ids", "505"), false).get("rows")).isEmpty();
            assert service.check().get("checkedRecords").equals(504); rejected(() -> service.checkReadable(List.of("505")), "权限已变化");
            login(manager, Set.of("*:*:*")); assert service.check().get("checkedRecords").equals(505);
            login(admin, Set.of("*:*:*")); assert service.check().get("checkedRecords").equals(505);
            login(staff, Set.of("system:signForecast:list", "system:signForecast:export"));
            class MemoryCache extends RedisCache {
                final Map<String,Object> values = new HashMap<>();
                @Override public <T> void setCacheObject(String key,T value,Integer timeout,TimeUnit unit) { assert timeout == 60 && unit == TimeUnit.MINUTES; values.put(key, value); }
                @Override @SuppressWarnings("unchecked") public <T> T getCacheObject(String key) { return (T)values.get(key); }
            }
            var cache = new MemoryCache(); var controller = new CrmSignForecastController(service);
            var field = CrmSignForecastController.class.getDeclaredField("cache"); field.setAccessible(true); field.set(controller, cache);
            @SuppressWarnings("unchecked") var checked = (Map<String,Object>)controller.check().get("data");
            String id = checked.get("checkId").toString(); var exported = new ByteArrayOutputStream();
            var output = new jakarta.servlet.ServletOutputStream() {
                public void write(int value) { exported.write(value); }
                public boolean isReady() { return true; }
                public void setWriteListener(jakarta.servlet.WriteListener listener) {}
            };
            HttpServletResponse response = (HttpServletResponse) Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(), new Class[]{HttpServletResponse.class}, (p,m,a) -> m.getName().equals("getOutputStream") ? output : null);
            jdbc.update("update crm_sign_forecast set customerName='修改之后' where id=1"); controller.exportCheck(response, id);
            try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(exported.toByteArray()))) {
                Sheet sheet = workbook.getSheetAt(0);
                assert sheet.getRow(0).getCell(0).getStringCellValue().equals("记录ID");
                boolean literal = false;
                for (Row row : sheet) for (Cell cell : row) {
                    assert cell.getCellType() != CellType.FORMULA;
                    assert !cell.toString().contains("修改之后");
                    if (cell.toString().equals("=HYPERLINK(\"unsafe\")")) literal = true;
                }
                assert literal : "Snapshot text remains exact and cannot execute as a formula";
            }
            login(other, Set.of("system:signForecast:list", "system:signForecast:export")); rejected(() -> { try { controller.exportCheck(response, id); } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new AssertionError(e); } }, "已过期");
            login(staff, Set.of("system:signForecast:list", "system:signForecast:export"));
            jdbc.update("update crm_sign_forecast set owner_id=11 where id=1"); rejected(() -> { try { controller.exportCheck(response, id); } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new AssertionError(e); } }, "权限已变化");
            var latest = (Map<?,?>)controller.check().get("data"); assert !latest.get("checkId").equals(id);
            rejected(() -> { try { controller.exportCheck(response, id); } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new AssertionError(e); } }, "已更新");
            login(staff, Set.of("system:signForecast:list")); assert ((Map<?,?>)controller.check().get("data")).get("canExport").equals(false);
            assert CrmSignForecastController.class.getMethod("exportCheck", HttpServletResponse.class, String.class).getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class).value().contains("system:signForecast:export");
            cache.values.clear(); rejected(() -> { try { controller.exportCheck(response, id); } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new AssertionError(e); } }, "已过期");
            System.out.println("PASS: >500 records, self/department/admin scope, filters ignored, multiple issues, immutable xlsx, literal string cells, cross-account/scope/replaced/expired snapshot rejection and export permission");
        } finally { SecurityContextHolder.clearContext(); }
    }
}
