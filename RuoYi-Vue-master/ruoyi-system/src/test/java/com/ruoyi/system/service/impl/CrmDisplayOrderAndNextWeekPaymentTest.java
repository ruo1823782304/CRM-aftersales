package com.ruoyi.system.service.impl;

import java.nio.file.Files;
import java.nio.file.Path;

/** 列表默认排序和下周预计回款口径回归检查。 */
public class CrmDisplayOrderAndNextWeekPaymentTest
{
    public static void main(String[] args) throws Exception
    {
        String root = "ruoyi-system/src/main/resources/mapper/system/";
        require(read(root + "CrmInvoiceMapper.xml").contains(
                "order by invoice_due_date is null, invoice_due_date asc, id desc"), "invoice order");
        require(read(root + "CrmPaymentMapper.xml").contains(
                "order by payment_due_date is null, payment_due_date asc, id desc"), "payment order");
        require(read(root + "CrmIssueMapper.xml").contains(
                "order by submit_time is null, submit_time desc, id desc"), "issue order");

        String dashboard = read(root + "CrmDashboardMapper.xml");
        for (String query : new String[]{"selectPaymentKeyMetrics", "selectPaymentNextWeekByCustomer"})
        {
            String sql = select(dashboard, query);
            require(sql.contains("expected_payment_time") || sql.contains("expectedPaymentTime"), query);
            require(!sql.contains("paymentDueDate &gt;=") && !sql.contains("p.payment_due_date &gt;="), query);
        }
        String detail = select(dashboard, "selectDashboardDetailRows");
        int pendingApproval = detail.indexOf("metricKey == 'payment_pending_approval'");
        String pending = detail.substring(pendingApproval, detail.indexOf("</when>", pendingApproval));
        String dueDate = "COALESCE(p.payment_due_date, c.`current_time`)";
        require(pending.contains(dueDate + " AS paymentDueDate"), "pending approval due date fallback");
        require(pending.contains("COALESCE(NULLIF(TRIM(p.focus), ''), CASE WHEN " + dueDate + " IS NULL THEN NULL"),
                "pending approval preserves stored focus and handles missing dates");
        require(pending.contains("DATEDIFF(" + dueDate + ", CURDATE())"), "pending approval focus uses the displayed date");

        int nextWeek = detail.indexOf("metricKey == 'payment_next_week'");
        require(nextWeek >= 0 && detail.substring(nextWeek, detail.indexOf("</when>", nextWeek))
                .contains("p.expected_payment_time &gt;="), "payment next-week detail");
    }

    private static String read(String path) throws Exception
    {
        return Files.readString(Path.of(path)).replaceAll("\\s+", " ");
    }

    private static String select(String xml, String id)
    {
        int start = xml.indexOf("<select id=\"" + id + "\"");
        return xml.substring(start, xml.indexOf("</select>", start));
    }

    private static void require(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }
}
