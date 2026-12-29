package com.ruoyi.system.service.impl;

import java.lang.reflect.*;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmForecastData;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmForecastService;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.utils.CrmDashboardQueryScope;
import com.ruoyi.system.utils.CrmDepartmentReportScope;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Run check-forecast-calculation.ps1: actual month aggregation/detail and scoped forecast reads, no database. */
public class CrmDashboardMonthlyForecastTest
{
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MONTH = YearMonth.now(CrmExcelDates.ZONE).toString();

    public static void main(String[] args) throws Exception
    {
        var admin = new SysUser(1L); admin.setUserName("admin"); admin.setNickName("管理员");
        admin.setStatus("0"); admin.setDelFlag("0"); admin.setRoles(List.of());
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", proxy(SysUserMapper.class, (p,m,a) -> switch(m.getName()) {
            case "selectUserByUserName", "selectUserById" -> admin;
            case "selectAllRetainedUserBriefs" -> List.of(Map.of("userId",1L,"nickName","管理员"),Map.of("userId",2L,"nickName","负责人2"));
            case "selectNickNamesByUserIds" -> List.of("负责人2");
            default -> throw new AssertionError(m.getName());
        }));
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new LoginUser(1L,1L,admin,Set.of("*:*:*")),null,List.of()));
        List<CrmForecastData> records = new ArrayList<>(List.of(
            row(1,"xinqian","维护合同","100.10","10.01",1), row(2,"xinqian","制度合同","200.20","20.02",2),
            row(3,"xinqian","商务合同","300.30","30.03",2), row(4,"kaipiao_stock","维护","40.04","40.04",1),
            row(5,"kaipiao_stock","制度包","50.05","50.05",2), row(6,"kaipiao_stock","商务","60.06","60.06",2),
            row(7,"kaipiao_stock","项目尾款","70.07","70.07",2), row(8,"huikuan_stock","维护","80.08","80.08",1)));
        var older = row(9,"xinqian","维护合同","99999","99999",1);
        older.setForecastMonth(YearMonth.parse(MONTH).minusMonths(1).toString()); records.add(older);
        var service = new CrmDashboardServiceImpl();
        records.get(2).setCompleteStatus("已完成"); // 无匹配开票，不能按新签完成状态计实际金额。
        records.get(3).setCompleteStatus("已完成");
        var completed = new ArrayList<>(List.of(invoice(101,"合同1","3.33",1,"新签维护"), invoice(102,"合同1","2.22",2,"新签维护"),
            invoice(103,"合同2","40.55",2,"新签制度包"), invoice(104,"合同2","-0.55",2,"新签制度包"),
            invoice(105,"","999",1,"新签维护"), invoice(106,"未匹配合同","999",2,"新签维护")));
        var upload = new CrmCompletedUpload(); upload.setId(77L);
        inject(service,"completedService",proxy(ICrmCompletedService.class,(p,m,a) -> switch(m.getName()) {
            case "getLatestCurrentUpload" -> upload;
            case "getSheetData" -> {
                check(a[0].equals(77L) && a[1].equals("kaipiao"),"current completed invoice sheet only");
                yield completed.stream().filter(r -> !CrmDepartmentReportScope.active() || CrmDepartmentReportScope.userIds().contains(r.getResponsibleUserId())).toList();
            }
            default -> throw new AssertionError(m.getName());
        }));
        List<Object> requestedOwners = new ArrayList<>();
        inject(service,"forecastService",proxy(ICrmForecastService.class,(p,m,a) -> {
            check(m.getName().equals("getSheetData"),"reuse forecast sheet reader");
            check(MONTH.equals(a[1]),"current forecast month, regardless of expected dates/year picker");
            requestedOwners.add(a[3]);
            Collection<?> owners = (Collection<?>)a[3];
            return records.stream().filter(r -> r.getSheetType().equals(a[2]) && (owners==null || owners.contains(r.getResponsibleUserId()))).toList();
        }));
        var detail = new CrmDashboardDetailServiceImpl(); inject(detail,"dashboardService",service);
        try {
            var sign = service.getMonthlyForecastRows("contract",Map.of());
            check(sign.size()==3,"all current month signing rows, including completed/cannot and dates outside month");
            money(CrmDashboardServiceImpl.forecastTotal(sign).get("amount"),"600.60");
            check(sign.stream().map(r -> r.get("category")).toList().equals(List.of("维护","制度包","商务")),"sign type mapping");
            check(service.getMonthlyForecastRows("contract",Map.of("completionGroup","done")).stream().map(r -> r.get("id")).toList()
                .equals(List.of("xinqian/1","xinqian/3")),"monthly done drill uses completion status despite opposite legacy focus");
            check(service.getMonthlyForecastRows("contract",Map.of("completionGroup","remaining")).stream().map(r -> r.get("id")).toList()
                .equals(List.of("xinqian/2")),"monthly remaining drill uses completion status despite opposite legacy focus");
            var invoices = service.getMonthlyForecastRows("invoice",Map.of());
            check(invoices.size()==7,"stock plus new-sign invoice sources");
            money(CrmDashboardServiceImpl.forecastTotal(invoices).get("amount"),"280.28");
            check(service.getMonthlyForecastRows("invoice",Map.of("forecastSource","newSign")).size()==3,"new-sign source drill");
            var maintenance = service.getMonthlyForecastRows("invoice",Map.of("category","标准维护"));
            money(CrmDashboardServiceImpl.forecastTotal(maintenance).get("amount"),"50.05");
            var method = CrmDashboardServiceImpl.class.getDeclaredMethod("monthlyForecastTotals",String.class); method.setAccessible(true);
            var totals = (List<Map<String,Object>>)method.invoke(service,"invoice");
            var total = totals.stream().filter(r -> r.get("category").equals("合计")).findFirst().orElseThrow();
            money(total.get("stockAmount"),"220.22"); money(total.get("newSignAmount"),"60.06"); money(total.get("amount"),"280.28");
            check(total.get("customerCount").equals(2L),"customer dedup across sources");
            money(CrmDashboardServiceImpl.forecastTotal(service.getMonthlyForecastRows("payment",Map.of())).get("amount"),"80.08");
            for (String module : List.of("invoice","payment")) {
                var filters = Map.of("period","month");
                check(detail.getDetailRows(module,module+"_period_forecast",filters).size()==(module.equals("invoice")?7:1),"detail reuses monthly source");
                check(detail.getDetailColumns(module,module+"_period_forecast",filters).containsKey("source"),"details/export expose forecast source");
            }
            try (var scope = new CrmDashboardQueryScope("invoice",Map.of("dashboardUserId","2","dashboardKeyword","客户2","dashboardYear","2020"))) {
                var scoped = service.getMonthlyForecastRows("invoice",Map.of());
                check(scoped.size()==5 && requestedOwners.get(requestedOwners.size()-1).equals(List.of(2L)),"person filter narrows forecast reader");
            }
            try (var scope = new CrmDepartmentReportScope(Set.of(2L))) {
                check(service.getMonthlyForecastRows("invoice",Map.of()).size()==5,"department report boundary");
            }
            var paid = row(11,"huikuan_stock","维护","20.02","20.02",1); paid.setCompleteStatus("已完成");
            var predicted = row(12,"huikuan_stock","制度包","30.03","30.03",2); predicted.setCompleteStatus("预测本月完成");
            var unset = row(13,"huikuan_stock","商务","-0.03","-0.03",2); unset.setCompleteStatus(null);
            var blank = row(14,"huikuan_stock","项目尾款","0","0",2); blank.setCompleteStatus("");
            records.addAll(List.of(paid, predicted, unset, blank));
            var duplicateContract = row(15,"xinqian","制度合同","999","2.02",2);
            duplicateContract.setContractNo("合同2"); records.add(duplicateContract);
            var payments = (List<Map<String,Object>>)method.invoke(service,"payment");
            for (String module : List.of("invoice","payment")) for (var payment : (List<Map<String,Object>>)method.invoke(service,module)) {
                String category = payment.get("category").toString();
                var filters = new LinkedHashMap<String,String>(); filters.put("period","month");
                if (!category.equals("合计")) filters.put("category",category);
                BigDecimal sum = BigDecimal.ZERO;
                for (String group : List.of("done","remaining")) {
                    filters.put("completionGroup",group);
                    var rows = detail.getDetailRows(module,module+"_period_forecast",filters);
                    if (module.equals("payment")) check(rows.stream().allMatch(r -> group.equals("done")=="已完成".equals(r.get("completeStatus"))),"payment completion status partition");
                    var amount = (BigDecimal)CrmDashboardServiceImpl.forecastTotal(rows).get("amount");
                    money(payment.get(group.equals("done")?"actualAmount":"remainingAmount"),amount.toPlainString());
                    sum = sum.add(amount);
                }
                money(payment.get("amount"),sum.toPlainString());
            }
            for (String module : List.of("invoice","payment")) {
                var exportRows = (List<Map<String,Object>>)method.invoke(service,module);
                var values = new ArrayList<List<Object>>();
                for (var row : exportRows) values.add(List.of(row.get("amount"),row.get("actualAmount"),row.get("remainingAmount")));
                values.add(Arrays.asList(null,null,null));
                var bytes = new java.io.ByteArrayOutputStream();
                var output = new jakarta.servlet.ServletOutputStream() {
                    public boolean isReady() { return true; }
                    public void setWriteListener(jakarta.servlet.WriteListener listener) { }
                    public void write(int value) { bytes.write(value); }
                };
                var response = proxy(jakarta.servlet.http.HttpServletResponse.class,(p,m,a) -> m.getName().equals("getOutputStream") ? output : null);
                String cash = module.equals("invoice") ? "开票" : "回款";
                var headers = List.of(module.equals("invoice") ? "预计开票总额" : "预计回款金额","实际"+cash+"金额","剩余"+cash+"金额");
                com.ruoyi.common.utils.poi.ExcelUtil.exportTable(response,headers,List.of("number","number","number"),values);
                try (var workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
                    var sheet = workbook.getSheetAt(0);
                    for (int c=0;c<3;c++) {
                        check(headers.get(c).equals(sheet.getRow(0).getCell(c).getStringCellValue()),"monthly money export header");
                        check(!sheet.getColumnStyle(c).getDataFormatString().equals("@"),"new blank rows inherit numeric format");
                        check(!sheet.getRow(values.size()).getCell(c).getCellStyle().getDataFormatString().equals("@"),"blank money cell format");
                        for (int r=1;r<=exportRows.size();r++) {
                            var cell = sheet.getRow(r).getCell(c);
                            check(cell.getCellType()==org.apache.poi.ss.usermodel.CellType.NUMERIC,"monthly money native numeric cell");
                            money(BigDecimal.valueOf(cell.getNumericCellValue()),values.get(r-1).get(c).toString());
                        }
                    }
                    var formula = sheet.getRow(1).createCell(3); formula.setCellFormula("SUM(B2:C2)");
                    check(Math.abs(workbook.getCreationHelper().createFormulaEvaluator().evaluate(formula).getNumberValue()
                        - ((BigDecimal) values.get(0).get(0)).doubleValue()) < 1e-10,"Excel SUM agrees within binary floating precision");
                }
            }
            var paymentTotal = payments.stream().filter(r -> r.get("category").equals("合计")).findFirst().orElseThrow();
            money(paymentTotal.get("amount"),"130.10"); money(paymentTotal.get("actualAmount"),"20.02"); money(paymentTotal.get("remainingAmount"),"110.08");
            var invoiceTotal = ((List<Map<String,Object>>)method.invoke(service,"invoice")).stream().filter(r -> r.get("category").equals("合计")).findFirst().orElseThrow();
            money(invoiceTotal.get("amount"),"282.30"); money(invoiceTotal.get("actualAmount"),"85.59"); money(invoiceTotal.get("remainingAmount"),"196.71");
            var newActual = service.getMonthlyForecastRows("invoice",Map.of("completionGroup","done","forecastSource","newSign"));
            check(newActual.size()==4,"one contribution per matched invoice, not per forecast product");
            money(CrmDashboardServiceImpl.forecastTotal(newActual).get("amount"),"45.55");
            money(CrmDashboardServiceImpl.forecastTotal(service.getMonthlyForecastRows("invoice",Map.of("completionGroup","remaining","forecastSource","newSign","category","制度升级"))).get("amount"),"-17.96");
            check(newActual.stream().noneMatch(r -> "合同3".equals(r.get("contractNo"))),"completed signing without invoice match excluded");
            try (var scope = new CrmDashboardQueryScope("invoice",Map.of("dashboardUserId","1"))) {
                money(CrmDashboardServiceImpl.forecastTotal(service.getMonthlyForecastRows("invoice",Map.of("completionGroup","done","forecastSource","newSign"))).get("amount"),"3.33");
            }
            try { service.getMonthlyForecastRows("payment",Map.of("completionGroup","invalid")); throw new AssertionError("invalid completion group accepted"); }
            catch (com.ruoyi.common.exception.ServiceException expected) { check(expected.getMessage().contains("分组无效"),"invalid group explanation"); }
            try (var scope = new CrmDepartmentReportScope(Set.of(2L))) {
                money(CrmDashboardServiceImpl.forecastTotal(service.getMonthlyForecastRows("invoice",Map.of("completionGroup","done","forecastSource","newSign"))).get("amount"),"40");
                money(CrmDashboardServiceImpl.forecastTotal(service.getMonthlyForecastRows("payment",Map.of("completionGroup","done"))).get("amount"),"0");
                money(CrmDashboardServiceImpl.forecastTotal(service.getMonthlyForecastRows("payment",Map.of("completionGroup","remaining"))).get("amount"),"30");
            }
            var incomplete = invoice(107,"合同2"," ",2,"新签制度包"); completed.add(incomplete);
            try { service.getMonthlyForecastRows("invoice",Map.of("completionGroup","done")); throw new AssertionError("missing matched payable amount accepted"); }
            catch (com.ruoyi.common.exception.ServiceException expected) { check(expected.getMessage().contains("应付金额") && expected.getMessage().contains("107"),"matched amount error identifies field and record"); }
            finally { completed.remove(incomplete); }
            var businessPart = row(16,"xinqian","商务合同","1","1",1); businessPart.setContractNo("合同1"); records.add(businessPart);
            var businessInvoice = invoice(108,"合同1","6.66",1,"新签商务开票"); completed.add(businessInvoice);
            var mixed = (List<Map<String,Object>>)method.invoke(service,"invoice");
            money(mixed.stream().filter(r -> r.get("category").equals("标准维护")).findFirst().orElseThrow().get("actualAmount"),"45.59");
            money(mixed.stream().filter(r -> r.get("category").equals("商务款")).findFirst().orElseThrow().get("actualAmount"),"6.66");
            var mixedTotal = mixed.stream().filter(r -> r.get("category").equals("合计")).findFirst().orElseThrow();
            money(mixedTotal.get("amount"),"283.30"); money(mixedTotal.get("actualAmount"),"92.25"); money(mixedTotal.get("remainingAmount"),"191.05");
            for (var category : mixed) for (String group : List.of("done","remaining")) {
                var filters = new LinkedHashMap<String,String>(); filters.put("period","month"); filters.put("completionGroup",group);
                if (!category.get("category").equals("合计")) filters.put("category",category.get("category").toString());
                money(category.get(group.equals("done")?"actualAmount":"remainingAmount"),
                    CrmDashboardServiceImpl.forecastTotal(detail.getDetailRows("invoice","invoice_period_forecast",filters)).get("amount").toString());
            }
            var originalFirst = records.remove(0); records.add(originalFirst);
            var reordered = (List<Map<String,Object>>)method.invoke(service,"invoice");
            money(reordered.stream().filter(r -> r.get("category").equals("标准维护")).findFirst().orElseThrow().get("actualAmount"),"45.59");
            money(reordered.stream().filter(r -> r.get("category").equals("商务款")).findFirst().orElseThrow().get("actualAmount"),"6.66");
            var legacyInvoice = invoice(109,"合同1","1",1,""); completed.add(legacyInvoice);
            money(CrmDashboardServiceImpl.forecastTotal(service.getMonthlyForecastRows("invoice",Map.of("completionGroup","done","category","标准维护"))).get("amount"),"46.59");
            completed.remove(legacyInvoice);
            var otherInvoice = invoice(110,"合同1","2",1,"未知类型");
            otherInvoice.setDataJson(otherInvoice.getDataJson().replace("标准维护","历史自定义类别")); completed.add(otherInvoice);
            var withOther = (List<Map<String,Object>>)method.invoke(service,"invoice");
            var other = withOther.stream().filter(r -> r.get("category").equals("异常分类：历史自定义类别")).findFirst().orElseThrow();
            money(other.get("amount"),"0"); money(other.get("actualAmount"),"2"); money(other.get("remainingAmount"),"-2");
            completed.remove(otherInvoice);
            checkRemainingBalances(service, detail, records, completed, method);
            var missing = row(10,"xinqian","维护合同","1","1",1);
            missing.setDataJson("{\"合同类型\":\"维护合同\"}"); records.add(missing);
            try { service.getMonthlyForecastRows("contract",Map.of()); throw new AssertionError("missing amount must not become zero"); }
            catch (com.ruoyi.common.exception.ServiceException expected) { check(expected.getMessage().contains("未填写"),"missing amount explanation"); }
            System.out.println("PASS: mixed maintenance/business contracts, per-invoice type classification, reorder independence, product dedup, category fallback and actual-only rows; invoice/payment totals/details and numeric Excel.");
        } finally { SecurityContextHolder.clearContext(); }
    }

    private static void checkRemainingBalances(CrmDashboardServiceImpl service, CrmDashboardDetailServiceImpl detail,
        List<CrmForecastData> records, List<CrmCompletedData> completed, Method totals) throws Exception
    {
        var savedRecords = new ArrayList<>(records); var savedCompleted = new ArrayList<>(completed);
        try {
            records.clear(); completed.clear();
            var first = row(201,"xinqian","维护合同","60000","60000",1); first.setContractNo("ABC"); first.setCompleteStatus("已完成");
            var second = row(202,"xinqian","维护合同","40000","40000",1); second.setContractNo("ABC");
            var stockDone = row(203,"kaipiao_stock","维护","100","100",1); stockDone.setCompleteStatus("已完成");
            var stockPending = row(204,"kaipiao_stock","维护","200","200",1); stockPending.setCompleteStatus(null);
            var empty1 = row(205,"xinqian","维护合同","7","7",1); empty1.setContractNo("");
            var empty2 = row(206,"xinqian","维护合同","8","8",1); empty2.setContractNo(" ");
            records.addAll(List.of(first, second, stockDone, stockPending, empty1, empty2));
            completed.add(invoice(301,"ABC","50000",1,"新签维护"));
            completed.add(invoice(302,"ABC-1","999",1,"新签维护")); // 合同号不能按前缀匹配。
            var filters = Map.of("period","month","completionGroup","remaining");
            for (String viewingDay : List.of("12-08","12-17")) {
                var rows = detail.getDetailRows("invoice","invoice_period_forecast",filters);
                var abc = rows.stream().filter(r -> "ABC".equals(r.get("contractNo"))).toList();
                check(abc.size()==1, viewingDay + ": one balance per contract/category, no separate deduction rows");
                money(abc.get(0).get("amount"),"50000");
                var members = (List<Map<String,Object>>)abc.get(0).get("balanceDetails");
                check(members.size()==3,"two product forecasts and one invoice remain expandable");
                money(CrmDashboardServiceImpl.forecastTotal(members).get("amount"),"50000");
                check(rows.stream().noneMatch(r -> "kaipiao_stock/203".equals(r.get("sourceKey"))),"completed stock disappears");
                check(rows.size()==4,"pending stock and two separate empty-contract predictions retained");
                money(CrmDashboardServiceImpl.forecastTotal(rows).get("amount"),"50215");
                var total = ((List<Map<String,Object>>)totals.invoke(service,"invoice")).stream().filter(r -> "合计".equals(r.get("category"))).findFirst().orElseThrow();
                money(total.get("remainingAmount"),"50215");
                var json = new tools.jackson.databind.json.JsonMapper().writeValueAsString(Map.of("rows",rows));
                check(json.contains("balanceDetails") && json.contains("50000"),"HTTP serializer preserves balance and authorized source details");
                var bytes = new java.io.ByteArrayOutputStream();
                var output = new jakarta.servlet.ServletOutputStream() {
                    public boolean isReady() { return true; }
                    public void setWriteListener(jakarta.servlet.WriteListener listener) { }
                    public void write(int value) { bytes.write(value); }
                };
                var response = proxy(jakarta.servlet.http.HttpServletResponse.class,(p,m,a) -> m.getName().equals("getOutputStream") ? output : null);
                var columns = detail.getDetailColumns("invoice","invoice_period_forecast",filters);
                var headers = new ArrayList<>(columns.values());
                var values = rows.stream().map(r -> columns.keySet().stream().map(r::get).toList()).toList();
                com.ruoyi.common.utils.poi.ExcelUtil.exportTable(response,headers,
                    columns.keySet().stream().map(key -> key.equals("expectedDate") ? "date" : "auto").toList(), values);
                try (var workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
                    var sheet = workbook.getSheetAt(0); int column = headers.indexOf("剩余开票金额（元）");
                    for (int i=0;i<rows.size();i++) {
                        var cell = sheet.getRow(i+1).getCell(column);
                        check(cell.getCellType()==org.apache.poi.ss.usermodel.CellType.NUMERIC,"remaining detail/export stores native numbers");
                        money(BigDecimal.valueOf(cell.getNumericCellValue()), rows.get(i).get("amount").toString());
                    }
                    check(sheet.getRow(0).getLastCellNum()==headers.size(),"source metadata is not an Excel business column");
                }
            }
            completed.add(invoice(303,"ABC","50000",1,"新签维护"));
            check(service.getMonthlyForecastRows("invoice",filters).stream().noneMatch(r -> "ABC".equals(r.get("contractNo"))),"12-25: fully invoiced contract hidden");
            completed.add(invoice(304,"ABC","1",1,"新签商务开票"));
            var excess = service.getMonthlyForecastRows("invoice",filters).stream().filter(r -> "ABC".equals(r.get("contractNo"))).toList();
            check(excess.size()==1 && "商务款".equals(excess.get(0).get("category")),"actual-only category is retained separately");
            money(excess.get(0).get("amount"),"-1");
            completed.remove(completed.size()-1);
            completed.add(invoice(305,"ABC","1",1,"新签维护"));
            money(service.getMonthlyForecastRows("invoice",filters).stream().filter(r -> "ABC".equals(r.get("contractNo"))).findFirst().orElseThrow().get("amount"),"-1");
            check(detail.getDetailColumns("invoice","invoice_period_forecast",filters).get("amount").equals("剩余开票金额（元）"),"balance column/export header is explicit");
        } finally {
            records.clear(); records.addAll(savedRecords); completed.clear(); completed.addAll(savedCompleted);
        }
    }

    private static CrmForecastData row(long id,String sheet,String type,String predicted,String invoice,long owner) throws Exception
    {
        var row = new CrmForecastData(); row.setId(id); row.setForecastMonth(MONTH); row.setSheetType(sheet);
        row.setContractNo("合同"+id);
        row.setCustomerName("客户"+owner); row.setResponsibleUserId(owner); row.setResponsible("负责人"+owner);
        row.setProductModule(sheet.equals("xinqian")?"产品"+id:""); row.setPaymentRound(sheet.equals("xinqian")?"":"0123-"+id);
        row.setCompleteStatus(id==1?"已完成":"本月不可完成");
        var json = new LinkedHashMap<String,Object>(); json.put(sheet.equals("xinqian")?"合同类型":"款项类型",type);
        json.put("关注标识",id==1?"本月不可完成":"已完成");
        json.put("客户名称",row.getCustomerName()); json.put("客户经理",row.getResponsible());
        json.put("预测维护金额",predicted); json.put("预计开票金额",invoice); json.put("应付金额",invoice);
        json.put("预计签署时间","2020-01-01"); json.put("预计开票时间","2030-01-01");
        row.setDataJson(JSON.writeValueAsString(json)); return row;
    }
    private static CrmCompletedData invoice(long id,String contract,String payable,long owner,String type) throws Exception
    {
        var row = new CrmCompletedData(); row.setId(id); row.setSheetType("kaipiao"); row.setResponsibleUserId(owner);
        row.setDataJson(JSON.writeValueAsString(Map.of("合同编号",contract,"客户名称","客户"+owner,"开票责任人","负责人"+owner,
            "应付金额",payable,"开票金额","987654","回款笔次","笔次"+id,"实开票时间","2020-01-01","开票类型",type,"开票大类","标准维护")));
        return row;
    }
    private static void money(Object actual,String expected) { check(new BigDecimal(actual.toString()).compareTo(new BigDecimal(expected))==0,"amount "+actual+" != "+expected); }
    private static void check(boolean value,String message) { if(!value) throw new AssertionError(message); }
    private static void inject(Object object,String name,Object value) throws Exception { var field=object.getClass().getDeclaredField(name); field.setAccessible(true); field.set(object,value); }
    private static <T> T proxy(Class<T> type,InvocationHandler handler) { return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler)); }
}
