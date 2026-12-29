package com.ruoyi.system.utils;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.impl.*;

/** Runnable without a server or database: personnel isolation, delegation and retained owners. */
public class CrmNamedPersonnelScopeTest
{
    private static final Map<Long, SysUser> USERS = new LinkedHashMap<>();
    private static final SysUser YAN = user(108L, "yanyue", "颜悦", 303L, "team_lead", "0");
    private static final SysUser XIE = user(111L, "xieminghao", "谢明皓", 304L, "team_lead", "0");
    private static final SysUser MANAGER = user(115L, "zhangyaoyao", "张瑶瑶", 201L, "manager", "0");
    private static final SysUser RETIRED = user(901L, "retired", "已离职一组", 303L, "staff", "1");
    private static final SysUser OTHER_RETIRED = user(902L, "other_retired", "已离职二组", 304L, "staff", "1");
    private static final SysUser OTHER_LEAD = user(903L, "other_lead", "其他组长", 303L, "team_lead", "0");
    private static final SysUserMapper MAPPER = (SysUserMapper) Proxy.newProxyInstance(
        SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class}, (p, m, a) -> {
            switch (m.getName())
            {
                case "selectUserById": return USERS.get(a[0]);
                case "selectUserByUserName": return USERS.values().stream().filter(u -> u.getUserName().equals(a[0])).findFirst().orElse(null);
                case "selectUserByNickName":
                case "selectRetainedUserByNickName": return USERS.values().stream().filter(u -> u.getNickName().equals(a[0])).findFirst().orElse(null);
                case "selectAllRetainedUserBriefs": return USERS.values().stream()
                    .map(u -> Map.of("userId", u.getUserId(), "nickName", u.getNickName())).toList();
                case "selectUserIdsByDeptIdAndChildren": return USERS.values().stream()
                    .filter(u -> Objects.equals(u.getDeptId(), a[0]) || Objects.equals(a[0], 201L)).map(SysUser::getUserId).toList();
                case "selectNickNamesByUserIds": return USERS.values().stream().filter(u -> ((Collection<?>)a[0]).contains(u.getUserId())).map(SysUser::getNickName).toList();
                case "selectRetainedUserIdsByRoleKeys": return USERS.values().stream().filter(u -> ((Collection<?>)a[0]).contains(u.getRoles().get(0).getRoleKey())).map(SysUser::getUserId).toList();
                default: throw new AssertionError("Unexpected mapper call: " + m.getName());
            }
        });

    public static void main(String[] args) throws Exception
    {
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("userMapper", MAPPER);
        beans.registerSingleton("customerMapper", Proxy.newProxyInstance(CrmCustomerMapper.class.getClassLoader(),
            new Class<?>[]{CrmCustomerMapper.class}, (p, m, a) -> switch (m.getName()) {
                case "selectNamesByNameOrShortName" -> "测试客户".equals(a[0]) ? List.of("测试客户") : List.of();
                default -> throw new AssertionError("Unexpected customer mapper call: " + m.getName());
            }));
        beans.registerSingleton("deptMapper", Proxy.newProxyInstance(SysDeptMapper.class.getClassLoader(),
            new Class<?>[]{SysDeptMapper.class}, (p, m, a) -> {
                SysDept dept = new SysDept(); dept.setDeptId((Long)a[0]);
                dept.setAncestors(Objects.equals(a[0], 201L) ? "0,100" : "0,100,201");
                return dept;
            }));
        new SpringUtils().postProcessBeanFactory(beans);
        try
        {
            equal("测试客户", CrmCustomerNames.require("测试客户"), "registered customer is available in the test environment");
            denied(() -> CrmCustomerNames.require("未登记客户"), "unregistered customers remain rejected");
            login(YAN);
            equal(Set.of(108L, 115L, 901L, 903L), scope("all"), "Yan read includes retained group owners and manager only");
            equal(Set.of(108L, 115L), CrmDataScopeUtils.getRoleTierWritableUserIds(), "Yan writes self and delegated manager");
            equal(Set.of(108L), scope("self"), "self must not expand delegation");
            equal(Set.of(108L, 115L), scope("user:108,115,111"), "multi-select intersects named scope");
            equal(Set.of(-1L), scope("user:111,902"), "foreign multi-select cannot fall back to all");
            equal(Set.of(-1L), scope("user:108,invalid"), "malformed selection is rejected");
            equal(Set.of(-1L), scope("user:108,"), "empty ID is rejected");
            equal(Set.of(108L), new HashSet<>(CrmDataScopeUtils.requestedUserIds("user:108,108", null)), "duplicates removed");
            BaseEntity deniedNames = new BaseEntity(); deniedNames.getParams().put("dataScope", "user:111,902");
            CrmDataScopeUtils.setResponsibleScope(deniedNames);
            equal(List.of("__IMPOSSIBLE__"), deniedNames.getParams().get("responsibleScope"), "foreign filter cannot leak legacy own-name rows");
            checksPartialIssueUpdate();

            equal(Set.of(-1L), scope("user:111"), "cannot request other lead");
            equal(Set.of(115L), scope("user:115"), "can request delegated owner");
            equal(Set.of(108L, 115L, 901L, 903L), scope("dept:303"), "reporting group contains manager");
            CrmNamedDataExemption.checkWrite(115L);
            denied(() -> CrmNamedDataExemption.checkWrite(901L), "group staff are read only");
            denied(() -> CrmNamedDataExemption.checkManagement(115L), "delegate cannot approve manager");
            CrmNamedDataExemption.checkManagement(901L);
            // Dedicated module and dashboard scopes must agree with the common entry point.
            BaseEntity business = new BaseEntity(); CrmBusinessPromotionPermissionUtils.applyReadScope(business);
            equal(scope("all"), new HashSet<>((Collection<?>)business.getParams().get("responsibleUserIdScope")), "promotion scope");
            Object dashboard = call(new CrmDashboardServiceImpl(), "buildScopeParams", new Class<?>[0]);
            equal(scope("all"), new HashSet<>((Collection<?>)((Map<?,?>)dashboard).get("userIds")), "dashboard scope");
            CrmProjectForecastServiceImpl project = new CrmProjectForecastServiceImpl(); inject(project, "userMapper", MAPPER);
            equal(scope("all"), new HashSet<>((Collection<?>)call(project, "visibleUserIds", new Class<?>[]{Long.class}, 108L)), "project forecast cannot use full-access exception");
            CrmCompletedServiceImpl completed = new CrmCompletedServiceImpl(); inject(completed, "userMapper", MAPPER);
            inject(completed, "uploadMapper", Proxy.newProxyInstance(CrmCompletedUploadMapper.class.getClassLoader(),
                new Class<?>[]{CrmCompletedUploadMapper.class}, (p, m, a) -> null));
            List<CrmCompletedData> rows = List.of(completed(901L, RETIRED.getNickName()), completed(null, RETIRED.getNickName()), completed(902L, OTHER_RETIRED.getNickName()));
            inject(completed, "dataMapper", Proxy.newProxyInstance(CrmCompletedDataMapper.class.getClassLoader(),
                new Class<?>[]{CrmCompletedDataMapper.class}, (p,m,a) -> rows));
            equal(2, completed.getSheetData(1L, "kaipiao").size(), "completed retains disabled ID and legacy-name rows");
            CrmForecastServiceImpl forecast = new CrmForecastServiceImpl(); inject(forecast, "userMapper", MAPPER);
            checksForecastWrites(forecast, Set.of(108L, 115L, 901L, 903L));
            login(XIE);
            equal(Set.of(111L,902L), scope("all"), "Xie reads own group including retired");
            equal(Set.of(111L), CrmDataScopeUtils.getRoleTierWritableUserIds(), "Xie writes self only");
            checksForecastWrites(forecast, Set.of(111L, 902L));
            denied(() -> CrmNamedDataExemption.checkRead(115L), "Xie cannot see manager personal data");
            checksBidInfoWrites();
            login(MANAGER);
            if (!scope("all").containsAll(USERS.keySet())) throw new AssertionError("manager lost a subordinate");
            if (!CrmDataScopeUtils.getRoleTierWritableUserIds().containsAll(Set.of(108L,111L,115L))) throw new AssertionError("manager writes narrowed");
            equal(new HashSet<>(USERS.keySet()), call(forecast,"baseReadableForecastUserIds",new Class<?>[]{Long.class},115L), "manager forecast is department scoped");
            equal(3, completed.getSheetData(1L,"kaipiao").size(), "manager completed unchanged");
            login(RETIRED);
            equal(Set.of(901L), scope("user:901,108,115"), "staff selection is self only");
            login(OTHER_LEAD);
            checksForecastWrites(forecast, Set.of(108L, 901L, 903L));
            if (!scope("all").contains(111L)) throw new AssertionError("unrelated lead rule changed");
            SysUser duplicateName = new SysUser(); duplicateName.setUserId(999L); duplicateName.setUserName("yanyue");
            if (CrmNamedDataExemption.usesNamedScope(duplicateName)) throw new AssertionError("rule must bind person ID");
            List<?> monitored = (List<?>)callStatic(CrmWeeklyReportServiceImpl.class,"filterMonitoredUsers",new Class<?>[]{List.class},new ArrayList<>(USERS.values()));
            if (monitored.contains(RETIRED) || monitored.contains(OTHER_RETIRED)) throw new AssertionError("retired owner appeared in weekly monitoring");
            equal(USERS.size()-2, monitored.size(), "weekly denominator excludes retired");
            System.out.println("PASS: named personnel scopes, delegation, manager compatibility, retained owners and weekly monitoring");
        }
        finally { SecurityContextHolder.clearContext(); }
    }

    private static void checksForecastWrites(CrmForecastServiceImpl service, Set<Long> expected) throws Exception
    {
        equal(expected, call(service, "writableForecastUserIds", new Class<?>[0]), "monthly forecast includes own group and explicit delegates only");
        inject(service, "customerMapper", Proxy.newProxyInstance(CrmCustomerMapper.class.getClassLoader(),
            new Class<?>[]{CrmCustomerMapper.class}, (p, m, a) -> List.of("测试客户")));
        CrmForecastData row = new CrmForecastData(); row.setId(1L);
        String month = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Shanghai")).toString();
        int[] writes = {0};
        inject(service, "dataMapper", Proxy.newProxyInstance(CrmForecastDataMapper.class.getClassLoader(),
            new Class<?>[]{CrmForecastDataMapper.class}, (p, m, a) -> switch (m.getName()) {
                case "selectById" -> row;
                case "selectByBusinessKey" -> null;
                case "updateStatus", "updateByBusinessKey" -> { writes[0]++; yield 1; }
                default -> throw new AssertionError(m.getName());
            }));
        for (String sheet : List.of("xinqian", "kaipiao_stock", "huikuan_stock"))
        {
            row.setSheetType(sheet); row.setCategory("维护合同"); row.setPaymentRound("回款1");
            for (SysUser owner : USERS.values())
            {
                row.setResponsibleUserId(owner.getUserId()); row.setForecastMonth(month);
                row.setDataJson("{\"预测维护金额\":0}");
                for (boolean status : List.of(true, false))
                {
                    int before = writes[0];
                    try
                    {
                        if (status) service.updateStatus(1L, 1L, "已完成");
                        else service.updateEditableFields(1L, 1L, "测试客户", "产品", "月中预测", null, null);
                        if (!expected.contains(owner.getUserId())) throw new AssertionError("foreign forecast write accepted");
                        equal(before + 1, writes[0], "allowed forecast edit reaches mapper");
                    }
                    catch (RuntimeException error)
                    {
                        if (expected.contains(owner.getUserId()) || !error.getMessage().contains("无权修改")) throw error;
                        equal(before, writes[0], "rejected forecast edit never writes");
                    }
                }
            }
        }
        row.setForecastMonth(java.time.YearMonth.parse(month).minusMonths(2).toString());
        try { service.updateStatus(1L, 1L, "已完成"); throw new AssertionError("expired forecast accepted"); }
        catch (RuntimeException error) { if (!error.getMessage().contains("已过修改期限")) throw error; }
    }

    private static void checksPartialIssueUpdate() throws Exception
    {
        CrmIssueServiceImpl service = new CrmIssueServiceImpl();
        CrmIssue stored = new CrmIssue(); stored.setId(10L);
        stored.setPrimaryResponsible("颜悦"); stored.setPrimaryResponsibleUserId(108L);
        final int[] writes = {0};
        inject(service, "issueMapper", Proxy.newProxyInstance(CrmIssueMapper.class.getClassLoader(),
            new Class<?>[]{CrmIssueMapper.class}, (p, m, a) -> switch (m.getName()) {
                case "selectIssueById" -> stored;
                case "updateIssue" -> { writes[0]++; yield 1; }
                case "generateAnomalies" -> 0;
                default -> throw new AssertionError(m.getName());
            }));
        CrmIssue patch = new CrmIssue(); patch.setId(10L); patch.setCause("局部更新");
        equal(1, service.updateIssue(patch), "Yan can update own issue without owner in payload");
        stored.setPrimaryResponsible("张瑶瑶"); stored.setPrimaryResponsibleUserId(115L);
        patch = new CrmIssue(); patch.setId(10L);
        equal(1, service.updateIssue(patch), "delegated manager remains writable");
        stored.setPrimaryResponsible("已离职一组"); stored.setPrimaryResponsibleUserId(901L);
        CrmIssue deniedPatch = new CrmIssue(); deniedPatch.setId(10L);
        denied(() -> service.updateIssue(deniedPatch), "group staff remain read only");
        stored.setPrimaryResponsible("颜悦"); stored.setPrimaryResponsibleUserId(108L);
        CrmIssue reassign = new CrmIssue(); reassign.setId(10L); reassign.setPrimaryResponsible("已离职二组");
        denied(() -> service.updateIssue(reassign), "cannot reassign to foreign owner");
        equal(2, writes[0], "denied requests never write");
        CrmCustomerServiceImpl customers = new CrmCustomerServiceImpl();
        CrmCustomer old = new CrmCustomer(); old.setId(20L); old.setCustomerManager("颜悦");
        inject(customers, "crmCustomerMapper", Proxy.newProxyInstance(CrmCustomerMapper.class.getClassLoader(),
            new Class<?>[]{CrmCustomerMapper.class}, (p, m, a) -> switch (m.getName()) {
                case "selectCrmCustomerById" -> old;
                case "selectCrmCustomerList" -> List.of();
                case "updateCrmCustomer" -> 1;
                default -> throw new AssertionError(m.getName());
            }));
        CrmCustomer customerPatch = new CrmCustomer(); customerPatch.setId(20L);
        equal(1, customers.updateCrmCustomer(customerPatch), "customer partial update preserves owner");

    }

    private static void checksBidInfoWrites() throws Exception
    {
        equal(Set.of(111L, 902L, 115L), CrmDataScopeUtils.getBidInfoTeamLeadUserIds(), "bid info includes own group and manager only");
        CrmBidInfoServiceImpl bids = new CrmBidInfoServiceImpl();
        inject(bids, "leadMapper", Proxy.newProxyInstance(CrmBusinessLeadMapper.class.getClassLoader(),
            new Class<?>[]{CrmBusinessLeadMapper.class}, (p, m, a) -> null));
        CrmBidInfo own = bid(XIE);
        CrmBidInfo subordinate = bid(OTHER_RETIRED);
        CrmBidInfo manager = bid(MANAGER);
        CrmBidInfo otherGroup = bid(RETIRED);
        List<CrmBidInfo> rows = List.of(own, subordinate, manager, otherGroup, bid(YAN));
        final boolean[] importing = {false};
        final int[] updates = {0};
        inject(bids, "mapper", Proxy.newProxyInstance(CrmBidInfoMapper.class.getClassLoader(),
            new Class<?>[]{CrmBidInfoMapper.class}, (p, m, a) -> switch (m.getName()) {
                case "selectByLeadNumber" -> importing[0] ? rows.stream().filter(row -> row.getLeadNumber().equals(a[0])).findFirst().orElse(null) : null;
                case "selectById" -> rows.stream().filter(row -> row.getId().equals(a[0])).findFirst().orElse(null);
                case "update" -> { updates[0]++; yield 1; }
                case "insert" -> 1;
                case "selectByIdsForUpdate" -> rows.stream().filter(row -> Arrays.asList((Long[]) a[0]).contains(row.getId())).toList();
                case "deleteByIds" -> ((Long[]) a[0]).length;
                default -> throw new AssertionError("Unexpected mapper call: " + m.getName());
            }));
        for (CrmBidInfo row : List.of(own, subordinate, manager))
            equal(1, bids.insert(row), "team lead can add for " + row.getCustomerRelationOwner());
        denied(() -> bids.insert(otherGroup), "team lead cannot add for another group");
        SysUser admin = new SysUser(); admin.setUserId(1L); admin.setUserName("admin");
        admin.setNickName("管理员"); admin.setStatus("0"); admin.setDelFlag("0");
        for (SysUser viewer : List.of(XIE, YAN, MANAGER, admin))
        {
            login(viewer);
            Set<Long> visible = CrmDataScopeUtils.getBidInfoTeamLeadUserIds();
            for (SysUser owner : List.of(XIE, YAN, MANAGER, RETIRED, OTHER_RETIRED))
            {
                if (visible != null && !visible.contains(owner.getUserId())) continue;
                CrmBidInfo edit = bid(owner);
                equal(1, bids.update(edit), "visible bid is editable by " + viewer.getNickName() + ": " + owner.getNickName());
            }
        }
        login(XIE);
        int accepted = updates[0];
        denied(() -> bids.update(bid(RETIRED)), "cannot edit an invisible bid");
        CrmBidInfo moveOut = bid(RETIRED); moveOut.setId(own.getId());
        denied(() -> bids.update(moveOut), "cannot move a visible bid to a foreign owner");
        CrmBidInfo steal = bid(XIE); steal.setId(otherGroup.getId());
        denied(() -> bids.update(steal), "cannot steal an invisible bid by changing owner");
        equal(accepted, updates[0], "rejected edits do not reach mapper");
        importing[0] = true;
        int year = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).getYear();
        CrmBidInfo imported = bid(OTHER_RETIRED);
        equal(1, bids.importCurrent(imported, year), "current import can update a visible group member");
        CrmBidInfo historical = bid(OTHER_RETIRED);
        historical.setBidDate(java.sql.Date.valueOf(java.time.LocalDate.of(year - 1, 6, 1)));
        equal(1, bids.importHistorical(historical, year - 1), "history import uses the same visible write scope");
        denied(() -> bids.importCurrent(bid(RETIRED), year), "import cannot touch a foreign group");
        importing[0] = false;

        login(RETIRED);
        denied(() -> bids.update(bid(RETIRED)), "staff cannot write bids even through the service");
        login(XIE);
        subordinate.setResponsibleUserId(null); // 历史记录按姓名校验
        equal(1, bids.update(bid(OTHER_RETIRED)), "visible legacy owner without stored ID remains editable");
        equal(3, bids.deleteByIds(new Long[]{own.getId(), subordinate.getId(), manager.getId()}), "team lead can delete within scope");
        denied(() -> bids.deleteByIds(new Long[]{subordinate.getId(), otherGroup.getId()}), "mixed batch must be rejected");
    }

    private static CrmBidInfo bid(SysUser owner)
    {
        CrmBidInfo row = new CrmBidInfo();
        row.setId(owner.getUserId());
        row.setBidTimeType("本周中标");
        row.setBidDate(new Date());
        row.setCustomerName("测试客户");
        row.setLeadNumber(owner.getUserName());
        row.setCustomerRelationOwner(owner.getNickName());
        row.setResponsibleUserId(owner.getUserId());
        row.setBidAmount(java.math.BigDecimal.ONE);
        return row;
    }

    private static SysUser user(Long id,String name,String nick,Long dept,String roleKey,String status)
    {
        SysUser u = new SysUser(); u.setUserId(id); u.setUserName(name); u.setNickName(nick);
        u.setDeptId(dept); u.setStatus(status); u.setDelFlag("0");
        SysRole role = new SysRole(); role.setRoleKey(roleKey); role.setStatus("0"); role.setDataScope("4");
        u.setRoles(List.of(role)); USERS.put(id,u); return u;
    }
    private static void login(SysUser u)
    {
        LoginUser login = new LoginUser(u.getUserId(),u.getDeptId(),u,Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,null,List.of()));
    }
    private static Set<?> scope(String requested)
    {
        BaseEntity q = new BaseEntity(); q.getParams().put("dataScope",requested); CrmDataScopeUtils.setResponsibleScope(q);
        return new HashSet<>((Collection<?>)q.getParams().get("responsibleUserIdScope"));
    }
    private static CrmCompletedData completed(Long id,String name)
    {
        CrmCompletedData row = new CrmCompletedData(); row.setResponsibleUserId(id); row.setResponsible(name);
        row.setSheetType("xinqian_product"); row.setDataJson("{}"); return row;
    }
    private static void inject(Object target,String name,Object value) throws Exception
    {
        Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); f.set(target,value);
    }
    private static Object call(Object target,String name,Class<?>[] types,Object... args) throws Exception
    {
        Method m = target.getClass().getDeclaredMethod(name,types); m.setAccessible(true); return m.invoke(target,args);
    }
    private static Object callStatic(Class<?> type,String name,Class<?>[] types,Object... args) throws Exception
    {
        Method m = type.getDeclaredMethod(name,types); m.setAccessible(true); return m.invoke(null,args);
    }
    private static void equal(Object expected,Object actual,String label)
    {
        if (!Objects.equals(expected,actual)) throw new AssertionError(label+": expected="+expected+", actual="+actual);
    }
    private static void denied(Runnable operation,String label)
    {
        try { operation.run(); } catch (ServiceException expected) { return; }
        throw new AssertionError(label);
    }
}
