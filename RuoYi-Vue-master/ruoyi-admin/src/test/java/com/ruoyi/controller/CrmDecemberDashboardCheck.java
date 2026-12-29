package com.ruoyi.system.controller;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.system.utils.CrmCompletedTemplateConfig;
import com.ruoyi.system.utils.CrmCompletedWorkbookUtils;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 定向自检，不构建、不重启，不写业务表。 */
public class CrmDecemberDashboardCheck
{
    public static void main(String[] args) throws Exception
    {
        Configuration config = new Configuration();
        try (var files = Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain")))
        {
            for (var file : files.filter(p -> p.toString().endsWith(".java")).toList())
                config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system.domain." + file.getFileName().toString().replace(".java", "")));
        }
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        try (var files = Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain/vo")))
        {
            for (var file : files.filter(p -> p.toString().endsWith(".java")).toList())
                config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system.domain.vo." + file.getFileName().toString().replace(".java", "")));
        }
        Path root = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system");
        try (var files = Files.list(root))
        {
            for (Path file : files.filter(p -> p.toString().endsWith(".xml")).toList())
                try (var input = Files.newInputStream(file))
                { new XMLMapperBuilder(input, config, file.toString(), config.getSqlFragments()).parse(); }
        }
        // 中标 SQL 曾在嵌套 JSON 函数处长时间回溯；守护线程让回归在超时后直接失败。
        String bidSql = config.getMappedStatement("com.ruoyi.system.mapper.CrmBidInfoMapper.selectList")
            .getBoundSql(new com.ruoyi.system.domain.CrmBidInfo()).getSql();
        var bidParsing = new java.util.concurrent.FutureTask<Void>(() -> {
            long start = System.nanoTime();
            net.sf.jsqlparser.parser.CCJSqlParserUtil.parse(bidSql);
            new com.github.pagehelper.parser.defaults.DefaultCountSqlParser().getSmartCountSql(bidSql);
            new com.github.pagehelper.parser.defaults.DefaultOrderBySqlParser().converToOrderBySql(bidSql,
                com.ruoyi.system.utils.CrmRecordSort.orderBy("bidInfo", "productName", "asc"));
            System.out.println("Bid SQL filter/count/sort parsing: " + (System.nanoTime() - start) / 1_000_000 + " ms");
            return null;
        });
        Thread bidParsingThread = new Thread(bidParsing, "bid-sql-check");
        bidParsingThread.setDaemon(true);
        bidParsingThread.start();
        bidParsing.get(10, java.util.concurrent.TimeUnit.SECONDS);
        int checked = 0;
        var updates = Pattern.compile("<update\\b[^>]*>.*?</update>", Pattern.DOTALL);
        var cleared = Pattern.compile("isFieldCleared\\('([a-zA-Z]+)'\\)");
        try (var files = Files.list(root))
        {
            for (var file : files.filter(p -> p.toString().endsWith(".xml")).toList())
            {
                var matcher = updates.matcher(Files.readString(file));
                while (matcher.find())
                {
                    String xml = matcher.group();
                    var fields = cleared.matcher(xml);
                    if (!fields.find()) continue;
                    var id = Pattern.compile("id=\"([^\"]+)\"").matcher(xml); id.find();
                    var statement = config.getMappedStatement("com.ruoyi.system.mapper."
                        + file.getFileName().toString().replace(".xml", "") + "." + id.group(1));
                    Class<?> type = statement.getParameterMap().getType();
                    do {
                        String field = fields.group(1);
                        BaseEntity row = (BaseEntity) type.getConstructor().newInstance();
                        boolean before = statement.getBoundSql(row).getParameterMappings().stream().anyMatch(p -> p.getProperty().equals(field));
                        row.markFieldCleared(field);
                        boolean after = statement.getBoundSql(row).getParameterMappings().stream().anyMatch(p -> p.getProperty().equals(field));
                        require(after, statement.getId() + ": explicit null skipped for " + field);
                        // 有些成对业务字段默认会写入，其他字段必须保留“未提交不更新”的语义。
                        if (!before) checked++;
                    } while (fields.find());
                }
            }
        }
        require(checked > 150, "clear-field regression coverage");
        String sheetType = CrmCompletedTemplateConfig.XINQIAN_WORK_ORDER;
        require(Arrays.asList(CrmCompletedTemplateConfig.headers(sheetType)).containsAll(List.of("客户性质", "前后期状态")), "work-order headers");
        require(CrmCompletedTemplateConfig.options(sheetType, "前后期状态").size() == 13, "all 13 phases");
        try (var input = Files.newInputStream(Path.of("RuoYi-Vue-master/ruoyi-admin/src/main/resources/templates/completed_template.xlsx"));
             var workbook = new XSSFWorkbook(input))
        {
            CrmCompletedWorkbookUtils.applyDropdowns(workbook);
            var sheet = workbook.getSheet(CrmCompletedTemplateConfig.sheetName(sheetType));
            var headers = CrmCompletedTemplateConfig.headers(sheetType);
            for (int c = 0; c < headers.length; c++)
                require(headers[c].equals(sheet.getRow(0).getCell(c).getStringCellValue()), "template header " + c);
            require(sheet.getDataValidations().stream().anyMatch(v -> v.getRegions().getCellRangeAddresses()[0].getFirstColumn() == headers.length - 1), "phase dropdown");
        }
        if (args.length > 0) checkDatabase(config);
        checkHttpBody();
        for (String name : List.of("currentTemplateUsesPageFields", "acceptsExportAndCurrentTemplateHeaders",
            "historyTemplateHasLeadNumberKey", "contractFieldsKeepTheirOrderAndValidation", "importsContractFieldsFromHistoryTemplates"))
        {
            var method = CrmBidInfoControllerTest.class.getDeclaredMethod(name); method.setAccessible(true); method.invoke(null);
        }
        System.out.println("PASS: " + checked + " clear-field/omitted-field cases, HTTP handling, template/dropdown/import headers"
            + (args.length > 0 ? ", Friday/month ranges, bid product pairing/allocation/scope/drilldown, one-row bid list/export/pagination" : ""));
    }

    private static void checkDatabase(Configuration config) throws Exception
    {
        try (var connection = java.sql.DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true", "root", System.getenv("MYSQL_PWD")))
        {
            // 真实中标数据只读核对；后续复现数据全部写入当前连接的临时表。
            var live = query(config, connection, "CrmBidInfoMapper.selectList", new com.ruoyi.system.domain.CrmBidInfo());
            try (var statement = connection.createStatement();
                 var totals = statement.executeQuery("SELECT COUNT(*), COALESCE(SUM(bid_amount), 0) FROM crm_bid_info"))
            {
                totals.next();
                require(live.size() == totals.getInt(1) && live.stream().map(row -> row.get("id")).distinct().count() == live.size(),
                    "live bid list has one row per original bid");
                var amount = live.stream().map(row -> (java.math.BigDecimal) row.get("bid_amount"))
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                require(amount.compareTo(totals.getBigDecimal(2)) == 0, "live bid amount is not repeated");
                System.out.println("Live bid data checked read-only: " + live.size() + " records, total amount " + amount);
            }
            try (var sql = connection.createStatement())
            {
                String ddl;
                try (var definition = sql.executeQuery("SHOW CREATE TABLE crm_contract"))
                { definition.next(); ddl = definition.getString(2); }
                sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
                sql.execute("INSERT INTO crm_contract(id, customer_name, product_mode, maintain_start, maintain_end, actual_amount, amount_change_reason) VALUES(1,'自检客户','自检产品','2026-01-01','2026-12-31',123,'原备注')");
                var row = new com.ruoyi.system.domain.CrmContract(); row.setId(1L);
                for (String field : List.of("maintainEnd", "actualAmount", "amountChangeReason")) row.markFieldCleared(field);
                execute(config, connection, "updateCrmContract", row);
                try (var result = sql.executeQuery("SELECT maintain_end,actual_amount,amount_change_reason,customer_name FROM crm_contract"))
                {
                    require(result.next(), "temporary record");
                    for (int c = 1; c <= 3; c++) require(result.getObject(c) == null, "cleared value persisted " + c);
                    require("自检客户".equals(result.getString(4)), "omitted value preserved");
                }
                sql.execute("INSERT INTO crm_contract(id,customer_name,product_mode,focus,actual_amount,sign_date) VALUES"
                    + "(2,'甲','产品','2周',10,'2026-11-26'),(3,'甲3','产品','2周',20,'2026-11-27'),"
                    + "(4,'乙','产品','2周',30,'2026-12-03 23:59:59'),(5,'乙','产品','2周',40,'2026-12-04'),"
                    + "(6,'丙','产品','2周',50,'2026-12-31'),(7,'丙','产品','2周',60,'2027-01-01'),"
                    + "(8,'丁','产品','已完成',70,'2026-12-01')");
                var params = new HashMap<String, Object>(); params.put("asOf", java.time.LocalDate.of(2026, 12, 1));
                var forecast = query(config, connection, "selectContractPeriodForecast", params);
                for (var item : forecast)
                {
                    int expected = switch (String.valueOf(item.get("focus"))) { case "下周" -> 50; case "本月" -> 120; default -> 140; };
                    require(((Number)item.get("estimatedAmount")).intValue() == expected, "Friday/month/union range: " + item);
                }
                try (var definition = sql.executeQuery("SHOW CREATE TABLE crm_invoice"))
                { definition.next(); ddl = definition.getString(2); }
                sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
                for (int i = 0; i < 3; i++) sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE")
                    .replace("`crm_invoice`", "`check_invoice_approval" + i + "`"));
                sql.execute("INSERT INTO crm_invoice(id,customer_name,amount,expected_invoice_time,invoiced,invoice_date,focus,responsible_user_id) VALUES"
                    + "(1,'甲',10,'2026-12-01','否',NULL,'2周',10),(2,'乙',20,'2026-12-31','否',NULL,'2周',10),"
                    + "(3,'甲3',30,'2027-01-01','否',NULL,'2周',10),(4,'甲4',40,'2026-11-30','否',NULL,'2周',10),"
                    + "(5,'甲5',50,'2026-12-10','是',NULL,'2周',10),(6,'甲6',60,'2026-12-11','否','2026-12-01','2周',10),"
                    + "(7,'甲7',70,'2026-12-12','否',NULL,'已完成',10),(8,'外部',80,'2026-12-13','否',NULL,'2周',20)");
                params.put("userIds", List.of(10L));
                var metrics = query(config, connection, "selectInvoiceKeyMetrics", params).get(0);
                require(((Number) metrics.get("monthAmount")).intValue() == 30, "uninvoiced month amount and scope");
                require(((Number) metrics.get("monthRoundCount")).intValue() == 2, "uninvoiced month count");
                params.put("moduleType", "invoice"); params.put("metricKey", "invoice_month");
                var details = query(config, connection, "selectDashboardDetailRows", params);
                require(details.size() == 2 && details.stream().mapToInt(item -> ((Number) item.get("amount")).intValue()).sum() == 30,
                    "invoice month detail matches metric");
            }
            checkBids(config, connection);
        }
    }

    private static void checkBids(Configuration config, java.sql.Connection connection) throws Exception
    {
        try (var sql = connection.createStatement())
        {
            for (String table : List.of("crm_completed_upload", "crm_completed_data", "crm_bid_info"))
            {
                String ddl;
                try (var result = sql.executeQuery("SHOW CREATE TABLE " + table)) { result.next(); ddl = result.getString(2); }
                sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            }
            sql.execute("INSERT INTO crm_completed_upload(id,uploader_id,uploader_name,batch_no,status,update_time) VALUES(1,10,'自检','自检1','已汇总','2026-12-01'),(2,10,'自检','自检2','历史导入-2025','2026-12-02')");
            sql.execute("INSERT INTO crm_bid_info(id,bid_time_type,bid_date,customer_name,lead_number,customer_relation_owner,bid_amount,contract_signed,contract_no,responsible_user_id) VALUES"
                + "(1,'本周中标',CURDATE(),'甲','bid1','经理',1000,'是','合同A',10),"
                + "(2,'本周中标',CURDATE(),'甲','bid2','经理',100,'否','合同A',10),"
                + "(3,'本周中标',CURDATE(),'零','bid3','经理',50,'是','合同零',10),"
                + "(4,'本周中标',CURDATE(),'尾差','bid4','经理',100.01,'是','合同尾差',10),"
                + "(5,'本周中标',CURDATE(),'外部','bid5','他人',700,'是','外部合同',20),"
                + "(6,'本周中标',CURDATE(),'小额','bid6','经理',0.04,'是','小额合同',10)");
            List<List<Object>> products = new ArrayList<>(List.of(
                List.of(1, "甲", "合同A", "产品甲", "状态甲", 100), List.of(1, "甲", "合同A", "产品乙", "状态乙", 300, "xinqian_work_order"),
                List.of(1, "甲", "合同A", "维护产品", "", 900, "xinqian_standard"),
                List.of(1, "甲", "合同A", "制度包产品", "制度包状态", 900, "xinqian_product"),
                List.of(1, "甲", "合同A", "产品甲", "", 0),
                List.of(1, "甲", "合同A", "长产品".repeat(400), "长状态", 0),
                List.of(1, "其他客户", "合同A", "错误产品", "错误状态", 900), List.of(2, "甲", "合同A", "历史产品", "历史状态", 900),
                List.of(1, "零", "合同零", "零金额产品", "状态零", 0),
                List.of(1, "尾差", "合同尾差", "尾差甲", "状态甲", 1), List.of(1, "尾差", "合同尾差", "尾差乙", "状态乙", 1),
                List.of(1, "尾差", "合同尾差", "尾差丙", "状态乙", 1)));
            for (int i = 0; i < 7; i++) products.add(List.of(1, "小额", "小额合同", "小额产品" + i, "状态甲", 1));
            int id = 0;
            for (var product : products)
            {
                String sheet = product.size() > 6 ? (String) product.get(6) : "xinqian_commerce";
                var raw = new LinkedHashMap<String, Object>();
                raw.put(sheet.equals("xinqian_commerce") || sheet.equals("xinqian_product") ? "实际客户名称" : "客户名称", product.get(1));
                raw.put("合同编号", product.get(2)); raw.put("产品名称", product.get(3));
                raw.put("前后期状态", product.get(4)); raw.put(sheet.equals("xinqian_standard") ? "维护金额" : "售卖金额", product.get(5));
                try (var insert = connection.prepareStatement("INSERT INTO crm_completed_data(id,upload_id,batch_no,sheet_type,row_index,data_json) VALUES(?,?,'自检',?,?,?)"))
                {
                    insert.setInt(1, ++id); insert.setObject(2, product.get(0)); insert.setString(3, sheet); insert.setInt(4, id);
                    insert.setString(5, tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(raw)); insert.executeUpdate();
                }
            }
            var params = new HashMap<String, Object>(); params.put("userIds", List.of(10L));
            for (String dimension : List.of("customer", "product", "phase"))
            {
                params.put("dimension", dimension);
                var groups = query(config, connection, "selectBidInfoByDimension", params);
                require(groups.stream().noneMatch(row -> List.of("维护产品", "制度包产品", "制度包状态").contains(row.get("dimensionValue"))),
                    "bid classification only uses commerce/work-order sheets: " + dimension);
                java.math.BigDecimal total = java.math.BigDecimal.ZERO;
                for (var group : groups)
                {
                    total = total.add((java.math.BigDecimal) group.get("yearAmount"));
                    var filter = new HashMap<String, Object>(params); filter.put("moduleType", "bid_info");
                    filter.put("metricKey", "bid_year_amount"); filter.put("dimensionValue", group.get("dimensionValue"));
                    var details = query(config, connection, "selectDashboardDetailRows", filter);
                    var detailAmount = details.stream().map(row -> row.get("bidAmount")).filter(Objects::nonNull)
                        .map(value -> (java.math.BigDecimal) value).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                    require(detailAmount.compareTo((java.math.BigDecimal) group.get("yearAmount")) == 0, "bid dimension/detail amount: " + dimension);
                    require(details.stream().allMatch(row -> row.get("bidAmount") == null || ((java.math.BigDecimal) row.get("bidAmount")).signum() >= 0),
                        "small multi-product allocations never become negative");
                    require(details.stream().map(row -> row.get("id")).distinct().count() == ((Number)group.get("yearCount")).longValue(), "bid dimension/detail count");
                    if (dimension.equals("product") && group.get("dimensionValue").equals("产品甲"))
                        require(detailAmount.intValue() == 250, "1:3 allocation");
                }
                require(total.compareTo(new java.math.BigDecimal("1250.05")) == 0, "bid totals and exact rounding: " + dimension + ": " + total);
            }
            var bidQuery = new com.ruoyi.system.domain.CrmBidInfo();
            bidQuery.getParams().put("responsibleUserIdScope", List.of(10L));
            var list = query(config, connection, "CrmBidInfoMapper.selectList", bidQuery);
            require(list.stream().noneMatch(row -> Arrays.asList("维护产品", "制度包产品").contains(row.get("product_name"))),
                "same-contract maintenance/product sheets never enter bid list");
            require(list.size() == 5 && list.stream().map(row -> row.get("id")).distinct().count() == 5,
                "one row per bid, including multiple products and unsigned/zero rows");
            require(list.stream().filter(row -> ((Number)row.get("id")).intValue() == 2).allMatch(row -> row.get("product_name") == null && row.get("phase_status") == null), "unsigned stays blank");
            require(list.stream().noneMatch(row -> "错误产品".equals(row.get("product_name")) || "历史产品".equals(row.get("product_name"))), "customer/current upload match");
            var pair = list.stream().filter(row -> ((Number) row.get("id")).intValue() == 1).findFirst().orElseThrow();
            String productText = (String) pair.get("product_name"), phaseText = (String) pair.get("phase_status");
            String[] names = productText.split("\n", -1), phases = phaseText.split("\n", -1);
            require(names.length == 4 && phases.length == 4 && productText.contains("长产品".repeat(400)),
                "all product/phase lines retained without the default GROUP_CONCAT truncation");
            var pairs = new HashSet<String>();
            for (int i = 0; i < names.length; i++) pairs.add(names[i] + ":" + phases[i]);
            require(pairs.containsAll(List.of("产品甲:", "产品甲:状态甲", "产品乙:状态乙", "长产品".repeat(400) + ":长状态")),
                "product/phase line alignment preserves blank and repeated values");
            require(((java.math.BigDecimal) pair.get("bid_amount")).compareTo(new java.math.BigDecimal("1000")) == 0,
                "original bid amount appears once");
            var json = tools.jackson.databind.json.JsonMapper.builder().build();
            var forged = json.readValue("{\"productName\":\"伪造\",\"phaseStatus\":\"伪造\"}", com.ruoyi.system.domain.CrmBidInfo.class);
            require(forged.getProductName() == null && forged.getPhaseStatus() == null, "derived fields are read-only");
            var pagination = new com.github.pagehelper.PageInterceptor();
            var properties = new java.util.Properties(); properties.setProperty("helperDialect", "mysql");
            pagination.setProperties(properties); config.addInterceptor(pagination);
            config.setEnvironment(new org.apache.ibatis.mapping.Environment("check", new org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory(),
                new org.apache.ibatis.datasource.unpooled.UnpooledDataSource()));
            try (var session = new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(config).openSession(connection))
            {
                var page = com.github.pagehelper.PageHelper.startPage(1, 2).setUnsafeOrderBy(
                    com.ruoyi.system.utils.CrmRecordSort.orderBy("bidInfo", "productName", "asc"));
                var paged = session.getMapper(com.ruoyi.system.mapper.CrmBidInfoMapper.class).selectList(bidQuery);
                require(page.getTotal() == 5 && paged.size() == 2, "bid count and pagination");
                require(paged.stream().anyMatch(row -> row.getProductName() != null), "MyBatis derived-field mapping");
                var selectedQuery = new com.ruoyi.system.domain.CrmBidInfo(); selectedQuery.getParams().put("ids", List.of(1L));
                com.github.pagehelper.PageHelper.startPage(1, 1).setUnsafeOrderBy(
                    com.ruoyi.system.utils.CrmRecordSort.orderBy("bidInfo", "phaseStatus", "desc"));
                var selectedPage = session.getMapper(com.ruoyi.system.mapper.CrmBidInfoMapper.class).selectList(selectedQuery);
                require(selectedPage.size() == 1 && productText.equals(selectedPage.get(0).getProductName()) && phaseText.equals(selectedPage.get(0).getPhaseStatus()),
                    "pagination/sorting preserve complete paired multiline values");
                var exported = session.getMapper(com.ruoyi.system.mapper.CrmBidInfoMapper.class).selectList(selectedQuery);
                require(exported.size() == 1 && productText.equals(exported.get(0).getProductName()) && phaseText.equals(exported.get(0).getPhaseStatus()),
                    "selected export keeps one bid with complete multiline values");
                var excel = new com.ruoyi.common.utils.poi.ExcelUtil<>(com.ruoyi.system.domain.CrmBidInfo.class);
                excel.init(exported, "中标信息", "", com.ruoyi.common.annotation.Excel.Type.EXPORT);
                excel.writeSheet();
                var workbookField = excel.getClass().getDeclaredField("wb"); workbookField.setAccessible(true);
                try (var workbook = (org.apache.poi.ss.usermodel.Workbook) workbookField.get(excel))
                {
                    var sheet = workbook.getSheetAt(0);
                    require(sheet.getLastRowNum() == 1, "Excel exports one row per bid");
                    for (int column : List.of(10, 11))
                        require(sheet.getRow(1).getCell(column).getCellStyle().getWrapText(), "Excel product/phase cells wrap lines");
                    require(productText.equals(sheet.getRow(1).getCell(10).getStringCellValue())
                        && phaseText.equals(sheet.getRow(1).getCell(11).getStringCellValue()), "Excel keeps paired multiline cell contents");
                }
            }
        }
    }

    private static List<Map<String, Object>> query(Configuration config, java.sql.Connection connection, String method, Object params) throws Exception
    {
        var mapped = config.getMappedStatement("com.ruoyi.system.mapper." + (method.contains(".") ? method : "CrmDashboardMapper." + method));
        var bound = mapped.getBoundSql(params);
        // MySQL 临时表在同一查询中不能重复引用；审批关联使用独立空临时表。
        String sql = bound.getSql();
        for (int i = 0; sql.contains("crm_invoice i2"); i++) sql = sql.replaceFirst("crm_invoice i2", "check_invoice_approval" + i + " i2");
        try (var statement = connection.prepareStatement(sql))
        {
            new org.apache.ibatis.scripting.defaults.DefaultParameterHandler(mapped, params, bound).setParameters(statement);
            try (var result = statement.executeQuery())
            {
                List<Map<String, Object>> rows = new ArrayList<>();
                while (result.next())
                {
                    var row = new HashMap<String, Object>();
                    for (int c = 1; c <= result.getMetaData().getColumnCount(); c++) row.put(result.getMetaData().getColumnLabel(c), result.getObject(c));
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    private static void checkHttpBody() throws Exception
    {
        String json = "{\"id\":1,\"actualAmount\":null,\"amountChangeReason\":\"\",\"params\":{\"clearedFields\":[\"maintainEnd\"]}}";
        var bytes = new java.io.ByteArrayInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var stream = new jakarta.servlet.ServletInputStream() {
            public int read() { return bytes.read(); }
            public boolean isFinished() { return bytes.available() == 0; }
            public boolean isReady() { return true; }
            public void setReadListener(jakarta.servlet.ReadListener listener) {}
        };
        var request = (jakarta.servlet.http.HttpServletRequest) java.lang.reflect.Proxy.newProxyInstance(
            CrmDecemberDashboardCheck.class.getClassLoader(), new Class<?>[]{jakarta.servlet.http.HttpServletRequest.class},
            (proxy, method, values) -> switch (method.getName()) {
                case "getInputStream" -> stream; case "getMethod" -> "PUT"; case "getServletPath" -> "/crm/contract"; default -> null;
            });
        var response = (jakarta.servlet.http.HttpServletResponse) java.lang.reflect.Proxy.newProxyInstance(
            CrmDecemberDashboardCheck.class.getClassLoader(), new Class<?>[]{jakarta.servlet.http.HttpServletResponse.class}, (proxy, method, values) -> null);
        var cached = new com.ruoyi.common.filter.RepeatedlyRequestWrapper(request, response);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(new org.springframework.web.context.request.ServletRequestAttributes(cached));
        try
        {
            var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
            var row = mapper.readValue(json, com.ruoyi.system.domain.CrmContract.class);
            new com.ruoyi.framework.web.service.CrmEditBodyAdvice().afterBodyRead(row, null, null, null, null);
            require(row.isFieldCleared("actualAmount") && row.isFieldCleared("amountChangeReason"), "HTTP explicit null/blank tracking");
            require(!row.isFieldCleared("maintainEnd"), "omitted fields and client params cannot forge clear markers");
            require(!mapper.readValue(mapper.writeValueAsString(row), Map.class).containsKey("clearedFields"), "clear markers are never serialized");
            row.setEstimatedAmount(java.math.BigDecimal.TEN); row.setDiffAmount(java.math.BigDecimal.ONE); row.setAmountChangeDirection("增加");
            var calculate = com.ruoyi.system.service.impl.CrmContractServiceImpl.class.getDeclaredMethod("calcDiffAmount", com.ruoyi.system.domain.CrmContract.class);
            calculate.setAccessible(true); calculate.invoke(new com.ruoyi.system.service.impl.CrmContractServiceImpl(), row);
            require(row.getDiffAmount() == null && row.getAmountChangeDirection() == null
                && row.isFieldCleared("diffAmount") && row.isFieldCleared("amountChangeDirection"), "clearing an amount also clears derived values");
        }
        finally { org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes(); }
    }

    private static void execute(Configuration config, java.sql.Connection connection, String method, Object row) throws Exception
    {
        var mapped = config.getMappedStatement("com.ruoyi.system.mapper.CrmContractMapper." + method);
        var bound = mapped.getBoundSql(row);
        try (var statement = connection.prepareStatement(bound.getSql()))
        {
            new org.apache.ibatis.scripting.defaults.DefaultParameterHandler(mapped, row, bound).setParameters(statement);
            require(statement.executeUpdate() == 1, "temporary update");
        }
    }

    private static void require(boolean value, String message)
    { if (!value) throw new AssertionError(message); }
}
