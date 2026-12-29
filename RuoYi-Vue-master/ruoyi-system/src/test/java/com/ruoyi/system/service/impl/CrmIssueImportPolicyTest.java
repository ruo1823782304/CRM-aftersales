package com.ruoyi.system.service.impl;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmIssue;
import com.ruoyi.system.mapper.CrmIssueMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.mapper.SysDeptMapper;

/** No database/framework runner required: invoke main to verify the real import service. */
public class CrmIssueImportPolicyTest
{
    private static final LocalDate FRIDAY = LocalDate.of(2026, 11, 13);

    public static void main(String[] args) throws Exception
    {
        var configuration = new org.apache.ibatis.session.Configuration();
        String mapperPath = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmIssueMapper.xml";
        try (var input = java.nio.file.Files.newInputStream(java.nio.file.Path.of(mapperPath)))
        {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, configuration, mapperPath, configuration.getSqlFragments()).parse();
        }
        String deleteSql = configuration.getMappedStatement(CrmIssueMapper.class.getName() + ".deleteIssuesInScope")
            .getBoundSql(new CrmIssue()).getSql().trim().replaceAll("\\s+", " ");
        check(deleteSql.equalsIgnoreCase("delete from crm_issue"), "Replacement SQL must remove every issue, including anomalies and closed rows");
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("customerMapper", Proxy.newProxyInstance(
            com.ruoyi.system.mapper.CrmCustomerMapper.class.getClassLoader(), new Class<?>[]{com.ruoyi.system.mapper.CrmCustomerMapper.class},
            (proxy, method, values) -> List.of("测试客户")));
        beans.registerSingleton("userMapper", Proxy.newProxyInstance(
            SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class}, (proxy, method, values) ->
                method.getName().equals("selectUserIdsByDeptIdAndChildren")
                    ? (Long.valueOf(300L).equals(values[0]) ? List.of(5L, 6L) : List.of(2L, 3L, 4L)) : null));
        beans.registerSingleton("deptMapper", Proxy.newProxyInstance(
            SysDeptMapper.class.getClassLoader(), new Class<?>[]{SysDeptMapper.class}, (proxy, method, values) -> {
                var dept = new SysDept(); dept.setDeptId((Long) values[0]); dept.setAncestors("0,100"); return dept;
            }));
        new SpringUtils().postProcessBeanFactory(beans);
        try
        {
            checkManualCreation();
            for (long userId : new long[]{1, 2, 3, 4, 5})
            {
                long owner = userId == 5 ? 5L : 2L;
                Map<String, CrmIssue> rows = new LinkedHashMap<>();
                CrmIssue anomaly = issue("A", "old", 10L, owner); anomaly.setSubmitStatus("已提交"); anomaly.setStarred(1);
                anomaly.setLeaderNote("旧批注"); anomaly.setCause("旧原因"); anomaly.setFollowUpPlan("旧计划");
                anomaly.setCloseTime(new Date());
                String previousStatus = userId == 2 ? "关闭" : "待分配";
                anomaly.setIssueStatus(previousStatus);
                rows.put("A", anomaly); rows.put("outside", issue("outside", "outside", 20L, owner));
                rows.put("foreign", issue("foreign", "other department", 30L, 900L));
                int[] deleted = {0};
                var mapper = (CrmIssueMapper) Proxy.newProxyInstance(CrmIssueImportPolicyTest.class.getClassLoader(), new Class<?>[]{CrmIssueMapper.class},
                    (proxy, method, values) -> {
                        switch (method.getName())
                        {
                            case "selectIssueList": return rows.values().stream().filter(row -> inScope((CrmIssue) values[0], row))
                                .filter(row -> !"关闭".equals(row.getIssueStatus()) || Boolean.TRUE.equals(((CrmIssue) values[0]).getParams().get("includeClosed"))).toList();
                            case "deleteIssuesInScope":
                                deleted[0]++; int size = rows.size();
                                rows.values().removeIf(row -> inScope((CrmIssue) values[0], row)); return size - rows.size();
                            case "selectByIssueNo": return rows.get((String) values[0]);
                            case "selectIssueById": return rows.get("A");
                            case "batchInsert":
                                for (Object value : (List<?>) values[0]) { CrmIssue row = (CrmIssue) value; rows.put(row.getIssueNo(), row); }
                                return ((List<?>) values[0]).size();
                            case "insertIssue": CrmIssue inserted = (CrmIssue) values[0]; rows.put(inserted.getIssueNo(), inserted); return 1;
                            case "updateIssue":
                                CrmIssue updated = (CrmIssue) values[0];
                                check(updated.getId().equals(10L), "Upsert must retain the existing database ID");
                                var target = rows.get(updated.getIssueNo() == null ? "A" : updated.getIssueNo());
                                if (updated.getIssueNo() != null) {
                                    check(updated.getStarred().equals(1), "Upsert must retain the shared star");
                                    target.setTitle(updated.getTitle());
                                }
                                if (updated.getIssueStatus() != null) target.setIssueStatus(updated.getIssueStatus());
                                if (updated.getFollowResponsibility() != null) target.setFollowResponsibility(updated.getFollowResponsibility());
                                return 1;
                            case "updateImportRetentionById":
                                CrmIssue imported = (CrmIssue) values[0];
                                CrmIssue stored = rows.get(imported.getIssueNo());
                                stored.setRetainDays(imported.getRetainDays());
                                stored.setRetainNature(imported.getRetainNature());
                                return 1;
                            case "generateAnomalies":
                                if (values[0] == null && userId != 1)
                                    check(((Map<?, ?>) values[1]).get("issueImportDeptId").equals(userId == 5 ? 300L : 201L), "Anomaly refresh must stay in the importing department");
                                for (CrmIssue row : rows.values())
                                    if ((values[0] == null ? inScope(scopeQuery(values[1]), row) : values[0].equals(row.getId()))
                                            && row.getSubmitStatus() == null && !"关闭".equals(row.getIssueStatus()))
                                        row.setSubmitStatus("待提交");
                                return 0;
                            default: throw new AssertionError("Unexpected mapper call: " + method.getName());
                        }
                    });
                var service = new CrmIssueServiceImpl();
                var field = CrmIssueServiceImpl.class.getDeclaredField("issueMapper"); field.setAccessible(true); field.set(service, mapper);
                var user = new SysUser(); user.setUserId(userId); user.setNickName("test"); user.setStatus("0"); user.setDelFlag("0");
                user.setUserName(new String[]{"admin", "2admin", "other-admin", "staff", "new-department-admin"}[(int) userId - 1]);
                user.setDeptId(userId == 5 ? 300L : 201L);
                var role = new SysRole(); role.setStatus("0");
                role.setRoleKey(new String[]{"admin", "data_entry", "sysadmin", "staff", "data_entry"}[(int) userId - 1]);
                user.setRoles(List.of(role));
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new LoginUser(userId, 1L, user, Set.of()), null));
                var edited = issue("A", "updated", null, owner);
                edited.setIssueStatus("关闭"); edited.setFollowResponsibility("产品");
                edited.setSubmitTime(Date.from(Instant.parse("2026-11-05T16:00:00Z")));
                edited.setRetainDays(99L);
                edited.setRetainNature("历史问题");
                var added = issue("new", "new", null, owner);
                String newStatus = userId % 2 == 0 ? "审核打回到分配人" : "验证打回到分配人";
                added.setIssueStatus(newStatus); added.setFollowResponsibility("客服");
                added.setSubmitTime(Date.from(Instant.parse("2026-11-04T16:00:00Z")));
                added.setRetainDays(2L);
                added.setRetainNature("新增问题");
                var missingDate = issue("no-date", "no-date", null, owner);
                missingDate.setRetainDays(9L);
                missingDate.setRetainNature("历史问题");
                boolean friday = userId != 4;
                var result = service.importIssues(List.of(edited, added, missingDate), friday ? FRIDAY : FRIDAY.plusDays(1));
                check(result.get("inserted").equals(3), "Import must process all rows");
                check(rows.get("A").getTitle().equals("updated") && rows.containsKey("new"), "Import must update or insert by issue number");
                String importedStatus = userId != 4 ? "关闭" : previousStatus;
                check(importedStatus.equals(rows.get("A").getIssueStatus()), "Full replacement uses the imported status; incremental imports retain status permissions");
                check(newStatus.equals(rows.get("new").getIssueStatus()), "New records may include every field for every importer");
                check("产品".equals(rows.get("A").getFollowResponsibility()), "Use the manually supplied responsibility, never derive it from status");
                checkRetention(rows.get("A"), friday ? 7L : 99L, friday ? "新增问题" : "历史问题");
                checkRetention(rows.get("new"), friday ? 8L : 2L, friday ? "历史问题" : "新增问题");
                checkRetention(rows.get("no-date"), friday ? null : 9L, friday ? null : "历史问题");
                if (userId == 1 || userId == 2 || userId == 5)
                {
                    int expectedSize = userId == 1 ? 3 : 4;
                    check(deleted[0] == 1 && rows.size() == expectedSize && !rows.containsKey("outside"), user.getUserName() + " must replace its entire scope, including anomalies");
                    check(rows.containsKey("foreign") == (userId != 1), "Only admin may delete foreign department issues");
                    check(rows.get("A").getSubmitStatus() == null, "Replacement must discard the old anomaly workflow, including closed issues");
                    check(Integer.valueOf(0).equals(rows.get("A").getStarred()), "Replacement must clear the old shared star");
                    check(rows.get("A").getLeaderNote() == null && rows.get("A").getCause() == null
                        && rows.get("A").getFollowUpPlan() == null && rows.get("A").getCloseTime() == null,
                        "Replacement must not restore old notes, causes, plans or close dates");
                    check("待提交".equals(rows.get("new").getSubmitStatus()), "Imported anomalies must start a fresh workflow");
                    for (List<CrmIssue> empty : java.util.Arrays.<List<CrmIssue>>asList(null, List.of()))
                    {
                        try { service.importIssues(empty, FRIDAY); throw new AssertionError("Empty replacement must fail"); }
                        catch (ServiceException expected) { check(expected.getMessage().contains("未清空"), "Explain why replacement was rejected"); }
                        check(deleted[0] == 1 && rows.size() == expectedSize, "Empty import must retain existing rows");
                    }
                    if (userId != 1)
                    {
                        try { service.importIssues(List.of(issue("bad", "foreign", null, 900L)), FRIDAY); throw new AssertionError("Cross-department replacement must fail"); }
                        catch (ServiceException expected) { check(expected.getMessage().contains("不属于本部门"), "Reject foreign owners"); }
                        check(deleted[0] == 1 && rows.size() == expectedSize, "Invalid ownership must fail before deletion");
                    }
                }
                else
                {
                    check(deleted[0] == 0 && rows.size() == 5 && rows.containsKey("outside") && rows.containsKey("foreign"), "Other accounts must never delete file-external issues");
                    check(rows.get("A").getSubmitStatus().equals("已提交"), "Non-admin import must retain the existing anomaly row");
                }
                var invalid = issue("invalid-status", "invalid", null, owner); invalid.setIssueStatus("研发处理中");
                int beforeDeletes = deleted[0];
                try { service.importIssues(List.of(invalid), FRIDAY); throw new AssertionError("Unknown status accepted"); }
                catch (ServiceException expected) { check(expected.getMessage().contains("问题状态只能填写"), "Reject old status on new records"); }
                check(deleted[0] == beforeDeletes, "Status validation must happen before replacement deletion");
                for (boolean progress : new boolean[]{false, true}) {
                    var changed = new CrmIssue(); changed.setId(10L); changed.setIssueStatus("待审核");
                    try {
                        if (progress) service.submitProgress(changed); else service.updateIssue(changed);
                        throw new AssertionError("Manual status change accepted");
                    } catch (ServiceException expected) { check(expected.getMessage().contains("不支持手工修改"), "Explain read-only status for every role"); }
                }
                var cleared = new CrmIssue(); cleared.setId(10L); cleared.markFieldCleared("issueStatus");
                try { service.updateIssue(cleared); throw new AssertionError("Status clear accepted"); }
                catch (ServiceException expected) { check(expected.getMessage().contains("不支持手工修改"), "Reject explicit clears"); }
                var progress = new CrmIssue(); progress.setId(10L); progress.setIssueStatus(importedStatus);
                progress.setCurrentProgress("填写进度"); progress.setFollowResponsibility("客服");
                service.submitProgress(progress);
                check(importedStatus.equals(rows.get("A").getIssueStatus()), "Submitting progress must preserve imported status");
                check("客服".equals(rows.get("A").getFollowResponsibility()), "Manual responsibility remains editable");
                if (userId == 1) {
                    var manual = new CrmIssue(); manual.setId(10L); manual.setFollowResponsibility("产品");
                    service.updateIssue(manual);
                    check(importedStatus.equals(rows.get("A").getIssueStatus()), "Normal edits must preserve imported status");
                    check("产品".equals(rows.get("A").getFollowResponsibility()), "Normal edits may change responsibility");
                }
            }
        }
        finally { SecurityContextHolder.clearContext(); }
        System.out.println("Issue import checks passed: global admin, existing/new department admins, foreign-owner rejection, other accounts upsert and empty-file protection.");
    }

    private static void checkManualCreation() throws Exception
    {
        for (String roleKey : List.of("admin", "sysadmin", "data_entry", "director", "manager", "team_lead", "staff", "custom-role"))
        {
            var user = new SysUser(); user.setUserId(99L); user.setNickName("当前用户");
            var role = new SysRole(); role.setRoleKey(roleKey); user.setRoles(List.of(role));
            var authentication = UsernamePasswordAuthenticationToken.authenticated(new LoginUser(99L, 201L, user, Set.of()), null, List.of());
            SecurityContextHolder.getContext().setAuthentication(authentication);
            Map<String, CrmIssue> rows = new LinkedHashMap<>();
            int[] generated = {0};
            var mapper = Proxy.newProxyInstance(CrmIssueMapper.class.getClassLoader(), new Class<?>[]{CrmIssueMapper.class}, (proxy, called, args) -> {
                if (called.getName().equals("selectByIssueNo")) return rows.get(args[0]);
                if (called.getName().equals("insertIssue")) {
                    CrmIssue row = (CrmIssue) args[0]; check(row.getId() == null, "Ignore client-supplied IDs");
                    row.setId(100L); rows.put(row.getIssueNo(), row); return 1;
                }
                if (called.getName().equals("generateAnomalies")) {
                    check(Long.valueOf(100L).equals(args[0]), "Generate only for the newly inserted issue"); generated[0]++; return 0;
                }
                throw new AssertionError("Manual creation must never update or delete existing rows: " + called.getName());
            });
            var service = new CrmIssueServiceImpl();
            var field = CrmIssueServiceImpl.class.getDeclaredField("issueMapper"); field.setAccessible(true); field.set(service, mapper);
            var input = issue(" NEW ", " 新问题 ", 123L, 900L);
            input.setPrimaryResponsible("他人"); input.setRegistrant("他人"); input.setStarred(1);
            input.setIssueStatus("关闭"); input.setSubmitStatus("已下发"); input.setLeaderNote("伪造批注");
            input.setCurrentProgress("初步排查"); input.setAnomalySituation("客诉问题");
            check(service.insertIssue(input) == 1, roleKey + " must insert exactly one row");
            CrmIssue row = rows.get("NEW");
            check(row.getTitle().equals("新问题") && row.getCustomerName().equals("测试客户"), "Normalize required fields");
            check(row.getPrimaryResponsibleUserId().equals(99L) && row.getRegistrantUserId().equals(99L), "Ownership must come from the session");
            check(row.getPrimaryResponsible().equals("当前用户") && row.getRegistrant().equals("当前用户"), "Persist current user names");
            check(row.getIssueStatus().equals("待分配") && row.getRegisterTime() != null, "Initialize status and registration time");
            check(row.getStarred() == null && row.getSubmitStatus() == null && row.getLeaderNote() == null, "Ignore injected workflow and star fields");
            check(row.getCurrentProgress().equals("初步排查") && generated[0] == 1, "Save form fields and trigger existing anomaly generation");
            try { service.insertIssue(input); throw new AssertionError("Duplicate number accepted"); }
            catch (ServiceException expected) { check(expected.getMessage().contains("已存在"), "Duplicate numbers must not upsert"); }
            for (String invalid : new String[]{null, "  ", "X".repeat(101)}) {
                input.setIssueNo(invalid);
                try { service.insertIssue(input); throw new AssertionError("Invalid number accepted"); }
                catch (ServiceException expected) { check(expected.getMessage().contains("问题编号"), "Validate required number"); }
            }
            input.setIssueNo("OTHER"); input.setTitle("  ");
            try { service.insertIssue(input); throw new AssertionError("Blank title accepted"); }
            catch (ServiceException expected) { check(expected.getMessage().contains("问题标题"), "Validate required title"); }
            input.setTitle("新问题"); input.setCustomerName("  ");
            try { service.insertIssue(input); throw new AssertionError("Blank customer accepted"); }
            catch (ServiceException expected) { check(expected.getMessage().contains("客户"), "Validate customer master data"); }
            check(rows.size() == 1 && generated[0] == 1, "Rejected creates must not mutate existing records");
        }
        System.out.println("Issue creation checks passed: all authenticated roles, server-owned identity/status, duplicate/invalid input protection.");
    }

    private static void checkRetention(CrmIssue issue, Long days, String nature)
    {
        check(Objects.equals(issue.getRetainDays(), days), "Unexpected retention days for " + issue.getIssueNo());
        check(Objects.equals(issue.getRetainNature(), nature), "Unexpected retention nature for " + issue.getIssueNo());
    }

    private static boolean inScope(CrmIssue query, CrmIssue row)
    {
        Object department = query.getParams().get("issueImportDeptId");
        return department == null || Objects.equals(row.getPrimaryResponsibleUserId(), Long.valueOf(300L).equals(department) ? 5L : 2L);
    }

    private static CrmIssue scopeQuery(Object params)
    {
        var query = new CrmIssue();
        if (params != null) ((Map<?, ?>) params).forEach((key, value) -> query.getParams().put((String) key, value));
        return query;
    }

    private static CrmIssue issue(String number, String title, Long id, long owner)
    {
        var row = new CrmIssue(); row.setId(id); row.setIssueNo(number); row.setTitle(title);
        row.setCustomerName("测试客户");
        row.setPrimaryResponsibleUserId(owner); row.setRegistrantUserId(owner);
        return row;
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
