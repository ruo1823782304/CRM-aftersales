package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.CrmCustomerServiceDone;
import static com.ruoyi.system.service.impl.CrmCustomerServiceTaskServiceTest.*;

/** 日期校验、标识切换与覆盖权限回归。 */
public class CrmCustomerServiceDoneServiceImplTest
{
    public static void main(String[] args) throws Exception
    {
        var beans = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        beans.registerSingleton("crmCustomerMapper", java.lang.reflect.Proxy.newProxyInstance(
            com.ruoyi.system.mapper.CrmCustomerMapper.class.getClassLoader(),
            new Class<?>[]{com.ruoyi.system.mapper.CrmCustomerMapper.class}, (proxy, method, arguments) -> {
                if (method.getName().equals("selectNamesByNameOrShortName") && "测试客户".equals(arguments[0]))
                    return java.util.List.of("测试客户");
                throw new UnsupportedOperationException(method.getName());
            }));
        new com.ruoyi.common.utils.spring.SpringUtils().postProcessBeanFactory(beans);
        Harness h = new Harness();
        CrmCustomerServiceDone outside = record(5,true);
        h.saves.insert(outside);
        eq(null,outside.getDispatchDate(),"计划外完成允许空日期");
        eq(null,outside.getExpectedCompletionTime(),"完成类允许不填预计日期");
        outside.setExpectedCompletionTime(date(TODAY.minusDays(1)));
        h.saves.update(outside);
        eq(null,h.find(5).getExpectedCompletionTime(),"过期预计日期清空落库");
        outside.setExpectedCompletionTime(date(TODAY));
        h.saves.update(outside);
        eq(date(TODAY),h.find(5).getExpectedCompletionTime(),"当天预计日期保留");
        CrmCustomerServiceDone manualMonth = copy(h.find(5));
        java.util.Date nextMonth = date(TODAY.plusMonths(1));
        manualMonth.setExpectedCompletionTime(nextMonth);
        h.saves.update(manualMonth);
        h.saves.importRow(record(5,true));
        eq(nextMonth,h.find(5).getExpectedCompletionTime(),"未传日期的导入保留原预计日期");
        CrmCustomerServiceDone expected = record(5,false);
        reject(() -> h.saves.importRow(expected),"预计类记录未匹配");
        eq("已完成",h.find(5).getTaskStatus(),"校验失败不修改原记录");
        expected.setDispatchDate(date(TODAY)); expected.setDeadlineDate(date(TODAY.plusDays(3)));
        h.saves.importRow(expected);
        eq("待完成",h.find(5).getTaskStatus(),"计划外预计记录手填日期");
        expected.setExpectedCompletionTime(date(TODAY.plusDays(20)));
        h.saves.update(expected);
        eq(date(TODAY.plusDays(20)),h.find(5).getExpectedCompletionTime(),"手工日期优先于关注标识默认值");
        expected.setExpectedCompletionTime(null);
        h.saves.update(expected);
        eq(null,h.find(5).getExpectedCompletionTime(),"可暂存清空日期，不自动补回");
        expected.setDeadlineDate(date(TODAY.minusDays(1)));
        reject(() -> h.saves.importRow(expected),"下发日期不能晚于");
        eq("待完成",h.find(5).getTaskStatus(),"无效日期不覆盖");

        CrmCustomerServiceDone visit = record(6,true);
        visit.setServiceType("回访");
        visit.setFocus("本周新增");
        visit.setVisitContactPerson("原接触人员");
        visit.setVisitEmailContent("原回访内容");
        h.saves.insert(visit);
        eq(null,h.find(6).getVisitEmailFeedbackTime(),"本周新增回访允许暂存空录音上传时间");
        CrmCustomerServiceDone visitImport = record(6,true);
        visitImport.setServiceType("回访");
        visitImport.setCompletionMethod(null);
        visitImport.setVisitEmailContent("更新回访内容");
        h.saves.importRow(visitImport);
        eq(visit.getId(),visitImport.getId(),"回访导入更新同一条存量记录");
        eq("现场",h.find(6).getCompletionMethod(),"模板没有完成方式时保留存量值");
        eq("原接触人员",h.find(6).getVisitContactPerson(),"模板没有接触人员时保留存量值");
        eq("更新回访内容",h.find(6).getVisitEmailContent(),"导入覆盖已填写的回访内容");
        CrmCustomerServiceDone retyped = copy(h.find(6));
        retyped.setServiceType("巡检");
        reject(() -> h.saves.update(retyped),"服务类型不可修改");
        eq("回访",h.find(6).getServiceType(),"修改不能更换已有记录的服务类型");

        Harness reassignment = new Harness();
        reassignment.tasks.generateDueTasks(TODAY);
        CrmCustomerServiceDone reassigned = copy(reassignment.find(1));
        reassigned.setResponsible("新客户经理"); reassigned.setResponsibleUserId(101L);
        reassignment.saves.update(reassigned);
        eq("新客户经理",reassignment.requirement.getResponsible(),"改派同步年度服务要求");
        reassignment.tasks.generateDueTasks(TODAY);
        eq("新客户经理",reassignment.find(1).getResponsible(),"每日任务对账不恢复旧客户经理");

        CrmCustomerServiceDone future = record(2,true); future.setCompletionTime(date(TODAY.plusDays(1)));
        reject(() -> h.saves.insert(future),"完成时间不能晚于");
        CrmCustomerServiceDone missing = record(2,true); missing.setContact(null);
        reject(() -> h.saves.insert(missing),"客户对接人");
        CrmCustomerServiceDone focus = record(2,false); focus.setFocus("随意填写");
        reject(() -> h.saves.insert(focus),"关注标识");
        CrmCustomerServiceDone mismatched = record(2,true); mismatched.setFocus("预计下月完成");
        reject(() -> h.saves.importRow(mismatched),"有完成时间时");

        CrmCustomerServiceDone protectedRow = record(1,true); protectedRow.setId(90L); protectedRow.setResponsibleUserId(202L);
        h.rows.put(90L,protectedRow);
        reject(() -> h.saves.importRow(record(1,true)),"无权修改");
        eq(202L,h.rows.get(90L).getResponsibleUserId(),"不能用导入客户经理覆盖无权操作的目标");
        eq("历史完成",CrmCustomerServiceDoneServiceImpl.calculateFridayFocus(date(TODAY.minusDays(8)),TODAY),"历史归类");
        System.out.println("Customer service save checks passed");
    }
    static void reject(Runnable action, String message)
    {
        try { action.run(); throw new AssertionError("应拒绝："+message); }
        catch (IllegalArgumentException e) { check(e.getMessage().contains(message),e.getMessage()); }
    }
}
