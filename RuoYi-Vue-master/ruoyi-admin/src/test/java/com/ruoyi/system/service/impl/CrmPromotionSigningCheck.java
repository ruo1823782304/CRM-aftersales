package com.ruoyi.system.service.impl;

import static com.ruoyi.system.service.impl.CrmDashboardChapter3Check.*;
import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.sql.DriverManager;
import java.util.*;
import java.util.regex.Pattern;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.poi.*;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.controller.CrmBusinessPromotionController;
import com.ruoyi.system.domain.CrmBusinessPromotion;
import com.ruoyi.system.domain.vo.CrmFieldMaintenance;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmBusinessPromotionService;
import com.ruoyi.system.utils.*;

/** Run scripts/check-promotion-signing.ps1; SQL fixtures are connection-local temporary tables. */
public class CrmPromotionSigningCheck {
    public static void main(String[] args) throws Exception {
        var source = new CrmBusinessPromotion();
        source.setPublicationName("自检发文"); source.setCustomerName("自检客户"); source.setProductName("自检产品");
        source.setServiceManager("自检经理"); source.setNotificationDate(new Date());
        source.setIsBusinessCustomer("否"); source.setProgress("已联系");
        for (String status : List.of("停止跟进", "商务跟进", "客服跟进", "已签署预售", "已签署合同")) {
            source.setFollowStatus(status);
            source.setIsContractSigned("是"); source.setContractNo("自检合同");
            new CrmBusinessPromotionServiceImpl().validateDraft(source);
            var errors = CrmWeeklyDataValidator.validate("business_promotion", List.of(source));
            require(errors.isEmpty() != "客服跟进".equals(status), "conditional weekly requirement: " + status);
            if (!errors.isEmpty()) require(errors.get(0).contains("预计签署时间"), "specific missing date error");
        }
        source.setFollowStatus("客服跟进"); source.setExpectedSignDate(CrmExcelDates.parse("2026-12-04 14:35", "预计签署时间"));
        require(CrmWeeklyDataValidator.validate("business_promotion", List.of(source)).isEmpty(), "filled weekly date");
        excel(source);
        if (!List.of(args).contains("--excel-only")) database();
        System.out.println("PASS promotion signing: weekly validation, page/template/export headers and date round-trip" + (List.of(args).contains("--excel-only") ? " (no database)" : ", SQL source/scope/amount/ranges"));
    }

    static void excel(CrmBusinessPromotion source) throws Exception {
        var user = new SysUser(); user.setUserId(1L); user.setUserName("admin"); user.setNickName("自检经理");
        user.setStatus("0"); user.setDelFlag("0");
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class},
            (p,m,a) -> m.getReturnType() == SysUser.class ? user : null));
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(1L,100L,user,Set.of()),null));
        var request = (jakarta.servlet.http.HttpServletRequest)Proxy.newProxyInstance(jakarta.servlet.http.HttpServletRequest.class.getClassLoader(),
            new Class<?>[]{jakarta.servlet.http.HttpServletRequest.class}, (p,m,a) -> null);
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(new org.springframework.web.context.request.ServletRequestAttributes(request));
        var catalog = com.alibaba.fastjson2.JSON.parseArray(Files.readString(Path.of(
            "RuoYi-Vue-master/ruoyi-system/src/main/resources/crm/field-maintenance-catalog.json")), CrmFieldMaintenance.Table.class);
        var fields = catalog.stream().filter(t -> t.key.equals("businessPromotion")).findFirst().orElseThrow().fields;
        new CrmFieldWorkbookHook().setApplicationContext(new StaticApplicationContext() {
            @Override public void publishEvent(Object event) {
                if (event instanceof CrmFieldWorkbookHook.Export e) CrmFieldWorkbookRules.apply(e.workbook(),fields,e.sheet());
                if (event instanceof CrmFieldWorkbookHook.Import e) CrmFieldWorkbookRules.normalizeImport(e.workbook(),fields);
            }
        });
        var controller = new CrmBusinessPromotionController(); var imported = new ArrayList<CrmBusinessPromotion>();
        var service = Proxy.newProxyInstance(ICrmBusinessPromotionService.class.getClassLoader(), new Class<?>[]{ICrmBusinessPromotionService.class},
            (p,m,a) -> {
                if (m.getName().equals("selectList")) return List.of(source, new CrmBusinessPromotion());
                if (m.getName().equals("importUpsert")) { imported.add((CrmBusinessPromotion)a[0]); return 1; }
                throw new AssertionError(m.getName());
            });
        var field = controller.getClass().getDeclaredField("service"); field.setAccessible(true); field.set(controller,service);
        var page = Files.readString(Path.of("frontend/src/pages/BusinessPromotion/List.tsx"));
        var matcher = Pattern.compile("title: '([^']+)', dataIndex: '([^']+)'").matcher(page);
        var pageHeaders = new ArrayList<String>(); while (matcher.find()) pageHeaders.add(matcher.group(1));
        try {
            for (boolean renamed : new boolean[]{false,true}) {
                if (renamed) fields.stream().filter(f -> f.key.equals("expectedSignDate")).forEach(f -> f.label = "自检签署时间");
                for (boolean template : new boolean[]{false,true}) {
                    var bytes = new ByteArrayOutputStream();
                    if (template) controller.importTemplate(response(bytes));
                    else controller.export(response(bytes),new CrmBusinessPromotion(),null);
                    try (var wb = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
                        var sheet = wb.getSheetAt(0); var headers = new ArrayList<String>();
                        for (var cell : sheet.getRow(0)) headers.add(cell.getStringCellValue());
                        require(!headers.contains("推广类型"), "removed promotion type must not return in export/template");
                        var expected = pageHeaders.stream().filter(h -> !template || !List.of("最近跟进日期","下次联络日期","后续联络计划").contains(h))
                            .map(h -> renamed && h.equals("预计签署时间") ? "自检签署时间" : h).toList();
                        require(headers.equals(expected), "page/template/export headers: " + headers);
                        int dateColumn = headers.indexOf(renamed ? "自检签署时间" : "预计签署时间");
                        for (int r : List.of(1,2)) {
                            var cell = sheet.getRow(r).getCell(dateColumn);
                            require(cell != null && DateUtil.isADateFormat(cell.getCellStyle().getDataFormat(),cell.getCellStyle().getDataFormatString()), "filled/blank date style");
                        }
                        if (!template) require(sheet.getRow(1).getCell(dateColumn).getCellType() == CellType.NUMERIC, "native Excel date");
                        // Re-import a filled originally blank row, preserving time precision for text, numeric and formulas.
                        sheet.removeRow(sheet.getRow(1)); var row = sheet.getRow(2);
                        for (String key : List.of("发文名称","客户经理","客户名称","产品名称"))
                            row.createCell(headers.indexOf(key)).setCellValue(key + "自检");
                        for (String input : List.of("2096/2/28 14:35", "2096-02-29 09:10", "numeric", "formula", "", "2096-02-30")) {
                            var date = row.getCell(dateColumn); date.setBlank();
                            if (input.equals("numeric") || input.equals("formula")) {
                                double serial = DateUtil.getExcelDate(java.time.LocalDateTime.of(2096,2,29,9,10));
                                if (input.equals("numeric")) date.setCellValue(serial);
                                else { date.setCellFormula(Double.toString(serial)); wb.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(date); }
                            } else date.setCellValue(input);
                            bytes.reset(); wb.write(bytes); int before = imported.size();
                            try {
                                controller.importData(file(bytes.toByteArray()));
                                require(!input.equals("2096-02-30"), "invalid date accepted");
                                require(imported.size() == before + 1, "actual import completed");
                                var parsed = imported.get(before).getExpectedSignDate();
                                if (input.isEmpty()) require(parsed == null, "optional blank date");
                                else {
                                    var expectedDate = CrmExcelDates.parse(input.equals("numeric") || input.equals("formula") ? "2096-02-29 09:10" : input,"预计签署时间");
                                    require(Math.abs(parsed.getTime()-expectedDate.getTime()) < 2, "date/time round-trip " + input);
                                }
                            } catch (Exception e) {
                                require(input.equals("2096-02-30") && e.getMessage().contains("预计签署时间") && e.getMessage().contains("3"), "date error location: " + e);
                                require(imported.size() == before, "invalid date never written");
                            }
                        }
                        sheet.getRow(0).removeCell(sheet.getRow(0).getCell(dateColumn)); bytes.reset(); wb.write(bytes);
                        try { controller.importData(file(bytes.toByteArray())); throw new AssertionError("missing header accepted"); }
                        catch (IllegalArgumentException e) { require(e.getMessage().contains("预计签署时间"), "missing header rejected"); }
                    }
                }
            }
        } finally {
            SecurityContextHolder.clearContext(); new CrmFieldWorkbookHook().setApplicationContext(null);
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            com.github.pagehelper.PageHelper.clearPage();
        }
    }

    static void database() throws Exception {
        var config = configuration();
        try (var connection = DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true", "root", System.getenv("MYSQL_PWD"));
             var sql = connection.createStatement()) {
            // 多分支 CTE 无法重复引用 MySQL 临时表；本项只读实际表，其余断言使用下方连接临时表。
            var dimensions=query(config,connection,"selectBusinessLeadDimensionStats",params());
            java.math.BigDecimal total;
            try (var rs=sql.executeQuery("SELECT COALESCE(SUM(output_amount),0) FROM crm_business_lead")) { rs.next(); total=rs.getBigDecimal(1); }
            var dimensionTotal=dimensions.stream().filter(r -> "product".equals(r.get("dimension")))
                .map(r -> new java.math.BigDecimal(r.get("outputAmount").toString())).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
            require(total.compareTo(dimensionTotal)==0 && dimensions.stream().noneMatch(r -> r.containsKey("expectedOutputAmount")), "dimension statistics use output only");
            for (String table : List.of("crm_business_promotion","crm_business_lead","crm_bid_info")) {
                String ddl; try (var rs = sql.executeQuery("SHOW CREATE TABLE " + table)) { rs.next(); ddl=rs.getString(2); }
                sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            }
            String[] statuses = {"客服跟进","商务跟进","停止跟进","已签署预售","已签署合同","客服跟进","客服跟进","客服跟进","客服跟进"};
            for (int i=0;i<statuses.length;i++) insert(connection,"crm_business_promotion",params("id",i+1,"publication_name","发文", "customer_name","客户"+i,"product_name","产品",
                "promotion_type",i==5?"市场推广":"制度升级","follow_status",statuses[i],"expected_sign_date",i==6?null:"2026-12-04 23:59:59","responsible_user_id",i==7?20:10,"deal_price",i==8?null:100,"quotation",200));
            var rows = query(config,connection,"selectSigningForecastRows",params("moduleType","business_promotion","userIds",List.of(10L)));
            require(rows.size()==2 && rows.stream().allMatch(r -> "制度包".equals(r.get("category")) && "商务推广".equals(r.get("source"))), "source/status/type/date/scope selection");
            require(rows.stream().mapToLong(r -> number(r.get("amount"))).sum()==300, "deal price first, quotation fallback, no wan conversion");
            sql.execute("UPDATE crm_business_promotion SET deal_price=0 WHERE id=1");
            rows=query(config,connection,"selectSigningForecastRows",params("moduleType","business_promotion","userIds",List.of(10L)));
            require(rows.size()==2 && rows.stream().mapToLong(r -> number(r.get("amount"))).sum()==200,"explicit zero keeps zero and record");
            insert(connection,"crm_business_lead",params("id",1,"lead_number","L1","promotion_product","制度升级","current_stage","投标","expected_sign_date","2026-12-04","expected_bid_result_date","2026-12-04","expected_output_amount",99,"output_amount",2));
            insert(connection,"crm_business_lead",params("id",2,"lead_number","L2","promotion_product","其他","expected_sign_date","2026-12-04","expected_output_amount",88,"output_amount",3));
            var leads=query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind","sign"));
            require(leads.size()==1 && "商务".equals(leads.get(0).get("category")) && number(leads.get(0).get("amount"))==30000,"old institutional leads excluded; other business unchanged");
            var bids=query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind","bid"));
            require(bids.size()==1 && number(bids.get(0).get("amount"))==20000,"bid forecast uses output in yuan");
            for (String method : List.of("selectBusinessLeadAnalysisStats", "selectBusinessLeadStatusCategoryStats")) {
                var stats = query(config, connection, method, params());
                require(stats.size()==1 && number(stats.get(0).get("outputAmount"))==5
                    && !stats.get(0).containsKey("expectedOutputAmount"), "status statistics use output only: " + method);
            }
            var details=query(config,connection,"selectDashboardDetailRows",params("moduleType","business_lead","metricKey","business_lead_total"));
            require(details.size()==2 && details.stream().mapToLong(r -> number(r.get("outputAmount"))).sum()==5
                && details.stream().noneMatch(r -> r.containsKey("expectedOutputAmount")), "drilldown uses output only");
            sql.execute("UPDATE crm_business_lead SET output_amount=NULL");
            for (String kind : List.of("sign", "bid")) {
                var empty=query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind",kind));
                require(empty.size()==1 && number(empty.get(0).get("amount"))==0,"blank output never falls back to legacy amount");
            }
            sql.execute("UPDATE crm_business_lead SET output_amount=0");
            require(number(query(config,connection,"selectSigningForecastRows",params("moduleType","business_lead","forecastKind","bid")).get(0).get("amount"))==0,"explicit zero output is preserved");
            for (String period : List.of("month","nextWeek")) require(rows.stream().allMatch(r -> CrmDashboardServiceImpl.forecastMatches(r,"sign",Map.of("period",period),java.time.LocalDate.of(2026,12,3))),"shared period/drilldown selection");
            var promotion = new CrmBusinessPromotion(); promotion.setId(1L); promotion.setExpectedSignDate(CrmExcelDates.parse("2026-12-05 14:35","预计签署时间"));
            var bound=config.getMappedStatement("com.ruoyi.system.mapper.CrmBusinessPromotionMapper.update").getBoundSql(promotion);
            require(bound.getParameterMappings().stream().anyMatch(p -> p.getProperty().equals("expectedSignDate")),"update maps date");
            promotion.setPublicationName("发文"); promotion.setServiceManager("经理"); promotion.setResponsibleUserId(10L);
            promotion.setCustomerName("客户0"); promotion.setProductName("产品");
            for (Date date : new Date[]{promotion.getExpectedSignDate(),null}) {
                promotion.setExpectedSignDate(date);
                bound=config.getMappedStatement("com.ruoyi.system.mapper.CrmBusinessPromotionMapper.update").getBoundSql(promotion);
                try (var update=connection.prepareStatement(bound.getSql())) {
                    var meta=config.newMetaObject(promotion);
                    for (int i=0;i<bound.getParameterMappings().size();i++) update.setObject(i+1,meta.getValue(bound.getParameterMappings().get(i).getProperty()));
                    require(update.executeUpdate()==1,"date update row");
                }
                try (var result=sql.executeQuery("SELECT expected_sign_date FROM crm_business_promotion WHERE id=1")) {
                    result.next(); var stored=result.getTimestamp(1);
                    require(date==null ? stored==null : stored.getTime()==date.getTime(),"date/time stored and explicitly cleared");
                }
            }
            sql.execute("UPDATE crm_business_promotion SET expected_sign_date=CURDATE() WHERE id=9");
            var dashboard = new CrmDashboardServiceImpl();
            var mapper = Proxy.newProxyInstance(com.ruoyi.system.mapper.CrmDashboardMapper.class.getClassLoader(),new Class<?>[]{com.ruoyi.system.mapper.CrmDashboardMapper.class},(p,m,a) -> {
                require(m.getName().equals("selectSigningForecastRows"),"signing mapper path");
                var params=(Map<String,Object>)a[0];
                if ("contract".equals(params.get("moduleType"))) return List.of();
                return query(config,connection,"selectSigningForecastRows",params);
            });
            inject(dashboard,"dashboardMapper",mapper);
            inject(dashboard,"uploadMapper",Proxy.newProxyInstance(com.ruoyi.system.mapper.CrmCompletedUploadMapper.class.getClassLoader(),new Class<?>[]{com.ruoyi.system.mapper.CrmCompletedUploadMapper.class},(p,m,a) -> List.of()));
            try (var scope = new CrmDepartmentReportScope(Set.of(10L))) {
                var forecast=dashboard.getSigningForecastRows("sign",Map.of("category","制度包","period","month"));
                require(forecast.size()==1 && number(forecast.get(0).get("amount"))==200,"shared summary/drilldown path includes promotion and respects scope");
            }
        }
    }

    static void inject(Object target,String name,Object value) throws Exception {
        var field=target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target,value);
    }

    static MultipartFile file(byte[] bytes) {
        return (MultipartFile)Proxy.newProxyInstance(MultipartFile.class.getClassLoader(),new Class<?>[]{MultipartFile.class},
            (p,m,a) -> { if (m.getName().equals("getInputStream")) return new ByteArrayInputStream(bytes); throw new AssertionError(m.getName()); });
    }
    static HttpServletResponse response(ByteArrayOutputStream bytes) {
        var out = new ServletOutputStream() {
            public void write(int value) { bytes.write(value); }
            public boolean isReady() { return true; }
            public void setWriteListener(WriteListener listener) {}
        };
        return (HttpServletResponse)Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(),new Class<?>[]{HttpServletResponse.class},(p,m,a) -> m.getName().equals("getOutputStream") ? out : null);
    }
}
