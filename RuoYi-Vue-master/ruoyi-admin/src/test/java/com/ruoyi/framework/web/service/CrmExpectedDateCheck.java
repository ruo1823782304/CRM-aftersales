package com.ruoyi.framework.web.service;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.lang.reflect.Proxy;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.controller.CrmImportUtils;
import com.ruoyi.system.domain.*;

/** 无数据库、服务或构建；运行 main 验证预计日期写入边界及历史实绩保留。 */
public class CrmExpectedDateCheck
{
    public static void main(String[] args) throws Exception
    {
        LocalDate today = LocalDate.now(CrmExcelDates.ZONE);
        Date yesterday = CrmExcelDates.parse(today.minusDays(1).toString(), "日期");
        Date current = CrmExcelDates.parse(today + " 00:00:00", "日期");
        Date tomorrow = CrmExcelDates.parse(today.plusDays(1) + " 12:34:56", "日期");
        for (LocalDate boundary : List.of(LocalDate.of(2026, 12, 14), LocalDate.of(2027, 1, 1), LocalDate.of(2024, 3, 1)))
        {
            Date previous = java.sql.Date.valueOf(boundary.minusDays(1));
            rejected(() -> CrmExcelDates.requireNotPast(previous, "预计签署时间", boundary), "预计签署时间");
            assert CrmExcelDates.requireNotPast(java.sql.Date.valueOf(boundary), "预计签署时间", boundary) != null;
        }
        assert CrmExcelDates.requireNotPast(current, "预计签署时间") == current;
        assert CrmExcelDates.requireNotPast(tomorrow, "预计签署时间") == tomorrow;
        assert CrmExcelDates.requireNotPast(null, "预计签署时间") == null;

        try (var workbook = new XSSFWorkbook())
        {
            var sheet = workbook.createSheet("新签信息");
            var row = sheet.createRow(3);
            var cell = row.createCell(2);
            for (String field : List.of("预计签署时间", "预计开票时间", "预计回款时间", "预计变更时间", "预计投果时间", "预计完成时间", "预计行动日期"))
            {
                for (int type = 0; type < 3; type++)
                {
                    cell.setBlank();
                    if (type == 0) cell.setCellValue(today.minusDays(1).toString().replace('-', '/') + " 23:59:59");
                    else if (type == 1) CrmExcelDates.write(cell, yesterday);
                    else cell.setCellFormula("DATE(" + today.minusDays(1).getYear() + "," + today.minusDays(1).getMonthValue() + "," + today.minusDays(1).getDayOfMonth() + ")");
                    rejected(() -> CrmImportUtils.cellDate(cell, field), "新签信息", "第4行", field, "不能早于当天", "原值");
                }
                cell.setBlank();
                assert CrmImportUtils.cellDate(cell, field) == null;
                cell.setCellValue(today + " 00:00:00");
                assert CrmImportUtils.cellDate(cell, field).equals(current);
                cell.setCellValue(today.plusDays(1) + " 12:34:56");
                assert CrmImportUtils.cellDate(cell, field).equals(tomorrow);
            }
            cell.setCellValue(today.minusDays(1).toString());
            assert CrmImportUtils.cellDate(cell, "实开票时间").equals(yesterday);
            // 已完成六表直接使用日期解析器，历史预计日期也必须能够原样读取。
            assert CrmExcelDates.read(cell, "预计回款时间").equals(yesterday);
        }

        // 制度升级走 ExcelUtil 导入，先用同一日期入口预检，避免绕过业务日期边界。
        var promotionController = new com.ruoyi.system.controller.CrmBusinessPromotionController();
        var validate = promotionController.getClass().getDeclaredMethod("validateImport", org.springframework.web.multipart.MultipartFile.class);
        validate.setAccessible(true);
        var headers = promotionController.getClass().getDeclaredField("HEADERS"); headers.setAccessible(true);
        try (var workbook = new XSSFWorkbook())
        {
            var sheet = workbook.createSheet("制度升级"); var header = sheet.createRow(0);
            String[] names = (String[]) headers.get(null); int expectedColumn = -1;
            for (int i = 0; i < names.length; i++) {
                header.createCell(i).setCellValue(names[i]);
                if (names[i].equals("预计签署时间")) expectedColumn = i;
            }
            assert expectedColumn >= 0;
            var cell = sheet.createRow(4).createCell(expectedColumn); cell.setCellValue(today.minusDays(1).toString());
            var bytes = new java.io.ByteArrayOutputStream(); workbook.write(bytes);
            var file = (org.springframework.web.multipart.MultipartFile) Proxy.newProxyInstance(
                CrmExpectedDateCheck.class.getClassLoader(), new Class<?>[]{org.springframework.web.multipart.MultipartFile.class},
                (proxy, called, values) -> called.getName().equals("getInputStream") ? new java.io.ByteArrayInputStream(bytes.toByteArray()) : null);
            rejected(() -> {
                try { validate.invoke(promotionController, file); }
                catch (java.lang.reflect.InvocationTargetException error) { throw (RuntimeException) error.getCause(); }
                catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            }, "制度升级", "第5行", "预计签署时间");
            cell.setCellValue(today.toString()); bytes.reset(); workbook.write(bytes);
            validate.invoke(promotionController, file);
        }

        var contract = new CrmContract(); contract.setSignDate(yesterday);
        var invoice = new CrmInvoice(); invoice.setExpectedInvoiceTime(yesterday);
        var payment = new CrmPayment(); payment.setExpectedPaymentTime(yesterday);
        var lead = new CrmBusinessLead(); lead.setExpectedBidResultDate(yesterday);
        var promotion = new CrmBusinessPromotion(); promotion.setExpectedSignDate(yesterday);
        var service = new CrmCustomerServiceDone(); service.setExpectedCompletionTime(yesterday);
        for (Object body : List.of(contract, invoice, payment, lead, promotion, service))
            rejected(() -> CrmEditBodyAdvice.validateExpectedDates(body), "不能早于当天");
        invoice.setExpectedInvoiceTime(current); invoice.setExpectedChangeTime(yesterday);
        rejected(() -> CrmEditBodyAdvice.validateExpectedDates(invoice), "预计变更时间");
        payment.setExpectedPaymentTime(current); payment.setExpectedChangeTime(yesterday);
        rejected(() -> CrmEditBodyAdvice.validateExpectedDates(payment), "预计变更时间");
        lead.setExpectedBidResultDate(current); lead.setExpectedSignDate(yesterday);
        rejected(() -> CrmEditBodyAdvice.validateExpectedDates(lead), "预计签署时间");
        contract.setSignDate(current); CrmEditBodyAdvice.validateExpectedDates(contract);
        var actual = new CrmProjectForecast(); actual.setActualCompleteDate(yesterday);
        CrmEditBodyAdvice.validateExpectedDates(actual);
        for (String method : List.of("POST", "PUT"))
        {
            var request = (jakarta.servlet.http.HttpServletRequest) Proxy.newProxyInstance(
                CrmExpectedDateCheck.class.getClassLoader(), new Class<?>[]{jakarta.servlet.http.HttpServletRequest.class},
                (proxy, called, values) -> switch (called.getName()) {
                    case "getMethod" -> method; case "getServletPath" -> "/crm/contract"; default -> null;
                });
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            try {
                contract.setSignDate(yesterday);
                rejected(() -> new CrmEditBodyAdvice().afterBodyRead(contract, null, null, null, null), "预计签署时间");
            } finally { RequestContextHolder.resetRequestAttributes(); }
        }
        System.out.println("PASS: Shanghai today/yesterday, SQL Date, text/numeric/formula imports, row errors, POST/PUT boundaries and unrestricted completed dates.");
    }

    private static void rejected(Runnable action, String... messages)
    {
        try { action.run(); throw new AssertionError("Expected date rejection"); }
        catch (IllegalArgumentException error) {
            for (String message : messages) assert error.getMessage().contains(message) : error.getMessage();
        }
    }
}
