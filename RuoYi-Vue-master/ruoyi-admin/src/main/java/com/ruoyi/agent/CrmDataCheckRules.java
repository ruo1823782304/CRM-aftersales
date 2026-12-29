package com.ruoyi.agent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.utils.CrmForecastOverviewUtils;
import com.ruoyi.system.utils.CrmCompletedTemplateConfig;

/** 固定规则目录与只读判定。业务说明、页面和导出共用本目录；新增规则在此登记并补定向检查。 */
final class CrmDataCheckRules {
    static final String VERSION = "2026-12-22.4";
    static final int LIMIT = 20_000;
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    record Table(String code, String name, String table, String sheet, String module, Class<?> bean) {}
    record Rule(String id, String name, String source, String target, String family, String matching,
                String fields, String reason, List<String> dependencies) {
        String description() {
            String scope = switch (family) {
                case "forecast" -> "已完成表按实际发生月份、月度预测按填报月份，检查所选期间的数据。只登记在一边的业务单独提醒；预测日期还没到，不算逾期。";
                case "ledger" -> source.equals("contract") ? "只检查新签信息中标为已完成的记录。" : "检查所选期间的已完成记录。";
                case "signed" -> "只检查标为已签署合同的记录，并查找当前和各历史年度最近一次上传的已完成-新签记录。同一合同可以有多个产品。";
                case "bid" -> "从线索跟进发起时，只检查已中标线索。历史中标找不到线索时，提醒核实历史资料是否齐全。客户全称和简称只按客户管理中唯一对应的名称识别。";
                case "deadline" -> "只检查已中标且没有败标、放弃的业务。签署日期引用中标信息或已完成-新签，不要求线索填写实际签署日期；日期不能确认时暂不判断签约是否超期。";
                case "overdue" -> "只检查需要开票或回款，且已过应完成日期或标为已完成的记录。应完成日期当天不算逾期。";
                case "origin" -> "只检查有实际日期、日期不晚于核查截至日、实际金额不为0的开票或回款记录。";
                case "totals", "totals_invoice", "totals_payment" -> "按客户和合同编号，把核查截至日及以前各年的实际金额相加，负数也计入。合同总额不清楚，或有金额没日期时，先请人工确认。";
                case "signed_amount" -> "只检查已中标且已签署合同的线索。线索产出从万元换算成元，再与同一合同的商务、工单售卖金额合计比较。";
                case "outcome" -> "检查已败标或已放弃的线索，是否还登记了中标或签约信息。";
                case "service" -> "只检查已确认年度计划中，已激活、已下发或已完成的服务任务。未确认的计划不参加检查。";
                case "issue" -> "检查解决时间、关闭时间是否早于问题提出时间。没有填写的处理时间不参加比较。";
                default -> "";
            };
            return "检查“" + CrmDataCheckRules.name(source) + "”" + (target.isEmpty() ? "中的记录。" : "和“" + targetName(this) + "”是否一致。")
                + scope + "按" + matching.replace("＋", "、") + "查找或检查。核对" + fields + "。" + reason
                + "只检查你有权查看的数据，不会自动修改数据。";
        }
    }
    static final List<Table> TABLES = List.of(
        new Table("completed_standard", "已完成-新签（标准维护）", "crm_completed_data", "xinqian_standard", "", null),
        new Table("completed_product", "已完成-新签（制度包）", "crm_completed_data", "xinqian_product", "", null),
        new Table("completed_work_order", "已完成-新签（工单）", "crm_completed_data", "xinqian_work_order", "", null),
        new Table("completed_commerce", "已完成-新签（商务）", "crm_completed_data", "xinqian_commerce", "", null),
        new Table("completed_invoice", "已完成-开票", "crm_completed_data", "kaipiao", "", null),
        new Table("completed_payment", "已完成-回款", "crm_completed_data", "huikuan", "", null),
        new Table("forecast_sign", "月度预测-新签", "crm_forecast_data", "xinqian", "", null),
        new Table("forecast_invoice", "月度预测-存量开票", "crm_forecast_data", "kaipiao_stock", "", null),
        new Table("forecast_payment", "月度预测-存量回款", "crm_forecast_data", "huikuan_stock", "", null),
        new Table("sign_forecast", "年度新签预测", "crm_sign_forecast", "", "", null),
        new Table("contract", "新签信息", "crm_contract", "", "contract", CrmContract.class),
        new Table("invoice", "开票信息", "crm_invoice", "", "invoice", CrmInvoice.class),
        new Table("payment", "回款信息", "crm_payment", "", "payment", CrmPayment.class),
        new Table("lead", "线索跟进", "crm_business_lead", "", "business_lead", CrmBusinessLead.class),
        new Table("bid", "中标信息", "crm_bid_info", "", "bid_info", CrmBidInfo.class),
        new Table("issue", "售后问题", "crm_issue", "", "issue", CrmIssue.class),
        new Table("patch", "补丁信息", "crm_patch", "", "patch", CrmPatch.class),
        new Table("service", "客户服务情况", "crm_customer_service_done", "", "customer_service", CrmCustomerServiceDone.class),
        new Table("handover", "结项转售后", "crm_project_handover", "", "handover", CrmProjectHandover.class),
        new Table("mojiadi", "摸家底", "crm_mojiadi", "", "mojiadi", CrmMojiadi.class),
        new Table("promotion", "制度升级推广", "crm_business_promotion", "", "business_promotion", CrmBusinessPromotion.class),
        new Table("market_research", "市场调研推广", "crm_market_research_record", "", "", null));
    static final List<String> SIGNS = List.of("completed_standard", "completed_product", "completed_work_order", "completed_commerce");
    static final List<Rule> RULES = rules();

    static Table table(String code) {
        return TABLES.stream().filter(t -> t.code().equals(code)).findFirst()
            .orElseThrow(() -> new ServiceException("未知业务表"));
    }
    static String name(String code) { return code.isEmpty() ? "本表规则" : table(code).name(); }
    static String targetName(Rule rule) {
        if (rule.family().equals("origin")) return "新签信息／已完成-新签";
        if (rule.source().equals("contract") && rule.family().equals("ledger") || rule.source().equals("forecast_sign") && rule.family().equals("forecast") || rule.family().equals("signed")) return "已完成-新签（标准维护、制度包、工单、商务）";
        if (rule.source().equals("lead") && rule.family().equals("signed_amount")) return "已完成-新签（商务、工单）";
        return name(rule.target());
    }
    private static List<Rule> rules() {
        List<Rule> result = new ArrayList<>();
        for (String completed : SIGNS) {
            add(result, completed, "contract", "ledger", name(completed) + "与新签信息核对",
                completed.equals("completed_standard") ? "客户名称＋产品（编码和名称）＋维护开始日期" : "客户名称＋产品模块＋合同编号",
                completed.equals("completed_standard") ? "维护金额与预计/实际签署金额、合同编号、完成状态" : "售卖金额与预计/实际签署金额、签署日期",
                completed.equals("completed_standard")
                    ? "查找新签信息时不限制完成状态，不用合同编号查找，因为合同编号本身也需要核对。找到的记录还没标为已完成，提示“待对齐”；已标为完成，核对金额和合同编号。不比较新签信息中的预计签署时间。没找到对应记录，但同一客户、同一产品的维护开始日期只差1—7天，提示可能是同一笔业务。找到多条记录或缺少必要信息时，请人工确认"
                    : "只与新签信息中标为已完成的记录核对。同一客户、产品、合同的已完成金额先相加；签署日期有多个不同值，或新签信息找到多条记录时，请人工确认。金额或日期不同，列为“字段差异”；没有填写或填写无效，列为“待核实”", List.of(completed, "contract"));
            add(result, completed, "forecast_sign", "forecast", name(completed) + "与月度预测-新签比较", "月份＋合同类别＋客户＋产品", "合同编号、签署日期、维护或售卖金额、全年可开票金额", "检查当月预测与已完成结果有何不同。差异列为“预测偏差”，需要确认是否临时新增业务或计划发生调整", List.of(completed, "forecast_sign"));
        }
        add(result, "contract", "completed_standard", "ledger", "新签信息与已完成-新签核对", "标准维护使用客户、产品、维护开始日期；制度包、工单、商务使用客户、产品、合同编号", "标准维护金额、合同编号；其他三类的金额、签署日期",
            "新签信息已标为完成，就检查已完成-新签的四张表中有没有对应记录，以及金额等是否一致。未完成的任务不要求在已完成表中登记。标准维护没有找到对应记录，但同一客户、同一产品的维护开始日期只差1—7天，提示可能是同一笔业务。找到多个类别、多条记录或缺少完成记录时，请人工确认", concat(SIGNS, "contract"));
        add(result, "contract", "", "maintenance_cycle", "维护任务日期接近核查", "同客户＋同产品的不同维护开始日期", "两条任务的维护开始日期、合同编号和状态",
            "新签信息中，同一客户、同一产品的两条任务，维护开始日期只差1—7天，提醒可能是重复登记或日期填错。请核对合同编号、维护起止日期和状态。相隔半年、一年等较长时间，不因此判为重复", List.of("contract"));
        add(result, "forecast_sign", "completed_standard", "forecast", "月度预测-新签与已完成-新签比较", "月份＋合同类别＋客户＋产品", "合同编号、签署日期、维护或售卖金额、全年可开票金额", "到已完成-新签的标准维护、制度包、工单、商务四张表查找当月结果，核对预测是否实现、金额和日期是否有变化", concat(SIGNS, "forecast_sign"));
        for (String metric : List.of("invoice", "payment")) {
            String c = "completed_" + metric, f = "forecast_" + metric;
            both(result, c, metric, "ledger", name(c) + "与" + name(metric) + "核对", "客户＋合同编号＋完整回款笔次", "实际金额、实际日期", "同一笔开票或回款，在两张表中登记的实际金额和日期应该相同。没有对应记录，提醒核实是否漏登记或漏填报", List.of(c, metric));
            both(result, c, f, "forecast", name(c) + "与" + name(f) + "比较", metric.equals("invoice") ? "月份＋客户＋回款笔次" : "月份＋合同编号＋回款笔次",
                "实际日期与预计日期、实际金额与预测金额", metric.equals("invoice") ? "检查存量开票预测与已完成-开票是否一致。只把ERP登记月份与实际开票月份不同的记录算作存量开票；日期不清楚时请人工确认" : "检查月度回款预测与已完成-回款的金额、日期是否一致。不同值列为“预测偏差”", List.of(c, f));
            add(result, metric, "contract", "origin", name(metric) + "对应合同检查", "客户＋合同编号", "客户、合同编号、合同签署记录", "已经开票或收到回款，应能在标为已完成的新签信息或已完成-新签中找到对应合同。找不到时，请核实合同编号、查看权限和历史资料是否齐全", concat(SIGNS, metric, "contract"));
            add(result, metric, "", "overdue", name(metric) + "是否超期、完成信息是否齐全", "需要" + (metric.equals("invoice") ? "开票" : "回款") + "的笔次", "当前应完成日期、实际日期、应付金额、实际金额、关注标识",
                "已经过了应完成日期，或记录标为已完成，就核对实际日期和金额。日期未填、晚于核查截至日，或金额未填、为0、不足应付金额，分别提醒核实", List.of(metric));
            add(result, metric, "contract", "totals", "合同累计" + (metric.equals("invoice") ? "开票是否超额" : "回款是否收齐"), "客户、合同编号，累计核查截至日及以前各年的金额", "合同总额、累计实开/实回、余额",
                "合同总额只计算一次。先用开票信息、回款信息中填写一致的合同总额；没有填写时，使用唯一一条已完成的新签信息中的金额。总额有多个不同值或仍无法确定时，请人工确认。累计金额超过合同总额就提醒；回款不足时显示还差多少，回款等于合同总额时显示已终结", List.of(metric, "invoice", "payment", "contract"));
            add(result, "contract", metric, "totals_" + metric, "新签合同与" + (metric.equals("invoice") ? "累计开票" : "累计回款"), "新签信息中标为已完成的客户、合同编号，累计核查截至日及以前各年的金额", "合同总额、累计实开/实回、余额",
                "从新签信息中标为已完成的合同出发，查看累计开票或回款是否超过合同总额。没有开票或回款记录的合同，不因此判错；回款不足时显示余额，收齐时显示已终结", List.of("contract", "invoice", "payment"));
        }
        both(result, "lead", "bid", "bid", "线索跟进与中标信息核对", "线索编号", "客户、线索名称、责任人、中标日期、产出与中标金额、签署状态、合同编号", "同一线索在两张表中的信息应该一致。只有线索处于投果-中标节点时，才把打桩日期与中标日期比较。线索产出填写的是万元，先乘10000换算成元，再与中标金额比较", List.of("lead", "bid"));
        add(result, "lead", "completed_standard", "signed", "已签署线索的合同检查", "合同编号＋客户名称", "合同编号、客户名称、是否有对应的已完成-新签记录", "线索标为已签署合同后，按填写的合同编号和客户名称查找已完成-新签。不要求隐藏的合同关联字段，也不把推广产品分类当成合同产品。线索没有实际合同签署日期，不比较日期", concat(SIGNS, "lead"));
        add(result, "bid", "completed_standard", "signed", "中标信息与已完成-新签的合同签署日期核对", "合同编号＋客户名称", "中标信息的合同签署日期、已完成-新签的签署时间", "按合同编号和客户名称找到已完成记录后，比较双方实际签署日期。多个产品的日期相同时可以一起核对；已完成记录的日期不同、无效或未填写时，请先确认原始合同日期。日期不参与查找，避免日期填错时反而找不到合同", concat(SIGNS, "bid"));
        add(result, "lead", "bid", "outcome", "败标或放弃后仍有中标、签约信息", "线索编号", "当前节点、线索状态、中标记录、合同签署状态", "线索已经败标或放弃，但还登记了中标、已签署合同或合同编号，提醒确认哪项信息需要修改", List.of("lead", "bid"));
        for (String source : List.of("lead", "bid"))
            add(result, source, source.equals("lead") ? "bid" : "lead", "deadline", "中标后超过42天是否已签约", "线索编号，并确认中标日期一致", "中标日期、是否已签署合同、中标信息或已完成-新签中的签署日期", "从中标日期开始算，超过42天仍没有签约记录就提醒催办，第42天不算超期。超过42天后才签约，也会说明实际签约日期", concat(SIGNS, "lead", "bid"));
        add(result, "lead", "completed_commerce", "signed_amount", "已签署线索与已完成-新签（商务、工单）金额核对", "合同编号＋客户名称", "线索产出合计、商务和工单售卖金额合计", "同一客户、同一合同的线索产出先相加并从万元换算成元，再与已完成-新签（商务）和已完成-新签（工单）的售卖金额合计比较。只登记在一边时，提醒核实是否漏填或历史资料不全", List.of("lead", "completed_commerce", "completed_work_order"));
        for (String source : List.of("completed_commerce", "completed_work_order"))
            add(result, source, "lead", "signed_amount", name(source) + "与已签署线索金额核对", "合同编号＋客户名称", "商务和工单售卖金额合计、线索产出合计", "同一客户、同一合同的已完成-新签（商务）和已完成-新签（工单）金额一起相加，再与已签署线索产出比较。找不到线索时，提醒核实合同编号、查看权限和历史资料是否齐全", List.of("lead", "completed_commerce", "completed_work_order"));
        add(result, "service", "", "service", "客户服务是否超期、完成时间是否填写", "已确认计划中已激活、已下发或已完成的任务", "截止日期、关注标识、完成时间", "超过截止日期还没完成就提醒催办。已标为完成，但完成时间没有填写或晚于核查截至日，提醒核实", List.of("service"));
        add(result, "issue", "", "issue", "售后问题的处理时间是否填反", "问题编号", "提出时间、解决时间、关闭时间", "解决或关闭问题应该发生在提出问题之后。如果解决时间或关闭时间早于提出时间，提醒核实是否填错日期", List.of("issue"));
        return List.copyOf(result);
    }
    private static List<String> concat(List<String> first, String... rest) { var list = new ArrayList<>(first); list.addAll(List.of(rest)); return list; }
    private static void add(List<Rule> rules, String s, String t, String family, String title, String key, String fields, String why, List<String> deps) {
        rules.add(new Rule(s + "." + family + (t.isEmpty() ? "" : "." + t), title, s, t, family, key, fields, why, deps));
    }
    private static void both(List<Rule> rules, String a, String b, String f, String n, String k, String fields, String why, List<String> deps) {
        add(rules, a, b, f, n, k, fields, why, deps); add(rules, b, a, f, n, k, fields, why, deps);
    }

    static final class Check {
        final Rule rule;
        long checked;
        final List<JSONObject> findings = new ArrayList<>();
        Check(Rule rule) { this.rule = rule; }
        void finding(String kind, JSONObject a, JSONObject b, String field, Object left, Object right, String reason) {
            if (findings.size() >= LIMIT) throw new ServiceException("单规则结果超过20000项，请按月份缩小范围；未将截断结果视为全量");
            String source = a == null ? name(rule.source()) : a.getString("source", name(rule.source()));
            String target = b == null ? targetName(rule) : b.getString("source", targetName(rule));
            String aid = a == null ? "" : a.getString("id", ""), bid = b == null ? "" : b.getString("id", "");
            String key = a == null ? "" : first(a, "businessKey", "contract", "lead_number", "issue_no", "customer", "customer_name", "id");
            var sides = new ArrayList<>(List.of(source + ":" + aid + ":" + text(left), target + ":" + bid + ":" + text(right)));
            Collections.sort(sides);
            String fingerprint = CrmAgentData.sha256(JSON.toJSONString(List.of(sides, field, kind)));
            BigDecimal x = amount(left), y = amount(right);
            String suggestion = switch (kind) {
                case "待对齐" -> "确认是同一笔业务后，到已完成填报使用“对齐未完成”，更新新签信息中的金额、合同编号和完成状态，再重新校验";
                case "疑似同一业务" -> "核对两条记录的合同编号、维护起止日期和完成状态，确认是两笔业务还是日期填错；修改后重新校验";
                case "正常状态" -> "本项无需修改；后续业务完成或数据变化后，可重新校验";
                case "预测偏差" -> "查看“" + source + "”和“" + target + "”，确认“" + field + "”的变化是否来自计划调整或临时新增业务；填错时修改对应表，再重新校验";
                default -> "查看“" + source + "”" + (rule.target().isEmpty() ? "" : "和“" + target + "”")
                    + "，结合原始合同、发票或业务记录核对“" + field + "”，补齐漏填内容或修改填错的值，再重新校验";
            };
            findings.add(JSONObject.of("fingerprint", fingerprint, "ruleId", rule.id(), "rule", rule.name(), "kind", kind,
                "source", source, "target", target, "sourceId", aid, "targetId", bid, "businessKey", key,
                "customer", a == null ? "" : first(a, "customer", "customer_name", "customerName", "institution_name"),
                "field", field, "leftField", field, "rightField", b == null ? "" : field, "ruleDescription", rule.description(),
                "left", text(left), "right", text(right), "difference", x == null || y == null ? "" : y.subtract(x).toPlainString(),
                "reason", reason, "basis", rule.reason(), "suggestion", suggestion));
        }
        JSONObject result() { return JSONObject.of("ruleId", rule.id(), "name", rule.name(), "checked", checked,
            "status", checked == 0 ? "empty" : "completed", "findings", findings); }
    }

    /** 每个业务表任务的一致性快照；没有任何写业务表的入口。 */
    static final class Snapshot {
        final Map<String, List<JSONObject>> rows;
        final int year, month;
        final LocalDate asOf;
        final boolean historical;
        private final Map<List<String>, List<JSONObject>> signedIndex;
        Function<String, List<String>> customerNames = value -> List.of(value);
        Snapshot(Map<String, List<JSONObject>> rows, int year, int month, LocalDate asOf) {
            this(rows, year, month, asOf, rows.values().stream().flatMap(Collection::stream).anyMatch(r -> ("历史导入-" + year).equals(r.getString("batchStatus"))));
        }
        Snapshot(Map<String, List<JSONObject>> rows, int year, int month, LocalDate asOf, boolean historical) {
            this.rows = rows; this.year = year; this.month = month; this.asOf = asOf;
            this.historical = historical;
            signedIndex = index(signs(), "contract", "customer");
        }
        List<JSONObject> raw(String code) { return rows.getOrDefault(code, List.of()); }
        List<JSONObject> signs() { return SIGNS.stream().flatMap(code -> raw(code).stream().map(r -> completed(code, r))).toList(); }
        List<JSONObject> normalized(String code, boolean period) {
            List<JSONObject> result = new ArrayList<>();
            for (JSONObject row : raw(code)) {
                JSONObject n = code.startsWith("completed_") ? completed(code, row) : code.startsWith("forecast_") ? forecast(code, row) : ledger(code, row);
                boolean matchesPeriod = code.startsWith("forecast_")
                    ? text(row.get("forecast_month")).startsWith(year + "-") && (month == 0 || text(row.get("forecast_month")).equals(YearMonth.of(year, month).toString()))
                    : inPeriod(n.getString("date"));
                if (!period || matchesPeriod && (!code.startsWith("completed_") || selectedBatch(row))) result.add(n);
            }
            return result;
        }
        boolean selectedBatch(JSONObject row) {
            String preferred = "历史导入-" + year;
            return historical ? preferred.equals(row.getString("batchStatus")) : !row.getString("batchStatus", "").startsWith("历史导入-");
        }
        boolean inPeriod(String value) {
            LocalDate date = date(value);
            return date == null || date.getYear() == year && (month == 0 || date.getMonthValue() == month);
        }
        JSONObject run(Rule rule) {
            Check check = new Check(rule);
            switch (rule.family()) {
                case "ledger" -> compareLedger(check);
                case "maintenance_cycle" -> maintenanceCycle(check);
                case "forecast" -> compareForecast(check);
                case "bid" -> compareBids(check);
                case "signed_amount" -> signedAmounts(check);
                case "signed" -> signed(check);
                case "outcome" -> outcome(check);
                case "deadline" -> deadline(check);
                case "totals", "totals_invoice", "totals_payment" -> totals(check);
                case "origin" -> origin(check);
                case "overdue" -> overdue(check);
                case "service" -> service(check);
                case "issue" -> issue(check);
                default -> throw new ServiceException("未实现的校验规则");
            }
            return check.result();
        }
        private void compareLedger(Check check) {
            String source = check.rule.source(), target = check.rule.target();
            boolean fromCompleted = source.startsWith("completed_");
            String ledgerCode = fromCompleted ? target : source;
            if (ledgerCode.equals("contract")) { compareSigning(check); return; }
            List<JSONObject> completedRows = normalized(fromCompleted ? source : target, true);
            List<JSONObject> ledgerRows = normalized(ledgerCode, false).stream().filter(r -> date(r.getString("date")) != null).toList();
            Map<List<String>, List<JSONObject>> completedIndex = index(completedRows, "customer", "contract", "item");
            Map<List<String>, List<JSONObject>> ledgerIndex = index(ledgerRows, "customer", "contract", "item");
            List<JSONObject> primary = fromCompleted ? completedRows : ledgerRows.stream().filter(r -> inPeriod(r.getString("date"))).toList();
            var seen = new HashSet<List<String>>();
            for (JSONObject row : primary) {
                List<String> key = key(row, "customer", "contract", "item");
                if (!seen.add(key) && !key.isEmpty()) continue;
                check.checked++;
                if (key.isEmpty()) { missingKey(check, row); continue; }
                List<JSONObject> a = completedIndex.getOrDefault(key, List.of()), b = ledgerIndex.getOrDefault(key, List.of());
                JSONObject left = fromCompleted ? aggregate(a, false) : aggregate(b, false), right = fromCompleted ? aggregate(b, false) : aggregate(a, false);
                if (a.isEmpty() || b.isEmpty()) { missingMatch(check, left, right, "所选期间内，在“" + name(fromCompleted ? check.rule.target() : check.rule.source()) + "”和“" + name(fromCompleted ? check.rule.source() : check.rule.target()) + "”之间没有找到对应记录，请核对客户、合同编号和完整回款笔次，并确认历史资料和查看权限是否齐全"); continue; }
                if (b.size() > 1) { check.finding("待核实", left, right, "匹配记录", a.size(), b.size(), "在“" + name(check.rule.target()) + "”中，同一客户、合同和回款笔次找到了多条记录，请人工确认应该用哪一条"); continue; }
                compare(check, left, right, "amount", "实际金额（元）", false);
                compare(check, left, right, "date", "实际业务日期", false);
            }
        }
        private void compareSigning(Check check) {
            boolean fromCompleted = check.rule.source().startsWith("completed_");
            List<JSONObject> standards = normalized("completed_standard", true);
            List<JSONObject> others = SIGNS.stream().filter(c -> !c.equals("completed_standard") && (!fromCompleted || c.equals(check.rule.source())))
                .flatMap(c -> normalized(c, true).stream()).toList();
            List<JSONObject> contracts = normalized("contract", false);
            var standardIndex = index(standards, "customer", "item", "maintainStart");
            var otherIndex = index(others, "customer", "contract", "item");
            var maintenanceIndex = index(contracts, "customer", "item", "maintainStart");
            var contractIndex = index(contracts.stream().filter(r -> "已完成".equals(r.getString("focus"))).toList(), "customer", "contract", "item");
            var standardsByProduct = index(standards, "customer", "item");
            var contractsByProduct = index(contracts, "customer", "item");
            List<JSONObject> primary = fromCompleted ? normalized(check.rule.source(), true)
                : contracts.stream().filter(r -> "已完成".equals(r.getString("focus")) && inPeriod(r.getString("date"))).toList();
            var seen = new HashSet<List<String>>();
            for (JSONObject row : primary) {
                boolean standard = fromCompleted && check.rule.source().equals("completed_standard");
                List<String> maintenanceKey = date(row.get("maintainStart")) == null ? List.of() : key(row, "customer", "item", "maintainStart");
                List<String> contractKey = key(row, "customer", "contract", "item");
                if (!fromCompleted) standard = !maintenanceKey.isEmpty() && standardIndex.containsKey(maintenanceKey);
                List<String> matchKey = standard ? maintenanceKey : contractKey;
                List<String> identity = new ArrayList<>(matchKey); identity.add(standard ? "维护" : "合同");
                if (!matchKey.isEmpty() && !seen.add(identity)) continue;
                check.checked++;
                if (standard && maintenanceKey.isEmpty()) {
                    check.finding("待核实", row, null, "缺少有效维护任务匹配字段", maintenanceEvidence(row), "客户名称＋产品模块＋有效维护开始日期",
                        "标准维护必须按维护开始日期匹配，不能用合同编号或签署时间代替；请核对客户、产品和维护开始日期"); continue;
                }
                List<JSONObject> actual = standard ? standardIndex.getOrDefault(maintenanceKey, List.of())
                    : contractKey.isEmpty() ? List.of() : otherIndex.getOrDefault(contractKey, List.of());
                List<JSONObject> ledger = standard ? maintenanceIndex.getOrDefault(maintenanceKey, List.of())
                    : contractKey.isEmpty() ? List.of() : contractIndex.getOrDefault(contractKey, List.of());
                if (!fromCompleted && standard && !contractKey.isEmpty() && otherIndex.containsKey(contractKey)) {
                    check.finding("待核实", row, aggregate(actual, false), "同一任务匹配到多个新签类别", maintenanceEvidence(row), "已完成-新签的标准维护和其他类别",
                        "同一笔业务在标准维护和其他新签类别中都找到了记录，请确认应该属于哪一类，避免重复计算金额"); continue;
                }
                JSONObject left = fromCompleted ? aggregate(actual, false) : row;
                JSONObject right = fromCompleted ? aggregate(ledger, false) : aggregate(actual, false);
                if (actual.isEmpty() || ledger.isEmpty()) {
                    List<String> productKey = key(row, "customer", "item");
                    List<JSONObject> candidates = productKey.isEmpty() ? List.of()
                        : (fromCompleted ? contractsByProduct : standardsByProduct).getOrDefault(productKey, List.of());
                    boolean suspected = false;
                    if (standard || !fromCompleted) for (JSONObject candidate : candidates) {
                        long days = maintenanceGap(row, candidate);
                        if (days >= 1 && days <= 7) { suspectedMaintenance(check, row, candidate, days); suspected = true; }
                    }
                    if (!suspected) {
                        if (matchKey.isEmpty()) missingKey(check, row);
                        else missingMatch(check, left, right, "权限及所选期间内未找到对应" + (fromCompleted ? "新签信息记录" : "已完成-新签记录") + "，请核对客户、产品、合同等信息，并确认历史资料和查看权限是否齐全；找不到记录不代表业务一定没完成");
                    }
                    continue;
                }
                if (ledger.size() > 1 || standard && actual.size() > 1) {
                    check.finding("待核实", left, right, "同一业务找到了多条记录", fromCompleted ? actual.size() : ledger.size(), fromCompleted ? ledger.size() : actual.size(),
                        "同一维护任务或合同找到了多条记录，暂时无法确定该用哪一条。请查看各条记录的合同编号；标准维护的多条金额不会直接相加"); continue;
                }
                if (standard && (actual.get(0).get("amount") == null || first(actual.get(0), "contract").isEmpty())) {
                    check.finding("待核实", left, right, "已完成-新签（标准维护）缺少有效金额或合同编号", maintenanceEvidence(left), maintenanceEvidence(right),
                        "客户、产品和维护开始日期都相同，但已完成-新签（标准维护）的金额没有填写、填写无效，或缺少合同编号。请先补齐，再使用“对齐未完成”"); continue;
                }
                if (standard && !"已完成".equals(ledger.get(0).getString("focus"))) {
                    check.finding("待对齐", left, right, "已完成-新签（标准维护）已有记录，新签信息还没标为已完成", maintenanceEvidence(left), maintenanceEvidence(right),
                        "两边的客户、产品和维护开始日期相同。已完成-新签（标准维护）已经登记，但新签信息还没标为完成。请确认后使用已完成填报中的“对齐未完成”，把金额、合同编号和完成状态更新到新签信息");
                    continue;
                }
                compare(check, left, right, "amount", "实际金额（元）", false);
                if (standard) compare(check, left, right, "contract", "合同编号", false);
                else compare(check, left, right, "date", "实际业务日期", false);
            }
        }
        private void maintenanceCycle(Check check) {
            var groups = index(normalized("contract", false).stream().filter(r -> date(r.get("maintainStart")) != null).toList(), "customer", "item");
            for (var entry : groups.entrySet()) {
                if (entry.getKey().isEmpty()) continue;
                List<JSONObject> sorted = entry.getValue().stream().sorted(Comparator.comparing(r -> date(r.get("maintainStart")))).toList();
                for (int i = 0; i < sorted.size(); i++) {
                    JSONObject a = sorted.get(i); if (inPeriod(a.getString("maintainStart"))) check.checked++;
                    // ponytail: 日期窗口内枚举候选对，最坏O(n²)；结果超过LIMIT即失败，规模扩大后改数据库范围连接。
                    for (int j = i + 1; j < sorted.size(); j++) {
                        JSONObject b = sorted.get(j); long days = maintenanceGap(a, b);
                        if (days > 7) break;
                        if (days > 0 && (inPeriod(a.getString("maintainStart")) || inPeriod(b.getString("maintainStart")))) suspectedMaintenance(check, a, b, days);
                    }
                }
            }
        }
        private void suspectedMaintenance(Check check, JSONObject a, JSONObject b, long days) {
            check.finding("疑似同一业务", a, b, "维护开始日期相差" + days + "天", maintenanceEvidence(a), maintenanceEvidence(b),
                "同一客户、同一产品的维护开始日期只差" + days + "天，可能是日期填错或重复登记。请查看双方合同编号、维护起止日期和完成状态，确认是不是同一笔业务");
        }
        private void compareForecast(Check check) {
            String source = check.rule.source(), target = check.rule.target();
            boolean fromCompleted = source.startsWith("completed_");
            String forecastCode = fromCompleted ? target : source;
            boolean sign = forecastCode.equals("forecast_sign"), invoice = forecastCode.equals("forecast_invoice");
            List<JSONObject> actual = sign && !fromCompleted ? SIGNS.stream().flatMap(c -> normalized(c, true).stream()).toList()
                : normalized(fromCompleted ? source : target, true);
            if (invoice) {
                List<JSONObject> stock = new ArrayList<>();
                for (JSONObject row : actual) {
                    LocalDate erp = date(row.getString("erp")), day = date(row.getString("date"));
                    if (erp == null || day == null) { check.checked++; check.finding("待核实", row, null, "ERP登记日期/实际开票日期", row.get("erp"), row.get("date"), "缺少有效日期，不能按ERP月份确认是否属于预测存量开票"); }
                    else if (!YearMonth.from(erp).equals(YearMonth.from(day))) stock.add(row);
                }
                actual = stock;
            }
            List<JSONObject> forecast = normalized(forecastCode, true);
            String[] keys = sign ? new String[]{"month", "category", "customer", "item"}
                : invoice ? new String[]{"month", "customer", "item"} : new String[]{"month", "contract", "item"};
            Map<List<String>, List<JSONObject>> a = index(actual, keys), f = index(forecast, keys);
            var seen = new HashSet<List<String>>();
            for (JSONObject row : fromCompleted ? actual : forecast) {
                List<String> key = key(row, keys);
                if (!seen.add(key) && !key.isEmpty()) continue;
                check.checked++;
                if (key.isEmpty()) { missingKey(check, row); continue; }
                List<JSONObject> av = a.getOrDefault(key, List.of()), fv = f.getOrDefault(key, List.of());
                JSONObject left = fromCompleted ? aggregate(av, false) : aggregate(fv, false), right = fromCompleted ? aggregate(fv, false) : aggregate(av, false);
                if (av.isEmpty() || fv.isEmpty()) {
                    LocalDate expected = date(row.getString("date"));
                    boolean future = !fromCompleted && expected != null && !expected.isBefore(asOf);
                    check.finding(future ? "正常状态" : "预测偏差", left, right, "业务记录", "本侧存在", "本期间未匹配",
                        future ? "预测日期还没到，在已完成表中暂时没有找到对应记录，目前不算逾期" : "所选期间内，这笔业务只在一张表中有记录。请确认是否临时新增业务、计划调整，或预测没有上传、查看权限不足");
                    continue;
                }
                if (av.size() > 1 || fv.size() > 1) { check.finding("待核实", left, right, "匹配记录", av.size(), fv.size(), "按月份、客户、产品或回款笔次等信息找到了多条记录，请人工确认应该比较哪两条"); continue; }
                if (sign) compare(check, left, right, "contract", "合同编号", true);
                compare(check, left, right, "date", "业务日期（实际/预计）", true);
                compare(check, left, right, "amount", sign ? "维护/售卖金额（元）" : "金额（元）", true);
                if (sign) compare(check, left, right, "annual", "全年可开票金额（元）", true);
            }
        }

        private void compareBids(Check check) {
            boolean fromLead = check.rule.source().equals("lead");
            Map<List<String>, List<JSONObject>> other = index(raw(fromLead ? "bid" : "lead"), "lead_number");
            for (JSONObject raw : raw(check.rule.source())) {
                if (fromLead && !"中标".equals(raw.getString("lead_status"))) continue;
                check.checked++;
                JSONObject a = ledger(check.rule.source(), raw);
                List<String> key = key(raw, "lead_number");
                if (key.isEmpty()) { missingKey(check, a); continue; }
                List<JSONObject> matches = other.getOrDefault(key, List.of());
                if (matches.isEmpty()) {
                    if (!fromLead && !"本周中标".equals(raw.getString("bid_time_type")))
                        check.finding("待核实", a, null, "是否缺少历史线索", raw.get("lead_number"), "未匹配", "历史中标在你有权查看的线索跟进中没有找到对应记录，请确认历史线索资料是否齐全");
                    else missingMatch(check, a, null, "按线索编号没有找到另一张表的对应记录，请核对编号，并确认历史资料和查看权限是否齐全");
                    continue;
                }
                if (matches.size() != 1) { check.finding("待核实", a, null, "线索编号", raw.get("lead_number"), matches.size() + "条记录", "同线索编号存在多条记录，不能任选一条"); continue; }
                JSONObject b = ledger(fromLead ? "bid" : "lead", matches.get(0));
                JSONObject lead = fromLead ? a : b, bid = fromLead ? b : a;
                if (!"中标".equals(lead.getString("lead_status")))
                    check.finding("字段差异", a, b, "中标状态", fromLead ? lead.get("lead_status") : "已登记中标", fromLead ? "已登记中标" : lead.get("lead_status"), "中标信息已登记，但线索跟进尚未标记中标");
                for (String field : List.of("customer_name", "lead_name", "customer_relation_owner", "contract_signed", "contract_no")) {
                    String label = switch (field) { case "customer_name" -> "客户名称"; case "lead_name" -> "线索名称"; case "customer_relation_owner" -> "客户关系责任人"; case "contract_signed" -> "是否签署合同"; default -> "合同编号"; };
                    String x = normalize(a.get(field)), y = normalize(b.get(field));
                    if (x.equalsIgnoreCase(y)) continue;
                    if (field.equals("customer_name")) {
                        List<String> left = customerNames.apply(text(a.get(field))), right = customerNames.apply(text(b.get(field)));
                        if (left.size() == 1 && right.size() == 1 && normalize(left.get(0)).equalsIgnoreCase(normalize(right.get(0)))) continue;
                    }
                    check.finding(x.isEmpty() || y.isEmpty() ? "待核实" : "字段差异", a, b, label, a.get(field), b.get(field), "同一线索编号在两张表的“" + label + "”应一致，请核对双方原值");
                }
                if ("投果-中标".equals(lead.getString("current_stage"))) {
                    LocalDate stake = date(lead.get("stake_date"));
                    a.put("bid_day", text(fromLead ? stake : date(bid.get("bid_date"))));
                    b.put("bid_day", text(fromLead ? date(bid.get("bid_date")) : stake));
                    lead.put("bid_dayField", "打桩日期（投果-中标）"); bid.put("bid_dayField", "中标日期");
                    compare(check, a, b, "bid_day", "中标日期", false);
                }
                BigDecimal output = amount(lead.get("output_amount"));
                lead.put("bid_sum", output == null ? null : output.movePointRight(4).setScale(2, RoundingMode.HALF_UP));
                lead.put("bid_sumField", "产出（原值" + text(lead.get("output_amount")) + "万元，换算为元）");
                BigDecimal won = amount(bid.get("bid_amount")); bid.put("bid_sum", won == null ? null : won.setScale(2, RoundingMode.HALF_UP));
                bid.put("bid_sumField", "中标金额（元）");
                compare(check, a, b, "bid_sum", "中标金额（元；线索产出万元×10000）", false);
            }
        }
        private void signedAmounts(Check check) {
            boolean fromLead = check.rule.source().equals("lead");
            List<JSONObject> leads = new ArrayList<>();
            for (JSONObject raw : raw("lead")) if ("中标".equals(raw.getString("lead_status")) && "是".equals(raw.getString("contract_signed"))) {
                JSONObject row = ledger("lead", raw); BigDecimal n = amount(raw.get("output_amount"));
                row.put("amount", n == null ? null : n.movePointRight(4));
                row.put("amountField", "产出（原值" + text(raw.get("output_amount")) + "万元，换算为元）"); leads.add(row);
            }
            List<JSONObject> actual = concat(List.of("completed_commerce"), "completed_work_order").stream().flatMap(c -> normalized(c, true).stream()).toList();
            Map<List<String>, List<JSONObject>> l = index(leads, "contract", "customer"), a = index(actual, "contract", "customer");
            var seen = new HashSet<List<String>>();
            List<JSONObject> primary = fromLead ? leads : normalized(check.rule.source(), true);
            for (JSONObject row : primary) {
                List<String> key = key(row, "contract", "customer"); if (!seen.add(key) && !key.isEmpty()) continue;
                check.checked++;
                if (key.isEmpty()) { missingKey(check, row); continue; }
                JSONObject left = aggregate((fromLead ? l : a).getOrDefault(key, List.of()), true);
                JSONObject right = aggregate((fromLead ? a : l).getOrDefault(key, List.of()), true);
                if (left == null || right == null) { missingMatch(check, left, right, "没有找到对应的已中标且已签署线索，或已完成-新签（商务、工单）记录。请核对合同编号，并确认该年度资料和查看权限是否齐全"); continue; }
                compare(check, left, right, "amount", "合同产出/商务工单售卖金额合计（元）", false);
            }
        }
        List<JSONObject> signedMatches(JSONObject row) {
            return signedIndex.getOrDefault(key(row, "contract_no", "customer_name"), List.of());
        }
        private void signed(Check check) {
            for (JSONObject raw : raw(check.rule.source())) if ("是".equals(raw.getString("contract_signed"))) {
                check.checked++; JSONObject a = ledger(check.rule.source(), raw);
                boolean missing = false;
                for (String field : List.of("contract_no", "customer_name")) if (first(raw, field).isEmpty()) {
                    check.finding("待核实", a, null, field.equals("contract_no") ? "合同编号" : "客户名称", "未填写", "查找已完成-新签所需的信息", "已经标为签署合同，但这项信息没有填写，暂时无法查找对应合同，请补齐后重新校验");
                    missing = true;
                }
                if (missing) continue;
                List<JSONObject> matches = signedMatches(raw);
                if (matches.isEmpty()) { missingMatch(check, a, null, "按合同编号和客户名称，在你有权查看的当前和历史已完成-新签中没有找到对应合同，请确认是否漏填或历史资料不全"); continue; }
                if (check.rule.source().equals("lead")) continue;
                Set<String> dates = new HashSet<>(); matches.forEach(m -> dates.add(m.getString("date", "")));
                JSONObject b = aggregate(matches, false);
                if (dates.size() != 1) {
                    check.finding("待核实", a, b, "合同签署日期", a.get("date"), dates, "同一客户、同一合同的已完成-新签记录填写了多个不同签署日期，请先查看原始合同确认正确日期");
                    JSONObject finding = check.findings.get(check.findings.size() - 1);
                    finding.put("leftField", "合同签署日期"); finding.put("rightField", String.join("、", matches.stream().map(m -> m.getString("dateField")).distinct().toList()));
                } else compare(check, a, b, "date", "合同签署日期", false);
            }
        }
        private void outcome(Check check) {
            var bids = index(raw("bid"), "lead_number");
            for (JSONObject row : raw("lead")) if ("投果-败标".equals(row.getString("current_stage")) || "放弃".equals(row.getString("lead_status"))) {
                check.checked++; var matches = bids.getOrDefault(key(row, "lead_number"), List.of());
                if ("投果-中标".equals(row.getString("current_stage")) || "中标".equals(row.getString("lead_status")) || !matches.isEmpty() || "是".equals(row.getString("contract_signed")) || !first(row, "contract_no").isEmpty())
                    check.finding("字段差异", ledger("lead", row), matches.isEmpty() ? null : ledger("bid", matches.get(0)), "败标/放弃与中标/签约状态",
                        JSONObject.of("当前节点", row.get("current_stage"), "线索状态", row.get("lead_status"), "已签署", row.get("contract_signed"), "合同编号", row.get("contract_no")),
                        matches.isEmpty() ? "无中标记录" : "有中标记录", "线索已经败标或放弃，但还登记了中标或签约信息。请查看原始业务记录，确认需要修改哪项状态");
            }
        }
        private void deadline(Check check) {
            boolean fromLead = check.rule.source().equals("lead");
            var others = index(raw(fromLead ? "bid" : "lead"), "lead_number");
            for (JSONObject row : raw(check.rule.source())) {
                var matched = others.getOrDefault(key(row, "lead_number"), List.of());
                JSONObject lead = fromLead ? row : matched.size() == 1 ? matched.get(0) : null;
                JSONObject bid = fromLead ? matched.size() == 1 ? matched.get(0) : null : row;
                if (lead != null && ("投果-败标".equals(lead.getString("current_stage")) || "放弃".equals(lead.getString("lead_status")))) continue;
                if (lead != null && !"投果-中标".equals(lead.getString("current_stage")) && !"中标".equals(lead.getString("lead_status")) && bid == null) continue;
                if (lead == null && (bid == null || !"本周中标".equals(bid.getString("bid_time_type")))) continue;
                check.checked++;
                JSONObject a = ledger(check.rule.source(), row), b = (fromLead ? bid : lead) == null ? null : ledger(fromLead ? "bid" : "lead", fromLead ? bid : lead);
                LocalDate stake = lead != null && "投果-中标".equals(lead.getString("current_stage")) ? date(lead.get("stake_date")) : null;
                LocalDate won = bid == null ? null : date(bid.get("bid_date"));
                if (matched.size() > 1 || stake != null && won != null && !stake.equals(won)) {
                    check.finding("待核实", a, b, "中标日期", stake, won, "中标日期冲突或存在多条记录，先核对日期，暂不判断42天签约时限"); continue;
                }
                LocalDate start = stake == null ? won : stake;
                if (start == null) { check.finding("待核实", a, b, "中标日期", "缺失", "42天时限基准", "缺少中标日期，不能确定签约期限"); continue; }
                List<JSONObject> evidence = new ArrayList<>();
                if (lead != null) evidence.addAll(signedMatches(lead));
                if (bid != null) { evidence.addAll(signedMatches(bid)); evidence.add(ledger("bid", bid)); }
                Set<LocalDate> dates = new HashSet<>();
                evidence.forEach(s -> { LocalDate d = date(s.get("date")); if (d != null) dates.add(d); });
                boolean signed = lead != null && "是".equals(lead.getString("contract_signed")) || bid != null && "是".equals(bid.getString("contract_signed"));
                // 日期差异由中标信息与已完成表核对，不给没有实际签署日期字段的线索制造缺值。
                if (dates.size() > 1 || signed && dates.isEmpty()) continue;
                LocalDate signedOn = dates.stream().findFirst().orElse(null);
                if (signedOn != null && !signedOn.isAfter(asOf) && signedOn.isAfter(start.plusDays(42))) {
                    JSONObject signedRecord = evidence.stream().filter(s -> signedOn.equals(date(s.get("date")))).findFirst().orElseThrow();
                    check.finding("业务提醒", a, signedRecord, "中标至签署时限", start, signedOn, "实际签署超过中标后42个自然日，属于逾期后已签");
                    JSONObject finding = check.findings.get(check.findings.size() - 1);
                    finding.put("leftField", fromLead && stake != null ? "打桩日期（投果-中标）" : "中标日期");
                    finding.put("rightField", signedRecord.getString("dateField"));
                }
                else if (!signed && (signedOn == null || signedOn.isAfter(asOf)) && start.plusDays(42).isBefore(asOf))
                    check.finding("业务提醒", a, b, "中标后签署期限", start.plusDays(42), "截至" + asOf + "没有签署记录", "中标后已经超过42天，仍没有找到合同签署记录，请核对是否漏登记，尚未签约请催办");
            }
        }
        private void origin(Check check) {
            List<JSONObject> contracts = new ArrayList<>(signs());
            normalized("contract", false).stream().filter(r -> "已完成".equals(r.getString("focus"))).forEach(contracts::add);
            var signed = index(contracts, "customer", "contract");
            for (JSONObject row : normalized(check.rule.source(), false)) {
                LocalDate day = date(row.get("date")); BigDecimal n = amount(row.get("amount"));
                if (day == null || day.isAfter(asOf) || n == null || n.signum() == 0) continue;
                check.checked++;
                List<String> key = key(row, "customer", "contract");
                if (key.isEmpty()) missingKey(check, row);
                else if (!signed.containsKey(key)) missingMatch(check, row, null, "在标为已完成的新签信息和已完成-新签中，没有找到对应合同。请核对客户和合同编号，并确认历史资料和查看权限是否齐全");
            }
        }
        private void overdue(Check check) {
            boolean invoice = check.rule.source().equals("invoice");
            for (JSONObject raw : raw(check.rule.source())) {
                if (!"是".equals(raw.getString(invoice ? "invoiced" : "paid"))) continue;
                LocalDate due = date(raw.get(invoice ? "invoice_due_date" : "payment_due_date"));
                boolean complete = "已完成".equals(raw.getString("focus"));
                if (!complete && (due == null || !due.isBefore(asOf))) continue;
                check.checked++; JSONObject row = ledger(check.rule.source(), raw);
                LocalDate actual = date(row.get("date")); BigDecimal n = amount(row.get("amount")), expected = amount(raw.get("amount"));
                if (actual == null || actual.isAfter(asOf)) check.finding("待核实", row, null, "实际" + (invoice ? "开票" : "回款") + "日期", actual, asOf, "笔次已逾期或标为完成，但实际日期缺失或晚于核查截至日");
                if (n == null || n.signum() == 0 || expected != null && expected.signum() > 0 && n.compareTo(expected) < 0)
                    check.finding("业务提醒", row, null, "实际金额与应付金额（元）", n, expected, "笔次已逾期或标为完成，但实际金额缺失、为0或尚未足额");
            }
        }
        private void totals(Check check) {
            boolean fromContract = check.rule.source().equals("contract");
            String source = fromContract ? check.rule.target() : check.rule.source(); boolean invoice = source.equals("invoice");
            List<JSONObject> all = new ArrayList<>(); all.addAll(normalized("invoice", false)); all.addAll(normalized("payment", false));
            var totals = index(all, "customer", "contract");
            var contracts = index(normalized("contract", false).stream().filter(r -> "已完成".equals(r.getString("focus"))).toList(), "customer", "contract");
            var seen = new HashSet<List<String>>();
            List<JSONObject> primary = fromContract ? normalized("contract", false).stream().filter(r -> "已完成".equals(r.getString("focus"))).toList() : invoice ? normalized(source, false) : all;
            if (!fromContract && !invoice) normalized("contract", false).stream().filter(r -> "已完成".equals(r.getString("focus"))).forEach(primary::add);
            for (JSONObject row : primary) {
                List<String> key = key(row, "customer", "contract"); if (!seen.add(key) && !key.isEmpty()) continue;
                check.checked++;
                if (key.isEmpty()) { missingKey(check, row); continue; }
                Set<BigDecimal> amounts = new TreeSet<>();
                for (JSONObject ledger : totals.getOrDefault(key, List.of())) { BigDecimal n = amount(ledger.get("contract_amount")); if (n != null && n.signum() > 0) amounts.add(n); }
                List<JSONObject> sign = contracts.getOrDefault(key, List.of());
                BigDecimal contract = amounts.size() == 1 ? amounts.iterator().next() : amounts.isEmpty() && sign.size() == 1 ? amount(sign.get(0).get("amount")) : null;
                if (amounts.size() > 1) {
                    List<JSONObject> candidates = totals.getOrDefault(key, List.of()).stream().filter(r -> amount(r.get("contract_amount")) != null && amount(r.get("contract_amount")).signum() > 0).toList();
                    JSONObject base = candidates.get(0); BigDecimal baseAmount = amount(base.get("contract_amount"));
                    Set<BigDecimal> compared = new TreeSet<>(); compared.add(baseAmount);
                    for (JSONObject candidate : candidates) if (compared.add(amount(candidate.get("contract_amount"))))
                        check.finding("待核实", base, candidate, "合同总额（元）", baseAmount, amount(candidate.get("contract_amount")), "同一客户、同一合同编号的记录填写了不同合同总额。请先确认正确总额，再判断开票是否超额或回款是否收齐");
                    continue;
                }
                if (contract == null || contract.signum() <= 0) {
                    check.finding("待核实", row, sign.size() == 1 ? sign.get(0) : null, "合同总额（元）", amounts, contract,
                        "没有找到明确且大于0的合同总额，暂时无法判断开票是否超额或回款是否收齐"); continue;
                }
                BigDecimal total = BigDecimal.ZERO;
                List<JSONObject> sourceRows = totals.getOrDefault(key, List.of()).stream().filter(r -> name(source).equals(r.getString("source"))).toList();
                for (JSONObject item : sourceRows) {
                    LocalDate day = date(item.get("date")); BigDecimal n = amount(item.get("amount"));
                    if (n != null && n.signum() != 0 && day == null) check.finding("待核实", item, null, "实际日期", "有实际金额" + n.toPlainString(), "日期缺失", "有实际金额但无实际日期，无法确定是否应纳入截至日累计");
                    if (day != null && !day.isAfter(asOf) && n != null) total = total.add(n);
                }
                JSONObject sum = sourceRows.isEmpty() ? new JSONObject(row) : aggregate(sourceRows, true);
                BigDecimal referenceAmount = contract;
                JSONObject reference = totals.getOrDefault(key, List.of()).stream().filter(r -> referenceAmount.compareTo(Objects.requireNonNullElse(amount(r.get("contract_amount")), BigDecimal.ZERO)) == 0)
                    .findFirst().orElse(sign.size() == 1 ? sign.get(0) : null);
                if (total.compareTo(contract) > 0) check.finding("业务提醒", sum, reference, "各年累计实际金额与合同总额（元）", total, contract, "把截至核查日的实际金额相加（含负数）后，超过了合同总额。请确认是否漏填负数冲减、补充合同，或合同总额、税额填错");
                else if (!invoice) check.finding("正常状态", sum, reference, "累计回款与合同余额（元）", total, contract, total.compareTo(contract) == 0 ? "累计实回等于合同总额，合同已终结" : "合同未终结，剩余应收" + contract.subtract(total).toPlainString() + "元；余额本身不表示异常");
            }
        }
        private void service(Check check) {
            for (JSONObject raw : raw("service")) {
                if (raw.getIntValue("task_confirmed") != 1) continue;
                LocalDate dispatch = date(raw.get("dispatch_date")); String focus = raw.getString("focus", "");
                boolean complete = Set.of("本周新增", "历史完成").contains(focus);
                if (raw.get("activated_at") == null && (dispatch == null || dispatch.isAfter(asOf)) && !complete) continue;
                check.checked++; JSONObject row = ledger("service", raw);
                LocalDate actual = date(raw.get("completion_time")), due = date(raw.get("deadline_date"));
                if (complete && (actual == null || actual.isAfter(asOf))) check.finding("待核实", row, null, "完成状态与完成时间", focus, actual, "服务任务已标完成，但完成时间缺失或晚于核查截至日");
                else if (!complete && due != null && due.isBefore(asOf)) check.finding("业务提醒", row, null, "截止日期与完成状态", due, focus, "已确认计划下已激活/下发的服务任务超过截止日，尚未完成");
            }
        }
        private void issue(Check check) {
            for (JSONObject raw : raw("issue")) {
                LocalDateTime submitted = moment(raw.get("submit_time")); if (submitted == null) continue;
                check.checked++; JSONObject row = ledger("issue", raw);
                for (String field : List.of("resolve_time", "close_time")) {
                    LocalDateTime day = moment(raw.get(field));
                    if (day != null && day.isBefore(submitted)) check.finding("字段差异", row, null, (field.equals("resolve_time") ? "解决" : "关闭") + "时间与提出时间", day, submitted, "处理时间早于问题提出时间，先后顺序冲突，请核对原始记录");
                }
            }
        }
    }

    static JSONObject completed(String code, JSONObject row) {
        JSONObject data = JSON.parseObject(row.getString("data_json"));
        boolean sign = SIGNS.contains(code), invoice = code.equals("completed_invoice");
        String customer = CrmCompletedTemplateConfig.customerName(data), contract = text(data.get("合同编号"));
        String item = sign ? CrmCompletedTemplateConfig.product(data) : text(data.get("回款笔次"));
        String day = sign ? first(data, "合同签署时间", "签署时间", "合同签署日期") : text(data.get(invoice ? "实开票时间" : "实回款时间"));
        String amountField = sign ? code.equals("completed_standard") ? "维护金额" : "售卖金额" : invoice ? "开票金额" : "回款金额";
        Object rawAmount = data.get(amountField);
        var n = JSONObject.of("source", name(code), "id", text(row.get("id")), "customer", customer, "contract", contract, "item", item,
            "date", dateValue(day), "dateField", sign ? firstKey(data, "合同签署时间", "签署时间", "合同签署日期") : invoice ? "实开票时间" : "实回款时间",
            "amount", amount(rawAmount), "amountRaw", rawAmount, "amountField", amountField, "annualField", "全年可开票金额",
            "annual", amount(data.get("全年可开票金额")), "annualRaw", data.get("全年可开票金额"), "erp", data.get("ERP登记日期"), "month", month(day),
            "category", sign ? CrmAgentAnnualAudit.SIGN_CATEGORIES.get(table(code).sheet()) : "",
            "maintainStart", dateValue(data.get("维护开始日期")), "maintainEnd", dateValue(data.get("维护结束日期")), "focus", "已完成",
            "businessKey", String.join(" / ", customer, item, code.equals("completed_standard") ? dateValue(data.get("维护开始日期")) : contract));
        return n;
    }
    static JSONObject forecast(String code, JSONObject row) {
        JSONObject data = JSON.parseObject(row.getString("data_json"));
        boolean sign = code.equals("forecast_sign"), invoice = code.equals("forecast_invoice");
        String customer = first(row, "customer_name"); if (customer.isEmpty()) customer = first(data, "客户名称");
        String item = sign ? first(row, "product_module") : first(row, "payment_round");
        if (item.isEmpty()) item = first(data, sign ? "产品模块" : "回款笔次");
        String day = sign ? first(data, "预计签署时间", "预测签署时间") : first(data, invoice ? "预计开票时间" : "预计回款时间", invoice ? "应开票时间" : "应回款时间");
        String rawCategory = first(row, "category"); if (rawCategory.isEmpty()) rawCategory = first(data, "合同类型");
        String category = CrmForecastOverviewUtils.normalizeCategory("xinqian", rawCategory);
        Object rawAmount = sign ? first(data, "预测维护金额", "预计维护金额") : row.get("amount") == null ? first(data, "应付金额") : row.get("amount");
        String rawAnnual = first(data, "全年可开票金额", "预计开票金额");
        String annualField = rawAnnual.isEmpty() ? "预计开票金额" : firstKey(data, "全年可开票金额", "预计开票金额");
        if (rawAnnual.isEmpty()) rawAnnual = text(row.get("amount"));
        String contract = first(row, "contract_no"); if (contract.isEmpty()) contract = first(data, "合同编号");
        return JSONObject.of("source", name(code), "id", text(row.get("id")), "customer", customer, "contract", contract, "item", item,
            "date", dateValue(day), "dateField", sign ? firstKey(data, "预计签署时间", "预测签署时间") : invoice ? firstKey(data, "预计开票时间", "应开票时间") : firstKey(data, "预计回款时间", "应回款时间"),
            "month", row.getString("forecast_month"), "category", category.equals("其他") ? "" : category,
            "amount", amount(rawAmount), "amountRaw", rawAmount, "amountField", sign ? firstKey(data, "预测维护金额", "预计维护金额") : "应付金额",
            "annualField", annualField,
            "annual", amount(rawAnnual), "annualRaw", rawAnnual, "businessKey", String.join(" / ", row.getString("forecast_month", ""), customer, item));
    }
    static JSONObject ledger(String code, JSONObject row) {
        var result = new JSONObject(row);
        result.put("source", name(code)); result.put("id", text(row.get("id")));
        result.put("customer", first(row, "customer_name", "customerName", "before_customer_name", "institution_name"));
        result.put("contract", first(row, "contract_no"));
        result.put("item", first(row, code.equals("contract") ? "product_mode" : "payment_round"));
        result.put("date", dateValue(row.get(code.equals("contract") ? "sign_date" : code.equals("invoice") ? "invoice_date" : code.equals("bid") ? "contract_sign_date" : "payment_date")));
        if (code.equals("bid")) result.put("dateField", "合同签署日期");
        Object rawAmount = row.get(code.equals("contract") ? "actual_amount" : code.equals("invoice") ? "invoice_amount" : "paid_amount");
        result.put("amount", amount(rawAmount)); result.put("amountRaw", rawAmount);
        if (code.equals("contract")) {
            result.put("maintainStart", dateValue(row.get("maintain_start")));
            result.put("maintainEnd", dateValue(row.get("maintain_end")));
        }
        if (Set.of("contract", "invoice", "payment").contains(code)) {
            result.put("amountField", code.equals("contract") ? fieldLabel(table(code).bean(), "actualAmount") : code.equals("invoice") ? "实开票金额" : "实回款金额");
            result.put("dateField", code.equals("contract") ? "签署时间（新签信息）" : code.equals("invoice") ? "实际开票日期" : "实际回款日期");
        }
        result.put("businessKey", first(row, "lead_number", "issue_no", "contract_no", "project_no", "institution_name", "id"));
        if (code.equals("contract")) result.put("businessKey", String.join(" / ", result.getString("customer"), result.getString("item"), result.getString("maintainStart")));
        return result;
    }
    static JSONObject aggregate(List<JSONObject> rows, boolean sumOnly) {
        if (rows.isEmpty()) return null;
        JSONObject result = new JSONObject(rows.get(0));
        result.put("source", String.join("＋", rows.stream().map(r -> r.getString("source")).distinct().sorted().toList()));
        List<String> ids = rows.stream().map(r -> r.getString("id")).sorted().toList(); result.put("id", String.join(",", ids));
        for (String field : List.of("amount", "annual")) {
            BigDecimal total = BigDecimal.ZERO; boolean valid = true;
            for (JSONObject row : rows) { BigDecimal n = amount(row.get(field)); if (n == null) valid = false; else total = total.add(n); }
            result.put(field, valid ? total : null);
            List<String> labels = rows.stream().map(r -> r.getString(field + "Field", "")).filter(v -> !v.isEmpty()).distinct().toList();
            if (!labels.isEmpty()) result.put(field + "Field", String.join("＋", labels) + (rows.size() > 1 ? "（合计）" : ""));
            if (!valid) result.put(field + "Raw", rows.stream().map(r -> text(r.get(field + "Raw"))).toList());
        }
        if (!sumOnly && rows.stream().map(r -> r.getString("date", "")).distinct().count() != 1) result.put("date", "");
        return result;
    }
    static Map<List<String>, List<JSONObject>> index(List<JSONObject> rows, String... fields) {
        Map<List<String>, List<JSONObject>> result = new LinkedHashMap<>();
        for (JSONObject row : rows) result.computeIfAbsent(key(row, fields), ignored -> new ArrayList<>()).add(row);
        return result;
    }
    static List<String> key(JSONObject row, String... fields) {
        List<String> result = new ArrayList<>();
        for (String field : fields) { String value = text(row.get(field)).strip().toLowerCase(Locale.ROOT); if (value.isEmpty()) return List.of(); result.add(value); }
        return result;
    }
    static void missingKey(Check check, JSONObject row) { check.finding("待核实", row, null, "匹配字段", JSONObject.of("客户", row.get("customer"), "合同", row.get("contract"), "产品或笔次", row.get("item"), "业务日期", row.get("date")), check.rule.matching(), "客户、产品、合同、回款笔次或月份等必要信息没有填写或填写无效，暂时无法找到对应记录，请补齐后重新校验"); }
    static void missingMatch(Check check, JSONObject a, JSONObject b, String why) { check.finding("待核实", a, b,
        "未找到对应的" + (a == null ? name(check.rule.source()) : b == null ? targetName(check.rule) : "关联业务记录"),
        a == null ? "未匹配" : "已找到", b == null ? "未匹配" : "已找到", why); }
    static long maintenanceGap(JSONObject a, JSONObject b) {
        LocalDate x = date(a.get("maintainStart")), y = date(b.get("maintainStart"));
        return x == null || y == null ? -1 : Math.abs(java.time.temporal.ChronoUnit.DAYS.between(x, y));
    }
    static JSONObject maintenanceEvidence(JSONObject row) {
        return JSONObject.of("合同编号", first(row, "contract"), "状态", first(row, "focus"), "维护开始日期", first(row, "maintainStart"),
            "维护结束日期", first(row, "maintainEnd"), "金额（元）", row.get("amount") == null ? text(row.get("amountRaw")) : text(row.get("amount")));
    }
    static void compare(Check check, JSONObject a, JSONObject b, String key, String label, boolean forecast) {
        Object x = a.get(key), y = b.get(key);
        boolean missing = x == null || y == null || text(x).isBlank() || text(y).isBlank() || key.equals("date") && (date(x) == null || date(y) == null);
        boolean equal = !missing && (x instanceof BigDecimal && y instanceof BigDecimal ? ((BigDecimal)x).compareTo((BigDecimal)y) == 0 : text(x).equalsIgnoreCase(text(y)));
        if (!equal) {
            check.finding(missing ? "待核实" : forecast ? "预测偏差" : "字段差异", a, b, label,
                x == null ? a.get(key + "Raw") : x, y == null ? b.get(key + "Raw") : y,
                missing ? "至少一边没有填写、填写无效，或有多个不同日期，暂时无法比较。请查看原始合同、发票等资料，补齐正确值" : forecast ? "同一个月的对应业务，这个字段的已完成结果与月度预测不同，请确认是否计划发生调整" : "找到同一笔业务，但两张业务表的“" + label + "”填写不同，请查看原始合同、发票等资料确认正确值");
            JSONObject finding = check.findings.get(check.findings.size() - 1);
            finding.put("leftField", a.getString(key + "Field", label)); finding.put("rightField", b.getString(key + "Field", label));
        }
    }
    static BigDecimal amount(Object raw) {
        if (raw == null || text(raw).isBlank()) return null;
        try { return new BigDecimal(text(raw).replace(",", "")).stripTrailingZeros(); } catch (NumberFormatException e) { return null; }
    }
    static LocalDate date(Object raw) {
        if (raw instanceof java.util.Date d) return Instant.ofEpochMilli(d.getTime()).atZone(ZONE).toLocalDate();
        if (raw instanceof LocalDate d) return d;
        return CrmAgentAnnualAudit.date(text(raw));
    }
    static String month(Object raw) { LocalDate d = date(raw); return d == null ? "" : YearMonth.from(d).toString(); }
    static LocalDateTime moment(Object raw) {
        if (raw instanceof java.util.Date d) return Instant.ofEpochMilli(d.getTime()).atZone(ZONE).toLocalDateTime();
        if (raw instanceof LocalDateTime d) return d;
        try { return LocalDateTime.parse(text(raw).replace(' ', 'T')); }
        catch (java.time.format.DateTimeParseException e) { LocalDate d = date(raw); return d == null ? null : d.atStartOfDay(); }
    }
    static String dateValue(Object raw) { LocalDate d = date(raw); return d == null ? text(raw) : d.toString(); }
    static String fieldLabel(Class<?> type, String key) {
        try { var annotation = type.getDeclaredField(key).getAnnotation(com.ruoyi.common.annotation.Excel.class); if (annotation != null && !annotation.name().isEmpty()) return annotation.name(); }
        catch (NoSuchFieldException ignored) { }
        return switch (key) { case "pushStatusLabel" -> "推送状态"; case "expectedCompletionTime" -> "预计完成时间"; default -> "业务字段"; };
    }
    static String first(JSONObject row, String... keys) { for (String key : keys) { String v = text(row.get(key)); if (!v.isBlank() && !v.equals("null")) return v.strip(); } return ""; }
    static String firstKey(JSONObject row, String... keys) { for (String key : keys) if (!first(row, key).isEmpty()) return key; return keys[0]; }
    static String text(Object raw) { return raw == null ? "" : raw instanceof BigDecimal n ? n.toPlainString() : raw.toString(); }
    static String normalize(Object raw) { return java.text.Normalizer.normalize(text(raw), java.text.Normalizer.Form.NFKC).replaceAll("(?U)\\s+", ""); }
}
