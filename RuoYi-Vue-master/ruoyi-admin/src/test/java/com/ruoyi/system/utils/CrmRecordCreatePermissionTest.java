package com.ruoyi.system.utils;

import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.controller.*;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.*;

/** Controller regression belongs to ruoyi-admin; mocked persistence, no server or database. */
public class CrmRecordCreatePermissionTest
{
    public static void main(String[] args) throws Exception
    {
        List<SysUser> users = List.of(user(1, "admin", "admin"), user(2, "staff", "staff"),
            user(3, "manager", "manager"), user(4, "lead", "team_lead"), user(5, "entry", "data_entry"),
            user(6, "sysadmin", "sysadmin"), user(108, "yanyue", "team_lead"), user(115, "zhangyaoyao", "manager"));
        SysUserMapper mapper = (SysUserMapper) Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class}, (p, m, a) -> switch (m.getName()) {
            case "selectUserById" -> users.stream().filter(u -> u.getUserId().equals(a[0])).findFirst().orElse(null);
            case "selectUserByUserName" -> users.stream().filter(u -> u.getUserName().equals(a[0])).findFirst().orElse(null);
            case "selectRetainedUserByNickName" -> users.stream().filter(u -> u.getNickName().equals(a[0])).findFirst().orElse(null);
            case "selectUserIdsByDeptIdAndChildren" -> users.stream().map(SysUser::getUserId).toList();
            case "selectRetainedUserIdsByRoleKeys" -> users.stream().filter(u -> ((List<?>)a[0]).contains(u.getRoles().get(0).getRoleKey())).map(SysUser::getUserId).toList();
            case "selectAllRetainedUserBriefs" -> briefs(users);
            case "selectUserBriefsByUserIds" -> briefs(users.stream().filter(u -> ((List<?>)a[0]).contains(u.getUserId())).toList());
            default -> throw new AssertionError(m.getName());
        });
        var beans = new DefaultListableBeanFactory(); beans.registerSingleton("users", mapper);
        beans.registerSingleton("depts", Proxy.newProxyInstance(SysDeptMapper.class.getClassLoader(), new Class<?>[]{SysDeptMapper.class}, (p, m, a) -> {
            var dept = new SysDept(); dept.setDeptId((Long)a[0]); dept.setAncestors("0,100"); return dept;
        }));
        new SpringUtils().postProcessBeanFactory(beans);
        var options = new CrmScopeController(); inject(options, "userMapper", mapper);
        try {
            for (SysUser actor : users) {
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(actor.getUserId(), 201L, actor, Set.of()), null));
                for (String kind : List.of("Contract", "Invoice", "Payment")) {
                    var choices = (List<?>)options.createOwners(kind.toLowerCase()).get("data");
                    Set<Long> selectable = new HashSet<>();
                    for (Object choice : choices) selectable.add(((Number)((Map<?,?>)choice).get("userId")).longValue());
                    boolean named = actor.getUserId() == 108;
                    if (actor.getUserId() == 2) check(selectable.equals(Set.of(2L)), "Staff choices must remain self only");
                    if (named) check(selectable.equals(Set.of(108L,115L)), "Named delegated owner must remain selectable");
                    if (actor.getUserId() == 3) check(selectable.containsAll(Set.of(3L,4L,108L,115L)) && !selectable.contains(2L), "Management choices retain peer access, exclude staff");
                    if (List.of(1L,5L,6L).contains(actor.getUserId())) check(selectable.size() == users.size(), "Existing admin/department/sysadmin scope remains");
                    Object controller = Class.forName("com.ruoyi.system.controller.Crm" + kind + "Controller").getConstructor().newInstance();
                    Class<?> type = Class.forName("com.ruoyi.system.domain.Crm" + kind);
                    Class<?> service = Class.forName("com.ruoyi.system.service.ICrm" + kind + "Service");
                    int[] inserts = {0};
                    inject(controller, "crm" + kind + "Service", Proxy.newProxyInstance(service.getClassLoader(), new Class<?>[]{service}, (p,m,a) -> { inserts[0]++; return 1; }));
                    for (SysUser owner : users) {
                        Object row = type.getConstructor().newInstance();
                        type.getMethod("setResponsibleUserId", Long.class).invoke(row, owner.getUserId());
                        type.getMethod("setResponsible", String.class).invoke(row, owner.getNickName());
                        boolean accepted;
                        try { accepted = ((AjaxResult)controller.getClass().getMethod("add", type).invoke(controller, row)).isSuccess(); }
                        catch (InvocationTargetException error) {
                            if (!(error.getCause() instanceof ServiceException)) throw error;
                            accepted = false;
                        }
                        check(accepted == selectable.contains(owner.getUserId()), kind + ": choices must agree with unchanged create permissions");
                    }
                    check(inserts[0] == selectable.size(), "Denied creates never reach persistence");
                }
            }
        } finally { SecurityContextHolder.clearContext(); }
        System.out.println("PASS: existing staff, management, admin/department/sysadmin and named delegation create permissions match all three owner lists.");
    }
    private static List<Map<String,Object>> briefs(List<SysUser> users) {
        return users.stream().map(u -> Map.<String,Object>of("userId",u.getUserId(),"nickName",u.getNickName())).toList();
    }
    private static SysUser user(long id, String name, String roleKey) {
        var user = new SysUser(); user.setUserId(id); user.setUserName(name); user.setNickName(name); user.setDeptId(201L); user.setStatus("0"); user.setDelFlag("0");
        var role = new SysRole(); role.setRoleKey(roleKey); role.setStatus("0"); role.setDataScope("4"); user.setRoles(List.of(role)); return user;
    }
    private static void inject(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target,value);
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
