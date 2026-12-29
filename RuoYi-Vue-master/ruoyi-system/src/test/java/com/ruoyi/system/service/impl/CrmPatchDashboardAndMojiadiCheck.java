package com.ruoyi.system.service.impl;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import com.ruoyi.system.mapper.CrmDashboardMapper;
import com.ruoyi.system.mapper.CrmMojiadiMapper;
import com.ruoyi.system.mapper.CrmPatchMapper;
import com.ruoyi.system.domain.CrmPatch;

/** 在独立连接的临时表验证统计和权限边界，无需写入业务数据。 */
public class CrmPatchDashboardAndMojiadiCheck
{
    public static void main(String[] args) throws Exception
    {
        boolean mojiadiOnly = args.length > 2 && "--mojiadi-only".equals(args[2]);
        if (!mojiadiOnly) checkSchedules();
        if (args.length == 1 && "--schedules-only".equals(args[0])) return;
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", args[0], args[1], System.getenv("MYSQL_PWD"));
        var config = new Configuration(new Environment("check", new JdbcTransactionFactory(), source));
        // 定向自检复用现有编译类，忽略可能残留的旧内部类。
        var aliases = new org.apache.ibatis.io.ResolverUtil<>().find(new org.apache.ibatis.io.ResolverUtil.IsA(Object.class), "com.ruoyi.system.domain");
        for (Class<?> type : aliases.getClasses())
            if (!type.getName().contains("$") && !type.isInterface()) config.getTypeAliasRegistry().registerAlias(type);
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        Path mapperDir = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system");
        try (var files = Files.list(mapperDir))
        {
            for (Path file : files.filter(path -> path.toString().endsWith(".xml")).toList())
                try (var input = Files.newInputStream(file))
                {
                    new XMLMapperBuilder(input, config, file.toString(), config.getSqlFragments()).parse();
                }
        }
        try (SqlSession session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            if (mojiadiOnly)
            {
                checkMojiadiOwnership(session);
                checkMojiadiAdjustments(session);
                System.out.println("PASS: mojiadi weekly focus, original creation month/year, maintenance types, totals, drilldowns and scopes");
                return;
            }
            if (args.length > 2 && "--live-readonly".equals(args[2])) { checkLivePatchRows(session); return; }
            checkPatchStatistics(session);
            checkPatchDispatchPeriods(session);
            checkServicePeriods(session);
            if (args.length > 2 && "--patch-only".equals(args[2]))
            {
                System.out.println("PASS: patch/customer-care periods, deduplication, overdue plans, drilldowns and data scope");
                return;
            }
            checkPatchStatusPersistence(session);
            checkNextMonthServiceForecast(session);
            checkMojiadiOwnership(session);
            checkMojiadiAdjustments(session);
        }
    }

    private static void checkMojiadiAdjustments(SqlSession session) throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("DROP TEMPORARY TABLE crm_mojiadi");
            sql.execute("""
                CREATE TEMPORARY TABLE crm_mojiadi (id BIGINT AUTO_INCREMENT PRIMARY KEY, focus_type VARCHAR(50), maintain_type VARCHAR(50),
                    adjust_content VARCHAR(50), service_manager VARCHAR(50), responsible_user_id BIGINT,
                    before_customer_name VARCHAR(100), after_customer_name VARCHAR(100), before_product_name VARCHAR(100),
                    after_product_name VARCHAR(100), create_time DATETIME, update_time DATETIME)
                """);
            sql.execute("SET @today = DATE(UTC_TIMESTAMP() + INTERVAL 8 HOUR)");
            sql.execute("SET @monthStart = CAST(DATE_FORMAT(@today, '%Y-%m-01') AS DATE)");
            sql.execute("""
                INSERT INTO crm_mojiadi (maintain_type, adjust_content, service_manager, responsible_user_id,
                    before_customer_name, after_customer_name, create_time, update_time, focus_type) VALUES
                ('新增数据','版本调整','经理甲',10,'甲公司','',@monthStart,@today,'本周新增'),
                ('历史数据修正','版本调整','经理甲',10,'甲公司',NULL,@today,@today,'历史完成'),
                ('历史数据修正','维护日期调整','经理甲',10,'甲公司',NULL,MAKEDATE(YEAR(@today)-1,1),@today,'本周新增'),
                ('删除数据','整条删除','经理甲',10,'甲公司',NULL,@monthStart - INTERVAL 1 SECOND,@today,'本周新增'),
                ('删除数据','版本调整','经理甲',10,'甲公司',NULL,@today,NULL,'本周新增'),
                ('新增数据','版本调整','经理乙',11,'甲公司',NULL,@today,NULL,'本周新增'),
                ('新增数据','版本调整','经理甲',10,'乙公司',NULL,@today,NULL,'本周新增'),
                ('新增数据','版本调整','经理甲',10,'甲公司',NULL,MAKEDATE(YEAR(@today)-2,1),NULL,'历史完成'),
                ('新增数据','版本调整','经理甲',10,'甲公司',NULL,@today,NULL,NULL),
                ('新增数据','版本调整','经理甲',10,'甲公司',NULL,NULL,@today,'本周新增')
                """);
        }
        var dashboard = session.getMapper(CrmDashboardMapper.class);
        var filters = new HashMap<String, Object>(Map.of("userIds", java.util.List.of(10L), "customerName", "甲"));
        var stats = dashboard.selectMojiadiAdjustmentStats(filters);
        eq(4, stats.size(), "维护类型与调整内容组合");
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        eq(4, total(stats, "thisWeek"), "本周只按关注标识，含旧数据和空创建时间，不含历史完成或空标识");
        eq(3, total(stats, "thisMonth"), "本月按首次创建，旧数据本月修改不计入");
        eq(today.getMonthValue() > 1 ? 4 : 3, total(stats, "thisYear"), "本年按首次创建，空创建时间不回退到更新时间");
        filters.putAll(Map.of("moduleType", "mojiadi", "metricKey", "mojiadi_period"));
        for (var period : Map.of("week", "thisWeek", "month", "thisMonth", "year", "thisYear").entrySet())
        {
            filters.put("period", period.getKey());
            eq(total(stats, period.getValue()), dashboard.selectDashboardDetailRows(filters).size(), "周期合计下钻 " + period.getKey());
            for (String type : java.util.List.of("新增数据", "历史数据修正", "删除数据"))
            {
                filters.put("maintainType", type);
                eq(total(stats.stream().filter(row -> type.equals(row.get("maintainType"))).toList(), period.getValue()),
                    dashboard.selectDashboardDetailRows(filters).size(), "维护类型下钻 " + period.getKey() + type);
            }
            filters.remove("maintainType");
        }
        filters.putAll(Map.of("metricKey", "mojiadi_adjustments", "period", "week",
            "maintainType", "历史数据修正", "adjustContent", "维护期调整"));
        var details = dashboard.selectDashboardDetailRows(filters);
        eq(1, details.size(), "本周维护期调整下钻");
        eq(3, details.get(0).get("id"), "兼容旧维护期分类");
        filters.remove("maintainType");
        filters.remove("adjustContent");
        filters.put("period", "year");
        filters.put("dashboardYear", today.getYear() - 1);
        eq(today.getMonthValue() == 1 ? 2 : 1, dashboard.selectDashboardDetailRows(filters).size(), "切换年度按首次创建归属");
        filters.remove("dashboardYear");
        var change = new com.ruoyi.system.domain.CrmMojiadi();
        change.setId(1L); change.setFocusType("历史完成"); change.setCreateTime(new java.util.Date(0));
        session.getMapper(CrmMojiadiMapper.class).updateMojiadi(change);
        try (var sql = session.getConnection().createStatement();
             var saved = sql.executeQuery("SELECT create_time FROM crm_mojiadi WHERE id = 1"))
        {
            saved.next();
            if (!saved.getTimestamp(1).toLocalDateTime().equals(today.withDayOfMonth(1).atStartOfDay()))
                throw new AssertionError("修改不能覆盖首次创建时间");
        }
        var after = dashboard.selectMojiadiAdjustmentStats(filters);
        eq(3, total(after, "thisWeek"), "修改关注标识后退出本周");
        eq(total(stats, "thisMonth"), total(after, "thisMonth"), "修改不影响首次创建月份");
        eq(total(stats, "thisYear"), total(after, "thisYear"), "修改不影响首次创建年份");
        var legacy = dashboard.selectMojiadiKeyMetrics(filters);
        var managers = dashboard.selectMojiadiManagerStats(filters);
        for (var metric : Map.of("mojiadi_month_changed", "thisMonth", "mojiadi_year_changed", "thisYear").entrySet())
        {
            filters.put("metricKey", metric.getKey());
            eq(((Number) legacy.get(metric.getValue())).intValue(), dashboard.selectDashboardDetailRows(filters).size(), "原统计下钻同步首次创建口径");
            eq(((Number) legacy.get(metric.getValue())).intValue(), total(managers, metric.getValue()), "按人统计同步首次创建口径");
        }
    }

    private static int total(java.util.List<Map<String, Object>> rows, String column)
    {
        return rows.stream().mapToInt(row -> ((Number) row.get(column)).intValue()).sum();
    }

    private static void checkPatchStatusPersistence(SqlSession session) throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                ALTER TABLE crm_patch ADD version VARCHAR(20), ADD ops_patch_version VARCHAR(100),
                    ADD no_push_confirmed TINYINT NOT NULL DEFAULT 0,
                    ADD remark VARCHAR(1000), ADD update_time DATETIME
                """);
        }
        var patches = session.getMapper(CrmPatchMapper.class);
        CrmPatch task = new CrmPatch();
        task.setCustomerName("新下发客户");
        task.setPatchVersion("V2");
        eq(1, patches.insertCrmPatch(task), "写入新下发补丁");
        var saved = patches.selectCrmPatchById(task.getId());
        if (saved.getPushStatusLabel() != null || saved.getReceiverConfirmed() != null)
            throw new AssertionError("新任务状态和接收确认均应为空");
        task.setPushStatusLabel(CrmPatch.NO_PUSH);
        task.setNoPushConfirmed(true);
        task.setNoPushReason("客户确认无需推送");
        eq(1, patches.updateCrmPatch(task), "保存手工选择");
        if (!CrmPatch.NO_PUSH.equals(patches.selectCrmPatchById(task.getId()).getPushStatusLabel()))
            throw new AssertionError("推送状态必须持久化");
    }

    private static void checkPatchStatistics(SqlSession session) throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                CREATE TEMPORARY TABLE crm_patch (id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    customer_name VARCHAR(100), product_module VARCHAR(50), patch_version VARCHAR(50),
                    service_manager VARCHAR(50), service_manager_user_id BIGINT, patch_notify_time DATETIME,
                    suggest_update_time DATETIME, patch_push_time DATETIME, push_status VARCHAR(20),
                    no_push_reason VARCHAR(500), receiver VARCHAR(50), customer_update_time DATETIME,
                    receiver_confirmed VARCHAR(5), updated VARCHAR(5), create_time DATETIME)
                """);
            sql.execute("CREATE TEMPORARY TABLE crm_patch_anomaly (patch_id BIGINT, anomaly_category VARCHAR(50), anomaly_detail VARCHAR(200))");
            sql.execute("SET timestamp = UNIX_TIMESTAMP('2026-11-13 12:00:00')");
            sql.execute("""
                INSERT INTO crm_patch (customer_name, product_module, patch_version, service_manager_user_id,
                    suggest_update_time, patch_notify_time, create_time, patch_push_time, push_status)
                VALUES ('客户1','RCPMIS','V1',10,'2026-10-10','2026-11-09','2026-10-10',NULL,'已推送'),
                       ('客户2','RCPMIS','V1',11,'2026-11-09',NULL,'2026-11-09','2026-11-13','已推送'),
                       ('客户3','RCPMIS','V1',10,'2026-10-10','2026-11-09','2026-10-10',NULL,NULL),
                       ('客户4','RCPMIS','V1',11,'2026-11-09',NULL,'2026-11-09',NULL,'未推送'),
                       ('客户5','RCPMIS','V1',11,NULL,'2026-11-09','2026-10-10','2026-11-12','未推送'),
                       ('客户6','RCPMIS','V1',11,'2026-11-09',NULL,'2026-11-09',NULL,'确认不推送'),
                       ('上周客户','RCPMIS','V1',11,'2026-11-09','2026-11-03','2026-11-09',NULL,NULL)
                """);
        }
        var dashboard = session.getMapper(CrmDashboardMapper.class);
        Map<String, Object> overall = dashboard.selectPatchOverallStats(Map.of());
        eq(1, overall.get("noPushCustomerCount"), "确认不推送总数");
        eq(4, overall.get("notPushedCustomerCount"), "未推送总数");
        eq(0, dashboard.selectPatchOverallStats(Map.of("userIds", java.util.List.of(10L))).get("noPushCustomerCount"), "不推送统计权限");
        eq(1, dashboard.selectDashboardDetailRows(Map.of("moduleType", "patch", "metricKey", "patch_no_push")).size(), "不推送下钻");
        Map<String, Object> stats = dashboard.selectPatchVersionStats(Map.of()).get(0);
        eq(5, stats.get("weekShouldPush"), "本周应推");
        eq(2, stats.get("weekPushed"), "本周已推");
        eq(3, stats.get("weekNotPushed"), "本周未推");
        eq(6, stats.get("monthShouldPush"), "本月应推");
        eq(6, stats.get("yearShouldPush"), "本年应推");
        var filters = new HashMap<String, Object>(Map.of("moduleType", "patch", "metricKey", "patch_period",
            "period", "week", "productModule", "RCPMIS", "patchVersion", "V1"));
        eq(5, dashboard.selectDashboardDetailRows(filters).size(), "本周下钻");
        filters.put("pushStatus", "not_pushed");
        eq(3, dashboard.selectDashboardDetailRows(filters).size(), "未推下钻");
        filters.put("userIds", java.util.List.of(10L));
        eq(1, dashboard.selectDashboardDetailRows(filters).size(), "下钻数据权限");

        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                INSERT INTO crm_patch (customer_name, product_module, patch_version, service_manager_user_id,
                    patch_notify_time, push_status) VALUES
                ('客户1','其他模块','V1',10,'2026-11-10',NULL),
                ('客户1','RCPMIS','V2',10,'2026-11-11','已推送'),
                ('客户1','其他模块','V3',10,'2026-10-31 23:59:59',NULL),
                ('年初客户','RCPMIS','V4',10,'2026-01-01',NULL),
                ('往年客户','RCPMIS','V5',10,'2025-12-31 23:59:59',NULL),
                ('次周客户','RCPMIS','V6',10,'2026-11-16 00:00:00',NULL),
                ('下月客户','RCPMIS','V7',10,'2026-12-01 00:00:00',NULL),
                ('次年客户','RCPMIS','V8',10,'2027-01-01 00:00:00',NULL),
                ('仅不推送客户','其他模块','NO',10,'2026-11-10','确认不推送'),
                ('客户1','RCPMIS',NULL,NULL,'2026-11-10',NULL)
                """);
            sql.execute("UPDATE crm_patch SET service_manager = '旧经理', receiver = '接收人甲', receiver_confirmed = '是', updated = '是', customer_update_time = '2026-11-12 15:16:17' WHERE id = LAST_INSERT_ID() + 9");
        }
        var totals = dashboard.selectPatchVersionStats(Map.of("dimension", "total")).get(0);
        eq(8, totals.get("weekShouldPush"), "同版本多客户、同客户多版本按任务计数");
        eq(5, totals.get("weekShouldCustomers"), "顶部客户去重");
        eq(4, totals.get("weekNotPushedCustomers"), "未推客户去重且排除不推送");
        eq(2, totals.get("weekPatchCount"), "跨模块相同版本去重，空版本不算补丁");
        eq(10, totals.get("monthShouldPush"), "月边界不混入下月");
        eq(3, totals.get("monthPatchCount"), "月补丁数独立计算");
        eq(13, totals.get("yearShouldPush"), "年边界与下发通知时间优先");
        eq(6, totals.get("yearPatchCount"), "年补丁数不累加周月");
        var customer = dashboard.selectPatchVersionStats(Map.of("dimension", "customer")).stream()
            .filter(row -> "客户1".equals(row.get("customerName"))).findFirst().orElseThrow();
        eq(4, customer.get("weekShouldPush"), "客户执行按实际任务计数");
        eq(2, customer.get("weekPushed"), "客户已推任务");
        eq(2, customer.get("weekNotPushed"), "客户未推任务");
        for (Map<String, Object> scope : java.util.List.of(Map.<String, Object>of(),
            Map.<String, Object>of("userIds", java.util.List.of(10L)),
            Map.<String, Object>of("userIds", java.util.List.of(11L)),
            Map.<String, Object>of("userIds", java.util.List.of(-1L)),
            Map.<String, Object>of("userIds", java.util.List.of(-1L), "names", java.util.List.of("旧经理"))))
            for (String dimension : java.util.List.of("version", "module", "customer", "total", "moduleVersion"))
            {
                var params = new HashMap<>(scope);
                params.put("dimension", dimension);
                for (var row : dashboard.selectPatchVersionStats(params))
                    for (String period : java.util.List.of("week", "month", "year"))
                        for (String status : java.util.List.of("", "pushed", "not_pushed"))
                        {
                            var detailParams = new HashMap<>(scope);
                            detailParams.putAll(Map.of("moduleType", "patch", "metricKey", "patch_period", "period", period));
                            for (String key : java.util.List.of("productModule", "patchVersion", "customerName"))
                                if (row.containsKey(key)) detailParams.put(key, row.get(key));
                            if (!status.isEmpty()) detailParams.put("pushStatus", status);
                            var tasks = dashboard.selectDashboardDetailRows(detailParams);
                            String suffix = status.isEmpty() ? "ShouldPush" : "pushed".equals(status) ? "Pushed" : "NotPushed";
                            eq(tasks.size(), row.get(period + suffix), dimension + period + status + "汇总与下钻一致");
                            if (status.isEmpty())
                            {
                                eq((int) tasks.stream().map(task -> task.get("customerName")).filter(java.util.Objects::nonNull).distinct().count(),
                                    row.get(period + "ShouldCustomers"), "各维度客户去重");
                                eq((int) tasks.stream().map(task -> task.get("patchVersion")).filter(version -> !"未填写".equals(version)).distinct().count(),
                                    row.get(period + "PatchCount"), "各维度版本去重");
                            }
                        }
            }
        var legacy = dashboard.selectDashboardDetailRows(Map.of("moduleType", "patch", "metricKey", "patch_period",
            "customerName", "客户1", "period", "week", "patchVersion", "未填写")).get(0);
        if (!"接收人甲".equals(legacy.get("receiver")) || !"是".equals(legacy.get("updated")) || legacy.get("customerUpdateTime") == null)
            throw new AssertionError("下钻必须保留接收确认及更新信息");
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("SET SESSION cte_max_recursion_depth = 6000");
            sql.execute("""
                INSERT INTO crm_patch (customer_name, product_module, patch_version, service_manager_user_id, patch_notify_time)
                WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 5001)
                SELECT '大批量客户', 'RCPMIS', 'MANY', 10, '2026-11-10' FROM seq
                """);
        }
        var limited = dashboard.selectDashboardDetailRows(Map.of("moduleType", "patch", "metricKey", "patch_period",
            "customerName", "大批量客户", "period", "week", "includeTotal", "true"));
        eq(5000, limited.size(), "保留既有查询上限");
        eq(5001, limited.get(0).get("reportTotal"), "汇报必须识别截断前总数");
    }

    private static void checkPatchDispatchPeriods(SqlSession session) throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("SET timestamp = UNIX_TIMESTAMP('2026-11-26 12:00:00')");
            sql.execute("""
                INSERT INTO crm_patch (customer_name, product_module, patch_version, service_manager_user_id,
                    patch_notify_time, suggest_update_time, create_time)
                WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 33)
                SELECT CONCAT('下发客户', n), '01215222-利率报备NR表', IF(n <= 6, 'NUPS', 'UPS'),
                    IF(n <= 6, 10, 11), '2026-11-25 10:00:00', '2027-01-01', '2026-11-25' FROM seq
                """);
        }
        session.clearCache();
        var mapper = session.getMapper(CrmDashboardMapper.class);
        var row = mapper.selectPatchVersionStats(Map.of("dimension", "module")).stream()
            .filter(item -> "01215222-利率报备NR表".equals(item.get("productModule"))).findFirst().orElseThrow();
        for (String period : java.util.List.of("week", "month", "year"))
        {
            eq(33, row.get(period + "ShouldPush"), "未来建议更新时间不影响本期下发任务");
            eq(33, row.get(period + "NotPushed"), "已下发不等于已推送");
            eq(2, row.get(period + "PatchCount"), "两批下发按补丁版本去重");
            eq(33, mapper.selectDashboardDetailRows(Map.of("moduleType", "patch", "metricKey", "patch_period",
                "period", period, "productModule", row.get("productModule"))).size(), "下发统计与明细一致");
        }
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                INSERT INTO crm_patch (customer_name, product_module, patch_version, service_manager_user_id,
                    patch_notify_time, suggest_update_time, create_time) VALUES
                ('通知优先', '下发边界', 'V1', 10, '2026-11-22 23:59:59', '2026-11-25', '2026-11-25'),
                ('周初', '下发边界', 'V1', 10, '2026-11-23', '2027-01-01', '2026-11-22'),
                ('下周', '下发边界', 'V1', 10, '2026-11-30', '2026-11-25', '2026-11-25'),
                ('历史回退', '下发边界', 'V1', 10, NULL, '2027-01-01', '2026-11-25')
                """);
        }
        eq(2, mapper.selectDashboardDetailRows(Map.of("moduleType", "patch", "metricKey", "patch_period",
            "period", "week", "productModule", "下发边界")).size(), "通知日期优先、创建日期回退及周边界");
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("SET timestamp = UNIX_TIMESTAMP('2026-11-13 12:00:00')");
        }
    }

    /** 只读核查用户报告的真实客户记录，按版本聚合不得丢失任务。 */
    private static void checkLivePatchRows(SqlSession session) throws Exception
    {
        var mapper = session.getMapper(CrmDashboardMapper.class);
        for (var row : mapper.selectPatchVersionStats(Map.of()))
        {
            String module = row.get("productModule").toString();
            if (!module.contains("RCPMIS") && !"514".equals(row.get("patchVersion"))) continue;
            var filters = Map.<String,Object>of("moduleType","patch","metricKey","patch_period","period","year",
                "productModule", module, "patchVersion",row.get("patchVersion"));
            int details = mapper.selectDashboardDetailRows(filters).size();
            eq(details, row.get("yearShouldPush"), "真实记录与下钻一致");
            System.out.println(module + " / " + row.get("patchVersion") + ": tasks=" + details + ", versions=" + row.get("yearPatchCount"));
        }
    }

    private static void checkServicePeriods(SqlSession session) throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                CREATE TEMPORARY TABLE crm_customer_service_done (id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    responsible VARCHAR(50), responsible_user_id BIGINT DEFAULT 10, customer_name VARCHAR(100),
                    service_type VARCHAR(50) DEFAULT '回访', focus VARCHAR(20), service_requirement_id BIGINT DEFAULT 1,
                    plan_year INT DEFAULT 2026, expected_completion_month INT DEFAULT 11, plan_month INT,
                    deadline_date DATE, completion_time DATE, dispatch_date DATE, activated_at DATETIME)
                """);
            sql.execute("""
                INSERT INTO crm_customer_service_done (deadline_date,focus,completion_time,dispatch_date) VALUES
                ('2026-11-10','历史完成','2026-10-20',NULL),
                ('2026-11-11',NULL,NULL,NULL),
                ('2026-11-14',NULL,NULL,'2026-11-14'),
                (NULL,NULL,NULL,NULL),
                ('2026-10-31','本周新增','2026-11-12',NULL),
                ('2026-12-31',NULL,NULL,NULL),
                ('2027-01-31',NULL,NULL,NULL)
                """);
            sql.execute("INSERT INTO crm_customer_service_done (deadline_date,responsible_user_id) VALUES ('2026-11-10',11)");
            sql.execute("INSERT INTO crm_customer_service_done (service_requirement_id,completion_time,focus) VALUES (NULL,'2026-11-12','本周新增')");
        }
        var mapper=session.getMapper(CrmDashboardMapper.class);
        for (String period : java.util.List.of("week","month","quarter","year"))
        {
            var params=new HashMap<String,Object>(Map.of("period",period,"userIds",java.util.List.of(10L)));
            var row=mapper.selectServiceModuleStats(params).get(0);
            eq("week".equals(period) ? 3 : "month".equals(period) ? 4 : 6,row.get("expected"),period+"应完成");
            eq(java.util.List.of("week","month").contains(period) ? 1 : 2,row.get("completed"),period+"已完成按计划归属");
            eq(((Number)row.get("expected")).intValue()-((Number)row.get("completed")).intValue(),row.get("pending"),"待完成含超期及未激活计划");
            for (String metric : java.util.List.of("expected","completed","pending"))
            {
                params.putAll(Map.of("moduleType","service","metricKey","service_period","taskMetric",metric));
                eq(((Number)row.get(metric)).intValue(),mapper.selectDashboardDetailRows(params).size(),period+metric+"统计与下钻一致");
            }
        }
        var metrics=mapper.selectServiceKeyMetrics(Map.of("userIds",java.util.List.of(10L)));
        eq(6,metrics.get("expected"),"年度卡片应完成");
        eq(4,metrics.get("pending"),"年度卡片待完成");
        try (var sql=session.getConnection().createStatement()) { sql.execute("DROP TEMPORARY TABLE crm_customer_service_done"); }
    }

    private static void checkNextMonthServiceForecast(SqlSession session) throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                CREATE TEMPORARY TABLE crm_customer_service_done (id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    responsible VARCHAR(50), responsible_user_id BIGINT, customer_name VARCHAR(100),
                    service_type VARCHAR(50), focus VARCHAR(20), service_requirement_id BIGINT, plan_year INT,
                    expected_completion_month INT, plan_month INT, deadline_date DATE, completion_time DATE,
                    dispatch_date DATE, activated_at DATETIME)
                """);
            sql.execute("""
                INSERT INTO crm_customer_service_done (service_type, focus, service_requirement_id, responsible_user_id, dispatch_date)
                VALUES ('回访','预计下月完成',1,10,NULL), ('回访','预计本月完成',2,10,NULL),
                       ('回访','预计下月完成',NULL,10,NULL), ('回访','预计下月完成',3,10,'2099-01-01'),
                       ('回访','预计下月完成',4,11,NULL), ('巡检','预计下月完成',5,10,NULL)
                """);
        }
        var dashboard = session.getMapper(CrmDashboardMapper.class);
        var scope = Map.<String, Object>of("userIds", java.util.List.of(10L));
        var modules = dashboard.selectServiceModuleStats(scope);
        eq(1, modules.get(0).get("nextMonthForecast"), "回访预计下月完成");
        var filters = new HashMap<>(scope);
        filters.putAll(Map.of("moduleType", "service", "metricKey", "service_tasks",
            "serviceType", "回访", "taskMetric", "nextMonthForecast"));
        var rows = dashboard.selectDashboardDetailRows(filters);
        eq(1, rows.size(), "预计下月完成下钻");
        eq(1, rows.get(0).get("id"), "下钻任务");
    }

    private static void checkMojiadiOwnership(SqlSession session) throws Exception
    {
        try (var sql = session.getConnection().createStatement())
        {
            sql.execute("""
                CREATE TEMPORARY TABLE crm_mojiadi (id BIGINT AUTO_INCREMENT PRIMARY KEY, focus_type VARCHAR(50),
                    service_manager VARCHAR(50), responsible_user_id BIGINT, maintain_type VARCHAR(50),
                    adjust_content VARCHAR(50), before_customer_name VARCHAR(100), before_product_name VARCHAR(100),
                    create_time DATETIME, update_time DATETIME)
                """);
            sql.execute("CREATE TEMPORARY TABLE sys_user (user_id BIGINT, nick_name VARCHAR(50), del_flag CHAR(1))");
            sql.execute("INSERT INTO sys_user VALUES (10,'组长','0'),(11,'组员','0'),(12,'同名','0'),(13,'同名','0')");
            sql.execute("""
                INSERT INTO crm_mojiadi (focus_type, service_manager, responsible_user_id)
                VALUES ('本周新增','组长',10), ('本周新增','组长',NULL),
                       ('本周新增','组员',11), ('本周新增','组长',11),
                       ('本周新增','组员',10), ('历史完成','组长',10),
                       ('本周新增','同名',NULL)
                """);
            sql.execute("UPDATE crm_mojiadi SET maintain_type = '历史数据修正', create_time = '2025-01-01'");
            sql.execute("UPDATE crm_mojiadi SET maintain_type = '删除数据' WHERE id = 7");
            sql.execute("UPDATE crm_mojiadi SET maintain_type = NULL WHERE id = 5");
            sql.execute("UPDATE crm_mojiadi SET maintain_type = '新增数据', create_time = CURDATE() WHERE focus_type = '历史完成'");
        }
        var dashboard = session.getMapper(CrmDashboardMapper.class);
        eq(6, dashboard.selectMojiadiKeyMetrics(Map.of()).get("thisWeek"), "本周新增按关注标识统计，不受维护类型和创建日期影响");
        eq(6, total(dashboard.selectMojiadiManagerStats(Map.of()), "thisWeek"), "按人汇总与关键指标一致");
        var filters = new HashMap<String, Object>(Map.of("moduleType", "mojiadi", "metricKey", "mojiadi_week_new"));
        eq(6, dashboard.selectDashboardDetailRows(filters).size(), "本周新增明细与关键指标一致");
        filters.put("manager", "组员");
        eq(2, dashboard.selectDashboardDetailRows(filters).size(), "本周新增按人下钻");
        filters.remove("manager");
        filters.put("userIds", java.util.List.of(10L));
        eq(2, dashboard.selectMojiadiKeyMetrics(filters).get("thisWeek"), "本周新增指标保留权限过滤");
        eq(2, total(dashboard.selectMojiadiManagerStats(filters), "thisWeek"), "本周新增按人统计保留权限过滤");
        eq(2, dashboard.selectDashboardDetailRows(filters).size(), "本周新增明细保留权限过滤");
        var mojiadi = session.getMapper(CrmMojiadiMapper.class);
        eq(2, mojiadi.completeOwnNewRecords(10L, "组长"), "只更新本人新增记录");
        eq(0, mojiadi.completeOwnNewRecords(10L, "组长"), "重复操作");
        eq(0, mojiadi.completeOwnNewRecords(12L, "同名"), "归属不明的旧数据");
        eq(4, dashboard.selectMojiadiKeyMetrics(Map.of()).get("thisWeek"), "转为历史完成后不再计入本周新增");
        try (var sql = session.getConnection().createStatement();
             var rows = sql.executeQuery("SELECT COUNT(*) FROM crm_mojiadi WHERE focus_type = '历史完成'"))
        {
            rows.next();
            eq(3, rows.getLong(1), "历史完成总数");
        }
    }

    private static void checkSchedules()
    {
        Map<Class<?>, String> methods = Map.of(
            CrmContractAnomalyServiceImpl.class, "generateAnomaliesWeekly",
            CrmIssueServiceImpl.class, "generateAnomaliesWeekly",
            CrmInvoiceAnomalyServiceImpl.class, "generateAnomalies",
            CrmPaymentAnomalyServiceImpl.class, "generateAnomalies",
            CrmPatchAnomalyServiceImpl.class, "generateAnomalies",
            CrmCustomerServiceAnomalyServiceImpl.class, "generateAnomalies",
            CrmProjectHandoverAnomalyServiceImpl.class, "generateAnomalies");
        methods.forEach((type, method) -> {
            try
            {
                Scheduled schedule = type.getMethod(method).getAnnotation(Scheduled.class);
                var sunday = ZonedDateTime.parse("2026-11-15T08:00:00+08:00[Asia/Shanghai]");
                var expected = sunday.plusDays(1).plusHours(type == CrmCustomerServiceAnomalyServiceImpl.class ? 0 : 1);
                if (!"Asia/Shanghai".equals(schedule.zone())
                    || !expected.equals(CronExpression.parse(schedule.cron()).next(sunday)))
                    throw new AssertionError(type.getSimpleName() + " 未排程到 " + expected);
            }
            catch (NoSuchMethodException e)
            {
                throw new AssertionError(e);
            }
        });
    }

    private static void eq(int expected, Object actual, String label)
    {
        if (!(actual instanceof Number count) || count.intValue() != expected)
            throw new AssertionError(label + "，预期 " + expected + "，实际 " + actual);
    }
}
