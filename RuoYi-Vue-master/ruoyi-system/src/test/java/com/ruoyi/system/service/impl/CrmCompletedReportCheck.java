package com.ruoyi.system.service.impl;

import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.util.*;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.utils.CrmDepartmentReportScope;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** 实际汇报下钻：共用当前快照、分类、双周边界与部门范围，不连接数据库。 */
public class CrmCompletedReportCheck
{
    public static void main(String[] args) throws Exception
    {
        var user = new SysUser(); user.setUserId(1L); user.setUserName("admin"); user.setNickName("人员1"); user.setRoles(List.of());
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class},
            (proxy, method, values) -> switch (method.getName()) {
                case "selectUserById" -> user;
                case "selectNickNamesByUserIds" -> List.of("人员1");
                case "selectAllRetainedUserBriefs" -> List.of(Map.of("userId", 1L, "nickName", "人员1"), Map.of("userId", 2L, "nickName", "人员2"));
                default -> List.of(1L);
            }));
        new SpringUtils().postProcessBeanFactory(beans);
        var login = new LoginUser(); login.setUser(user); login.setUserId(1L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        LocalDate friday = CrmDashboardServiceImpl.contractNextWeekStart(today);
        var upload = new CrmCompletedUpload(); upload.setId(1L); upload.setStatus("当前");
        var source = Proxy.newProxyInstance(ICrmCompletedService.class.getClassLoader(), new Class<?>[]{ICrmCompletedService.class}, (proxy, method, values) -> {
            if (method.getName().equals("getLatestUpload")) return upload;
            if (method.getName().equals("getYearData")) throw new AssertionError("汇报已完成分析必须复用当前快照");
            if (!method.getName().equals("getSheetData")) return List.of();
            String sheet = (String) values[1];
            return List.of(row(1, sheet, "", today.getYear() - 1, "人员1"),
                row(2, sheet, friday.minusDays(14).toString(), today.getYear(), "人员1"),
                row(3, sheet, friday.minusDays(1).toString(), today.getYear(), "人员1"),
                row(4, sheet, friday.toString(), today.getYear(), "人员1"),
                row(5, sheet, friday.minusDays(1).toString(), today.getYear(), "人员2"));
        });
        var service = new CrmDashboardDetailServiceImpl();
        var field = CrmDashboardDetailServiceImpl.class.getDeclaredField("completedService"); field.setAccessible(true); field.set(service, source);
        try (var scope = new CrmDepartmentReportScope(Set.of(1L)))
        {
            for (String module : List.of("contract", "invoice", "payment"))
            {
                var filters = new HashMap<>(Map.of("completedAnalysis", "true", "period", "biWeek", "includeTotal", "true"));
                var rows = service.getDetailRows(module, module + "_completed", filters);
                int sheets = module.equals("contract") ? 4 : 1;
                assert rows.size() == sheets * 2 : rows;
                assert rows.stream().allMatch(row -> Set.of(2L, 3L).contains(row.get("id")));
                assert ((Number) rows.get(0).get("reportTotal")).intValue() == rows.size();
                if (!module.equals("contract")) assert rows.stream().allMatch(row -> "非专职商务".equals(row.get("category")));
                filters.put("period", "thisWeek");
                assert service.getDetailRows(module, module + "_completed", filters).size() == sheets * 3 : "旧年度无日期不能按本周性质滚入";
                filters.put("period", "thisYear");
                assert service.getDetailRows(module, module + "_completed", filters).stream().noneMatch(row -> Long.valueOf(1).equals(row.get("id")));
            }
        }
        finally { SecurityContextHolder.clearContext(); }
        System.out.println("PASS: completed report details use analysis snapshots, Friday boundaries, categories, year metadata and department isolation.");
    }

    private static CrmCompletedData row(long id, String sheet, String date, int year, String owner)
    {
        var row = new CrmCompletedData(); row.setId(id); row.setSheetType(sheet); row.setResponsibleUserId(owner.equals("人员1") ? 1L : 2L);
        row.getParams().put("businessYear", year);
        row.setDataJson("{\"合同签署时间\":\"%s\",\"签署时间\":\"\",\"实开票时间\":\"%s\",\"实回款时间\":\"%s\",\"开票大类\":\"商务款项\",\"回款大类\":\"商务款项\",\"新签性质\":\"本周签署\",\"开票性质\":\"本周开票\",\"回款性质\":\"本周回款\",\"客服专员\":\"%s\",\"开票责任人\":\"%s\",\"回款责任人\":\"%s\"}".formatted(date, date, date, owner, owner, owner));
        return row;
    }
}
