package com.ruoyi.system.controller;

import java.io.*;
import java.lang.reflect.*;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.impl.CrmForecastServiceImpl;

/** Run scripts/check-forecast-calculation.ps1; in-memory import/export, no database writes or server. */
public class CrmForecastCalculationCheck
{
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MONTH = YearMonth.now(CrmExcelDates.ZONE).toString();
    private static final List<CrmForecastData> STORED = new ArrayList<>();
    private static int writes;

    public static void main(String[] args) throws Exception
    {
        var admin = new SysUser(); admin.setUserId(1L); admin.setDeptId(201L);
        admin.setUserName("admin"); admin.setNickName("计算检查员"); admin.setStatus("0"); admin.setDelFlag("0"); admin.setRoles(List.of());
        var users = proxy(SysUserMapper.class, (p,m,a) -> admin);
        var customers = proxy(CrmCustomerMapper.class, (p,m,a) -> m.getName().equals("selectNamesByNameOrShortName")
            && !"检查客户".equals(a[0]) ? List.of() : List.of("检查客户"));
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", users); beans.registerSingleton("crmCustomerMapper", customers);
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new LoginUser(1L,201L,admin,Set.of("*:*:*")),null,List.of()));
        try
        {
            var service = new CrmForecastServiceImpl();
            inject(service,"userMapper",users); inject(service,"customerMapper",customers);
            inject(service,"uploadMapper",proxy(CrmForecastUploadMapper.class,(p,m,a) -> switch(m.getName()) {
                case "selectLatestByMonth" -> null;
                case "insertCrmForecastUpload" -> { ((CrmForecastUpload)a[0]).setId(1L); yield 1; }
                default -> 1;
            }));
            inject(service,"dataMapper",proxy(CrmForecastDataMapper.class,(p,m,a) -> switch(m.getName()) {
                case "deleteByMonth" -> { writes++; STORED.clear(); yield 1; }
                case "batchInsert" -> { writes++; for (var row : (List<CrmForecastData>)a[0]) { row.setId((long)STORED.size()+1); STORED.add(row); } yield 1; }
                case "selectByBusinessKey" -> STORED.stream().filter(r -> Objects.equals(r.getForecastMonth(),a[0])
                    && Objects.equals(r.getSheetType(),a[1]) && Objects.equals(r.getBusinessKey(),a[2])).findFirst().orElse(null);
                case "selectById" -> STORED.stream().filter(r -> Objects.equals(r.getId(),a[0])).findFirst().orElse(null);
                case "updateByBusinessKey" -> {
                    writes++;
                    CrmForecastData row = (CrmForecastData)a[0];
                    for (int i=0;i<STORED.size();i++) if (Objects.equals(STORED.get(i).getId(),row.getId())) STORED.set(i,row);
                    yield 1;
                }
                case "deleteDuplicatesByBusinessKey" -> 0;
                case "updateStatus" -> {
                    writes++;
                    CrmForecastData row = STORED.stream().filter(r -> Objects.equals(r.getId(),a[0])).findFirst().orElseThrow();
                    row.setCompleteStatus((String)a[1]);
                    Map<String,Object> json = JSON.readValue(row.getDataJson(),Map.class);
                    json.remove("完成情况"); json.remove("完成情况(系统)"); json.remove("关注标识");
                    row.setDataJson(JSON.writeValueAsString(json));
                    yield 1;
                }
                case "selectByMonth", "selectByMonthAndSheet" -> STORED.stream()
                    .filter(r -> !m.getName().equals("selectByMonthAndSheet") || r.getSheetType().equals(a[2]))
                    .map(r -> JSON.convertValue(r,CrmForecastData.class)).toList();
                default -> throw new AssertionError(m.getName());
            }));
            var controller = new CrmForecastController(); inject(controller,"forecastService",service);
            formulaCases(service);
            roundTrip(service,controller);
            manualRows(service,controller);
            statusRoundTrip(service,controller);
            admin.setUserId(108L);
            rejected(() -> controller.createRow(new CrmForecastController.ForecastRowRequest(MONTH,"xinqian",row())),"仅组长及以上");
            admin.setUserId(1L);
            System.out.println("PASS: Excel formula samples, limits, contract types, shared reads, summary and actual export/edit/import; text/numeric/formula/blank/leap/invalid dates and headers");
        }
        finally { SecurityContextHolder.clearContext(); }
    }

    private static void formulaCases(CrmForecastServiceImpl service) throws Exception
    {
        var calculate = CrmForecastServiceImpl.class.getDeclaredMethod("calculateXinqian",Map.class,CrmForecastData.class);
        calculate.setAccessible(true);
        Map<String,Object> row = row();
        var data = new CrmForecastData();
        calculate.invoke(service,row,data);
        near(row.get("年度维护占比"),"0.502747252747253"); near(data.getIncome(),"28301.8867924528");
        check(row.get("年初日期").equals("2026-01-01"),"default year start");
        row.put("维护开始时间","2026-09-01"); row.put("预测维护金额","90000"); row.put("预计开票金额","90000");
        calculate.invoke(service,row,data); near(data.getIncome(),"28224.1343562098");
        for (String start : List.of("2025-12-31","2026-01-01","2026-12-31","2027-01-01")) {
            row.put("维护开始时间",start); calculate.invoke(service,row,data);
            near(row.get("年度维护占比"),start.compareTo("2026-01-01") <= 0 ? "1" : "0");
        }
        row.put("维护开始时间","2026-07-01"); row.put("年初日期","2026-02-01");
        calculate.invoke(service,row,data); near(row.get("年度维护占比"),"0.549549549549550");
        row.put("维护开始时间",""); calculate.invoke(service,row,data);
        check(row.get("年度维护占比") == null && data.getIncome() == null,"missing inputs stay blank");
        for (String type : List.of("商务合同","工单合同","制度包")) {
            row.put("合同类型",type); row.put("全年可确认收入","123.45");
            calculate.invoke(service,row,data); near(data.getIncome(),"123.45");
        }
        row.put("合同类型","维护合同"); row.put("年度日期","2028-12-31"); row.put("维护开始时间","2028-02-29"); row.remove("年初日期");
        calculate.invoke(service,row,data); near(row.get("年度维护占比"),"0.838356164383562");
        row.put("年初日期","2028-12-31");
        rejected(() -> calculate.invoke(service,row,data),"必须晚于");
    }

    private static void roundTrip(CrmForecastServiceImpl service, CrmForecastController controller) throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook())
        {
            for (String type : List.of("xinqian","kaipiao_stock","huikuan_stock")) {
                Sheet sheet = workbook.createSheet(type.equals("xinqian") ? "预测新签" : type.equals("kaipiao_stock") ? "预测存量开票" : "预测存量回款");
                Row header = sheet.createRow(0); var columns = service.getSheetColumns(type);
                for (int c=0;c<columns.size();c++) header.createCell(c).setCellValue(columns.get(c).get("title"));
                if (type.equals("xinqian")) {
                    Row values = sheet.createRow(1); Map<String,Object> input = row();
                    for (int c=0;c<columns.size();c++) values.createCell(c).setCellValue(String.valueOf(input.getOrDefault(columns.get(c).get("title"),"")));
                }
            }
            importWorkbook(service,workbook); near(STORED.get(0).getIncome(),"28301.8867924528");
        }
        // Existing JSON has no helper and stale computed values: shared reads must recalculate without writing it.
        Map<String,Object> legacy = row(); legacy.put("预计维护金额",legacy.remove("预测维护金额"));
        STORED.get(0).setDataJson(JSON.writeValueAsString(legacy)); STORED.get(0).setIncome(new BigDecimal("999"));
        int beforeReads = writes;
        near(service.getSheetData(1L,MONTH,"xinqian",null,null).get(0).getIncome(),"28301.8867924528");
        check(writes == beforeReads && STORED.get(0).getIncome().intValue()==999,"read has no persistent writes");
        var summary = CrmForecastServiceImpl.class.getDeclaredMethod("summarizeXinqian",Long.class,String.class,List.class,List.class);
        summary.setAccessible(true);
        near(((List<?>)((Map<?,?>)summary.invoke(service,1L,MONTH,null,null)).get("total")).get(2),"28301.8867924528");
        // Use new header for round-trip; legacy alias remains supported on reads only.
        STORED.get(0).setDataJson(JSON.writeValueAsString(row()));
        var bytes = new ByteArrayOutputStream();
        var output = new jakarta.servlet.ServletOutputStream() {
            public void write(int b) { bytes.write(b); }
            public boolean isReady() { return true; }
            public void setWriteListener(jakarta.servlet.WriteListener listener) {}
        };
        controller.export(MONTH,null,null,proxy(HttpServletResponse.class,(p,m,a) -> m.getName().equals("getOutputStream") ? output : null));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray())))
        {
            Sheet sheet = workbook.getSheetAt(0); int helper = column(sheet,"年初日期");
            check(column(sheet,"预测填报时间") == sheet.getRow(0).getLastCellNum()-1,"reporting time is last export column");
            check(helper == column(sheet,"预测填报时间")-1,"helper stays before reporting time");
            check(service.getSheetColumns("xinqian").stream().anyMatch(c -> c.get("title").equals("年初日期") && "true".equals(c.get("hidden")) && "date".equals(c.get("type"))),"helper UI/date metadata");
            var pivotFields = (List<Map<String,String>>)controller.pivotFields("xinqian").get("data");
            check(pivotFields.stream().noneMatch(c -> c.get("field").equals("年初日期")),"helper excluded from pivot UI");
            Cell date = sheet.getRow(1).getCell(helper);
            check(date.getCellType()==CellType.NUMERIC && date.getCellStyle().getDataFormatString().equals("yyyy-mm-dd"),"native Excel helper date");
            check(sheet.getRow(1).getCell(column(sheet,"全年可确认收入")).getCellType()==CellType.NUMERIC,"numeric calculated income");
            date.setBlank(); importWorkbook(service,workbook);
            check(json().get("年初日期").equals("2026-01-01"),"blank helper defaults on reimport");
            date.setCellValue("2026/2/1 13:45"); importWorkbook(service,workbook);
            check(json().get("年初日期").equals("2026-02-01 13:45:00.000"),"timestamp preserved");
            near(json().get("年度维护占比"),String.valueOf(183d/(333d-13.75/24)));
            date.setCellFormula("DATE(2026,2,1)"); importWorkbook(service,workbook); near(json().get("年度维护占比"),"0.549549549549550");
            date.setBlank(); date.setCellValue("2027-02-29"); int before = writes;
            rejected(() -> importWorkbook(service,workbook),"第2行"); check(writes==before,"invalid date causes no replacement");
            date.setCellFormula("DATE(2026,1,1)");
            sheet.getRow(0).getCell(column(sheet,"全年可确认收入")).setCellValue("忽略的旧收入");
            importWorkbook(service,workbook); near(STORED.get(0).getIncome(),"28301.8867924528");
            sheet.getRow(0).getCell(column(sheet,"合同编号")).setCellValue("错误表头"); before = writes;
            rejected(() -> importWorkbook(service,workbook),"缺少表头【合同编号】"); check(writes==before,"header failure causes no replacement");
        }
    }

    private static void manualRows(CrmForecastServiceImpl service, CrmForecastController controller) throws Exception
    {
        STORED.clear();
        for (String type : List.of("xinqian","kaipiao_stock","huikuan_stock")) {
            var columns = service.getSheetColumns(type);
            check(columns.get(columns.size()-1).get("title").equals("预测填报时间"),"last column in every sheet");
            if (type.equals("xinqian")) check(columns.stream().filter(c -> c.get("title").equals("合同类型"))
                .allMatch(c -> c.get("options").equals("维护合同,制度合同,商务合同")),"contract type options");
            var values = new LinkedHashMap<String,Object>();
            values.put("客户经理","计算检查员"); values.put("客户名称","检查客户");
            values.put("预测填报时间","月初预测");
            if (type.equals("xinqian")) {
                values.put("产品模块","新增产品"); values.put("合同类型","维护合同"); values.put("预测维护金额","100.00");
                values.put("预计开票金额","100"); values.put("维护开始时间","2026-07-01"); values.put("年度日期","2026-12-31");
            } else { values.put("回款笔次","0123"); values.put("应付金额","12.30"); values.put("款项类型","维护"); }
            int previous = STORED.size();
            check(controller.createRow(new CrmForecastController.ForecastRowRequest(MONTH,type,values)).get("code").equals(200),"create active sheet");
            check(STORED.size()==previous+1,"create keeps all existing rows");
            var saved = STORED.get(previous);
            check(saved.getSheetType().equals(type) && saved.getForecastMonth().equals(MONTH),"month and sheet persist");
            check(JSON.readValue(saved.getDataJson(),Map.class).get("预测填报时间").equals("月初预测"),"reporting time persists");
            if (type.equals("xinqian")) check(saved.getIncome()!=null,"reuse signing calculation");
            else check(saved.getPaymentRound().equals("0123"),"preserve number text");
            int beforeReject = writes;
            rejected(() -> controller.createRow(new CrmForecastController.ForecastRowRequest(MONTH,type,values)),"相同业务主键");
            values.put("预测填报时间","错误选项");
            rejected(() -> controller.createRow(new CrmForecastController.ForecastRowRequest(MONTH,type,values)),"月初预测或月中预测");
            check(writes==beforeReject,"invalid and duplicate creates do not write");
            values.put("预测填报时间","");
            if (type.equals("xinqian")) {
                for (String invalid : List.of("制度包","工单合同","维护","未知类型")) {
                    values.put("合同类型",invalid);
                    rejected(() -> controller.createRow(new CrmForecastController.ForecastRowRequest(MONTH,type,values)),"仅可选择维护合同、制度合同、商务合同");
                }
                values.put("合同类型","维护合同");
            }
            rejected(() -> controller.createRow(new CrmForecastController.ForecastRowRequest(YearMonth.parse(MONTH).minusMonths(2).toString(),type,values)),"新增期限");
            rejected(() -> controller.createRow(new CrmForecastController.ForecastRowRequest(MONTH,"invalid",values)),"有效的预测工作表");
            controller.updateRow(Map.of("id",saved.getId(),"customerName","检查客户","productModule",Objects.toString(saved.getProductModule(),""),"reportingTime","月中预测"));
            check(JSON.readValue(saved.getDataJson(),Map.class).get("预测填报时间").equals("月中预测"),"edit reporting time");
            controller.updateRow(Map.of("id",saved.getId(),"customerName","检查客户","productModule",Objects.toString(saved.getProductModule(),""),"reportingTime",""));
            check(JSON.readValue(saved.getDataJson(),Map.class).get("预测填报时间").equals(""),"clear reporting time");
            values.put("客户名称","未登记客户");
            rejected(() -> controller.createRow(new CrmForecastController.ForecastRowRequest(MONTH,type,values)),"未在客户管理中登记");
            values.put("客户名称","检查客户"); values.put(type.equals("xinqian") ? "预测维护金额" : "应付金额","非数字");
            rejected(() -> controller.createRow(new CrmForecastController.ForecastRowRequest(MONTH,type,values)),"必须为数字");
            String stage = previous==0 ? "月初预测" : previous==1 ? "月中预测" : "";
            controller.updateRow(Map.of("id",saved.getId(),"customerName","检查客户","productModule",Objects.toString(saved.getProductModule(),""),"reportingTime",stage));
            if (type.equals("xinqian")) {
                for (String contract : List.of("制度合同","商务合同","维护合同")) {
                    controller.updateRow(Map.of("id",saved.getId(),"customerName","检查客户","productModule","新增产品","contractType",contract));
                    check(saved.getCategory().equals(contract) && saved.getBusinessKey().contains("||"+contract+"||"),"contract type edit updates signing key");
                }
                rejected(() -> controller.updateRow(Map.of("id",saved.getId(),"customerName","检查客户","productModule","新增产品","contractType","制度包")),"合同类型仅可选择");
            } else {
                for (String payment : List.of("项目尾款","商务","制度包","维护")) {
                    controller.updateRow(Map.of("id",saved.getId(),"customerName","检查客户","paymentType",payment));
                    check(saved.getCategory().equals(payment),"payment type edits keep financial category current");
                }
                rejected(() -> controller.updateRow(Map.of("id",saved.getId(),"customerName","检查客户","paymentType","商务款")),"款项类型仅可选择");
            }
        }
        var bytes = new ByteArrayOutputStream();
        var output = new jakarta.servlet.ServletOutputStream() {
            public void write(int b) { bytes.write(b); }
            public boolean isReady() { return true; }
            public void setWriteListener(jakarta.servlet.WriteListener listener) {}
        };
        controller.export(MONTH,null,null,proxy(HttpServletResponse.class,(p,m,a) -> m.getName().equals("getOutputStream") ? output : null));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
            for (int i=0;i<3;i++) {
                Sheet sheet = workbook.getSheetAt(i); int col = column(sheet,"预测填报时间");
                check(col==sheet.getRow(0).getLastCellNum()-1,"all exported sheets end with reporting time");
                String field = i==0 ? "合同类型" : "款项类型";
                String[] allowed = i==0 ? new String[]{"维护合同","制度合同","商务合同"} : new String[]{"项目尾款","维护","制度包","商务"};
                var validation = sheet.getDataValidations().stream().filter(rule ->
                    Arrays.equals(rule.getValidationConstraint().getExplicitListValues(),allowed)).findFirst().orElseThrow();
                check(validation.getShowErrorBox() && validation.getErrorStyle()==DataValidation.ErrorStyle.STOP
                    && !validation.getEmptyCellAllowed(),"Excel types must use STOP validation and disallow blank types");
                check(validation.getErrorBoxText()!=null && validation.getErrorBoxText().contains(field),"Excel type error identifies field");
                check(Arrays.stream(validation.getRegions().getCellRangeAddresses()).anyMatch(range ->
                    range.getFirstRow()==1 && range.getLastRow()==1048575 && range.getFirstColumn()==column(sheet,field)
                        && range.getLastColumn()==column(sheet,field)),"validation covers existing and newly appended Excel rows");
                sheet.getRow(1).getCell(col).setCellValue(i==0 ? "月中预测" : "月初预测");
            }
            importWorkbook(service,workbook);
            for (int i=0;i<3;i++) check(JSON.readValue(STORED.get(i).getDataJson(),Map.class).get("预测填报时间")
                .equals(i==0 ? "月中预测" : "月初预测"),"reporting time export/edit/reimport in all sheets");
            for (int i=0;i<3;i++) {
                Sheet sheet = workbook.getSheetAt(i); String field = i==0 ? "合同类型" : "款项类型";
                Cell typeCell = sheet.getRow(1).getCell(column(sheet,field)); String original = typeCell.getStringCellValue();
                for (String invalid : List.of("", "  ", "非法类型")) {
                    typeCell.setCellValue(invalid); int before = writes;
                    rejected(() -> importWorkbook(service,workbook),field);
                    check(writes==before,"blank/invalid type must not replace current monthly data");
                }
                typeCell.setCellValue(original);
            }
            Sheet stock = workbook.getSheetAt(1); Cell payment = stock.getRow(1).getCell(column(stock,"款项类型"));
            payment.setCellValue("商务款"); int beforePayment = writes;
            rejected(() -> importWorkbook(service,workbook),"仅可选择项目尾款、维护、制度包、商务");
            check(writes==beforePayment,"invalid payment type cannot replace data"); payment.setCellValue("商务");
            Sheet first = workbook.getSheetAt(0); int stageCol = column(first,"预测填报时间");
            first.getRow(1).getCell(stageCol).setCellValue("错误枚举"); int before = writes;
            rejected(() -> importWorkbook(service,workbook),"预测填报时间"); check(before==writes,"invalid enum cannot replace data");
            for (Sheet sheet : workbook) sheet.getRow(0).removeCell(sheet.getRow(0).getCell(column(sheet,"预测填报时间")));
            importWorkbook(service,workbook);
            check(STORED.stream().allMatch(row -> !row.getDataJson().contains("月初预测") && !row.getDataJson().contains("月中预测")),"legacy templates may omit optional reporting time");
        }
        System.out.println("PASS: three manual forecast sheets, month, existing rows, business keys, reporting time options/edit/clear and calculated income.");
    }

    private static Map<String,Object> row() {
        var row = new LinkedHashMap<String,Object>();
        row.put("客户经理","计算检查员"); row.put("客户名称","检查客户"); row.put("产品模块","检查产品");
        row.put("合同类型","维护合同"); row.put("合同编号","CHECK-1"); row.put("预计开票金额","30000");
        row.put("预测维护金额","60000"); row.put("维护开始时间","2026-07-01"); row.put("年度日期","2026-12-31");
        row.put("全年可确认收入","999"); row.put("年度维护占比","999"); return row;
    }

    private static void statusRoundTrip(CrmForecastServiceImpl service, CrmForecastController controller) throws Exception
    {
        for (CrmForecastData row : STORED) {
            controller.updateStatus(Map.of("id",row.getId(),"status","本月不可完成"));
            Map<String,Object> legacy = JSON.readValue(row.getDataJson(),Map.class);
            legacy.put("完成情况","预计可完成"); legacy.put("完成情况(系统)","预测本月完成");
            legacy.put("关注标识","已完成");
            row.setDataJson(JSON.writeValueAsString(legacy));
        }
        var bytes = new ByteArrayOutputStream();
        var output = new jakarta.servlet.ServletOutputStream() {
            public void write(int b) { bytes.write(b); }
            public boolean isReady() { return true; }
            public void setWriteListener(jakarta.servlet.WriteListener listener) {}
        };
        controller.export(MONTH,null,null,proxy(HttpServletResponse.class,(p,m,a) -> m.getName().equals("getOutputStream") ? output : null));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
            for (Sheet sheet : workbook) {
                check(java.util.stream.StreamSupport.stream(sheet.getRow(0).spliterator(),false)
                    .filter(cell -> cell.getStringCellValue().startsWith("完成情况")).count()==1,"only one exported status column");
                check(column(sheet,"完成情况")==0,"status first, matching UI");
                check(java.util.stream.StreamSupport.stream(sheet.getRow(0).spliterator(),false)
                    .noneMatch(cell -> cell.getStringCellValue().equals("关注标识")),"no obsolete focus in export");
                check(sheet.getRow(1).getCell(0).getStringCellValue().equals("本月不可完成"),"export current database status");
                String type = List.of("xinqian","kaipiao_stock","huikuan_stock").get(workbook.getSheetIndex(sheet));
                var fields = (List<Map<String,String>>)controller.pivotFields(type).get("data");
                check(fields.stream().filter(field -> "完成情况".equals(field.get("field"))).count()==1,"one pivot status");
                check(fields.stream().noneMatch(field -> "关注标识".equals(field.get("field"))),"no obsolete focus in pivot");
                check(service.getSheetData(1L,MONTH,type,null,null).stream().noneMatch(row -> row.getDataJson().contains("关注标识")),"legacy focus excluded from sheet reads");
            }
            importWorkbook(service,workbook);
            check(STORED.stream().allMatch(row -> "本月不可完成".equals(row.getCompleteStatus())),"manual status survives export/reimport");
            for (Sheet sheet : workbook) sheet.getRow(1).getCell(0).setBlank();
            importWorkbook(service,workbook);
            check(STORED.stream().allMatch(row -> "本月不可完成".equals(row.getCompleteStatus())),"blank status preserves existing rows before full replacement");
            var parseSheet = CrmForecastServiceImpl.class.getDeclaredMethod("parseSheet",Sheet.class,String.class,String.class,String.class,Set.class,Set.class);
            parseSheet.setAccessible(true);
            var saveRows = CrmForecastServiceImpl.class.getDeclaredMethod("saveImportedRows",List.class,boolean.class,Set.class);
            saveRows.setAccessible(true);
            for (Sheet sheet : workbook) {
                String type = List.of("xinqian","kaipiao_stock","huikuan_stock").get(workbook.getSheetIndex(sheet));
                for (String status : List.of("","已完成","本月不可完成")) {
                    sheet.getRow(1).getCell(0).setCellValue(status);
                    var rows = (List<CrmForecastData>)parseSheet.invoke(service,sheet,type,"incremental",MONTH,Set.of(1L),Set.of("检查客户"));
                    int[] result = (int[])saveRows.invoke(service,rows,false,Set.of(1L));
                    check(result[0]==0 && result[1]==1 && STORED.size()==3,"incremental same-key updates do not add/delete other rows");
                    check(rows.get(0).getCompleteStatus().equals(status.isEmpty() ? "本月不可完成" : status),"incremental blank preserves and explicit status updates");
                }
                sheet.getRow(1).getCell(0).setBlank();
            }
            STORED.clear(); importWorkbook(service,workbook);
            check(STORED.stream().allMatch(row -> "预测本月完成".equals(row.getCompleteStatus())),"blank status defaults only on new rows");
            for (String status : List.of("已完成","本月不可完成","预测本月完成")) {
                for (Sheet sheet : workbook) sheet.getRow(1).getCell(0).setCellValue(status);
                importWorkbook(service,workbook);
                check(STORED.stream().allMatch(row -> status.equals(row.getCompleteStatus())),"Excel can change every status: "+status);
                check(STORED.stream().noneMatch(row -> row.getDataJson().contains("完成情况")),"status is not stored twice in JSON");
            }
            for (Sheet sheet : workbook) {
                int focus = sheet.getRow(0).getLastCellNum();
                sheet.getRow(0).createCell(focus).setCellValue("关注标识");
                sheet.getRow(1).createCell(focus).setCellValue("已完成");
                sheet.getRow(1).getCell(0).setCellValue("未知状态"); int before = writes;
                rejected(() -> importWorkbook(service,workbook),"第 2 行"); check(writes==before,"invalid status must not replace data");
                sheet.getRow(1).getCell(0).setCellValue("预测本月完成");
                int old = sheet.getRow(0).getLastCellNum();
                sheet.getRow(0).createCell(old).setCellValue("完成情况(系统)");
                sheet.getRow(1).createCell(old).setCellValue("本月不可完成");
            }
            importWorkbook(service,workbook);
            check(STORED.stream().allMatch(row -> "本月不可完成".equals(row.getCompleteStatus())),"legacy export authoritative status wins over stale raw column");
            check(STORED.stream().noneMatch(row -> row.getDataJson().contains("关注标识")),"legacy focus is discarded on import");
            for (Sheet sheet : workbook) {
                sheet.getRow(0).removeCell(sheet.getRow(0).getCell(0));
                sheet.getRow(0).removeCell(sheet.getRow(0).getCell(sheet.getRow(0).getLastCellNum()-1));
            }
            importWorkbook(service,workbook);
            check(STORED.stream().allMatch(row -> "本月不可完成".equals(row.getCompleteStatus())),"missing optional status preserves existing records");
            STORED.clear(); importWorkbook(service,workbook);
            check(STORED.stream().allMatch(row -> "预测本月完成".equals(row.getCompleteStatus())),"legacy focus cannot set completion status on new rows");
            for (CrmForecastData row : STORED) controller.updateStatus(Map.of("id",row.getId(),"status","本月不可完成"));
        }
        var upload = new CrmCompletedUpload(); upload.setId(50L); upload.setFileName("actual.xlsx");
        String actualDate = MONTH+"-01";
        inject(service,"completedService",proxy(com.ruoyi.system.service.ICrmCompletedService.class,(p,m,a) -> {
            if (m.getName().equals("getLatestCurrentUpload")) return upload;
            if (!m.getName().equals("getSheetData")) throw new AssertionError(m.getName());
            Map<String,Object> json = switch((String)a[1]) {
                case "xinqian_standard" -> Map.of("客户名称","检查客户","产品名称","新增产品","合同编号","CHECK-1","签署时间",actualDate);
                case "kaipiao" -> Map.of("回款笔次","0123","实开票时间",actualDate,"ERP登记日期",YearMonth.parse(MONTH).minusMonths(1)+"-01");
                case "huikuan" -> Map.of("回款笔次","0123","合同编号","","实回款时间",actualDate);
                default -> Map.of();
            };
            if (json.isEmpty()) return List.of();
            var row = new CrmCompletedData(); row.setDataJson(JSON.writeValueAsString(json)); return List.of(row);
        }));
        check(service.syncCompleted(1L,MONTH).get("matched").equals(3),"actual facts override cannot in all three sheets");
        check(STORED.stream().allMatch(row -> "已完成".equals(row.getCompleteStatus())),"all matched statuses become done");
        check(STORED.stream().noneMatch(row -> row.getDataJson().contains("关注标识")),"completion sync never recreates focus status");
        check(service.syncCompleted(1L,MONTH).get("matched").equals(0),"repeated sync does not rewrite completed rows");
        for (CrmForecastData row : STORED) {
            controller.updateStatus(Map.of("id",row.getId(),"status","本月不可完成"));
            row.setCustomerName("未匹配客户"); row.setPaymentRound("未匹配笔次");
        }
        check(service.syncCompleted(1L,MONTH).get("matched").equals(0),"unmatched records retain status");
        check(STORED.stream().allMatch(row -> "本月不可完成".equals(row.getCompleteStatus())),"no automatic fallback for unmatched records");
        System.out.println("PASS: single status, manual/Excel edits, blank/missing/default/invalid imports, legacy exports, actual-completion sync including cannot, repeat/unmatched sync.");
    }
    private static Map<String,Object> json() throws Exception { return JSON.readValue(STORED.get(0).getDataJson(),Map.class); }
    private static int column(Sheet sheet,String name) { for (Cell cell:sheet.getRow(0)) if(name.equals(cell.getStringCellValue())) return cell.getColumnIndex(); throw new AssertionError(name); }
    private static void importWorkbook(CrmForecastServiceImpl service,Workbook workbook) throws Exception {
        var bytes = new ByteArrayOutputStream(); workbook.write(bytes);
        MultipartFile file = proxy(MultipartFile.class,(p,m,a) -> switch(m.getName()) {
            case "getInputStream" -> new ByteArrayInputStream(bytes.toByteArray());
            case "getOriginalFilename" -> "forecast-check.xlsx";
            default -> null;
        });
        service.importData(file,MONTH,1L,"计算检查员",201L);
    }
    private static void near(Object actual,String expected) { check(actual!=null && new BigDecimal(actual.toString()).subtract(new BigDecimal(expected)).abs().compareTo(new BigDecimal("0.00000001"))<0,"expected "+expected+", actual "+actual); }
    private static void check(boolean valid,String label) { if(!valid) throw new AssertionError(label); }
    private interface Action { void run() throws Exception; }
    private static void rejected(Action action,String text) throws Exception {
        try { action.run(); } catch(Exception error) {
            Throwable cause = error instanceof InvocationTargetException ? error.getCause() : error;
            check(cause.getMessage().contains(text),"expected error "+text+", got "+cause); return;
        }
        throw new AssertionError("expected rejection: "+text);
    }
    private static void inject(Object target,String name,Object value) throws Exception { Field f=target.getClass().getDeclaredField(name); f.setAccessible(true); f.set(target,value); }
    private static <T> T proxy(Class<T> type,InvocationHandler handler) { return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler)); }
}
