package com.ruoyi.system.controller;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionManager;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import static com.ruoyi.system.service.CrmSignForecastRules.*;

/** Run with java -ea and the existing backend runtime classpath; SQL writes always roll back.
 * CRM_CHECK_URL/CRM_CHECK_USER/CRM_CHECK_PASSWORD select the deployed test database.
 */
public class CrmSignForecastCheck
{
    private static void expectFailure(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException | com.ruoyi.common.exception.ServiceException expected) { return; }
        throw new AssertionError("Expected validation/permission failure");
    }
    private static Map<String,Object> row(String customer,String manager) {
        Map<String,Object> row=new HashMap<>();
        row.put("customerName",customer); row.put("productName","独立产品"); row.put("serviceManager",manager);
        row.put("signedAmount",new BigDecimal("100.00")); row.put("estimatedAmount",new BigDecimal("150.50"));
        row.put("annualInvoiceAmount",new BigDecimal("150")); row.put("annualPaymentAmount",new BigDecimal("120")); row.put("firstInvoiceAmount",new BigDecimal("100"));
        return row;
    }
    public static void main(String[] args) throws Exception {
        if (Arrays.asList(args).contains("--check-default-migration")) {
            new CrmFieldDeployment("").checkFiles();
            assert java.nio.file.Files.isRegularFile(java.nio.file.Path.of(args[1], ".crm-field-migration.lock"));
            return;
        }
        startupCheck();
        if (Arrays.asList(args).contains("--startup-only")) return;
        assert amount("1,200.10").compareTo(new BigDecimal("1200.10"))==0;
        assert amount("1.001").equals(new BigDecimal("1.001"));
        expectFailure(() -> amount("1e-31")); expectFailure(() -> amount("10000000000000000"));
        var valid=row("check","客服"); validate(valid); assert difference(valid).compareTo(new BigDecimal("50.50"))==0;
        for (String key:List.of("annualInvoiceAmount","annualPaymentAmount")) {
            var invalid=new HashMap<>(valid); invalid.put(key,new BigDecimal("150.51")); expectFailure(() -> validate(invalid));
        }
        var invalid=new HashMap<>(valid); invalid.put("firstInvoiceAmount",new BigDecimal("150.01")); expectFailure(() -> validate(invalid));
        invalid.put("firstInvoiceAmount",null); invalid.put("annualInvoiceAmount",new BigDecimal("-1")); expectFailure(() -> validate(invalid));
        var dates=new HashMap<String,Object>(); dates.put("date","2027-02-29");
        expectFailure(() -> normalize(dates,List.of(new Field("date","日期","date",List.of(),true))));
        var enumRow=new HashMap<String,Object>(); enumRow.put("state","invalid");
        expectFailure(() -> normalize(enumRow,List.of(new Field("state","状态","enum",List.of("在用","停用"),true))));
        DriverManagerDataSource ds=new DriverManagerDataSource(System.getenv().getOrDefault("CRM_CHECK_URL","jdbc:mysql://localhost:3306/crm_db?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai"),System.getenv().getOrDefault("CRM_CHECK_USER","root"),System.getenv().getOrDefault("CRM_CHECK_PASSWORD","8888"));
        JdbcTemplate jdbc=new JdbcTemplate(ds);
        SysUserMapper users=(SysUserMapper)Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(),new Class[]{SysUserMapper.class},(proxy,method,a) -> {
            if (method.getName().equals("selectUserById")) return jdbc.queryForObject("select user_id,user_name,nick_name,dept_id from sys_user where user_id=?",(rs,n) -> {
                SysUser user=new SysUser(); user.setUserId(rs.getLong(1)); user.setUserName(rs.getString(2)); user.setNickName(rs.getString(3)); user.setDeptId(rs.getObject(4)==null?null:rs.getLong(4)); return user;
            },a[0]);
            if (method.getName().equals("selectUserIdsByDeptIdAndChildren")) return jdbc.queryForList("select user_id from sys_user where del_flag='0' and dept_id in (select dept_id from sys_dept where dept_id=? or find_in_set(?,ancestors))",Long.class,a[0],a[0]);
            if (method.getName().equals("selectRetainedUserByNickName")) {
                var ids=jdbc.queryForList("select user_id from sys_user where nick_name=? and del_flag='0' order by status asc,user_id desc limit 1",Long.class,a[0]);
                return ids.isEmpty() ? null : ((SysUserMapper)proxy).selectUserById(ids.get(0));
            }
            throw new UnsupportedOperationException(method.getName());
        });
        var migration=java.nio.file.Files.createTempDirectory("crm-sign-forecast-check");
        for (String name:List.of("02_crm_schema.sql","03_crm_init_data.sql")) java.nio.file.Files.copy(java.nio.file.Path.of(name),migration.resolve(name));
        String before=java.nio.file.Files.readString(migration.resolve("03_crm_init_data.sql"));
        CrmSignForecastService target=new CrmSignForecastService(ds,users,new CrmFieldDeployment(migration.toString()));
        ProxyFactory factory=new ProxyFactory(target); factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor((TransactionManager)new DataSourceTransactionManager(ds),new AnnotationTransactionAttributeSource()));
        CrmSignForecastService service=(CrmSignForecastService)factory.getProxy();
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        String prefix="__sign_forecast_check_"+UUID.randomUUID();
        login(users.selectUserById(1L));
        var first=row(prefix+"rollback1","admin"); first.put("_row",2);
        var second=row(prefix+"rollback2","admin"); second.put("_row",3); second.put("usageStatus","非法枚举");
        expectFailure(() -> service.importRows(List.of(first,second)));
        assert jdbc.queryForObject("select count(*) from crm_sign_forecast where customerName like ?",Integer.class,prefix+"%")==0;
        tx.execute(status -> {
            status.setRollbackOnly();
            try {
                login(users.selectUserById(1L));
                List<Long> staff=jdbc.queryForList("select user_id from sys_user where status='0' and del_flag='0' and dept_id=303 and user_name<>'yanyue' limit 1",Long.class);
                assert !staff.isEmpty(); SysUser employee=users.selectUserById(staff.get(0));
                SysUser yan=users.selectUserById(108L), xie=users.selectUserById(111L), zhang=users.selectUserById(115L);
                for (SysUser owner:List.of(employee,yan,xie,zhang)) service.save(row(prefix+owner.getUserId(),owner.getNickName()),null);
                Map<String,String> query=Map.of("customerName",prefix);
                assert ((Number)service.list(query,false).get("total")).intValue()==4;
                login(zhang); assert ((Number)service.list(query,true).get("total")).intValue()==4;
                login(yan); assert ((Number)service.list(query,true).get("total")).intValue()==2;
                login(xie); assert ((Number)service.list(query,false).get("total")).intValue()==1;
                login(employee); assert ((Number)service.list(query,false).get("total")).intValue()==1;
                Long ownId=jdbc.queryForObject("select id from crm_sign_forecast where customerName=?",Long.class,prefix+employee.getUserId());
                Long otherId=jdbc.queryForObject("select id from crm_sign_forecast where customerName=?",Long.class,prefix+xie.getUserId());
                assert ((Number)service.list(Map.of("ids",otherId.toString()),true).get("total")).intValue()==0;
                var edit=new HashMap<>(row(prefix+employee.getUserId(),employee.getNickName())); edit.put("signedAmount",100);
                service.save(edit,ownId); // equivalent numeric representations must allow a template round trip
                edit.put("originalUsage","篡改"); expectFailure(() -> service.save(edit,ownId)); edit.remove("originalUsage");
                expectFailure(() -> service.save(edit,otherId)); expectFailure(() -> service.delete(new Long[]{ownId}));
                login(yan); edit.put("estimatedAmount",new BigDecimal("180")); service.save(edit,ownId);
                login(zhang); edit.put("estimatedAmount",new BigDecimal("200")); service.save(edit,ownId);
                login(users.selectUserById(1L)); expectFailure(() -> service.save(row(prefix+employee.getUserId(),employee.getNickName()),null));
                var imported=row(prefix+employee.getUserId(),employee.getNickName()); imported.put("_row",2);
                assert ((Number)service.importRows(List.of(imported)).get("updated")).intValue()==1;
                assert service.fields().size()==23;
                jdbc.update("update sys_user set status='1' where user_id=?",employee.getUserId());
                var disabled=row(prefix+"disabled",employee.getNickName()); disabled.put("_row",2);
                assert service.importRows(List.of(disabled)).get("inserted").equals(1);
                assert jdbc.queryForObject("select owner_id from crm_sign_forecast where customerName=?",Long.class,prefix+"disabled").equals(employee.getUserId());
                excelCheck(service, imported);
                assert jdbc.queryForObject("select owner_id from crm_sign_forecast where id=?",Long.class,ownId).equals(employee.getUserId());
                var missing=row(prefix+"missing",prefix); missing.put("_row",3);
                try {
                    service.importRows(List.of(missing));
                    throw new AssertionError("不存在的客服专员应拒绝导入");
                } catch (com.ruoyi.common.exception.ServiceException e) {
                    assert e.getMessage().contains("第3行") && e.getMessage().contains("账号不存在");
                }
                var configured=new ArrayList<>(service.fields()); var firstField=configured.get(0);
                configured.set(0,new Field(firstField.key(),"客户名称（测试）",firstField.type(),firstField.options(),firstField.editable()));
                service.settings(configured,service.version());
                assert service.fields().get(0).label().equals("客户名称（测试）");
                assert !java.nio.file.Files.readString(migration.resolve("03_crm_init_data.sql")).equals(before);
                String pagingPrefix=prefix+"paging";
                jdbc.batchUpdate("insert into crm_sign_forecast (owner_id,customerName,productName,originalUsage,usageStatus) values (?,?,?,?,?)",
                    java.util.stream.IntStream.range(0,501).mapToObj(i -> new Object[]{1L,pagingPrefix+i,"分页测试",
                        i < 250 ? "在用" : "停用", i == 0 ? "停用" : null}).toList());
                for (int size : List.of(200,500))
                    assert ((List<?>)service.list(Map.of("customerName",pagingPrefix,"pageSize",String.valueOf(size)),false).get("rows")).size()==size;
                assert ((List<?>)service.list(Map.of("customerName",pagingPrefix,"pageSize","500","pageNum","2"),false).get("rows")).size()==1;
                assert service.list(Map.of("customerName",pagingPrefix,"originalUsage","在用"),false).get("total").equals(250L);
                assert service.list(Map.of("customerName",pagingPrefix,"originalUsage","停用"),false).get("total").equals(251L);
                var filtered=Map.of("customerName",pagingPrefix,"originalUsage","在用","columnFilters","{\"usageStatus\":[\"停用\"]}",
                    "orderByColumn","signedAmount","isAsc","asc");
                assert service.list(filtered,false).get("total").equals(1L);
                assert ((List<?>)service.list(filtered,true).get("rows")).size()==1;
                expectFailure(() -> service.list(Map.of("columnFilters","{\"owner_id\":[\"1\"]}"),false));
                System.out.println("PASS: historical usage search, independent column filters and filtered export");
                System.out.println("PASS: page sizes 200 and 500, including the next-page offset");
                System.out.println("PASS: Excel import for disabled accounts and rejection for missing accounts, money/date/enum rules, unique key, atomic import rollback/upsert, all/group/self scopes, column permissions, manager writes, delete protection, Excel round trip/header rejection, admin settings and migration snapshot rollback");
            } catch (java.io.IOException e) { throw new AssertionError(e);
            } finally { SecurityContextHolder.clearContext(); }
            return null;
        });
        assert jdbc.queryForObject("select count(*) from crm_sign_forecast where customerName like ?",Integer.class,prefix+"%")==0;
        assert java.nio.file.Files.readString(migration.resolve("03_crm_init_data.sql")).equals(before);
    }
    private static void startupCheck() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(javax.sql.DataSource.class, () -> new DriverManagerDataSource());
            context.registerBean(SysUserMapper.class, () -> (SysUserMapper)Proxy.newProxyInstance(
                SysUserMapper.class.getClassLoader(), new Class[]{SysUserMapper.class},
                (proxy, method, args) -> { throw new AssertionError("Startup must not query users"); }));
            context.registerBean(CrmFieldDeployment.class, () -> new CrmFieldDeployment("."));
            context.register(CrmSignForecastService.class);
            context.refresh();
            assert context.getBean(CrmSignForecastService.class) != null;
            System.out.println("PASS: Spring creates sign forecast service without a Jackson 2 mapper bean or database connection");
        }
    }
    private static void excelCheck(CrmSignForecastService service,Map<String,Object> input) {
        try {
            var fields=service.fields();
            var keys=fields.stream().map(Field::key).toList();
            int signed=keys.indexOf("signedAmount"), estimated=keys.indexOf("estimatedAmount");
            int date=keys.indexOf("historyStart");
            var exact=new BigDecimal("150.501234567890123456789012345678");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            ServletOutputStream output=new ServletOutputStream() {
                public void write(int value) { bytes.write(value); }
                public boolean isReady() { return true; }
                public void setWriteListener(WriteListener listener) {}
            };
            HttpServletResponse response=(HttpServletResponse)Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(),new Class[]{HttpServletResponse.class},(proxy,method,args) -> method.getName().equals("getOutputStream")?output:null);
            CrmSignForecastController controller=new CrmSignForecastController(service); controller.template(response);
            try (var wb=WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
                assert wb.getSheetAt(0).getRow(0).getLastCellNum()==23;
                assert wb.getSheetAt(0).getDataValidations().size()==7;
                assert wb.isSheetHidden(1);
                var row=wb.getSheetAt(0).createRow(1);
                for (int c=0;c<fields.size();c++) {
                    Object value=input.get(fields.get(c).key()); if (value==null) continue;
                    if (value instanceof Number n) row.createCell(c).setCellValue(n.doubleValue()); else row.createCell(c).setCellValue(value.toString());
                }
                row.getCell(signed).setCellValue(100.12345);
                row.getCell(estimated).setCellValue(exact.toPlainString());
                row.createCell(date).setCellValue("2028/2/29 13:45");
                bytes.reset(); wb.write(bytes);
                MultipartFile file=(MultipartFile)Proxy.newProxyInstance(MultipartFile.class.getClassLoader(),new Class[]{MultipartFile.class},(proxy,method,args) -> switch(method.getName()) {
                    case "isEmpty" -> false;
                    case "getInputStream" -> new ByteArrayInputStream(bytes.toByteArray());
                    default -> null;
                });
                assert controller.importData(file).get("code").equals(200);
                bytes.reset();
                controller.export(response,Map.of("customerName",input.get("customerName").toString()));
                try (var exported=WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
                    var values=exported.getSheetAt(0).getRow(1);
                    assert CrmImportUtils.cellDecimal(values.getCell(signed),"金额").compareTo(new BigDecimal("100.12345"))==0;
                    assert CrmImportUtils.cellDecimal(values.getCell(estimated),"金额").compareTo(exact)==0;
                    assert values.getCell(date).getLocalDateTimeCellValue().toLocalDate().toString().equals("2028-02-29");
                }
                row.getCell(date).setCellValue("2026.11.31"); bytes.reset(); wb.write(bytes);
                try {
                    controller.importData(file);
                    throw new AssertionError("不存在的日期应拒绝导入");
                } catch (com.ruoyi.common.exception.ServiceException e) {
                    assert e.getMessage().contains("第2行") && e.getMessage().contains("日期不存在");
                }
                wb.getSheetAt(0).getRow(0).getCell(0).setCellValue("错误表头"); bytes.reset(); wb.write(bytes);
                assert !controller.importData(file).get("code").equals(200);
            }
        } catch (Exception e) { throw new AssertionError(e); }
    }
    private static void login(SysUser user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(user.getUserId(),user.getDeptId(),user,Set.of("*:*:*")),null,List.of()));
    }
}
