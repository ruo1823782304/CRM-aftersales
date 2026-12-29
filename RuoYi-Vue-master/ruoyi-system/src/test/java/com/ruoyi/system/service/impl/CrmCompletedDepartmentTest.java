package com.ruoyi.system.service.impl;

import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import com.ruoyi.common.core.domain.BaseEntity;
import com.ruoyi.common.core.domain.entity.*;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.utils.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;

/** 无服务/数据库依赖：两部可见范围、整份导入校验、本部替换和历史隔离。 */
public class CrmCompletedDepartmentTest
{
    private static final List<SysUser> USERS = List.of(user(1, 100, "admin"), user(501, 200, "manager"),
        user(502, 201, "manager"), user(503, 300, "staff"), user(504, 303, "staff"),
        user(505, 300, "data_entry"), user(506, 303, "data_entry"), user(507, 100, "data_entry"),
        user(108, 303, "team_lead"), user(115, 201, "manager"),
        user(508, 200, "director"), user(509, 100, "director"),
        user(510, 304, "staff"), user(511, 304, "team_lead"), user(512, 303, "team_lead"),
        user(513, 100, "sysadmin"));
    private static final List<CrmCompletedData> ROWS = new ArrayList<>();
    private static final List<CrmCompletedUpload> UPLOADS = new ArrayList<>();
    private static final List<CrmCompletedUpload> NOTICES = new ArrayList<>();
    private static long nextId = 100;
    private static int writes;

    public static void main(String[] args) throws Exception
    {
        var sql = new org.apache.ibatis.session.Configuration();
        sql.getTypeAliasRegistry().registerAlias("CrmCompletedUpload", CrmCompletedUpload.class);
        String resource = "RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmCompletedUploadMapper.xml";
        try (var input = java.nio.file.Files.newInputStream(java.nio.file.Path.of(resource))) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, sql, resource, sql.getSqlFragments()).parse();
        }
        var statement = sql.getMappedStatement("com.ruoyi.system.mapper.CrmCompletedUploadMapper.insertImportNotice");
        var noticeInput = new CrmCompletedUpload();
        equal(false, statement.getBoundSql(noticeInput).getSql().contains("not exists"), "正常导入追加来源记录");
        noticeInput.getParams().put("initial", true);
        equal(true, statement.getBoundSql(noticeInput).getSql().contains("not exists"), "旧来源仅幂等补齐一次");
        SysUserMapper users = proxy(SysUserMapper.class, (p, m, a) -> {
            return switch (m.getName()) {
                case "selectUserByUserName" -> USERS.stream().filter(u -> u.getUserName().equals(a[0])).findFirst().orElse(null);
                case "selectUserById" -> USERS.stream().filter(u -> u.getUserId().equals(a[0])).findFirst().orElse(null);
                case "selectRetainedUserByNickName" -> USERS.stream().filter(u -> u.getNickName().equals(a[0])).findFirst().orElse(null);
                case "selectAllRetainedUserBriefs" -> USERS.stream().map(u -> Map.<String, Object>of("userId", u.getUserId(), "nickName", u.getNickName())).toList();
                case "selectUserIdsByDeptIdAndChildren" -> USERS.stream().filter(u -> belongs(u, (Long)a[0])).map(SysUser::getUserId).toList();
                case "selectNickNamesByUserIds" -> USERS.stream().filter(u -> ((Collection<?>)a[0]).contains(u.getUserId())).map(SysUser::getNickName).toList();
                case "selectRetainedUserIdsByRoleKeys" -> USERS.stream().filter(u -> ((Collection<?>)a[0]).contains(u.getRoles().get(0).getRoleKey())).map(SysUser::getUserId).toList();
                default -> throw new AssertionError(m.getName());
            };
        });
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("users", users);
        beans.registerSingleton("customers", proxy(CrmCustomerMapper.class, (p,m,a) ->
            "selectNamesByNameOrShortName".equals(m.getName()) && Set.of("客户0", "客户1", "客户2").contains(a[0]) ? List.of(a[0]) : List.of()));
        beans.registerSingleton("depts", proxy(SysDeptMapper.class, (p, m, a) -> {
            SysDept dept = new SysDept(); dept.setDeptId((Long)a[0]);
            dept.setAncestors(a[0].equals(300L) ? "0,100,200" : a[0].equals(303L) ? "0,100,201" : "0,100");
            return dept;
        }));
        new SpringUtils().postProcessBeanFactory(beans);
        CrmCompletedServiceImpl service = new CrmCompletedServiceImpl();
        inject(service, "userMapper", users);
        checkFinanceOwners(service);
        inject(service, "dataMapper", proxy(CrmCompletedDataMapper.class, (p, m, a) -> {
            switch (m.getName()) {
                case "selectByUploadId":
                case "selectByUploadIdAndSheet": return ROWS.stream().filter(r -> r.getUploadId().equals(a[0])
                    && (a.length == 1 || r.getSheetType().equals(a[1]))).map(r -> {
                        CrmCompletedData copy = new CrmCompletedData();
                        org.springframework.beans.BeanUtils.copyProperties(r, copy); return copy;
                    }).toList();
                case "deleteByIds": writes++; ROWS.removeIf(r -> ((Collection<?>)a[0]).contains(r.getId())); return 1;
                case "deleteByUploadId": writes++; ROWS.removeIf(r -> r.getUploadId().equals(a[0])); return 1;
                case "batchInsert":
                    writes++;
                    for (Object item : (Collection<?>)a[0]) { CrmCompletedData row = (CrmCompletedData)item; row.setId(nextId++); ROWS.add(row); }
                    return 1;
                case "updateCrmCompletedData":
                    writes++;
                    CrmCompletedData update = (CrmCompletedData)a[0];
                    CrmCompletedData target = ROWS.stream().filter(r -> r.getId().equals(update.getId())).findFirst().orElseThrow();
                    target.setDataJson(update.getDataJson()); target.setResponsible(update.getResponsible());
                    target.setResponsibleUserId(update.getResponsibleUserId()); return 1;
                default: throw new AssertionError(m.getName());
            }
        }));
        inject(service, "uploadMapper", proxy(CrmCompletedUploadMapper.class, (p, m, a) -> {
            switch (m.getName()) {
                case "lockImport": return 100L;
                case "selectList": return new ArrayList<>(UPLOADS);
                case "selectLatestCurrent": return UPLOADS.stream().filter(u -> !u.getStatus().startsWith("历史导入-"))
                    .max(Comparator.comparing(CrmCompletedUpload::getId)).orElse(null);
                case "selectById": return UPLOADS.stream().filter(u -> u.getId().equals(a[0])).findFirst().orElse(null);
                case "updateSharedSnapshot": writes++; ((CrmCompletedUpload)a[0]).setUpdateTime(new Date()); return 1;
                case "insertImportNotice":
                    CrmCompletedUpload notice = (CrmCompletedUpload)a[0];
                    if (Boolean.TRUE.equals(notice.getParams().get("initial")) && NOTICES.stream().anyMatch(n -> n.getId().equals(notice.getId()))) return 0;
                    NOTICES.add(notice); return 1;
                case "selectLatestImportNotice":
                    SysUser viewer = USERS.stream().filter(u -> u.getUserId().equals(a[1])).findFirst().orElseThrow();
                    for (int i = NOTICES.size() - 1; i >= 0; i--) {
                        CrmCompletedUpload n = NOTICES.get(i);
                        if (n.getId().equals(a[0]) && (n.getDeptId() == null || viewer.getUserId().equals(n.getUploaderId()) || belongs(viewer, n.getDeptId()))) return n;
                    }
                    return null;
                case "deleteAllCurrent": writes++; UPLOADS.removeIf(u -> !u.getStatus().startsWith("历史导入-")); return 1;
                case "insertCrmCompletedUpload":
                    writes++; CrmCompletedUpload created = (CrmCompletedUpload)a[0];
                    created.setId(nextId++); created.setCreateTime(new Date()); created.setUpdateTime(new Date()); UPLOADS.add(created); return 1;
                default: throw new AssertionError(m.getName());
            }
        }));
        UPLOADS.add(upload(1, "共享快照")); UPLOADS.add(upload(2, "历史导入-2025"));
        checkFinanceStatistics(service);
        checkFinanceReplacement(service);
        if (Arrays.asList(args).contains("--finance-only")) {
            SecurityContextHolder.clearContext();
            System.out.println("Completed finance owner checks passed: legacy ownership, annual totals, details, filters and department isolation.");
            return;
        }
        ROWS.add(row(1, 504L, "用户504")); ROWS.add(row(1, null, "用户504")); ROWS.add(row(1, null, "未知人员"));
        ROWS.add(row(2, 504L, "用户504"));
        try {
            login(501);
            equal(0, service.getSheetData(1L, "xinqian_standard").size(), "一部经理不能看到二部");
            equal(null, service.getLatestUpload(null), "一部没有上传时为空");
            equal(0, service.getUploadList(null, null).size(), "批次列表不能泄漏二部元数据");
            denied(() -> service.consolidate(501L, "经理", 200L), "汇总入口不能泄漏外部门批次");
            login(508);
            equal(0, service.getSheetData(1L, "xinqian_standard").size(), "归属一部的总监也按部隔离");
            login(509);
            equal(3, service.getSheetData(1L, "xinqian_standard").size(), "中心总监保留全局汇总");
            login(108);
            equal(2, service.getSheetData(1L, "xinqian_standard").size(), "实名组长保留下属只读范围，不能缩为可写范围");
            login(502);
            equal(2, service.getSheetData(1L, "xinqian_standard").size(), "二部经理兼容旧姓名归属");
            equal(1, service.getSheetData(2L, "xinqian_standard").size(), "历史数据同样隔离");
            denied(() -> service.importData(workbook("用户503"), 502L, "经理", 201L), "经理不能跨部导入");
            denied(() -> service.importHistoryData(workbook("用户504"), 2025, 502L, "经理", 201L), "历史整批替换仍仅管理员维护");
            login(506);
            equal(false, CrmRoleLevelUtils.isAdmin(), "录入员不是全库管理员");
            equal(true, CrmRoleLevelUtils.canSystemSettings(), "保留管理员页面操作权限");
            equal(true, CrmRoleLevelUtils.canDelete(), "保留删除按钮权限");
            CrmNamedDataExemption.checkRead(504L);
            denied(() -> CrmNamedDataExemption.checkRead(503L), "详情入口拒绝外部门");
            denied(() -> CrmNamedDataExemption.checkWrite(503L), "写入入口拒绝外部门");
            equal(true, CrmChangeApprovalUtils.canApprove(504L, "待审批"), "录入员可审批本部记录");
            equal(false, CrmChangeApprovalUtils.canApprove(503L, "待审批"), "录入员不能审批外部记录");
            for (Object workflow : List.of(new CrmInvoiceAnomalyServiceImpl(), new CrmPaymentAnomalyServiceImpl())) {
                Method canEdit = workflow.getClass().getDeclaredMethod("canEdit", Long.class, String.class, boolean.class);
                canEdit.setAccessible(true);
                equal(true, canEdit.invoke(workflow, 504L, "待提交", false), "异常页可编辑本部记录");
                equal(false, canEdit.invoke(workflow, 503L, "待提交", false), "异常页不能编辑外部记录");
            }
            BaseEntity query = new BaseEntity(); query.getParams().put("dataScope", "user:503");
            CrmDataScopeUtils.setResponsibleScope(query);
            equal(List.of(-1L), query.getParams().get("responsibleUserIdScope"), "不能伪造跨部筛选");
            int before = writes;
            denied(() -> service.importData(workbook("用户503"), 506L, "录入员", 303L), "二部拒绝一部文件");
            denied(() -> service.importData(workbook("用户504", "用户503"), 506L, "录入员", 303L), "混合部门文件整体拒绝");
            denied(() -> service.importData(workbook("未知人员"), 506L, "录入员", 303L), "未知责任人拒绝");
            denied(() -> service.importData(workbook(""), 506L, "录入员", 303L), "空责任人拒绝");
            denied(() -> service.importHistoryData(workbook("用户503"), 2025, 506L, "录入员", 303L), "历史导入同样拒绝跨部");
            equal(before, writes, "拒绝前不修改任何数据");
            login(505);
            equal("replace_department", service.importData(workbook("用户503"), 505L, "录入员", 300L).get("importMode"), "本部替换");
            equal(1, service.getSheetData(1L, "xinqian_standard").size(), "一部只看到自己上传的记录");
            service.importData(workbook("用户503"), 505L, "录入员", 300L);
            equal(1, service.getSheetData(1L, "xinqian_standard").size(), "重复导入替换而非追加重复行");
            service.importHistoryData(workbook("用户503"), 2025, 505L, "录入员", 300L);
            equal(1, service.getSheetData(2L, "xinqian_standard").size(), "本部历史导入可见");
            login(506);
            equal(2, service.getSheetData(1L, "xinqian_standard").size(), "一部导入保留二部明细");
            equal(1, service.getSheetData(2L, "xinqian_standard").size(), "保留二部历史明细");
            login(507);
            denied(() -> service.importData(workbook("用户503"), 507L, "录入员", 100L), "未归属任何部时拒绝导入");
            equal(0, service.getSheetData(1L, "xinqian_standard").size(), "根部门录入员不能读取全部");
            login(1);
            equal(4, service.getSheetData(1L, "xinqian_standard").size(), "admin仍能查看两部和未匹配人员");
            long historyRows = ROWS.stream().filter(r -> r.getUploadId().equals(2L)).count();
            Map<String, Object> replacement = service.importData(workbook("用户503", "用户504"), 1L, "admin", 100L);
            equal("replace_all", replacement.get("importMode"), "admin执行全量替换");
            equal(0, service.getSheetData(1L, "xinqian_standard").size(), "全量替换清除两部及未知人员的旧数据");
            equal(2, service.getSheetData((Long)replacement.get("id"), "xinqian_standard").size(), "全量导入两部新数据");
            equal(historyRows, ROWS.stream().filter(r -> r.getUploadId().equals(2L)).count(), "admin全量替换保留历史数据");
            long currentId = ((Number)replacement.get("id")).longValue();
            for (SysUser viewer : USERS) { login(viewer.getUserId()); latest(service, "u1"); }
            login(502);
            Long originalId = service.getSheetData(currentId, "xinqian_standard").get(0).getId();
            Map<String,Object> incremental = service.importData(workbookAt(1, "用户504"), 502L, "经理", 201L);
            equal("incremental", incremental.get("importMode"), "经理走增量分支");
            equal(1, incremental.get("updatedRows"), "按主键修改");
            equal(0, incremental.get("insertedRows"), "重复键不新增");
            equal(originalId, service.getSheetData(currentId, "xinqian_standard").get(0).getId(), "修改保留原记录ID");
            incremental = service.importData(workbookAt(2, "用户510"), 502L, "经理", 201L);
            equal(1, incremental.get("insertedRows"), "新主键新增");
            equal(3, ROWS.stream().filter(r -> r.getUploadId().equals(currentId)).toList().size(), "增量保留全部原记录");
            int safeWrites = writes;
            denied(() -> service.importData(workbookAt(0, "用户504"), 502L, "经理", 201L), "禁止借相同主键接管另一部数据");
            equal(safeWrites, writes, "越权文件不写入");
            for (long viewer : new long[]{502,504,506,510,511,512}) { login(viewer); latest(service, "u502"); }
            login(503); latest(service, "u1");
            login(506);
            service.importData(workbookAt(1, "用户504"), 506L, "部门管理员", 303L);
            for (long viewer : new long[]{502,504,506,510,511,512}) { login(viewer); latest(service, "u506"); }
            login(503); latest(service, "u1");
            login(502); service.importData(workbookAt(1, "用户504"), 502L, "经理", 201L);
            login(512); service.importData(workbookAt(1, "用户504"), 512L, "组长", 303L);
            for (long viewer : new long[]{504,512}) { login(viewer); latest(service, "u512"); }
            for (long viewer : new long[]{502,510,511}) { login(viewer); latest(service, "u502"); }
            login(503); latest(service, "u1");
            login(1); latest(service, "u1");
            login(512);
            denied(() -> service.importData(workbookAt(2, "用户510"), 512L, "组长", 303L), "组长不能导入兄弟组");
            var snapshot = UPLOADS.stream().filter(u -> u.getId().equals(currentId)).findFirst().orElseThrow();
            snapshot.setCreateTime(new Date(0));
            var latest = service.getLatestUpload(null);
            if (String.valueOf(latest.getLatestImport().get("uploadTime")).startsWith("1970")) throw new AssertionError("提示不能使用快照最初创建时间");
            String response = tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(com.ruoyi.common.core.domain.AjaxResult.success(latest));
            if (!response.contains("\"uploader\":\"u512\"") || !response.contains("\"latestImport\"")) throw new AssertionError(response);
            login(513);
            Map<String, Object> sysadmin = service.importData(workbookAt(1, "用户513"), 513L, "sysadmin", 100L);
            equal("replace_all", sysadmin.get("importMode"), "系统管理员全局替换当前数据");
            equal(0, sysadmin.get("updatedRows"), "系统管理员先清空再导入");
            equal(1, sysadmin.get("insertedRows"), "仅保留文件内当前记录");
            equal(1L, ROWS.stream().filter(r -> !r.getUploadId().equals(2L)).count(), "系统管理员清空原当前记录及文件外数据");
            equal(historyRows, ROWS.stream().filter(r -> r.getUploadId().equals(2L)).count(), "所有增量和部门替换均保留历史数据");
            System.out.println("Completed department checks passed.");
        } finally { SecurityContextHolder.clearContext(); }
    }

    private static void checkFinanceStatistics(CrmCompletedServiceImpl service) throws Exception
    {
        var dashboard = new CrmDashboardServiceImpl();
        inject(dashboard, "completedService", service);
        var details = new CrmDashboardDetailServiceImpl();
        inject(details, "completedService", service);
        for (String sheet : List.of("kaipiao", "huikuan")) {
            String ownerField = CrmCompletedTemplateConfig.responsibleField(sheet);
            long owner = sheet.equals("kaipiao") ? 504L : 510L;
            for (int i = 0; i < 3; i++) {
                var row = new CrmCompletedData(); row.setId(900L + ROWS.size()); row.setUploadId(1L);
                row.setSheetType(sheet); row.setResponsibleUserId(503L);
                row.setResponsible("用户503"); // 模拟旧快照把客户经理和其ID存为归属。
                var values = new LinkedHashMap<String, String>();
                values.put("客户名称", "客户0"); values.put("客户经理", i == 0 ? "用户503" : "用户504");
                values.put("售前经理", values.get("客户经理"));
                values.put("开票责任人", i == 0 ? "用户504" : i == 1 ? "用户503" : "");
                values.put("回款责任人", i == 0 ? "用户510" : i == 1 ? "用户503" : "");
                values.put(sheet.equals("kaipiao") ? "开票大类" : "回款大类", "项目尾款");
                values.put(sheet.equals("kaipiao") ? "开票金额" : "回款金额", i == 0 ? "450000" : "90000");
                values.put(sheet.equals("kaipiao") ? "实开票时间" : "实回款时间", java.time.LocalDate.now().toString());
                row.setDataJson(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(values));
                ROWS.add(row);
            }
            login(502);
            var section = (Map<?, ?>)dashboard.getCompletedStats(null, null, null).get(sheet);
            equal(new java.math.BigDecimal("450000"), section.get("totalThisYear"), "不能按客户经理/售前经理漏计项目尾款");
            String module = sheet.equals("kaipiao") ? "invoice" : "payment";
            var records = details.getDetailRows(module, module + "_completed", Map.of());
            equal(1, records.size(), "明细与统计使用同一责任人权限，空责任人不能回退");
            equal("用户" + owner, records.get(0).get("responsible"), "下钻责任人取对应业务字段");
            equal(ownerField, details.getDetailColumns(module, module + "_completed", Map.of()).get("responsible"), "下钻表头标明对应责任人");
            Method forecastOwner = CrmForecastServiceImpl.class.getDeclaredMethod("completedResponsible", CrmCompletedData.class, Map.class, String.class);
            forecastOwner.setAccessible(true);
            var old = new CrmCompletedData(); old.setResponsible("用户503");
            equal("用户" + owner, forecastOwner.invoke(new CrmForecastServiceImpl(), old, Map.of(ownerField, "用户" + owner), sheet), "预测实绩也不能使用旧冗余客户经理");
            equal("", forecastOwner.invoke(new CrmForecastServiceImpl(), old, Map.of("客户经理", "用户503"), sheet), "预测实绩空责任人不回退");
            try (var scope = new CrmDashboardQueryScope(module, Map.of("dashboardUserId", String.valueOf(owner)))) {
                section = (Map<?, ?>)dashboard.getCompletedStats(null, null, null).get(sheet);
                equal(1, section.get("totalRecordCount"), "选责任人后仍可见客户经理不在本部的记录");
                equal(true, CrmDashboardQueryScope.matchesCompleted(null, Map.of(ownerField, "用户" + owner, "客户经理", "用户503"), ownerField), "历史无ID行按对应责任人匹配");
                equal(false, CrmDashboardQueryScope.matchesCompleted(null, Map.of(ownerField, "", "客户经理", "用户" + owner, "售前经理", "用户" + owner), ownerField), "空责任人不回退到客户经理/售前经理");
            }
            login(501);
            section = (Map<?, ?>)dashboard.getCompletedStats(null, null, null).get(sheet);
            equal(new java.math.BigDecimal("90000"), section.get("totalThisYear"), "仅计算本部责任人，客户经理在本部也不能扩大范围");
            SysUser duplicate = USERS.stream().filter(user -> user.getUserId() == 503L).findFirst().orElseThrow();
            duplicate.setNickName("用户" + owner);
            var legacy = ROWS.stream().filter(row -> sheet.equals(row.getSheetType())).findFirst().orElseThrow();
            legacy.setResponsible("用户503"); legacy.setResponsibleUserId(503L);
            login(502);
            equal(0, service.getSheetData(1L, sheet).size(), "跨部同名不能继承旧ID或按姓名泄漏记录");
            legacy.setResponsible("用户" + owner); legacy.setResponsibleUserId(owner);
            equal(1, service.getSheetData(1L, sheet).size(), "与原始责任人一致的已知ID在重名时仍有效");
            duplicate.setNickName("用户503");
            ROWS.removeIf(row -> sheet.equals(row.getSheetType()));
        }
    }

    private static void checkFinanceReplacement(CrmCompletedServiceImpl service) throws Exception
    {
        var savedRows = new ArrayList<>(ROWS); var savedUploads = new ArrayList<>(UPLOADS);
        var savedNotices = new ArrayList<>(NOTICES); int savedWrites = writes;
        try
        {
            ROWS.clear(); UPLOADS.clear(); NOTICES.clear();
            UPLOADS.add(upload(1, "共享快照")); UPLOADS.add(upload(2, "历史导入-2025"));
            UPLOADS.add(upload(3, "旧当前批次"));
            Set<Long> otherDepartment = new HashSet<>(), history = new HashSet<>();
            for (String sheet : List.of("kaipiao", "huikuan"))
            {
                long owner = sheet.equals("kaipiao") ? 504L : 510L;
                // 两个当前批次都错误冗余一部客户经理；真实财务责任人在二部。
                ROWS.add(financeRow(1, sheet, 503, owner));
                ROWS.add(financeRow(3, sheet, 503, owner));
                var other = financeRow(1, sheet, owner, 503); ROWS.add(other); otherDepartment.add(other.getId());
                var old = financeRow(2, sheet, 503, owner); ROWS.add(old); history.add(old.getId());
            }
            login(506);
            MultipartFile file = financeWorkbook(504, 510);
            equal("replace_department", service.importData(file, 506L, "二部管理员", 303L).get("importMode"), "部门导入走整部替换");
            for (String sheet : List.of("kaipiao", "huikuan"))
            {
                equal(1, service.getSheetData(1L, sheet).size(), "跨部客户经理的旧财务记录必须清掉而非叠加");
                equal(0L, ROWS.stream().filter(r -> r.getUploadId().equals(3L) && r.getSheetType().equals(sheet)).count(), "其他旧当前批次也须清理本部记录");
            }
            // 比较所有当前批次，不能只检查页面读取的一批。
            for (String sheet : List.of("kaipiao", "huikuan"))
                equal(2L, ROWS.stream().filter(r -> !r.getUploadId().equals(2L) && sheet.equals(r.getSheetType())).count(), "本部一份、另一部一份");
            equal(true, ROWS.stream().map(CrmCompletedData::getId).toList().containsAll(otherDepartment), "客户经理在本部也不能删掉另一部财务责任人的记录");
            service.importData(file, 506L, "二部管理员", 303L);
            equal(4L, ROWS.stream().filter(r -> !r.getUploadId().equals(2L)).count(), "重复导入六表不叠加");
            int before = writes;
            denied(() -> service.importData(financeWorkbook(503, 510), 506L, "二部管理员", 303L), "跨部文件先拒绝再清理");
            equal(before, writes, "整文件校验失败不删旧数据");
            equal(true, ROWS.stream().map(CrmCompletedData::getId).toList().containsAll(history), "当前导入不碰历史年度");
            login(513);
            equal("replace_all", service.importData(file, 513L, "系统管理员", 100L).get("importMode"), "sysadmin同样全量替换当前数据");
            equal(2L, ROWS.stream().filter(r -> !r.getUploadId().equals(2L)).count(), "系统管理员先清空全部当前记录再导入");
            equal(true, ROWS.stream().map(CrmCompletedData::getId).toList().containsAll(history), "全局替换保留历史年度");
            System.out.println("PASS: finance replacement uses business owners across current batches, repeats safely, preserves other departments/history, and sysadmin replaces globally.");
        }
        finally
        {
            ROWS.clear(); ROWS.addAll(savedRows); UPLOADS.clear(); UPLOADS.addAll(savedUploads);
            NOTICES.clear(); NOTICES.addAll(savedNotices); writes = savedWrites;
        }
    }

    private static CrmCompletedData financeRow(long uploadId, String sheet, long redundantOwner, long actualOwner) throws Exception
    {
        CrmCompletedData row = row(uploadId, redundantOwner, "用户" + redundantOwner); row.setSheetType(sheet);
        row.setDataJson(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of(
            "客户名称", "客户0", "客户经理", "用户" + redundantOwner,
            "开票责任人", "用户" + actualOwner, "回款责任人", "用户" + actualOwner,
            sheet.equals("kaipiao") ? "开票大类" : "回款大类", "标准维护",
            sheet.equals("kaipiao") ? "开票类型" : "回款类型", "存量维护", "回款笔次", "第1笔")));
        return row;
    }

    private static MultipartFile financeWorkbook(long invoiceOwner, long paymentOwner) throws IOException
    {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream())
        {
            for (String type : List.of("kaipiao", "huikuan"))
            {
                var sheet = workbook.createSheet(CrmCompletedTemplateConfig.sheetName(type));
                var header = sheet.createRow(0); var row = sheet.createRow(1);
                String[] headers = CrmCompletedTemplateConfig.headers(type);
                for (int i = 0; i < headers.length; i++)
                {
                    header.createCell(i).setCellValue(headers[i]);
                    row.createCell(i).setCellValue(switch (headers[i]) {
                        case "客户名称" -> "客户0";
                        case "客户经理" -> "用户503";
                        case "开票责任人" -> "用户" + invoiceOwner;
                        case "回款责任人" -> "用户" + paymentOwner;
                        case "开票大类", "回款大类" -> "标准维护";
                        case "开票类型", "回款类型" -> "存量维护";
                        case "回款笔次" -> "第1笔";
                        default -> "";
                    });
                }
            }
            workbook.write(output); return new ExcelFile(output.toByteArray());
        }
    }

    private static void checkFinanceOwners(CrmCompletedServiceImpl service) throws Exception
    {
        var parse = CrmCompletedServiceImpl.class.getDeclaredMethod("parseWorkbook", MultipartFile.class);
        parse.setAccessible(true);
        for (String type : List.of("kaipiao", "huikuan"))
        for (boolean blank : new boolean[]{false, true})
        {
            try (var wb = new XSSFWorkbook(); var out = new ByteArrayOutputStream())
            {
                var sheet = wb.createSheet(CrmCompletedTemplateConfig.sheetName(type));
                var header = sheet.createRow(0); var row = sheet.createRow(1);
                String[] headers = CrmCompletedTemplateConfig.headers(type);
                for (int i = 0; i < headers.length; i++)
                {
                    header.createCell(i).setCellValue(headers[i]);
                    String value = switch (headers[i]) {
                        case "客户名称" -> "客户0";
                        case "客户经理" -> "用户503";
                        case "开票责任人" -> blank ? "" : "用户504";
                        case "回款责任人" -> blank ? "" : "用户510";
                        case "开票大类", "回款大类" -> "标准维护";
                        case "开票类型", "回款类型" -> "存量维护";
                        case "回款笔次" -> "第1笔";
                        default -> "";
                    };
                    row.createCell(i).setCellValue(value);
                }
                wb.write(out);
                Object parsed = parse.invoke(service, new ExcelFile(out.toByteArray()));
                var field = parsed.getClass().getDeclaredField("rowsBySheet"); field.setAccessible(true);
                var data = (CrmCompletedData)((List<?>)((Map<?, ?>)field.get(parsed)).get(type)).get(0);
                Long owner = blank ? null : "kaipiao".equals(type) ? 504L : 510L;
                equal(owner, data.getResponsibleUserId(), "归属必须使用对应开票/回款责任人，空白不能取客户经理");
                equal(blank ? "" : "用户" + owner, data.getResponsible(), "归属姓名与ID必须一致");
            }
        }
    }

    private static MultipartFile workbook(String... owners) throws IOException
    {
        return workbookAt(0, owners);
    }

    private static MultipartFile workbookAt(int offset, String... owners) throws IOException
    {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            String type = "xinqian_standard";
            var sheet = wb.createSheet(CrmCompletedTemplateConfig.sheetName(type));
            String[] headers = CrmCompletedTemplateConfig.headers(type);
            var header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            for (int r = 0; r < owners.length; r++) {
                var row = sheet.createRow(r + 1);
                for (int i = 0; i < headers.length; i++)
                    row.createCell(i).setCellValue(switch (headers[i]) {
                        case "新签性质" -> "本周签署";
                        case "客户名称" -> "客户" + (r + offset);
                        case "客服专员" -> owners[r];
                        case "产品编码" -> "0123";
                        case "产品名称" -> "产品";
                        case "大类" -> "其他";
                        case "合同编号" -> "HT-" + (r + offset);
                        case "签署时间" -> "2025-11-01";
                        default -> "";
                    });
            }
            wb.write(out);
            return new ExcelFile(out.toByteArray());
        }
    }

    private static SysUser user(long id, long dept, String role)
    {
        SysUser user = new SysUser(); user.setUserId(id); user.setUserName("u" + id); user.setNickName("用户" + id);
        user.setDeptId(dept); user.setStatus("0"); user.setDelFlag("0");
        SysRole r = new SysRole(); r.setRoleId(id); r.setRoleKey(role); r.setStatus("0"); r.setDataScope("staff".equals(role) ? "5" : "4");
        user.setRoles(List.of(r)); return user;
    }
    private static boolean belongs(SysUser user, Long dept) {
        return user.getDeptId().equals(dept) || dept.equals(200L) && user.getDeptId().equals(300L)
            || dept.equals(201L) && Set.of(303L,304L).contains(user.getDeptId());
    }
    private static void latest(CrmCompletedServiceImpl service, String uploader) {
        var upload = service.getLatestUpload(null);
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(CrmRoleLevelUtils.getCurrentRoleLevel()))
            equal(null, upload == null ? null : upload.getLatestImport(), "员工不返回他人上传信息");
        else equal(uploader, upload.getLatestImport().get("uploader"), "按查看者层级选择最近上传账号");
    }
    private static void login(long id) {
        SysUser user = USERS.stream().filter(u -> u.getUserId() == id).findFirst().orElseThrow();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new LoginUser(user.getUserId(), user.getDeptId(), user, Set.of()), null));
    }
    private static CrmCompletedData row(long upload, Long owner, String name) {
        CrmCompletedData row = new CrmCompletedData(); row.setId(nextId++); row.setUploadId(upload);
        row.setSheetType("xinqian_standard"); row.setResponsibleUserId(owner); row.setResponsible(name); row.setDataJson("{}"); return row;
    }
    private static CrmCompletedUpload upload(long id, String status) {
        CrmCompletedUpload upload = new CrmCompletedUpload(); upload.setId(id); upload.setStatus(status); return upload;
    }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
    private static void inject(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    private interface Action { void run() throws Exception; }
    private record ExcelFile(byte[] bytes) implements MultipartFile {
        public String getName() { return "file"; }
        public String getOriginalFilename() { return "completed.xlsx"; }
        public String getContentType() { return "application/octet-stream"; }
        public boolean isEmpty() { return bytes.length == 0; }
        public long getSize() { return bytes.length; }
        public byte[] getBytes() { return bytes; }
        public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        public void transferTo(File file) throws IOException { java.nio.file.Files.write(file.toPath(), bytes); }
    }
    private static void denied(Action action, String message) throws Exception {
        try { action.run(); } catch (RuntimeException expected) { return; }
        throw new AssertionError(message);
    }
    private static void equal(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) throw new AssertionError(message + ": " + actual);
    }
}
