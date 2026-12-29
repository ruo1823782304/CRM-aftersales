package com.ruoyi.agent;

import static java.nio.charset.StandardCharsets.UTF_8;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.framework.web.service.SysPermissionService;
import com.ruoyi.system.service.ISysUserService;
import com.sun.net.httpserver.HttpServer;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.multipart.MultipartFile;

/** Run with assertions enabled against an isolated crm_agent_verify_* schema. */
public final class CrmAgentCheck {
    private static final String KEY = "synthetic-test-key";

    public static void main(String[] args) throws Exception {
        if (!CrmAgentCheck.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
        String url = System.getenv("CRM_AGENT_CHECK_JDBC");
        if (url == null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:3306/crm_agent_verify_[a-z0-9]+")) {
            throw new IllegalStateException("An isolated verification database is required");
        }
        var writer = new DriverManagerDataSource(url, System.getenv("CRM_AGENT_CHECK_WRITER"), System.getenv("CRM_AGENT_CHECK_WRITE_PASSWORD"));
        var jdbc = new JdbcTemplate(writer);
        if (args.length == 1 && "sessions".equals(args[0])) {
            checkSessionAccess(writer, jdbc);
            return;
        }
        if (args.length == 1 && "check-templates".equals(args[0])) {
            checkTemplateLifecycle(writer, jdbc);
            return;
        }
        var data = new CrmAgentData();
        configure(data, "jdbcUrl", url);
        configure(data, "user", System.getenv("CRM_AGENT_CHECK_READER"));
        configure(data, "password", System.getenv("CRM_AGENT_CHECK_READ_PASSWORD"));
        var scope = data.scope(true, Set.of("*:*:*"));
        var catalog = data.catalog(scope);
        assert catalog.containsKey("crm_contract") && catalog.containsKey("crm_invoice") && !catalog.containsKey("ai_agent_model");
        var query = JSONObject.of("table", "crm_contract", "sum", "actual_amount", "count_only", true);
        var aggregates = data.query(scope, catalog, query, false).getJSONArray("rows");
        assert aggregates.getJSONObject(0).getBigDecimal("amount_sum").intValueExact() == 300;
        var differences = data.contractInvoiceDifferences(scope, catalog, JSONObject.of(
            "maintain_start_from", "2026-01-01", "maintain_start_to", "2026-12-31", "invoice_through", "2026-11-10"), false);
        assert differences.getJSONArray("rows").size() == 1;
        assert differences.getJSONArray("rows").getJSONObject(0).getBigDecimal("difference").intValueExact() == 20;
        for (String sql : new String[] {
            "UPDATE crm_contract SET id=id WHERE 1=0",
            "DELETE FROM crm_contract WHERE 1=0",
            "CREATE TABLE ai_agent_unexpected_write (id INT)"
        }) {
            try (var connection = data.connection(); var statement = connection.createStatement()) {
                connection.setReadOnly(false);
                try {
                    statement.execute(sql);
                    throw new AssertionError("Database accepted a write");
                } catch (java.sql.SQLException ex) {
                    assert ex.getErrorCode() == 1142 || ex.getErrorCode() == 1044 : ex;
                }
            }
        }
        reject(() -> data.query(scope, catalog, JSONObject.of("table", "crm_contract; DROP TABLE crm_contract"), false));

        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var modelThreads = Executors.newFixedThreadPool(3);
        server.setExecutor(modelThreads);
        var parallelRequests = new ConcurrentLinkedQueue<String>();
        var parallelStarted = new CountDownLatch(2);
        var finishParallel = new CountDownLatch(1);
        var annualPlanning = new CountDownLatch(1);
        var annualContinue = new CountDownLatch(1);
        var annualReporting = new CountDownLatch(1);
        var annualFinish = new CountDownLatch(1);
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] bytes;
            try {
                assert ("Bearer " + KEY).equals(exchange.getRequestHeaders().getFirst("Authorization"));
                var input = JSON.parseObject(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
                if ("missing-model".equals(input.getString("model"))) {
                    bytes = JSONObject.of("error", JSONObject.of("code", "model_not_found")).toJSONString().getBytes(UTF_8);
                    exchange.sendResponseHeaders(503, bytes.length);
                    exchange.getResponseBody().write(bytes);
                    return;
                }
                var messages = input.getJSONArray("messages");
                var last = messages.getJSONObject(messages.size() - 1);
                if ("deepseek-v4-pro".equals(input.getString("model"))) {
                    assert input.getIntValue("max_tokens") == 8192;
                    if ("tool".equals(last.getString("role"))) {
                        assert "tool-1".equals(last.getString("tool_call_id"));
                        assert "probe reasoning".equals(messages.getJSONObject(messages.size() - 2).getString("reasoning_content"));
                        exchange.getResponseHeaders().set("X-Request-ID", "probe-429");
                        exchange.getResponseHeaders().set("Retry-After", "3");
                        bytes = JSONObject.of("error", JSONObject.of("code", "insufficient_quota")).toJSONString().getBytes(UTF_8);
                        exchange.sendResponseHeaders(429, bytes.length);
                    } else {
                        var call = JSONObject.of("id", "tool-1", "type", "function",
                            "function", JSONObject.of("name", "probe", "arguments", "{}"));
                        var message = JSONObject.of("role", "assistant", "reasoning_content", "probe reasoning", "tool_calls", List.of(call));
                        bytes = JSONObject.of("choices", List.of(JSONObject.of("message", message, "finish_reason", "tool_calls")))
                            .toJSONString().getBytes(UTF_8);
                        exchange.sendResponseHeaders(200, bytes.length);
                    }
                    exchange.getResponseBody().write(bytes);
                    return;
                }
                JSONObject response;
                var system = messages.getJSONObject(0).getString("content");
                String userContent = last.getString("content", "");
                if (userContent.contains("测试专员26年整年新签金额")) {
                    exchange.getResponseHeaders().set("Retry-After", "3");
                    exchange.sendResponseHeaders(429, -1);
                    return;
                }
                if (system.contains("当前步骤仅提取年度")) {
                    int year = userContent.contains("核查2027") ? 2027 : 2026;
                    if (year == 2026) {
                        annualPlanning.countDown();
                        assert annualContinue.await(10, TimeUnit.SECONDS);
                    }
                    response = JSONObject.of("role", "assistant", "content", JSONObject.of("year", year,
                        "groups", List.of("sign", "invoice", "payment"), "customer", "").toJSONString());
                } else if (system.contains("依据给出的已核查汇总")) {
                    var auditSummary = JSON.parseObject(userContent);
                    assert !auditSummary.containsKey("examples");
                    if (auditSummary.getIntValue("year") == 2027) {
                        exchange.sendResponseHeaders(503, -1);
                        return;
                    }
                    assert auditSummary.getJSONArray("commonMonths").equals(List.of("2026-07"));
                    annualReporting.countDown();
                    assert annualFinish.await(10, TimeUnit.SECONDS);
                    response = JSONObject.of("role", "assistant", "content", "年度核查报告 [[E1]]");
                } else if ("none".equals(input.getString("tool_choice"))) {
                    assert system.contains(LocalDate.now(ZoneId.of("Asia/Shanghai")).toString());
                    assert userContent.contains("连续两轮查询没有取得新结果");
                    int queries = 0, duplicates = 0;
                    for (int i = 0; i < messages.size(); i++) {
                        var toolResult = messages.getJSONObject(i);
                        if (!"tool".equals(toolResult.getString("role"))) continue;
                        var result = JSON.parseObject(toolResult.getString("content"));
                        if ("完整查询结果见证据。".equals(result.getString("notice"))) duplicates++;
                        else if (result.containsKey("evidence_ref")) queries++;
                    }
                    assert queries == 19 && duplicates == 3;
                    response = JSONObject.of("role", "assistant", "content", "已取得部分核查结果 [[E1]]。");
                } else if ("核查工具额度".equals(userContent)) {
                    assert system.contains("# instructions");
                    var calls = new ArrayList<JSONObject>();
                    for (int i = 0; i < 20; i++) calls.add(probeCall("budget_" + i, i % 19));
                    response = JSONObject.of("role", "assistant", "tool_calls", calls);
                } else if (last.getString("tool_call_id", "").startsWith("budget_")) {
                    response = JSONObject.of("role", "assistant", "tool_calls",
                        List.of(probeCall("budget_repeat_" + messages.size(), 0)));
                } else if ("请从业务索引检索摸家底".equals(userContent)) {
                    assert system.contains("crm_mojiadi") && system.contains("调整后确认日期");
                    response = JSONObject.of("role", "assistant", "tool_calls",
                        List.of(JSONObject.of("id", "index_one", "type", "function", "function",
                            JSONObject.of("name", "search_crm", "arguments", "{\"query\":\"摸家底\"}"))));
                } else if ("index_one".equals(last.getString("tool_call_id"))) {
                    var matched = JSON.parseArray(userContent);
                    assert "crm_mojiadi".equals(matched.getJSONObject(0).getString("table"));
                    response = JSONObject.of("role", "assistant", "content", "摸家底信息已找到。");
                } else if ("执行自定义口径".equals(userContent)) {
                    assert system.contains("检查测试回款条件");
                    response = JSONObject.of("role", "assistant", "content", "已读取自定义核查口径。");
                } else if ("已完成新签里测试专员在2026年的签约总额".equals(userContent)) {
                    assert !input.getJSONArray("tools").toJSONString().contains("read_attachment");
                    response = JSONObject.of("role", "assistant", "tool_calls", List.of(JSONObject.of("id", "sign_total",
                        "type", "function", "function", JSONObject.of("name", "completed_sign_amount",
                        "arguments", JSONObject.of("person", "测试专员", "year", 2026).toJSONString()))));
                } else if ("sign_total".equals(last.getString("tool_call_id"))) {
                    var totals = JSON.parseObject(userContent);
                    assert totals.getBigDecimal("amount").intValueExact() == 100;
                    assert !totals.containsKey("details");
                    bytes = JSONObject.of("error", JSONObject.of("code", "insufficient_quota")).toJSONString().getBytes(UTF_8);
                    exchange.sendResponseHeaders(429, bytes.length);
                    exchange.getResponseBody().write(bytes);
                    return;
                } else if (last.getString("content", "").startsWith("并行样本 ")) {
                    parallelRequests.add(last.getString("content"));
                    parallelStarted.countDown();
                    assert finishParallel.await(12, TimeUnit.SECONDS);
                    response = JSONObject.of("role", "assistant", "content", last.getString("content"));
                } else if ("tool".equals(last.getString("role"))) {
                    var result = JSON.parseObject(last.getString("content"));
                    assert result.getJSONArray("rows").getJSONObject(0).getBigDecimal("difference").intValueExact() == 20;
                    response = JSONObject.of("role", "assistant", "content", "已核对开票金额，差额 20 元 [[E1]]。");
                } else {
                    var call = JSONObject.of("id", "call_one", "type", "function", "function", JSONObject.of(
                        "name", "compare_contract_invoices", "arguments", JSONObject.of("maintain_start_from", "2026-01-01",
                            "maintain_start_to", "2026-12-31", "invoice_through", "2026-11-10").toJSONString()));
                    response = JSONObject.of("role", "assistant", "tool_calls", java.util.List.of(call));
                }
                bytes = JSONObject.of("choices", java.util.List.of(JSONObject.of("message", response))).toJSONString().getBytes(UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (Throwable ex) {
                exchange.sendResponseHeaders(500, -1);
            } finally { exchange.close(); }
        });
        server.createContext("/v1/responses", exchange -> {
            try {
                var input = JSON.parseObject(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
                assert !input.getBooleanValue("store");
                var history = input.getJSONArray("input");
                var last = history.getJSONObject(history.size() - 1);
                JSONObject item;
                if ("function_call_output".equals(last.getString("type"))) {
                    assert "probe-response".equals(last.getString("call_id")) && "20".equals(last.getString("output"));
                    item = JSONObject.of("type", "message", "content",
                        java.util.List.of(JSONObject.of("type", "output_text", "text", "20")));
                } else {
                    assert "function".equals(input.getJSONArray("tools").getJSONObject(0).getString("type"));
                    item = JSONObject.of("type", "function_call", "call_id", "probe-response",
                        "name", "probe", "arguments", "{}");
                }
                byte[] bytes = JSONObject.of("status", "completed", "output", java.util.List.of(item)).toJSONString().getBytes(UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (Throwable ex) {
                exchange.sendResponseHeaders(500, -1);
            } finally { exchange.close(); }
        });
        server.start();
        var model = new CrmAgentModel();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        configure(model, "allowedOrigins", origin + ",https://api.openai.com");
        configure(model, "encryptionKey", java.util.Base64.getEncoder().encodeToString(new byte[32]));
        assert model.endpoint("compatible", origin + "/").equals(origin + "/v1");
        assert model.endpoint("openai-responses", "").equals("https://api.openai.com/v1");
        assert model.open(model.seal(KEY)).equals(KEY);
        reject(() -> model.endpoint("compatible", origin + "/../../actuator"));
        try {
            CrmAgentModel.request(java.net.URI.create(origin + "/v1/chat/completions"), KEY,
                JSONObject.of("model", "missing-model"));
            throw new AssertionError("Expected model_not_found");
        } catch (ServiceException ex) {
            assert ex.getMessage().contains("模型 ID") && ex.getMessage().contains("503") : ex;
        }
        var deepseek = model.exchange(new CrmAgentModel.Profile(CrmAgentModel.CHAT, origin + "/v1",
            "deepseek-v4-pro", KEY, "none"), "Probe", List.of(Map.of("role", "user", "content", "probe")),
            List.of(new CrmAgentModel.Tool("probe", "Synthetic probe", JSONObject.of("type", "object"))));
        deepseek.result(deepseek.next().calls().get(0), "20");
        try {
            deepseek.next();
            throw new AssertionError("Expected quota rejection");
        } catch (ServiceException ex) {
            assert ex.getMessage().contains("insufficient_quota") && ex.getMessage().contains("probe-429")
                && ex.getMessage().contains("3 秒") : ex;
        }
        var assets = new CrmAgentAssets();
        Path attachments = Path.of(System.getenv("CRM_AGENT_CHECK_ATTACHMENTS"));
        configure(assets, "attachmentDir", attachments.toString());
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("合成");
            sheet.createRow(0).createCell(0).setCellValue("金额");
            sheet.createRow(1).createCell(0).setCellValue(0.1);
            sheet.createRow(2).createCell(0).setCellValue(0.2);
            book.write(out);
            var sum = assets.sumWorkbookColumn("synthetic.xlsx", out.toByteArray(),
                JSONObject.of("sheet", "合成", "column", "A", "from_row", 1, "to_row", 3));
            assert sum.getBigDecimal("sum").compareTo(new java.math.BigDecimal("0.3")) == 0;
            assert sum.getIntValue("non_numeric_cells") == 1;
        }
        var user = new SysUser(1L);
        user.setStatus("0");
        user.setDelFlag("0");
        var member = new SysUser(2L);
        member.setStatus("0");
        member.setDelFlag("0");
        ISysUserService users = (ISysUserService) Proxy.newProxyInstance(ISysUserService.class.getClassLoader(),
            new Class<?>[] {ISysUserService.class}, (proxy, method, arguments) -> Long.valueOf(2).equals(arguments[0]) ? member : user);
        var service = new CrmAgentService(writer, new DataSourceTransactionManager(writer), model, data, assets, users, new SysPermissionService() {
            @Override
            public Set<String> getMenuPermission(SysUser account) {
                return account.getUserId() == 2L ? Set.of(CrmAgentService.USE) : super.getMenuPermission(account);
            }
        });
        try {
            var responseExchange = model.exchange(new CrmAgentModel.Profile(CrmAgentModel.RESPONSES, origin + "/v1",
                "synthetic", KEY, "none"), "Synthetic Responses test.", java.util.List.of(Map.of("role", "user", "content", "probe")),
                java.util.List.of(new CrmAgentModel.Tool("probe", "Synthetic probe", JSONObject.of("type", "object"))));
            var responseCall = responseExchange.next().calls().get(0);
            responseExchange.result(responseCall, "20");
            assert "20".equals(responseExchange.next().text());
            var actor = new CrmAgentService.Actor(user, Set.of("*:*:*"));
            long session = service.createSession(actor, JSONObject.of("full_scope", true));
            reject(() -> service.conversation(new CrmAgentService.Actor(new SysUser(2L), Set.of("*:*:*")), session, Long.MAX_VALUE));
            long file = service.addAttachment(actor, session, file("probe.txt", "synthetic document".getBytes(UTF_8)));
            assert new String(service.attachment(actor, session, file).bytes(), UTF_8).equals("synthetic document");
            jdbc.update("UPDATE ai_agent_attachment SET expires_at=UTC_TIMESTAMP()-INTERVAL 1 SECOND WHERE id=?", file);
            reject(() -> service.attachment(actor, session, file));

            byte[] word;
            try (var doc = new XWPFDocument(); var out = new ByteArrayOutputStream()) {
                doc.createParagraph().createRun().setText("固定标题");
                var block = doc.createParagraph();
                block.createRun().setText("{{bo");
                block.createRun().setText("dy}}");
                doc.createParagraph().createRun().setText("{{evidence}}");
                doc.write(out);
                word = out.toByteArray();
            }
            long template = service.addTemplate(actor, "测试模板", file("probe.docx", word));
            long modelId = service.saveModel(actor, JSONObject.of("name", "验证", "protocol", "compatible", "base_url", origin,
                "model_id", "synthetic", "api_key", KEY, "data_policy", "business"));
            assert jdbc.queryForObject("SELECT enabled FROM ai_agent_model WHERE id=?", Boolean.class, modelId);
            assert !jdbc.queryForObject("SELECT encrypted_key FROM ai_agent_model WHERE id=?", String.class, modelId).contains(KEY);
            assert !JSON.toJSONString(service.listModels(actor)).contains(KEY);
            service.importSkill(actor, JSONObject.of("name", "Synthetic skill", "instructions",
                "---\nname: synthetic\ndescription: >-\n  A synthetic\n  review description.\n---\n# instructions"));
            var imported = service.skills(actor).get(0);
            long skill = ((Number) imported.get("id")).longValue();
            var reader = new CrmAgentService.Actor(user, Set.of(CrmAgentService.USE));
            assert "pending".equals(imported.get("review_status"));
            assert "A synthetic review description.".equals(imported.get("description"));
            reject(() -> service.enableSkill(actor, skill, true));
            service.reviewSkill(actor, skill, "approved");
            assert service.skills(reader).isEmpty();
            service.enableSkill(actor, skill, true);
            assert service.skills(reader).size() == 1;
            service.reviewSkill(actor, skill, "rejected");
            assert service.skills(reader).isEmpty();
            reject(() -> service.enableSkill(actor, skill, true));
            long run = service.submit(actor, session, JSONObject.of("model_id", modelId, "template_id", template, "prompt", "核查合成样本"));
            for (int attempt = 0; attempt < 80; attempt++) {
                var status = jdbc.queryForObject("SELECT status FROM ai_agent_run WHERE id=?", String.class, run);
                if ("succeeded".equals(status)) break;
                if ("failed".equals(status)) throw new AssertionError(jdbc.queryForObject("SELECT error FROM ai_agent_run WHERE id=?", String.class, run));
                Thread.sleep(100);
            }
            var report = service.report(actor, session, run);
            try (var doc = new XWPFDocument(new ByteArrayInputStream(report.bytes()))) {
                String text = doc.getParagraphs().stream().map(p -> p.getText()).reduce("", (a, b) -> a + b);
                assert text.contains("固定标题") && text.contains("差额 20 元") && text.contains("crm_contract / crm_invoice");
            }
            service.reviewSkill(actor, skill, "approved");
            service.enableSkill(actor, skill, true);
            long limited = service.submit(actor, session, JSONObject.of("model_id", modelId, "prompt", "核查工具额度",
                "skill_ids", List.of(skill)));
            for (int attempt = 0; attempt < 80; attempt++) {
                var status = jdbc.queryForObject("SELECT status FROM ai_agent_run WHERE id=?", String.class, limited);
                if ("partial".equals(status)) break;
                if ("failed".equals(status)) throw new AssertionError(jdbc.queryForObject("SELECT error FROM ai_agent_run WHERE id=?", String.class, limited));
                Thread.sleep(100);
            }
            assert "partial".equals(jdbc.queryForObject("SELECT status FROM ai_agent_run WHERE id=?", String.class, limited));
            assert jdbc.queryForObject("SELECT answer FROM ai_agent_run WHERE id=?", String.class, limited).contains("[[E1]]");
            long first = service.submit(actor, session, JSONObject.of("model_id", modelId, "prompt", "并行样本 A"));
            long second = service.submit(actor, session, JSONObject.of("model_id", modelId, "prompt", "并行样本 B"));
            long otherSession = service.createSession(actor, JSONObject.of("full_scope", true));
            long third = service.submit(actor, otherSession, JSONObject.of("model_id", modelId, "prompt", "并行样本 C"));
            for (int attempt = 0; attempt < 80 && !parallelStarted.await(100, TimeUnit.MILLISECONDS); attempt++) service.dispatch();
            assert parallelStarted.getCount() == 0 : "Two runs must reach the model before either finishes";
            assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_run WHERE id IN (?,?) AND status='running'",
                Integer.class, first, second) == 2;
            assert "queued".equals(jdbc.queryForObject("SELECT status FROM ai_agent_run WHERE id=?", String.class, third));
            service.cancel(actor, session, first);
            finishParallel.countDown();
            String completedSql = "SELECT COUNT(*) FROM ai_agent_run WHERE id IN (?,?) AND status='succeeded'";
            for (int attempt = 0; attempt < 80; attempt++) {
                if (jdbc.queryForObject(completedSql, Integer.class, second, third) == 2) break;
                Thread.sleep(100);
            }
            assert jdbc.queryForObject(completedSql, Integer.class, second, third) == 2;
            assert "cancelled".equals(jdbc.queryForObject("SELECT status FROM ai_agent_run WHERE id=?", String.class, first));
            assert parallelRequests.size() == 3 && parallelRequests.containsAll(List.of("并行样本 A", "并行样本 B", "并行样本 C"));
            jdbc.update("INSERT INTO crm_completed_upload(id,uploader_id,uploader_name,batch_no,status) VALUES(1,1,'test','A','已上传')");
            jdbc.update("INSERT INTO crm_forecast_upload(id,uploader_id,uploader_name,batch_no,forecast_month) VALUES(1,1,'test','F','2026-07')");
            int row = 0;
            for (var item : List.of(
                JSONObject.of("sheet", "xinqian_standard", "客户名称", "A", "产品名称", "P", "合同编号", "C1",
                    "签署时间", "2026/07/03", "维护金额", "100.00", "全年可开票金额", "120", "客服专员", "测试专员"),
                JSONObject.of("sheet", "xinqian_standard", "客户名称", "B", "产品名称", "P", "签署时间", "2026-07-01"),
                JSONObject.of("sheet", "xinqian_standard", "客户名称", "B", "产品名称", "P", "签署时间", "2026-07-02"),
                JSONObject.of("sheet", "kaipiao", "客户名称", "A", "回款笔次", "R1", "实开票时间", "2026-07-08",
                    "ERP登记日期", "2026-06-01", "开票金额", "50"),
                JSONObject.of("sheet", "huikuan", "客户名称", "A", "合同编号", "C1", "回款笔次", "R1",
                    "实回款时间", "2026-07-11", "回款金额", "0"))) {
                jdbc.update("INSERT INTO crm_completed_data(upload_id,batch_no,sheet_type,row_index,data_json) VALUES(1,'A',?,?,?)",
                    item.remove("sheet"), ++row, item.toJSONString());
            }
            row = 0;
            for (var item : List.of(
                JSONObject.of("sheet", "xinqian", "客户名称", "A", "产品模块", "P", "合同编号", "C1",
                    "合同类型", "维护合同", "预计签署时间", "2026-07-03", "预测维护金额", "105", "预计开票金额", "120.00"),
                JSONObject.of("sheet", "xinqian", "客户名称", "B", "产品模块", "P", "合同类型", "维护合同", "预计签署时间", "2026-07-01"),
                JSONObject.of("sheet", "kaipiao_stock", "客户名称", "A", "回款笔次", "R1",
                    "预计开票时间", "2026-07-09", "应付金额", "45"),
                JSONObject.of("sheet", "huikuan_stock", "合同编号", "C1", "回款笔次", "R1",
                    "预计回款时间", "2026-07-11", "应付金额", "0.00"))) {
                jdbc.update("""
                    INSERT INTO crm_forecast_data(upload_id,batch_no,forecast_month,sheet_type,row_index,business_key,data_json)
                    VALUES(1,'F','2026-07',?,?,?,?)
                    """, item.remove("sheet"), ++row, "fixture-" + row, item.toJSONString());
            }
            long annual = service.submit(actor, session, JSONObject.of("model_id", modelId, "prompt", "核查2026全年已完成与预测，按月对账"));
            for (int attempt = 0; attempt < 80 && !annualPlanning.await(100, TimeUnit.MILLISECONDS); attempt++) service.dispatch();
            assert annualPlanning.getCount() == 0;
            assert "planning".equals(jdbc.queryForObject("SELECT stage FROM ai_agent_run WHERE id=?", String.class, annual));
            jdbc.update("""
                UPDATE ai_agent_run SET created_at=CURRENT_TIMESTAMP-INTERVAL 65 SECOND,
                    started_at=CURRENT_TIMESTAMP-INTERVAL 21 MINUTE,heartbeat_at=CURRENT_TIMESTAMP-INTERVAL 30 SECOND
                WHERE id=?
                """, annual);
            String activeLease = "SELECT COUNT(*) FROM ai_agent_run WHERE id=? AND status='running' AND heartbeat_at>CURRENT_TIMESTAMP-INTERVAL 10 SECOND";
            for (int attempt = 0; attempt < 20 && jdbc.queryForObject(activeLease, Integer.class, annual) == 0; attempt++) {
                service.dispatch();
                Thread.sleep(100);
            }
            assert jdbc.queryForObject(activeLease, Integer.class, annual) == 1;
            annualContinue.countDown();
            assert annualReporting.await(8, TimeUnit.SECONDS);
            var current = jdbc.queryForMap("SELECT stage,status,audit_data FROM ai_agent_run WHERE id=?", annual);
            assert "reporting".equals(current.get("stage")) && "running".equals(current.get("status"));
            var audit = JSON.parseObject(current.get("audit_data").toString());
            assert audit.getJSONArray("fields").size() == 12;
            assert audit.getIntValue("differences") == 3;
            var julySign = audit.getJSONArray("coverage").getJSONObject(6);
            assert julySign.getIntValue("matched") == 1 && julySign.getIntValue("ambiguous") == 1;
            assert audit.getJSONArray("examples").size() == 3;
            annualFinish.countDown();
            awaitStatus(service, jdbc, annual, "partial");
            assert jdbc.queryForObject("SELECT answer FROM ai_agent_run WHERE id=?", String.class, annual).contains("年度核查报告");
            long absent = service.submit(actor, session, JSONObject.of("model_id", modelId, "prompt", "核查2027全年已完成与预测，按月对账"));
            awaitStatus(service, jdbc, absent, "partial");
            assert jdbc.queryForObject("SELECT answer FROM ai_agent_run WHERE id=?", String.class, absent).contains("数据库核查摘要");
            var absentData = JSON.parseObject(jdbc.queryForObject("SELECT audit_data FROM ai_agent_run WHERE id=?", String.class, absent));
            assert absentData.getJSONArray("commonMonths").isEmpty();
            long weekly = service.submit(actor, session, JSONObject.of("model_id", modelId, "prompt", "上周已完成数据多少？"));
            for (int attempt = 0; attempt < 80; attempt++) {
                String status = jdbc.queryForObject("SELECT status FROM ai_agent_run WHERE id=?", String.class, weekly);
                if ("succeeded".equals(status) || "partial".equals(status)) break;
                if ("failed".equals(status)) throw new AssertionError(jdbc.queryForObject("SELECT error FROM ai_agent_run WHERE id=?", String.class, weekly));
                service.dispatch();
                Thread.sleep(100);
            }
            var weeklyRef = JSON.parseArray(jdbc.queryForObject("SELECT evidence FROM ai_agent_run WHERE id=?", String.class, weekly)).getJSONObject(0);
            assert "已完成数据填报".equals(weeklyRef.getString("source"));
            assert weeklyRef.getJSONObject("result").getIntValue("snapshot_id") == 1;
            assert weeklyRef.getJSONObject("result").getJSONObject("breakdown").size() == 3;
            long signAmount = service.submit(actor, session, JSONObject.of("model_id", modelId,
                "prompt", "从已完成表里面去看 测试专员26年整年新签金额是多少"));
            awaitStatus(service, jdbc, signAmount, "succeeded");
            var signRef = service.evidence(actor, session, signAmount, "E1").getJSONObject("result");
            assert signRef.getBigDecimal("amount").intValueExact() == 100;
            assert signRef.getLongValue("row_count") == 1;
            assert signRef.getLongValue("source_rows") == 3 && signRef.getLongValue("period_rows") == 3;
            assert signRef.getJSONArray("contract_categories").size() == 4;
            assert "C1".equals(signRef.getJSONArray("details").getJSONObject(0).getString("合同编号"));
            long signViaModel = service.submit(actor, session, JSONObject.of("model_id", modelId,
                "prompt", "已完成新签里测试专员在2026年的签约总额"));
            awaitStatus(service, jdbc, signViaModel, "partial");
            assert service.evidence(actor, session, signViaModel, "E1").getJSONObject("result")
                .getJSONArray("details").size() == 1;
            assert jdbc.queryForObject("SELECT answer FROM ai_agent_run WHERE id=?", String.class, signViaModel).contains("100 元");
            var large = JSONObject.of("evidence_ref", "E1", "rows", List.of(JSONObject.of("description", "a".repeat(41_000))));
            assert CrmAgentService.toolPreview(large).contains("E1") && large.getJSONArray("rows").size() == 1;

            jdbc.update("INSERT INTO sys_user(user_id,nick_name,del_flag) VALUES(20,'周芷若','0')");
            int year = LocalDate.now(ZoneId.of("Asia/Shanghai")).getYear();
            jdbc.update("""
                INSERT INTO crm_mojiadi(service_manager,responsible_user_id,before_confirm_date,after_confirm_date)
                VALUES ('周芷若',20,NULL,?),('周芷若',NULL,NULL,?),('周芷若',21,NULL,?),('周芷若',20,?,NULL)
                """, LocalDate.of(year, 4, 1), LocalDate.of(year, 4, 30), LocalDate.of(year, 4, 10), LocalDate.of(year, 4, 20));
            long mojiadi = service.submit(actor, session, JSONObject.of("model_id", modelId, "prompt", "周芷若在4月完成了多少条摸家底数据？"));
            awaitStatus(service, jdbc, mojiadi, "succeeded");
            var mojiadiRef = service.evidence(actor, session, mojiadi, "E1");
            assert "/mojiadi/list".equals(mojiadiRef.getString("route"));
            assert mojiadiRef.getJSONObject("result").getLongValue("row_count") == 2;
            assert mojiadiRef.getJSONObject("result").getJSONArray("rows").size() == 2;
            assert !JSON.toJSONString(service.conversation(actor, session, Long.MAX_VALUE)).contains("sample_rows");
            reject(() -> service.evidence(actor, otherSession, mojiadi, "E1"));
            var restricted = new CrmAgentData.Scope(false,
                Map.of("crm_mojiadi", new CrmAgentData.Restriction(List.of("21"), List.of("其他负责人"))), "restricted");
            assert data.countMojiadi(restricted, 20, "周芷若", LocalDate.of(year, 4, 1), LocalDate.of(year, 5, 1))
                .getLongValue("row_count") == 0;
            long indexSearch = service.submit(actor, session, JSONObject.of("model_id", modelId, "prompt", "请从业务索引检索摸家底"));
            awaitStatus(service, jdbc, indexSearch, "succeeded");
            assert "摸家底信息已找到。".equals(jdbc.queryForObject("SELECT answer FROM ai_agent_run WHERE id=?", String.class, indexSearch));
            var memberActor = new CrmAgentService.Actor(member, Set.of("*:*:*"));
            reject(() -> service.createSession(memberActor, JSONObject.of("full_scope", true)));
            reject(() -> service.listModels(memberActor));
            reject(() -> service.schedules(memberActor));
            assert service.checkTemplates(new CrmAgentService.Actor(member, Set.of(CrmAgentService.USE))).size() == 12;
            jdbc.update("UPDATE ai_agent_session SET full_scope=0,scope_key='legacy' WHERE id=?", otherSession);
            assert service.checkTemplates(actor).size() == 12;
            long checkId = jdbc.queryForObject("SELECT id FROM ai_agent_check_template WHERE rule_code='invoice_over_contract'", Long.class);
            LocalDate tradeDate = LocalDate.now(ZoneId.of("Asia/Shanghai")).minusDays(5);
            jdbc.update("INSERT INTO crm_contract(id,customer_name,contract_no,actual_amount,maintain_start,focus) VALUES(3,'Trade','TRADE-1',300000,'2027-01-01','已完成')");
            jdbc.update("""
                INSERT INTO crm_invoice(id,customer_name,contract_no,payment_round,invoice_amount,invoice_date)
                VALUES(5,'Trade','TRADE-1','R1',300000,?),(6,'Trade','TRADE-1','R2',100000,?)
                """, tradeDate, tradeDate);
            long warning = service.submit(actor, otherSession, JSONObject.of("model_id", modelId, "audit_template_id", checkId, "prompt", "核对实开金额"));
            awaitStatus(service, jdbc, warning, "succeeded");
            var alert = service.evidence(actor, otherSession, warning, "E1").getJSONObject("result");
            var sample = alert.getJSONArray("samples").getJSONObject(0);
            assert alert.getLongValue("alert_count") == 1 && sample.getLongValue("记录 ID") == 3;
            assert sample.getBigDecimal("台账金额（元）").intValueExact() == 400000;
            assert sample.getBigDecimal("对照金额（元）").intValueExact() == 300000;
            assert jdbc.queryForObject("SELECT answer FROM ai_agent_run WHERE id=?", String.class, warning).contains("差额 100000 元");
            jdbc.update("""
                INSERT INTO crm_payment(customer_name,contract_no,payment_round,contract_amount,paid_amount,payment_date)
                VALUES('Trade','TRADE-1','R1',300000,100000,?),('Trade','TRADE-1','R2',300000,200000,?)
                """, tradeDate.minusYears(1), tradeDate);
            var beforeFinalPayment = CrmAgentTradeAudit.run(data, scope, "payment_over_contract", tradeDate.minusDays(1), false);
            assert beforeFinalPayment.getLongValue("outstanding_count") == 1;
            assert beforeFinalPayment.getJSONArray("samples").getJSONObject(0).getBigDecimal("台账金额（元）").intValueExact() == 100000;
            var finalPayment = CrmAgentTradeAudit.run(data, scope, "payment_over_contract", tradeDate, false);
            assert finalPayment.getLongValue("settled_count") == 1 && finalPayment.getLongValue("alert_count") == 0;
            jdbc.update("""
                INSERT INTO crm_business_lead(lead_number,customer_name,current_stage,stake_date,lead_status)
                VALUES('L42','Trade','投果-中标',?,'中标')
                """, tradeDate);
            assert CrmAgentTradeAudit.run(data, scope, "won_without_contract", tradeDate.plusDays(42), false).getLongValue("alert_count") == 0;
            assert CrmAgentTradeAudit.run(data, scope, "won_without_contract", tradeDate.plusDays(43), false).getLongValue("alert_count") == 1;
            jdbc.update("""
                INSERT INTO crm_bid_info(lead_number,customer_name,bid_time_type,bid_date)
                VALUES('L42','Trade','本周中标',?)
                """, tradeDate.plusDays(1));
            assert CrmAgentTradeAudit.run(data, scope, "bid_date_consistency", tradeDate.plusDays(43), false).getLongValue("alert_count") == 1;
            assert CrmAgentTradeAudit.run(data, scope, "won_without_contract", tradeDate.plusDays(43), false).getLongValue("alert_count") == 0;
            for (String rule : jdbc.queryForList("SELECT rule_code FROM ai_agent_check_template WHERE rule_code IS NOT NULL", String.class)) {
                assert CrmAgentTradeAudit.run(data, scope, rule, tradeDate.plusDays(5), false).containsKey("alert_count");
            }
            long custom = service.createCheckTemplate(actor, JSONObject.of("name", "回款自定义模板", "instructions", "检查测试回款条件"));
            assert service.checkTemplates(actor).size() == 13;
            reject(() -> service.submit(memberActor, otherSession, JSONObject.of("model_id", modelId, "audit_template_id", custom, "prompt", "核查")));
            long customRun = service.submit(actor, otherSession, JSONObject.of("model_id", modelId, "audit_template_id", custom, "prompt", "执行自定义口径"));
            awaitStatus(service, jdbc, customRun, "succeeded");
            assert jdbc.queryForObject("SELECT answer FROM ai_agent_run WHERE id=?", String.class, customRun).contains("已读取自定义核查口径");
            try (var stored = Files.list(attachments)) {
                assert stored.findAny().isEmpty();
            }
            long schedule = service.saveSchedule(actor, JSONObject.of("model_id", modelId, "template_id", template,
                "name", "合成周报", "prompt", "核查合成样本", "full_scope", true, "enabled", true, "day_of_week", 1, "run_at", "09:00"));
            jdbc.update("UPDATE ai_agent_schedule SET created_at=CURRENT_TIMESTAMP-INTERVAL 8 DAY WHERE id=?", schedule);
            for (int attempt = 0; attempt < 60; attempt++) {
                service.dispatch();
                if (jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_run WHERE schedule_id=? AND status='succeeded'", Integer.class, schedule) == 1) break;
                Thread.sleep(100);
            }
            service.dispatch();
            Thread.sleep(400);
            assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_run WHERE schedule_id=? AND status='succeeded'", Integer.class, schedule) == 1;
            reject(() -> service.deleteModel(actor, modelId));
            checkSessionLifecycle(service, jdbc, actor, memberActor, attachments, schedule);
            service.dispatch();
            Thread.sleep(400);
            assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_run WHERE schedule_id=?", Integer.class, schedule) == 0;
            service.enableSchedule(actor, schedule, false);
            service.deleteModel(actor, modelId);
            assert service.listModels(actor).isEmpty();
            assert jdbc.queryForObject("SELECT encrypted_key FROM ai_agent_model WHERE id=?", String.class, modelId).isEmpty();
            assert service.report(actor, session, run).bytes().length > 0;
            reject(() -> service.enableSchedule(actor, schedule, true));
            System.out.println("Agent synthetic check passed: readonly grants, tool progress, concurrency, annual audit stages and fallback, DOCX, schedule and settings.");
        } finally {
            finishParallel.countDown();
            annualContinue.countDown();
            annualFinish.countDown();
            service.stop();
            server.stop(0);
            modelThreads.shutdownNow();
        }
    }

    private static void checkTemplateLifecycle(DriverManagerDataSource writer, JdbcTemplate jdbc) {
        var service = new CrmAgentService(writer, new DataSourceTransactionManager(writer),
            null, new CrmAgentData(), null, null, null);
        service.stop(); // Keep submitted runs queued so template snapshots can be inspected.
        var admin = new CrmAgentService.Actor(new SysUser(1L), Set.of("*:*:*"));
        var owner = new CrmAgentService.Actor(new SysUser(2L), Set.of(CrmAgentService.USE));
        var other = new CrmAgentService.Actor(new SysUser(3L), Set.of(CrmAgentService.USE));
        var preset = jdbc.queryForMap("SELECT id,name,instructions FROM ai_agent_check_template WHERE rule_code='invoice_over_contract'");
        long presetId = ((Number) preset.get("id")).longValue();
        long session = service.createSession(owner, new JSONObject());
        jdbc.update("""
            INSERT INTO ai_agent_model(id,name,protocol,base_url,model_id,encrypted_key,data_policy,enabled)
            VALUES(1,'Test','openai','http://localhost','test','','business',1)
            """);
        var initial = JSONObject.of("name", "测试模板", "instructions", "初始核查口径");
        var updated = JSONObject.of("name", "测试模板改名", "instructions", "修改后的说明");
        long customId = service.createCheckTemplate(owner, initial);
        assert service.checkTemplates(owner).stream().anyMatch(item -> item.get("id").equals(customId));
        assert service.checkTemplates(other).stream().noneMatch(item -> item.get("id").equals(customId));
        reject(() -> service.updateCheckTemplate(other, customId, updated));
        reject(() -> service.deleteCheckTemplate(admin, customId));
        reject(() -> service.updateCheckTemplate(owner, presetId, updated));
        reject(() -> service.deleteCheckTemplate(owner, presetId));
        service.updateCheckTemplate(owner, customId, updated);
        service.updateCheckTemplate(admin, presetId, updated);
        assert service.checkTemplates(other).stream().anyMatch(item -> item.get("id").equals(presetId)
            && updated.getString("name").equals(item.get("name")) && updated.getString("instructions").equals(item.get("instructions")));
        for (long templateId : new long[] {customId, presetId}) {
            var request = JSONObject.of("model_id", 1, "audit_template_id", templateId, "prompt", "核查");
            long runId = service.submit(owner, session, request);
            service.deleteCheckTemplate(templateId == presetId ? admin : owner, templateId);
            assert service.checkTemplates(owner).stream().noneMatch(item -> item.get("id").equals(templateId));
            reject(() -> service.submit(owner, session, request));
            var snapshot = JSON.parseObject(jdbc.queryForObject(
                "SELECT audit_template_snapshot FROM ai_agent_run WHERE id=? AND status='queued'", String.class, runId));
            assert updated.getString("name").equals(snapshot.getString("name"));
            assert (templateId == presetId ? preset.get("instructions") : updated.getString("instructions"))
                .equals(snapshot.getString("instructions"));
        }
        System.out.println("PASS: check template ownership, editing, deletion and queued snapshots");
    }

    private static void checkSessionAccess(DriverManagerDataSource writer, JdbcTemplate jdbc) {
        var service = new CrmAgentService(writer, new DataSourceTransactionManager(writer),
            null, new CrmAgentData(), null, null, null);
        var admin = new CrmAgentService.Actor(new SysUser(1L), Set.of("*:*:*"));
        var first = new CrmAgentService.Actor(new SysUser(2L), Set.of(CrmAgentService.USE));
        var second = new CrmAgentService.Actor(new SysUser(3L), Set.of(CrmAgentService.USE));
        var ungranted = new CrmAgentService.Actor(new SysUser(4L), Set.of());
        long firstSession = service.createSession(first, JSONObject.of("title", "First user"));
        long secondSession = service.createSession(second, JSONObject.of("title", "Second user"));
        jdbc.update("""
            INSERT INTO ai_agent_run(session_id,model_id,status,prompt,data_policy,answer)
            VALUES(?,1,'succeeded','Private question','none','Private answer')
            """, secondSession);

        assert service.sessions(first, Long.MAX_VALUE, false).stream().map(item -> item.get("id")).toList()
            .equals(List.of(firstSession));
        assert service.sessions(second, Long.MAX_VALUE, false).stream().map(item -> item.get("id")).toList()
            .equals(List.of(secondSession));
        assert service.sessions(admin, Long.MAX_VALUE, false).size() == 2;
        assert JSON.toJSONString(service.conversation(admin, secondSession, Long.MAX_VALUE)).contains("Private answer");
        reject(() -> service.sessions(ungranted, Long.MAX_VALUE, false));
        reject(() -> service.conversation(first, secondSession, Long.MAX_VALUE));
        reject(() -> service.evidence(first, secondSession, 1, "E1"));
        reject(() -> service.submit(admin, secondSession, new JSONObject()));
        reject(() -> service.archiveSession(admin, secondSession));
        reject(() -> service.deleteSession(admin, secondSession));
        reject(() -> service.schedules(first));

        service.archiveSession(second, secondSession);
        assert service.sessions(first, Long.MAX_VALUE, true).isEmpty();
        assert service.sessions(admin, Long.MAX_VALUE, true).get(0).get("id").equals(secondSession);
        System.out.println("PASS: account-isolated sessions and admin read-only history");
    }

    static void checkSessionLifecycle(CrmAgentService service, JdbcTemplate jdbc, CrmAgentService.Actor actor,
        CrmAgentService.Actor other, Path attachments, long schedule) {
        long session = jdbc.queryForObject("SELECT session_id FROM ai_agent_run WHERE schedule_id=?", Long.class, schedule);
        long file = service.addAttachment(actor, session, file("archive-probe.txt", "synthetic document".getBytes(UTF_8)));
        Path stored = attachments.resolve(jdbc.queryForObject("SELECT storage_key FROM ai_agent_attachment WHERE id=?", String.class, file));
        assert Files.isRegularFile(stored);
        assert service.sessions(actor, Long.MAX_VALUE, false).stream().anyMatch(item -> item.get("id").equals(session));
        reject(() -> service.archiveSession(other, session));
        reject(() -> service.deleteSession(other, session));
        service.archiveSession(actor, session);
        assert service.sessions(actor, Long.MAX_VALUE, false).stream().noneMatch(item -> item.get("id").equals(session));
        assert service.sessions(actor, Long.MAX_VALUE, true).stream().anyMatch(item -> item.get("id").equals(session));
        reject(() -> service.sessions(other, Long.MAX_VALUE, true));
        assert service.attachment(actor, session, file).bytes().length > 0;

        jdbc.update("UPDATE ai_agent_run SET status='running',heartbeat_at=CURRENT_TIMESTAMP WHERE schedule_id=?", schedule);
        reject(() -> service.deleteSession(actor, session));
        jdbc.update("UPDATE ai_agent_run SET status='succeeded' WHERE schedule_id=?", schedule);
        boolean purged = service.deleteSession(actor, session);
        assert purged && !Files.exists(stored);
        reject(() -> service.conversation(actor, session, Long.MAX_VALUE));
        assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_run WHERE session_id=?", Integer.class, session) == 0;
        assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_attachment WHERE id=?", Integer.class, file) == 0;
        assert jdbc.queryForObject("SELECT COUNT(*) FROM ai_agent_deleted_schedule_cycle WHERE schedule_id=?", Integer.class, schedule) == 1;
    }

    private static JSONObject probeCall(String id, int value) {
        return JSONObject.of("id", id, "type", "function", "function", JSONObject.of("name", "query_crm", "arguments",
            JSONObject.of("table", "crm_contract", "count_only", true,
                "filters", List.of(JSONObject.of("column", "id", "op", "eq", "value", value))).toJSONString()));
    }

    private static void awaitStatus(CrmAgentService service, JdbcTemplate jdbc, long id, String expected) throws InterruptedException {
        for (int attempt = 0; attempt < 80; attempt++) {
            var status = jdbc.queryForObject("SELECT status FROM ai_agent_run WHERE id=?", String.class, id);
            if (expected.equals(status)) return;
            if ("failed".equals(status)) throw new AssertionError(jdbc.queryForObject("SELECT error FROM ai_agent_run WHERE id=?", String.class, id));
            service.dispatch();
            Thread.sleep(100);
        }
        throw new AssertionError("Expected task status " + expected);
    }

    private static MultipartFile file(String name, byte[] bytes) {
        return (MultipartFile) Proxy.newProxyInstance(MultipartFile.class.getClassLoader(), new Class<?>[] {MultipartFile.class},
            (proxy, method, arguments) -> switch (method.getName()) {
                case "getOriginalFilename", "getName" -> name;
                case "getSize" -> (long) bytes.length;
                case "isEmpty" -> bytes.length == 0;
                case "getBytes" -> bytes;
                default -> throw new UnsupportedOperationException(method.getName());
            });
    }

    private static void configure(Object target, String field, String value) throws ReflectiveOperationException {
        var property = target.getClass().getDeclaredField(field);
        property.setAccessible(true);
        property.set(target, value);
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected the operation to be rejected");
        } catch (ServiceException expected) {
            // Expected authorization or validation result.
        }
    }
}

