package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.lang.reflect.Proxy;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.CrmBusinessPromotionMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmBusinessPromotion;

/** 无测试框架依赖的商务推广字段规则测试。 */
public class CrmBusinessPromotionServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        acceptsBusinessKeyOnlyDraft();
        rejectsDraftWithoutBusinessKey();
        rejectsInvalidEnumAndAmount();
        protectsAdminFieldsAcrossWritePaths();
        System.out.println("PASS: promotion validation and admin/data_entry field protection across edit, import and task redispatch");
    }

    private static void protectsAdminFieldsAcrossWritePaths() throws Exception
    {
        var actor = new SysUser(30L); actor.setUserName("promotion-check"); actor.setNickName("李四");
        actor.setStatus("0"); actor.setDelFlag("0"); actor.setDeptId(200L);
        var role = new SysRole(); role.setStatus("0"); actor.setRoles(List.of(role));
        var other = new SysUser(31L); other.setDelFlag("0"); other.setNickName("新经理");
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(SysUserMapper.class.getClassLoader(), new Class<?>[]{SysUserMapper.class},
            (proxy, method, values) -> switch (method.getName()) {
                case "selectUserByUserName" -> actor;
                case "selectRetainedUserByNickName" -> "新经理".equals(values[0]) ? other : actor;
                case "selectUserIdsByDeptIdAndChildren" -> List.of(30L, 31L);
                default -> throw new AssertionError(method.getName());
            }));
        beans.registerSingleton("sysDeptMapper", Proxy.newProxyInstance(SysDeptMapper.class.getClassLoader(), new Class<?>[]{SysDeptMapper.class},
            (proxy, method, values) -> { var dept = new SysDept(); dept.setDeptId(200L); return dept; }));
        beans.registerSingleton("crmCustomerMapper", Proxy.newProxyInstance(CrmCustomerMapper.class.getClassLoader(), new Class<?>[]{CrmCustomerMapper.class},
            (proxy, method, values) -> List.of("客户A")));
        new SpringUtils().postProcessBeanFactory(beans);
        var existing = validRow(); existing.setId(7L); existing.setResponsibleUserId(30L);
        existing.setNotificationDate(new Date(1700000000123L));
        var mapperPath = java.nio.file.Path.of("RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmBusinessPromotionMapper.xml");
        var config = new org.apache.ibatis.session.Configuration();
        try (var input = java.nio.file.Files.newInputStream(mapperPath)) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(input, config, mapperPath.toString(), config.getSqlFragments()).parse();
        }
        CrmBusinessPromotion[] saved = {null};
        var service = new CrmBusinessPromotionServiceImpl();
        var field = CrmBusinessPromotionServiceImpl.class.getDeclaredField("mapper"); field.setAccessible(true);
        field.set(service, Proxy.newProxyInstance(CrmBusinessPromotionMapper.class.getClassLoader(), new Class<?>[]{CrmBusinessPromotionMapper.class},
            (proxy, method, values) -> switch (method.getName()) {
                case "selectById", "selectByBusinessKey" -> existing;
                case "update", "updateBasicInfo" -> { saved[0] = (CrmBusinessPromotion) values[0]; yield 1; }
                default -> throw new AssertionError(method.getName());
            }));
        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new LoginUser(30L, 200L, actor, Set.of()), null, List.of()));
            for (String key : List.of("admin", "data_entry", "sysadmin", "director", "manager", "team_lead", "staff")) {
                role.setRoleKey(key);
                boolean allowed = Set.of("admin", "data_entry").contains(key);
                for (String path : List.of("edit", "import", "task")) {
                    var row = validRow(); row.setId(7L); row.setServiceManager("新经理");
                    row.setNotificationDate(new Date(1800000000456L));
                    row.setProgress("更新进度");
                    row.getParams().put("preserveAdminFields", allowed); // 伪造客户端标记必须被服务端覆盖。
                    switch (path) {
                        case "edit" -> service.update(row);
                        case "import" -> service.importUpsert(row);
                        case "task" -> service.upsertFromTask(row);
                    }
                    var actual = saved[0];
                    if (!java.util.Objects.equals(actual.getServiceManager(), allowed ? "新经理" : existing.getServiceManager())
                        || !java.util.Objects.equals(actual.getNotificationDate(), allowed ? new Date(1800000000456L) : existing.getNotificationDate())
                        || !Long.valueOf(allowed ? 31L : 30L).equals(actual.getResponsibleUserId())
                        || !"更新进度".equals(actual.getProgress())) throw new AssertionError(key + "/" + path);
                    String sql = config.getMappedStatement(CrmBusinessPromotionMapper.class.getName()
                        + (path.equals("task") ? ".updateBasicInfo" : ".update")).getBoundSql(actual).getSql();
                    for (String column : List.of("service_manager", "responsible_user_id", "notification_date"))
                        if (sql.contains(column + "=") != allowed) throw new AssertionError(key + "/" + path + "/" + column);
                    if (sql.substring(0, sql.indexOf("where")).contains("promotion_type="))
                        throw new AssertionError(key + "/" + path + "/promotion_type");
                }
            }
        } finally { SecurityContextHolder.clearContext(); }
    }

    private static void acceptsBusinessKeyOnlyDraft()
    {
        CrmBusinessPromotionServiceImpl service = new CrmBusinessPromotionServiceImpl();
        CrmBusinessPromotion row = new CrmBusinessPromotion();
        row.setPublicationName("发文A");
        row.setCustomerName("客户A");
        row.setProductName("产品A");
        service.validateDraft(row);
    }

    private static void rejectsDraftWithoutBusinessKey()
    {
        CrmBusinessPromotionServiceImpl service = new CrmBusinessPromotionServiceImpl();
        CrmBusinessPromotion row = new CrmBusinessPromotion();
        row.setPublicationName("发文A");
        row.setCustomerName("客户A");
        expectFailure(() -> service.validateDraft(row), "产品名称");
    }

    private static void rejectsInvalidEnumAndAmount()
    {
        CrmBusinessPromotionServiceImpl service = new CrmBusinessPromotionServiceImpl();
        CrmBusinessPromotion invalidStatus = validRow();
        invalidStatus.setFollowStatus("未知状态");
        expectFailure(() -> service.validateDraft(invalidStatus), "跟进状态");

        CrmBusinessPromotion negativeAmount = validRow();
        negativeAmount.setQuotation(new BigDecimal("-0.01"));
        expectFailure(() -> service.validateDraft(negativeAmount), "不能小于0");

        CrmBusinessPromotion preciseAmount = validRow();
        preciseAmount.setDealPrice(new BigDecimal("1.001"));
        expectFailure(() -> service.validateDraft(preciseAmount), "两位小数");
    }

    private static CrmBusinessPromotion validRow()
    {
        CrmBusinessPromotion row = new CrmBusinessPromotion();
        row.setPublicationName("发文A");
        row.setServiceManager("李四");
        row.setCustomerName("客户A");
        row.setProductName("产品A");
        row.setNotificationDate(new Date());
        row.setFollowStatus("商务跟进");
        row.setIsBusinessCustomer("是");
        row.setProgress("已联系客户");
        return row;
    }

    private static void expectFailure(Runnable action, String expected)
    {
        try
        {
            action.run();
            throw new AssertionError("预期校验失败：" + expected);
        }
        catch (ServiceException e)
        {
            if (e.getMessage() == null || !e.getMessage().contains(expected))
            {
                throw new AssertionError("预期包含“" + expected + "”，实际为：" + e.getMessage());
            }
        }
    }
}
