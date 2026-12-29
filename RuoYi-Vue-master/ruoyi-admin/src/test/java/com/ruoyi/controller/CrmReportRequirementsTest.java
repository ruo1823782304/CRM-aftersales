package com.ruoyi.system.controller;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmBusinessPromotion;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.mapper.CrmCustomerServiceMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.impl.CrmCustomerServiceServiceImpl;

/** 直接运行 main：验证真实导出列序、重导入和负责人 ID 重新解析，不连接数据库。 */
public class CrmReportRequirementsTest
{
    public static void main(String[] args) throws Exception
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ServletOutputStream output = new ServletOutputStream() {
            public void write(int value) { bytes.write(value); }
            public boolean isReady() { return true; }
            public void setWriteListener(WriteListener listener) {}
        };
        HttpServletResponse response = (HttpServletResponse) Proxy.newProxyInstance(
            CrmReportRequirementsTest.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class},
            (p, m, a) -> m.getName().equals("getOutputStream") ? output : null);
        new ExcelUtil<>(CrmBusinessPromotion.class).exportExcel(response, List.of(), "商务推广");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
            String[] expected = {"推广类型", "发文名称", "客户经理", "客户名称", "产品名称", "通知时间", "跟进状态",
                "是否商务客户", "报价", "成交价", "是否签署预售", "是否签署合同", "进度", "最近跟进日期", "下次联络日期", "后续联络计划"};
            String[] actual = IntStream.range(0, expected.length)
                .mapToObj(i -> wb.getSheetAt(0).getRow(0).getCell(i).getStringCellValue()).toArray(String[]::new);
            if (!Arrays.equals(expected, actual)) throw new AssertionError(Arrays.toString(actual));
        }
        MultipartFile file = (MultipartFile) Proxy.newProxyInstance(
            CrmReportRequirementsTest.class.getClassLoader(), new Class<?>[]{MultipartFile.class},
            (p, m, a) -> m.getName().equals("getInputStream") ? new ByteArrayInputStream(bytes.toByteArray()) : null);
        Method headers = CrmBusinessPromotionController.class.getDeclaredMethod("validateHeaders", MultipartFile.class);
        headers.setAccessible(true);
        headers.invoke(new CrmBusinessPromotionController(), file);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray()))) {
            wb.getSheetAt(0).getRow(0).removeCell(wb.getSheetAt(0).getRow(0).getCell(12));
            bytes.reset();
            wb.write(bytes);
        }
        try { headers.invoke(new CrmBusinessPromotionController(), file); throw new AssertionError("缺少必需表头必须拒绝"); }
        catch (java.lang.reflect.InvocationTargetException expected) {
            if (!(expected.getCause() instanceof IllegalArgumentException)) throw expected;
        }

        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(
            CrmReportRequirementsTest.class.getClassLoader(), new Class<?>[]{SysUserMapper.class}, (p, m, a) -> {
                if (!m.getName().equals("selectRetainedUserByNickName") || !"新经理".equals(a[0])) return null;
                SysUser user = new SysUser(); user.setUserId(202L); user.setDelFlag("0"); return user;
            }));
        new SpringUtils().postProcessBeanFactory(beans);
        CrmCustomerServiceServiceImpl service = new CrmCustomerServiceServiceImpl();
        Field mapper = CrmCustomerServiceServiceImpl.class.getDeclaredField("serviceMapper");
        mapper.setAccessible(true);
        mapper.set(service, Proxy.newProxyInstance(CrmReportRequirementsTest.class.getClassLoader(),
            new Class<?>[]{CrmCustomerServiceMapper.class}, (p, m, a) -> 1));
        CrmCustomerService row = new CrmCustomerService();
        row.setResponsible("新经理"); row.setResponsibleUserId(101L); row.setVisitFreq(3);
        service.insert(row);
        if (!Long.valueOf(202L).equals(row.getResponsibleUserId())) throw new AssertionError("姓名修改必须更新旧用户 ID");
        row.setResponsible("不存在的经理");
        try { service.insert(row); throw new AssertionError("未知负责人不得写入"); }
        catch (IllegalArgumentException expected) { }
        System.out.println("Report export/import and customer service owner checks passed");
    }
}
