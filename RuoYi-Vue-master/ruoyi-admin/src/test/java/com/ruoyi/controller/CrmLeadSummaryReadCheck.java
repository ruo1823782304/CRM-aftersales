package com.ruoyi.system.controller;

import com.alibaba.fastjson2.JSON;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.impl.CrmBusinessLeadServiceImpl;
import com.ruoyi.system.utils.CrmLeadModificationSummary;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** 实际 Controller/Service/Mapper 自检；数据库检查仅写连接级临时表。 */
public class CrmLeadSummaryReadCheck
{
    private static SysUser actor;
    private static final SysUser MANAGER = user(13, "manager");

    public static void main(String[] args) throws Exception
    {
        var before = new CrmBusinessLead(); before.setFollowUpDescription("旧内容");
        var after = new CrmBusinessLead(); after.setFollowUpDescription("新内容");
        String summary = CrmLeadModificationSummary.merge(before, after, "manager", MANAGER);
        var visible = CrmLeadModificationSummary.visible(summary, "staff");
        String version = CrmLeadModificationSummary.version(visible);
        check(version.matches("[0-9a-f]{64}"), "稳定版本");
        check(version.equals(CrmLeadModificationSummary.version(JSON.parseObject(JSON.toJSONString(visible)))), "数据库JSON重排不改变版本");
        check(!version.equals(CrmLeadModificationSummary.version(CrmLeadModificationSummary.visible(
            CrmLeadModificationSummary.merge(before, after, "manager", MANAGER), "staff"))), "同一秒相同内容的新修改仍为新版本");
        check(version.equals(CrmLeadModificationSummary.version(CrmLeadModificationSummary.visible(summary, "director"))), "取消上下级过滤，所有可读人员看到相同改动");
        check(CrmBusinessLeadController.class.getMethod("markLeaderSummaryRead", Long.class, Map.class)
            .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class).value().contains("system:businessLead:list"), "端点保留列表权限");
        if (args.length == 0) { System.out.println("PASS: summary versions and endpoint permission; database checks not run"); return; }

        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class}, (proxy, method, values) -> {
            return switch (method.getName()) {
                case "selectUserByUserName" -> actor;
                case "selectUserIdsByDeptIdAndChildren" -> List.of(10L, 11L, 13L, 16L);
                case "selectNickNamesByUserIds" -> List.of(actor.getNickName());
                case "selectRetainedUserIdsByRoleKeys" -> List.of();
                default -> throw new AssertionError(method.getName());
            };
        }));
        beans.registerSingleton("sysDeptMapper", Proxy.newProxyInstance(SysDeptMapper.class.getClassLoader(), new Class<?>[]{SysDeptMapper.class},
            (proxy, method, values) -> { var dept = new SysDept(); dept.setDeptId(201L); dept.setAncestors("0,100"); return dept; }));
        new SpringUtils().postProcessBeanFactory(beans);
        var source = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", args[0], "root", System.getenv("MYSQL_PWD"));
        var config = new Configuration(new Environment("check", new JdbcTransactionFactory(), source));
        var path = Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmBusinessLeadMapper.xml");
        try (var input = Files.newInputStream(path)) { new XMLMapperBuilder(input, config, path.toString(), config.getSqlFragments()).parse(); }
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession()) {
            try (var sql = session.getConnection().createStatement()) {
                for (String table : List.of("crm_business_lead", "crm_business_lead_summary_read")) {
                    String ddl;
                    try (var definition = sql.executeQuery("SHOW CREATE TABLE " + table)) {
                        definition.next(); ddl = definition.getString(2);
                    }
                    sql.execute(ddl.replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
                }
                sql.executeUpdate("INSERT INTO crm_business_lead (id, lead_number, customer_name, business_owner, customer_relation_owner, responsible_user_id, responsible_user_ids) VALUES (1,CONCAT('READ-CHECK-', UUID()),'测试客户','用户10','用户16',10,'10,16')");
            }
            var mapper = session.getMapper(CrmBusinessLeadMapper.class);
            mapper.updateLeaderSummary(1L, summary);
            session.commit();
            login(user(10, "staff"));
            var service = service(mapper);
            var row = list(service, session);
            check(!row.isLeaderSummaryRead() && version.equals(row.getLeaderSummaryVersion()), "首次读取未读");
            var controller = new CrmBusinessLeadController(); inject(controller, "service", service);
            controller.markLeaderSummaryRead(1L, Map.of("version", version, "userId", "11"));
            controller.markLeaderSummaryRead(1L, Map.of("version", version));
            session.commit();
            check(mapper.selectLeaderSummaryReads(10L, List.of(1L)).size() == 1, "重复点击幂等且只能标记本人");
            check(mapper.selectLeaderSummaryReads(11L, List.of(1L)).isEmpty(), "不能伪造他人已读");
            row = list(service(mapper), session);
            check(row.isLeaderSummaryRead(), "新页面/新服务实例保留已读");
            var json = tools.jackson.databind.json.JsonMapper.builder().build();
            String response = json.writeValueAsString(AjaxResult.success(row));
            var decoded = json.readTree(response).path("data");
            check(decoded.path("leaderSummaryRead").asBoolean() && version.equals(decoded.path("leaderSummaryVersion").asText()), "实际HTTP JSON包含已读及版本");
            check(!response.contains("leaderSummaryJson"), "内部总结不外泄");
            var forged = json.readValue("{\"leaderSummaryRead\":true,\"leaderSummaryVersion\":\"forged\"}", CrmBusinessLead.class);
            check(!forged.isLeaderSummaryRead() && forged.getLeaderSummaryVersion() == null, "业务保存不能伪造已读元数据");
            reject(() -> controller.markLeaderSummaryRead(1L, Map.of("version", "bad")), "版本无效");

            login(user(11, "staff")); session.clearCache();
            reject(() -> controller.markLeaderSummaryRead(1L, Map.of("version", version)), "无权查看");
            login(user(16, "staff"));
            row = list(service, session);
            check(version.equals(row.getLeaderSummaryVersion()) && !row.isLeaderSummaryRead(), "客户关系责任人与业务责任人均可查看，已读各自独立");
            controller.markLeaderSummaryRead(1L, Map.of("version", version));
            check(list(service, session).isLeaderSummaryRead(), "客户关系责任人可提交本人已读");
            login(user(12, "sysadmin"));
            check(!list(service, session).isLeaderSummaryRead(), "不同账号独立未读");
            login(MANAGER); session.clearCache();
            controller.markLeaderSummaryRead(1L, Map.of("version", version));
            check(list(service, session).isLeaderSummaryRead(), "修改人本人可查看并标记已读");

            // 任意层级的新改动均可见，每次都恢复未读。
            before.setLeaderSummaryJson(summary);
            String directorSummary = CrmLeadModificationSummary.merge(before, after, "director", user(14, "director"));
            mapper.updateLeaderSummary(1L, directorSummary);
            row = list(service, session);
            check(!row.isLeaderSummaryRead(), "可见的新总结未读");
            controller.markLeaderSummaryRead(1L, Map.of("version", row.getLeaderSummaryVersion()));
            before.setLeaderSummaryJson(directorSummary);
            mapper.updateLeaderSummary(1L, CrmLeadModificationSummary.merge(before, after, "team_lead", user(15, "team_lead")));
            check(!list(service, session).isLeaderSummaryRead(), "组长修改同样对经理可见并恢复未读");
            check(list(service, session).getLeaderSummaries().size() == 3, "同一线索多次改动同时保留");

            login(user(10, "staff"));
            row = list(service, session);
            check(!row.isLeaderSummaryRead(), "新可见版本恢复未读");
            reject(() -> controller.markLeaderSummaryRead(1L, Map.of("version", version)), "已更新");
            controller.markLeaderSummaryRead(1L, Map.of("version", row.getLeaderSummaryVersion()));
            check(list(service, session).isLeaderSummaryRead(), "新版本可标记已读");
            mapper.deleteLeaderSummaryReads(new Long[]{1L});
            check(mapper.selectLeaderSummaryReads(10L, List.of(1L)).isEmpty(), "删除线索时可清理已读记录");
            check(mapper.selectById(1L).getUpdateTime().equals(mapper.selectById(1L).getCreateTime()), "点击不改业务修改时间");

            // 页面编辑与导入更新共用的持久化回调：员工写入、同人重复写入和管理员排除。
            var record = CrmBusinessLeadServiceImpl.class.getDeclaredMethod("recordLeaderSummary", CrmBusinessLead.class, Long.class, int.class, String[].class);
            record.setAccessible(true);
            for (var editor : List.of(user(10,"staff"), user(10,"staff"), user(16,"staff"), user(1,"admin"), user(17,"data_entry"))) {
                login(editor); session.clearCache();
                var previous = mapper.selectByIdForUpdate(1L);
                try (var sql = session.getConnection().createStatement()) {
                    sql.executeUpdate("UPDATE crm_business_lead SET follow_up_description = UUID() WHERE id=1");
                }
                session.clearCache();
                record.invoke(service, previous, 1L, 1, new String[0]);
                var saved = mapper.selectById(1L);
                boolean excluded = editor.isAdmin() || "data_entry".equals(editor.getRoles().get(0).getRoleKey());
                check(excluded == Objects.equals(previous.getLeaderSummaryJson(), saved.getLeaderSummaryJson()), "员工逐次记录，admin/二部管理员保留原有记录且不新增");
            }
            login(user(16,"staff"));
            check(list(service, session).getLeaderSummaries().size() == 6, "两列责任人可查看员工及领导的全部六次有效改动");
            session.rollback();
        } finally { SecurityContextHolder.clearContext(); }
        System.out.println("PASS: click persistence, user/visibility isolation, stale versions, idempotence, JSON and actual temporary-table SQL; no business data written");
    }

    private static CrmBusinessLead list(CrmBusinessLeadServiceImpl service, SqlSession session) {
        session.clearCache(); var query = new CrmBusinessLead();
        com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils.applyReadScope(query);
        return service.selectList(query).get(0);
    }
    private static CrmBusinessLeadServiceImpl service(CrmBusinessLeadMapper mapper) throws Exception {
        var service = new CrmBusinessLeadServiceImpl(); inject(service, "mapper", mapper); return service;
    }
    private static void login(SysUser value) {
        actor = value;
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(value.getUserId(), value.getDeptId(), value, Set.of()), null, List.of()));
    }
    private static SysUser user(long id, String role) {
        var user = new SysUser(id); user.setUserName("reader" + id); user.setNickName("用户" + id); user.setStatus("0"); user.setDelFlag("0"); user.setDeptId(201L);
        var assigned = new SysRole(); assigned.setRoleKey(role); assigned.setStatus("0"); user.setRoles(List.of(assigned)); return user;
    }
    private static void inject(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    private static void reject(Runnable action, String message) {
        try { action.run(); throw new AssertionError("应拒绝：" + message); }
        catch (ServiceException expected) { check(expected.getMessage().contains(message), expected.getMessage()); }
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
