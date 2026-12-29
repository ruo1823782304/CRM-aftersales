package com.ruoyi.system.service.impl;

import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.utils.CrmSigningChangeRules;

/** main 自检；传 crm.jdbc.url / crm.jdbc.password 可连接测试库，所有测试写入最终回滚。 */
public class CrmSigningChangeServiceImplTest
{
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    static final LocalDate TODAY = LocalDate.now(ZONE);
    static SysUser current;

    public static void main(String[] args) throws Exception
    {
        for (int days : new int[]{29, 28, 0, -1}) {
            CrmBusinessLead row = lead(); row.setSigningDueDate(TODAY.plusDays(days));
            eq(days <= 28, CrmSigningChangeRules.requiresDecision(row, TODAY));
            if (days <= 28) fails(() -> CrmSigningChangeRules.validateDecision(row, TODAY));
            else CrmSigningChangeRules.validateDecision(row, TODAY);
            row.setNeedChange("否"); CrmSigningChangeRules.validateDecision(row, TODAY); eq("否", row.getGenerateChange());
            row.setContractSigned("是"); eq(false, CrmSigningChangeRules.requiresDecision(row, TODAY));
        }
        CrmBusinessLead unsigned = lead(); unsigned.setNeedChange("否"); unsigned.setGenerateChange("否");
        CrmBusinessLeadServiceImpl.applyFridayCalculation(unsigned, TODAY.with(java.time.DayOfWeek.FRIDAY));
        eq("否", unsigned.getNeedChange()); eq("否", unsigned.getGenerateChange());
        CrmBusinessLead missingDecision = lead();
        String missing = com.ruoyi.system.utils.CrmWeeklyDataValidator.validate("business_lead", List.of(missingDecision)).toString();
        if (!missing.contains("是否需要变更") || !missing.contains("是否生成变更")) throw new AssertionError(missing);
        if (System.getProperty("crm.jdbc.url") == null) { System.out.println("Signing change date boundary checks passed"); return; }
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(CrmSigningChangeServiceImplTest.class.getClassLoader(),
            new Class<?>[]{SysUserMapper.class}, (p,m,a) -> switch (m.getName()) {
                case "selectUserByUserName" -> current;
                case "selectUserById" -> user((Long)a[0]);
                case "selectActiveUserIdsByRoleKeys" -> List.of();
                case "selectAllRetainedUserBriefs" -> List.of(Map.of("userId", 900001L, "nickName", "测试客户经理"));
                default -> null;
            }));
        new SpringUtils().postProcessBeanFactory(beans);
        UnpooledDataSource source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", System.getProperty("crm.jdbc.url"),
            "root", System.getProperty("crm.jdbc.password"));
        Configuration config = new Configuration(new Environment("check", new JdbcTransactionFactory(), source));
        config.setMapUnderscoreToCamelCase(false);
        for (String mapper : List.of("CrmBusinessLeadMapper", "CrmSigningChangeMapper")) {
            String path = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/" + mapper + ".xml";
            try (var input = new FileInputStream(path)) { new XMLMapperBuilder(input, config, path, config.getSqlFragments()).parse(); }
        }
        try (SqlSession session = new SqlSessionFactoryBuilder().build(config).openSession(false)) {
            try {
                CrmBusinessLeadMapper leads = session.getMapper(CrmBusinessLeadMapper.class);
                CrmSigningChangeMapper changes = session.getMapper(CrmSigningChangeMapper.class);
                CrmSigningChangeServiceImpl service = new CrmSigningChangeServiceImpl();
                field(service,"leadMapper",leads); field(service,"changeMapper",changes);
                CrmBusinessLeadServiceImpl sourceService = new CrmBusinessLeadServiceImpl();
                field(sourceService,"mapper",leads); field(sourceService,"signingChangeService",service);
                field(sourceService,"bidInfoMapper",Proxy.newProxyInstance(CrmSigningChangeServiceImplTest.class.getClassLoader(), new Class<?>[]{CrmBidInfoMapper.class},
                    (p,m,a) -> m.getReturnType() == int.class ? 0 : null));
                login(1L);
                CrmBusinessLead lead = lead(); lead.setLeadNumber("SIGN-CHECK-" + UUID.randomUUID());
                lead.setNeedChange("否"); lead.setGenerateChange("否"); leads.insert(lead);
                lead.setNeedChange("是"); lead.setGenerateChange("是");
                eq(1, sourceService.updateEditable(lead)); eq(0, service.triggerChange(lead.getId()));
                login(900001L);
                CrmSigningChange change = changes.selectOpenByLeadNumber(lead.getLeadNumber());
                CrmSigningChange request = new CrmSigningChange(); request.setId(change.getId());
                request.setChangedTime(date(TODAY.plusDays(38))); request.setChangeReason("自检改期");
                lead.setResponsibleUserId(900002L); lead.setResponsibleUserIds("900002"); leads.updateEditable(lead);
                fails(() -> service.saveDraft(request));
                CrmSigningChange oldOwnerQuery = new CrmSigningChange(); oldOwnerQuery.setCustomerName(lead.getCustomerName());
                oldOwnerQuery.getParams().put("responsibleUserIdScope", Set.of(900001L));
                eq(0, changes.selectChangeList(oldOwnerQuery).size());
                lead.setResponsibleUserId(900001L); lead.setResponsibleUserIds("900001"); leads.updateEditable(lead);
                eq(1, service.saveDraft(request));
                lead.setGenerateChange("否"); leads.updateEditable(lead); fails(() -> service.submitChange(request));
                lead.setGenerateChange("是"); leads.updateEditable(lead); eq(1, service.submitChange(request));
                login(1L); eq(1, service.approveAndDispatch(change.getId(), "通过", "同意"));
                eq(1, service.importChanges(List.of(changes.selectChangeById(change.getId()))));
                eq(TODAY.plusDays(38), leads.selectById(lead.getId()).getSigningDueDate());
                fails(() -> service.approveAndDispatch(change.getId(), "通过", "重复审批"));
                lead.setGenerateChange("是"); leads.updateEditable(lead);
                eq(1, service.triggerChange(lead.getId()));
                CrmSigningChange second = changes.selectOpenByLeadNumber(lead.getLeadNumber()); eq(2, second.getChangeCount());
                login(900001L); request.setId(second.getId()); request.setChangedTime(date(TODAY.plusDays(50)));
                eq(1, service.submitChange(request)); login(1L); eq(1, service.approveAndDispatch(second.getId(), "不通过", "不批准"));
                eq(null, changes.selectChangeById(second.getId()).getChangeCount());
                eq(1, service.importChanges(List.of(changes.selectChangeById(second.getId()))));
                eq(TODAY.plusDays(38), leads.selectById(lead.getId()).getSigningDueDate());
                eq(1, service.triggerChange(lead.getId()));
                lead.setNeedChange("否"); lead.setGenerateChange("否"); eq(1, sourceService.updateEditable(lead));
                eq(null, changes.selectOpenByLeadNumber(lead.getLeadNumber()));
                CrmSigningChange query = new CrmSigningChange(); query.setCustomerName(lead.getCustomerName());
                eq(2, changes.selectChangeList(query).size());
                query.getParams().put("selectedIds", List.of(change.getId()));
                eq(1, changes.selectChangeList(query).size());
                eq(1L, session.selectOne("com.ruoyi.system.mapper.CrmSigningChangeMapper.selectChangeList_COUNT", query));
                query.getParams().put("responsibleUserIdScope", Set.of(-1L));
                eq(0, changes.selectChangeList(query).size());
                System.out.println("Signing change real SQL, generation, submission, approval, rejection, history, and scope checks passed (rolled back)");
            } finally { session.rollback(); SecurityContextHolder.clearContext(); }
        }
    }

    static CrmBusinessLead lead() {
        CrmBusinessLead row = new CrmBusinessLead(); row.setLeadDisposition("中标"); row.setContractSigned("否");
        row.setCurrentStage("投果-中标"); row.setStakeDate(date(TODAY.minusDays(14)));
        row.setOutputAmount(java.math.BigDecimal.ONE); row.setCustomerName("SIGN-CHECK-" + UUID.randomUUID());
        row.setCustomerRelationOwner("测试客户经理"); row.setResponsibleUserId(900001L); row.setResponsibleUserIds("900001");
        return row;
    }
    static SysUser user(Long id) {
        SysUser user = new SysUser(); user.setUserId(id); user.setUserName("sign-check-" + id); user.setNickName("测试客户经理");
        user.setDelFlag("0"); user.setStatus("0"); SysRole role = new SysRole(); role.setRoleKey(id == 1L ? "admin" : "staff"); role.setStatus("0");
        user.setRoles(List.of(role)); return user;
    }
    static void login(Long id) { current = user(id); SecurityContextHolder.getContext().setAuthentication(
        new UsernamePasswordAuthenticationToken(new LoginUser(id, 1L, current, Set.of("*:*:*")), null, List.of())); }
    static Date date(LocalDate day) { return Date.from(day.atStartOfDay(ZONE).toInstant()); }
    static void field(Object object,String name,Object value) throws Exception { Field field=object.getClass().getDeclaredField(name); field.setAccessible(true); field.set(object,value); }
    static void eq(Object a,Object b) { if (!Objects.equals(a,b)) throw new AssertionError(a + " != " + b); }
    static void fails(Runnable action) { try { action.run(); throw new AssertionError("Expected rejection"); } catch (ServiceException expected) {} }
}
