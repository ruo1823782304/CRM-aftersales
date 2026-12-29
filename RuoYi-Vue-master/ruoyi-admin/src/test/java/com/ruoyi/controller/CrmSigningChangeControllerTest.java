package com.ruoyi.system.controller;

import java.io.*;
import java.lang.reflect.Proxy;
import java.util.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.CrmSigningChange;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmSigningChangeService;

/** main 自检：实际 Excel 公式导入与缺表头拒绝，不连接数据库。 */
public class CrmSigningChangeControllerTest
{
    public static void main(String[] args) throws Exception
    {
        SysUser admin = new SysUser(); admin.setUserId(1L); admin.setUserName("admin"); admin.setDelFlag("0");
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sysUserMapper", Proxy.newProxyInstance(CrmSigningChangeControllerTest.class.getClassLoader(),
            new Class<?>[]{SysUserMapper.class}, (p,m,a) -> admin));
        new SpringUtils().postProcessBeanFactory(beans);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            new LoginUser(1L, 1L, admin, Set.of("*:*:*")), null, List.of()));
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("签合变更"); var headers = sheet.createRow(0);
            String[] names = {"客户经理", "客户名称", "线索名称", "线索编号", "变更金额（万元）", "变更次数",
                "首次签合截止日期", "当前签合截止日期", "变更后时间", "累计变更时间", "变更原因", "审批时间", "审批结果", "状态",
                "审批人", "审批方式", "审批操作人", "审批结论"};
            for (int i=0; i<names.length; i++) headers.createCell(i).setCellValue(names[i]);
            var row = sheet.createRow(1); row.createCell(1).setCellValue("客户A"); row.createCell(3).setCellValue("LEAD-01");
            row.createCell(9).setCellFormula("9&\"天\""); row.createCell(13).setCellValue("待提交");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(); workbook.write(bytes);
            MultipartFile file = (MultipartFile) Proxy.newProxyInstance(CrmSigningChangeControllerTest.class.getClassLoader(),
                new Class<?>[]{MultipartFile.class}, (p,m,a) -> m.getName().equals("getInputStream") ? new ByteArrayInputStream(bytes.toByteArray()) : null);
            int[] calls = {0};
            CrmSigningChangeController controller = new CrmSigningChangeController();
            var field = CrmSigningChangeController.class.getDeclaredField("changeService"); field.setAccessible(true);
            field.set(controller, Proxy.newProxyInstance(CrmSigningChangeControllerTest.class.getClassLoader(),
                new Class<?>[]{ICrmSigningChangeService.class}, (p,m,a) -> {
                    calls[0]++;
                    CrmSigningChange parsed = (CrmSigningChange)((List<?>)a[0]).get(0);
                    if (!"9天".equals(parsed.getCumulativeChangeTime())) throw new AssertionError("公式文本丢失");
                    if (!"LEAD-01".equals(parsed.getLeadNumber())) throw new AssertionError("线索编号错位");
                    return 1;
                }));
            if (!Integer.valueOf(200).equals(controller.importData(file).get("code"))) throw new AssertionError("导入失败");
            headers.removeCell(headers.getCell(0)); bytes.reset(); workbook.write(bytes);
            if (!Integer.valueOf(500).equals(controller.importData(file).get("code")) || calls[0] != 1)
                throw new AssertionError("缺表头必须在解析前拒绝");
        } finally { SecurityContextHolder.clearContext(); }
        System.out.println("Signing change Excel formula and required header checks passed");
    }
}
