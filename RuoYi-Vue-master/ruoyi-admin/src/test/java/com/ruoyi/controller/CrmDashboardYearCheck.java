package com.ruoyi.system.controller;

import java.io.*;
import java.lang.reflect.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;
import com.ruoyi.system.service.impl.*;
import com.ruoyi.system.utils.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 定向自检：不启动应用；可选数据库检查只读真实快照和统计结果。 */
public class CrmDashboardYearCheck
{
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int YEAR = CrmDashboardYearScope.today().getYear();

    public static void main(String[] args) throws Exception
    {
        SysUser user = new SysUser(); user.setUserId(1L); user.setUserName("admin");
        user.setNickName("测试负责人"); user.setDelFlag("0"); user.setRoles(List.of());
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", proxy(SysUserMapper.class, (p,m,a) -> user));
        new SpringUtils().postProcessBeanFactory(beans);
        var login = new LoginUser(); login.setUser(user); login.setUserId(1L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
        try
        {
            years(); imports(); completed(); archive(); sql();
            if (args.length > 0) baseline(Path.of(args[0]));
            System.out.println("PASS: year validation, multi-year invoice/payment import, missing dates, historical totals, rollover retention and annual SQL");
        }
        finally { SecurityContextHolder.clearContext(); }
    }

    private static void years()
    {
        assert CrmDashboardYearScope.year() == YEAR;
        try (var scope = new CrmDashboardYearScope(Map.of("dashboardYear", "2025")))
        {
            assert CrmDashboardYearScope.year() == 2025;
            try (var nested = new CrmDashboardYearScope(null)) { assert CrmDashboardYearScope.year() == 2025; }
            for (String value : List.of("1999", "2101", "2027 OR 1=1", "2026.5"))
            {
                try { new CrmDashboardYearScope(Map.of("dashboardYear", value)); throw new AssertionError(value); }
                catch (com.ruoyi.common.exception.ServiceException expected) { assert CrmDashboardYearScope.year() == 2025; }
            }
        }
        assert CrmDashboardYearScope.year() == YEAR;
    }

    private static void imports() throws Exception
    {
        for (boolean invoice : List.of(true, false))
        {
            Object controller = invoice ? new CrmInvoiceController() : new CrmPaymentController();
            int[] saved = {0};
            Object service = proxy(invoice ? ICrmInvoiceService.class : ICrmPaymentService.class, (p,m,a) -> {
                if (m.getName().startsWith("upsert")) saved[0]++;
                return null;
            });
            set(controller, invoice ? "crmInvoiceService" : "crmPaymentService", service);
            String due = invoice ? "应开票时间" : "应回款时间";
            var headers = invoice ? List.of((String[]) field(CrmInvoiceController.class, "IMPORT_HEADERS").get(null))
                : List.of("客户名称", "回款责任人", due);
            try (var wb = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream())
            {
                var sheet = wb.createSheet("跨年计划"); var header = sheet.createRow(0);
                for (int c=0;c<headers.size();c++) header.createCell(c).setCellValue(headers.get(c));
                for (int i=0;i<4;i++)
                {
                    var row = sheet.createRow(i+1);
                    row.createCell(headers.indexOf("客户名称")).setCellValue("测试客户");
                    row.createCell(headers.indexOf(invoice ? "开票责任人" : "回款责任人")).setCellValue("测试负责人");
                    if (i<3) row.createCell(headers.indexOf(due)).setCellValue((YEAR+i-1)+"-01-02 09:30:00");
                }
                wb.write(bytes);
                var file = new BytesFile(bytes.toByteArray());
                var response = (Map<?,?>) controller.getClass().getMethod("importData", org.springframework.web.multipart.MultipartFile.class).invoke(controller,file);
                var data = (Map<?,?>) response.get("data");
                assert saved[0] == 3 : response;
                assert data.get("successCount").equals(3) && data.get("failCount").equals(1) : response;
                assert data.get("skipCount").equals(0) : response;
                assert data.get("failDetails").toString().contains(due) : response;
            }
        }
    }

    private static CrmCompletedData row(long id, int year, int amount) throws Exception
    {
        var row = new CrmCompletedData(); row.setId(id); row.setSheetType("kaipiao"); row.setResponsibleUserId(1L);
        row.setDataJson(JSON.writeValueAsString(Map.of("客户名称","测试客户","回款笔次","R"+id,
            "开票大类","标准维护","开票金额",String.valueOf(amount),"实开票时间",year==0 ? "" : year+"-01-02","开票性质","本周开票")));
        return row;
    }

    private static void completed() throws Exception
    {
        var service = new CrmDashboardServiceImpl();
        var build = Arrays.stream(service.getClass().getDeclaredMethods()).filter(m -> m.getName().equals("buildCompletedSection")).findFirst().orElseThrow();
        build.setAccessible(true);
        var live = List.of(row(1,YEAR,100),row(2,0,50),row(3,YEAR-1,30));
        var annual = live.subList(0,2);
        Map<?,?> current = (Map<?,?>) build.invoke(service,live,annual,List.of(),CrmDashboardYearScope.today(),new String[]{"kaipiao"},false);
        assert current.get("totalThisYear").equals(new BigDecimal("150")) : current;
        assert current.get("totalRecordCount").equals(2) : current;
        try (var scope = new CrmDashboardYearScope(Map.of("dashboardYear",String.valueOf(YEAR-1))))
        {
            Map<?,?> history = (Map<?,?>) build.invoke(service,live,List.of(live.get(2)),List.of(),CrmDashboardYearScope.today(),new String[]{"kaipiao"},false);
            assert history.get("totalThisYear").equals(new BigDecimal("30")) : history;
            assert history.get("totalThisWeek").equals(current.get("totalThisWeek")) : "live period changed";
        }
        var upload = new CrmCompletedUpload(); upload.setUpdateTime(java.sql.Date.valueOf((YEAR-1)+"-12-31"));
        assert CrmCompletedTemplateConfig.snapshotYear(upload) == YEAR-1;
        assert CrmCompletedTemplateConfig.completedDate("kaipiao",Map.of("实开票时间","2028-02-29 12:34:56")).equals(LocalDate.of(2028,2,29));
        upload.setId(1L); upload.setStatus("共享快照"); upload.setUpdateTime(java.sql.Date.valueOf(YEAR+"-01-02"));
        var historic=new CrmCompletedUpload(); historic.setId(2L); historic.setStatus("历史导入-"+(YEAR-1));
        var reader=new CrmCompletedServiceImpl();
        set(reader,"userMapper",SpringUtils.getBean(SysUserMapper.class));
        set(reader,"uploadMapper",proxy(CrmCompletedUploadMapper.class,(p,m,a) -> switch(m.getName()) {
            case "selectList" -> List.of(upload,historic);
            case "selectById" -> a[0].equals(1L) ? upload : historic;
            case "selectLatestCurrent" -> upload;
            case "selectLatestImportNotice" -> null;
            default -> throw new AssertionError(m.getName());
        }));
        set(reader,"dataMapper",proxy(CrmCompletedDataMapper.class,(p,m,a) -> a[0].equals(1L) ? live : List.of(row(4,YEAR-1,42))));
        assert reader.getYearData(YEAR,null).size()==2;
        assert reader.getYearData(YEAR+1,null).isEmpty() : "undated amount drifted into next year";
        assert reader.getYearData(YEAR-1,null).get(0).getId()==4L : "history did not take priority";
    }

    private static void archive() throws Exception
    {
        var upload = new CrmCompletedUpload(); upload.setId(1L); upload.setStatus("共享快照");
        upload.setUpdateTime(java.sql.Date.valueOf((YEAR-1)+"-12-31"));
        var historical = new CrmCompletedUpload(); historical.setId(2L); historical.setStatus("历史导入-"+(YEAR-1)); historical.setBatchNo("history");
        var old = row(1,YEAR-1,100); var undated = row(2,0,50); var future = row(3,YEAR,70);
        var rows = new ArrayList<>(List.of(old,undated,future));
        for (var row : rows) row.setUploadId(1L);
        var service = new CrmCompletedServiceImpl();
        set(service,"uploadMapper",proxy(CrmCompletedUploadMapper.class,(p,m,a) -> List.of(upload,historical)));
        set(service,"dataMapper",proxy(CrmCompletedDataMapper.class,(p,m,a) -> switch(m.getName()) {
            case "selectByUploadId" -> rows.stream().filter(r -> Objects.equals(r.getUploadId(),a[0])).toList();
            case "moveToUpload" -> 1;
            default -> throw new AssertionError(m.getName());
        }));
        Method archive = service.getClass().getDeclaredMethod("archivePreviousYears",int.class); archive.setAccessible(true);
        archive.invoke(service,YEAR);
        assert old.getUploadId()==2L && undated.getUploadId()==2L && future.getUploadId()==1L;
        archive.invoke(service,YEAR);
        assert rows.size()==3 : "rollover duplicated rows";
        var conflict=row(1,YEAR-1,999); conflict.setUploadId(2L);
        old.setUploadId(1L); rows.clear(); rows.add(old); rows.add(conflict);
        try { archive.invoke(service,YEAR); throw new AssertionError("history conflict overwritten"); }
        catch (InvocationTargetException expected) { assert expected.getCause().getMessage().contains("冲突"); }
        assert old.getUploadId()==1L : "conflicting source was moved";
    }

    private static Configuration configuration() throws Exception
    {
        return configuration(null);
    }

    private static Configuration configuration(Path previousDashboard) throws Exception
    {
        var config = new Configuration();
        config.getTypeAliasRegistry().registerAliases("com.ruoyi.common.core.domain.entity");
        try (var files=Files.list(Path.of("RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain")))
        {
            for (var file:files.filter(f -> f.toString().endsWith(".java")).toList())
                config.getTypeAliasRegistry().registerAlias(Class.forName("com.ruoyi.system.domain."+file.getFileName().toString().replace(".java","")));
        }
        var root=Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system");
        for (String name:List.of("CrmBusinessLead","CrmBusinessPromotion","CrmContract","CrmCustomerServiceDone","CrmInvoice","CrmPatchAnomaly","CrmPayment","CrmProjectHandover","CrmBidInfo","CrmDashboard"))
        {
            var path=name.equals("CrmDashboard") && previousDashboard!=null ? previousDashboard : root.resolve(name+"Mapper.xml");
            try(var in=Files.newInputStream(path)) { new XMLMapperBuilder(in,config,path.toString(),config.getSqlFragments()).parse(); }
        }
        return config;
    }

    private static void sql() throws Exception
    {
        var config=configuration();
        for (String statement:List.of("selectPatchVersionStats","selectServiceModuleStats","selectHandoverPeriodStats","selectMojiadiKeyMetrics","selectBidInfoStats","selectBusinessPromotionPeriodStats"))
        {
            var params=new HashMap<String,Object>(); params.put("period","year"); params.put("dimension","total");
            try(var scope=new CrmDashboardYearScope(Map.of("dashboardYear","2025"))) { CrmDashboardYearScope.apply(params); }
            var bound=config.getMappedStatement("com.ruoyi.system.mapper.CrmDashboardMapper."+statement).getBoundSql(params);
            assert bound.getParameterMappings().stream().anyMatch(p -> p.getProperty().equals("dashboardYear")) : statement;
        }
    }

    /** 同一批真实数据对比修改前/后聚合；只输出总额和计数，不写业务库。 */
    private static void baseline(Path oldClasses) throws Exception
    {
        try(var connection=java.sql.DriverManager.getConnection("jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true","root",System.getenv("MYSQL_PWD")))
        {
            connection.setReadOnly(true);
            var previous=configuration(Path.of("tmp/cross-year-before/RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmDashboardMapper.xml"));
            var updated=configuration();
            var params=new HashMap<String,Object>();
            params.put("year",YEAR); params.put("months",12); params.put("asOf",CrmDashboardYearScope.today());
            params.put("dashboardYear",YEAR); params.put("dashboardComparisonDate",CrmDashboardYearScope.today());
            params.put("period","year"); params.put("dimension","total"); params.put("moduleType","invoice");
            for(String statement:List.of("selectInvoiceMonthlyStats","selectPaymentMonthlyStats","selectInvoiceYearSummary","selectPaymentYearSummary",
                "selectInvoiceForecast","selectPaymentForecast","selectInvoiceKeyMetrics","selectPaymentKeyMetrics","selectCashCategoryPeriodForecast",
                "selectPatchVersionStats","selectServiceModuleStats","selectServiceKeyMetrics","selectHandoverPeriodStats","selectMojiadiKeyMetrics",
                "selectMojiadiManagerStats","selectMojiadiAdjustmentStats","selectBidInfoStats","selectBidInfoByDimension","selectBusinessPromotionPeriodStats","selectBusinessPromotionPeriodAnalysis"))
            {
                assert query(connection,previous,statement,params).equals(query(connection,updated,statement,params)) : statement+" current-year SQL changed";
            }
            System.out.println("UNCHANGED: 20 current-year dashboard SQL aggregates, including live forecasts and pending changes");
            var current=new ArrayList<CrmCompletedData>(); var history=new ArrayList<CrmCompletedData>();
            try(var statement=connection.createStatement(); var rs=statement.executeQuery("select d.*,u.status,u.update_time as upload_time from crm_completed_data d join crm_completed_upload u on d.upload_id=u.id order by d.sheet_type,d.row_index"))
            {
                while(rs.next())
                {
                    var row=new CrmCompletedData(); row.setId(rs.getLong("id")); row.setSheetType(rs.getString("sheet_type")); row.setDataJson(rs.getString("data_json"));
                    if ("历史导入-".concat(String.valueOf(YEAR-1)).equals(rs.getString("status"))) history.add(row);
                    else if (!Objects.toString(rs.getString("status"),"").startsWith("历史导入-")) current.add(row);
                }
            }
            String target=CrmDashboardServiceImpl.class.getName();
            try(var loader=new java.net.URLClassLoader(new java.net.URL[]{oldClasses.toUri().toURL()},CrmDashboardYearCheck.class.getClassLoader()) {
                @Override protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException { if (name.equals(target) || name.startsWith(target+"$")) { var loaded=findLoadedClass(name); return loaded==null ? findClass(name) : loaded; } return super.loadClass(name,resolve); }
            })
            {
                var oldClass=loader.loadClass(target); var old=oldClass.getConstructor().newInstance();
                Method before=Arrays.stream(oldClass.getDeclaredMethods()).filter(m -> m.getName().equals("buildCompletedSection")).findFirst().orElseThrow(); before.setAccessible(true);
                var service=new CrmDashboardServiceImpl();
                Method after=Arrays.stream(service.getClass().getDeclaredMethods()).filter(m -> m.getName().equals("buildCompletedSection")).findFirst().orElseThrow(); after.setAccessible(true);
                for(String[] sheets:List.of(new String[]{"xinqian_standard","xinqian_product","xinqian_work_order","xinqian_commerce"},new String[]{"kaipiao"},new String[]{"huikuan"}))
                {
                    var annual=current.stream().filter(row -> { try { var date=CrmCompletedTemplateConfig.completedDate(row.getSheetType(),JSON.readValue(row.getDataJson(),Map.class)); return date==null || date.getYear()==YEAR; } catch(Exception error) { throw new RuntimeException(error); } }).toList();
                    boolean compare=sheets[0].startsWith("xinqian");
                    Map expected=(Map)before.invoke(old,current,history,CrmDashboardYearScope.today(),sheets,compare);
                    Map actual=(Map)after.invoke(service,current,annual,history,CrmDashboardYearScope.today(),sheets,compare);
                    actual.remove("selectedYear");
                    assert expected.equals(actual) : sheets[0]+" baseline differs";
                    System.out.println("UNCHANGED "+sheets[0]+": amount="+actual.get("totalThisYear")+", records="+actual.get("totalRecordCount")+", customers="+actual.get("totalCustomerCount"));
                }
            }
        }
    }

    private static List<Map<String,Object>> query(java.sql.Connection connection,Configuration config,String name,Map<String,Object> params) throws Exception
    {
        var statement=config.getMappedStatement("com.ruoyi.system.mapper.CrmDashboardMapper."+name);
        var bound=statement.getBoundSql(params);
        try(var prepared=connection.prepareStatement(bound.getSql()))
        {
            new org.apache.ibatis.scripting.defaults.DefaultParameterHandler(statement,params,bound).setParameters(prepared);
            try(var rs=prepared.executeQuery())
            {
                var rows=new ArrayList<Map<String,Object>>(); var meta=rs.getMetaData();
                while(rs.next())
                {
                    var row=new LinkedHashMap<String,Object>();
                    for(int i=1;i<=meta.getColumnCount();i++) row.put(meta.getColumnLabel(i),rs.getObject(i));
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    private static Object proxy(Class<?> type,InvocationHandler handler) { return Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler); }
    private record BytesFile(byte[] bytes) implements org.springframework.web.multipart.MultipartFile
    {
        public String getName() { return "file"; }
        public String getOriginalFilename() { return "years.xlsx"; }
        public String getContentType() { return "application/octet-stream"; }
        public boolean isEmpty() { return bytes.length==0; }
        public long getSize() { return bytes.length; }
        public byte[] getBytes() { return bytes; }
        public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        public void transferTo(File file) throws IOException { Files.write(file.toPath(),bytes); }
    }
    private static Field field(Class<?> type,String name) throws Exception { var field=type.getDeclaredField(name); field.setAccessible(true); return field; }
    private static void set(Object target,String name,Object value) throws Exception { field(target.getClass(),name).set(target,value); }
}
