package com.ruoyi.system.controller;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.mapper.CrmBusinessLeadMapper;
import com.ruoyi.system.mapper.CrmBidInfoMapper;
import com.ruoyi.system.mapper.CrmDashboardMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmSigningChangeService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.impl.CrmBusinessLeadServiceImpl;
import com.ruoyi.system.service.impl.CrmDashboardServiceImpl;

/** 无框架回归：发文汇总仍返回指标；仅页面权限可新增；重复编号不覆盖。 */
public class CrmDepartmentReportFixesTest
{
    public static void main(String[] args) throws Exception
    {
        SysUser user = new SysUser();
        user.setUserId(901L); user.setUserName("report-check"); user.setNickName("线索检查员");
        SysRole role = new SysRole(); role.setRoleKey("staff"); role.setStatus("0"); role.setDataScope("5");
        user.setDelFlag("0"); user.setRoles(List.of(role));
        LoginUser login = new LoginUser(901L, null, user, Set.of("system:businessLead:list"));
        var original = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
        SecurityContextHolder.setContext(context);
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", proxy(SysUserMapper.class, (p, m, a) -> switch (m.getName()) {
            case "selectUserByUserName" -> user;
            case "selectAllRetainedUserBriefs" -> List.of(Map.of("userId", 901L, "nickName", "线索检查员"));
            case "selectNickNamesByUserIds" -> List.of("线索检查员");
            default -> null;
        }));
        new SpringUtils().postProcessBeanFactory(beans);
        try {
            checkInsert();
            checkPromotion();
        } finally { SecurityContextHolder.setContext(original); }
        System.out.println("Department report metrics and lead creation checks passed");
    }

    private static void checkInsert() throws Exception
    {
        String permission = CrmBusinessLeadController.class.getMethod("add", CrmBusinessLead.class)
            .getAnnotation(PreAuthorize.class).value();
        check(permission.equals("@ss.hasPermi('system:businessLead:list')"), "新增与页面访问使用相同权限");
        CrmBusinessLeadServiceImpl service = new CrmBusinessLeadServiceImpl();
        Map<String, CrmBusinessLead> stored = new HashMap<>();
        AtomicInteger writes = new AtomicInteger();
        field(service, "mapper", proxy(CrmBusinessLeadMapper.class, (p, m, a) -> {
            if (!m.getName().equals("insert")) throw new AssertionError("新增不应调用更新或导入：" + m.getName());
            CrmBusinessLead row = (CrmBusinessLead) a[0];
            if (stored.containsKey(row.getLeadNumber())) throw new DuplicateKeyException("duplicate");
            row.setId(1000L + writes.incrementAndGet()); stored.put(row.getLeadNumber(), row); return 1;
        }));
        field(service, "bidInfoMapper", proxy(CrmBidInfoMapper.class, (p, m, a) -> 0));
        field(service, "signingChangeService", proxy(ICrmSigningChangeService.class, (p, m, a) -> 0));
        field(service, "weeklyReportService", proxy(ICrmWeeklyReportService.class, (p, m, a) -> null));
        fails(() -> service.insert(new CrmBusinessLead()), "线索编号");
        CrmBusinessLead row = new CrmBusinessLead();
        row.setId(7L); row.setLeadNumber(" L-001 "); row.setFollowUpStatus("跟进中");
        check(service.insert(row) == 1 && row.getId() == 1001L, "新增生成主键，不使用客户端ID");
        check("L-001".equals(row.getLeadNumber()), "编号去除首尾空格");
        check("线索检查员".equals(row.getCustomerRelationOwner()) && Long.valueOf(901L).equals(row.getResponsibleUserId()),
            "未填负责人时归属当前员工");
        CrmBusinessLead duplicate = new CrmBusinessLead(); duplicate.setLeadNumber("L-001");
        fails(() -> service.insert(duplicate), "线索编号已存在");
        check(stored.get("L-001") == row && writes.get() == 1, "重复编号不得修改已存在数据");
        CrmBusinessLead invalid = new CrmBusinessLead(); invalid.setLeadNumber("L-002"); invalid.setFollowUpStatus("错误状态");
        fails(() -> service.insert(invalid), "跟进情况");
        check(writes.get() == 1, "非法数据不得写入");
    }

    private static void checkPromotion() throws Exception
    {
        CrmDashboardServiceImpl service = new CrmDashboardServiceImpl();
        field(service, "dashboardMapper", proxy(CrmDashboardMapper.class, (p, m, a) -> {
            Map<?, ?> params = (Map<?, ?>) a[0];
            check(List.of(901L).equals(params.get("userIds")), "汇总与指标保留当前人员数据权限");
            return switch (m.getName()) {
                case "selectBusinessPromotionKeyMetrics" -> Map.of("totalCount", 3);
                case "selectBusinessPromotionSummary" -> List.of(Map.of("customerCount", 2));
                default -> throw new AssertionError(m.getName());
            };
        }));
        for (boolean byPublication : new boolean[] {true, false}) {
            Map<String, Object> result = service.getBusinessPromotionStats(byPublication);
            check(Map.of("totalCount", 3).equals(result.get("keyMetrics")), "两种汇总都必须返回关键指标");
            check(((List<?>) result.get("summary")).size() == 1, "保留汇总结果");
        }
    }

    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler)
    {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
    private static void field(Object object, String name, Object value) throws Exception
    {
        Field field = object.getClass().getDeclaredField(name); field.setAccessible(true); field.set(object, value);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static void fails(Runnable action, String message)
    {
        try { action.run(); throw new AssertionError("应拒绝：" + message); }
        catch (ServiceException expected) { check(expected.getMessage().contains(message), expected.getMessage()); }
    }
}
