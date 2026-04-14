package com.ruoyi.system.service.impl;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.domain.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.ISysDeptService;
import com.ruoyi.system.service.ISysUserService;

/**
 * 周报汇总Service实现
 */
@Service
public class CrmWeeklyReportServiceImpl implements ICrmWeeklyReportService
{
    @Autowired
    private CrmWeeklyUpdateLogMapper updateLogMapper;

    @Autowired
    private CrmWeeklySnapshotMapper snapshotMapper;

    @Autowired
    private CrmWeeklyTrendMapper trendMapper;

    @Autowired
    private ISysDeptService deptService;

    @Autowired
    private ISysUserService userService;

    @Autowired
    private CrmContractMapper contractMapper;

    @Autowired
    private CrmInvoiceMapper invoiceMapper;

    @Autowired
    private CrmPaymentMapper paymentMapper;

    private static final String[] MODULE_TYPES = {"contract", "invoice", "payment", "issue", "patch", "customer_service"};
    private static final String[] MODULE_NAMES = {"合同新签", "开票管理", "回款管理", "售后问题", "补丁推送", "客户关怀"};

    @Override
    public String getCurrentWeekKey()
    {
        LocalDate now = LocalDate.now();
        int weekNum = now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        int year = now.get(IsoFields.WEEK_BASED_YEAR);
        return String.format("%d-W%02d", year, weekNum);
    }

    @Override
    public void recordUpdate(Long userId, String userName, String moduleType, int recordCount)
    {
        String weekKey = getCurrentWeekKey();
        CrmWeeklyUpdateLog existing = updateLogMapper.selectByUserModuleWeek(userId, moduleType, weekKey);
        if (existing != null)
        {
            existing.setRecordCount(existing.getRecordCount() + recordCount);
            existing.setHasChange(1);
            updateLogMapper.updateCrmWeeklyUpdateLog(existing);
        }
        else
        {
            CrmWeeklyUpdateLog log = new CrmWeeklyUpdateLog();
            log.setUserId(userId);
            log.setUserName(userName);
            log.setModuleType(moduleType);
            log.setWeekKey(weekKey);
            log.setRecordCount(recordCount);
            log.setHasChange(1);
            updateLogMapper.insertCrmWeeklyUpdateLog(log);
        }
    }

    @Override
    public List<CrmWeeklyUpdateLog> getMatrix(String weekKey)
    {
        if (StringUtils.isEmpty(weekKey))
        {
            weekKey = getCurrentWeekKey();
        }
        return updateLogMapper.selectByWeekKey(weekKey);
    }

    @Override
    public List<Map<String, Object>> getModuleSummary(String weekKey)
    {
        LocalDate now = LocalDate.now();
        // 本周一和下周一
        LocalDate weekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate weekEnd = weekStart.plusDays(7);
        String wsStr = weekStart.toString() + " 00:00:00";
        String weStr = weekEnd.toString() + " 00:00:00";

        List<Map<String, Object>> result = new ArrayList<>();
        int[][] counts = new int[6][3]; // [total, new, changed]

        counts[0][0] = trendMapper.countContractTotal();
        counts[0][1] = trendMapper.countContractNewByWeek(wsStr, weStr);
        counts[0][2] = trendMapper.countContractChangedByWeek(wsStr, weStr);

        counts[1][0] = trendMapper.countInvoiceTotal();
        counts[1][1] = trendMapper.countInvoiceNewByWeek(wsStr, weStr);
        counts[1][2] = trendMapper.countInvoiceChangedByWeek(wsStr, weStr);

        counts[2][0] = trendMapper.countPaymentTotal();
        counts[2][1] = trendMapper.countPaymentNewByWeek(wsStr, weStr);
        counts[2][2] = trendMapper.countPaymentChangedByWeek(wsStr, weStr);

        counts[3][0] = trendMapper.countIssueTotal();
        counts[3][1] = trendMapper.countIssueNewByWeek(wsStr, weStr);
        counts[3][2] = trendMapper.countIssueChangedByWeek(wsStr, weStr);

        counts[4][0] = trendMapper.countPatchTotal();
        counts[4][1] = trendMapper.countPatchNewByWeek(wsStr, weStr);
        counts[4][2] = trendMapper.countPatchChangedByWeek(wsStr, weStr);

        counts[5][0] = trendMapper.countCustomerServiceTotal();
        counts[5][1] = trendMapper.countCustomerServiceNewByWeek(wsStr, weStr);
        counts[5][2] = trendMapper.countCustomerServiceChangedByWeek(wsStr, weStr);

        List<CrmWeeklyUpdateLog> thisWeekLogs = updateLogMapper.selectByWeekKey(weekKey != null ? weekKey : getCurrentWeekKey());

        for (int i = 0; i < 6; i++)
        {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("module", MODULE_NAMES[i]);
            item.put("moduleType", MODULE_TYPES[i]);
            item.put("stock", counts[i][0]);
            item.put("increment", counts[i][1] + counts[i][2]);
            item.put("added", counts[i][1]);
            item.put("changed", counts[i][2]);

            // 提交人数
            final int idx = i;
            long submittedCount = thisWeekLogs.stream()
                .filter(l -> MODULE_TYPES[idx].equals(l.getModuleType()) && l.getHasChange() != null && l.getHasChange() == 1)
                .count();
            long totalPeople = thisWeekLogs.stream()
                .map(CrmWeeklyUpdateLog::getUserId)
                .distinct()
                .count();
            item.put("submittedCount", submittedCount);
            item.put("totalCount", Math.max(totalPeople, 1));

            result.add(item);
        }
        return result;
    }

    @Override
    public List<CrmWeeklyTrend> getTrend(int weeks)
    {
        LocalDate now = LocalDate.now();
        LocalDate start = now.minusWeeks(weeks);
        String startWeek = String.format("%d-W%02d",
            start.get(IsoFields.WEEK_BASED_YEAR),
            start.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
        String endWeek = getCurrentWeekKey();
        return trendMapper.selectTrendList(startWeek, endWeek);
    }

    @Override
    public CrmWeeklySnapshot consolidate(Long userId, String userName, Long deptId, String weekKey)
    {
        if (StringUtils.isEmpty(weekKey))
        {
            weekKey = getCurrentWeekKey();
        }

        // 获取下属用户
        List<String> subordinateNames = getSubordinateNames(deptId);

        // 查询各模块数据
        Map<String, Object> summaryData = new LinkedHashMap<>();

        // 合同新签
        CrmContract cq = new CrmContract();
        List<CrmContract> contracts = contractMapper.selectCrmContractList(cq);
        List<CrmContract> filteredContracts = contracts.stream()
            .filter(c -> subordinateNames.contains(c.getResponsible()))
            .collect(Collectors.toList());
        summaryData.put("contract_count", filteredContracts.size());

        // 开票
        CrmInvoice iq = new CrmInvoice();
        List<CrmInvoice> invoices = invoiceMapper.selectCrmInvoiceList(iq);
        List<CrmInvoice> filteredInvoices = invoices.stream()
            .filter(inv -> subordinateNames.contains(inv.getResponsible()))
            .collect(Collectors.toList());
        summaryData.put("invoice_count", filteredInvoices.size());

        // 回款
        CrmPayment pq = new CrmPayment();
        List<CrmPayment> payments = paymentMapper.selectCrmPaymentList(pq);
        List<CrmPayment> filteredPayments = payments.stream()
            .filter(p -> subordinateNames.contains(p.getResponsible()))
            .collect(Collectors.toList());
        summaryData.put("payment_count", filteredPayments.size());

        // 生成Excel文件
        String fileName = "weekly_" + weekKey + "_" + userId + "_" + System.currentTimeMillis() + ".xlsx";
        String filePath = generateConsolidatedExcel(fileName, filteredContracts, filteredInvoices, filteredPayments);

        // 保存快照
        CrmWeeklySnapshot snapshot = new CrmWeeklySnapshot();
        snapshot.setWeekKey(weekKey);
        snapshot.setCreatorId(userId);
        snapshot.setCreatorName(userName);
        snapshot.setDeptId(deptId);
        snapshot.setStatus("已汇总");
        snapshot.setFilePath(filePath);
        try
        {
            snapshot.setSummaryJson(new ObjectMapper().writeValueAsString(summaryData));
        }
        catch (Exception e)
        {
            snapshot.setSummaryJson("{}");
        }
        snapshotMapper.insertCrmWeeklySnapshot(snapshot);
        return snapshot;
    }

    @Override
    public CrmWeeklySnapshot getSnapshot(Long id)
    {
        return snapshotMapper.selectById(id);
    }

    @Override
    public void submitToSuperior(Long snapshotId, Long submitToId)
    {
        CrmWeeklySnapshot snapshot = snapshotMapper.selectById(snapshotId);
        if (snapshot != null)
        {
            snapshot.setStatus("已提交");
            snapshot.setSubmitToId(submitToId);
            snapshot.setSubmitTime(new Date());
            snapshotMapper.updateCrmWeeklySnapshot(snapshot);
        }
    }

    @Override
    @Scheduled(cron = "0 0 15 ? * FRI")
    public void snapshotTrend()
    {
        String weekKey = getCurrentWeekKey();
        LocalDate now = LocalDate.now();
        LocalDate weekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate weekEnd = weekStart.plusDays(7);
        String wsStr = weekStart.toString() + " 00:00:00";
        String weStr = weekEnd.toString() + " 00:00:00";

        int[][] counts = {
            {trendMapper.countContractTotal(), trendMapper.countContractNewByWeek(wsStr, weStr), trendMapper.countContractChangedByWeek(wsStr, weStr)},
            {trendMapper.countInvoiceTotal(), trendMapper.countInvoiceNewByWeek(wsStr, weStr), trendMapper.countInvoiceChangedByWeek(wsStr, weStr)},
            {trendMapper.countPaymentTotal(), trendMapper.countPaymentNewByWeek(wsStr, weStr), trendMapper.countPaymentChangedByWeek(wsStr, weStr)},
            {trendMapper.countIssueTotal(), trendMapper.countIssueNewByWeek(wsStr, weStr), trendMapper.countIssueChangedByWeek(wsStr, weStr)},
            {trendMapper.countPatchTotal(), trendMapper.countPatchNewByWeek(wsStr, weStr), trendMapper.countPatchChangedByWeek(wsStr, weStr)},
            {trendMapper.countCustomerServiceTotal(), trendMapper.countCustomerServiceNewByWeek(wsStr, weStr), trendMapper.countCustomerServiceChangedByWeek(wsStr, weStr)},
        };

        for (int i = 0; i < MODULE_TYPES.length; i++)
        {
            CrmWeeklyTrend existing = trendMapper.selectByWeekAndModule(weekKey, MODULE_TYPES[i]);
            if (existing != null)
            {
                existing.setTotalCount(counts[i][0]);
                existing.setNewCount(counts[i][1]);
                existing.setChangedCount(counts[i][2]);
                trendMapper.updateCrmWeeklyTrend(existing);
            }
            else
            {
                CrmWeeklyTrend trend = new CrmWeeklyTrend();
                trend.setWeekKey(weekKey);
                trend.setModuleType(MODULE_TYPES[i]);
                trend.setTotalCount(counts[i][0]);
                trend.setNewCount(counts[i][1]);
                trend.setChangedCount(counts[i][2]);
                trendMapper.insertCrmWeeklyTrend(trend);
            }
        }
    }

    /** 获取下属用户姓名列表 */
    private List<String> getSubordinateNames(Long deptId)
    {
        List<String> names = new ArrayList<>();
        if (deptId == null) return names;

        // 获取本部门及子部门
        SysDept deptQuery = new SysDept();
        List<SysDept> allDepts = deptService.selectDeptList(deptQuery);

        // 找出本部门和所有子部门的ID
        Set<Long> deptIds = new HashSet<>();
        deptIds.add(deptId);
        for (SysDept dept : allDepts)
        {
            if (dept.getAncestors() != null && dept.getAncestors().contains(String.valueOf(deptId)))
            {
                deptIds.add(dept.getDeptId());
            }
        }

        // 获取这些部门下的用户
        SysUser userQuery = new SysUser();
        List<SysUser> allUsers = userService.selectUserList(userQuery);
        for (SysUser user : allUsers)
        {
            if (user.getDeptId() != null && deptIds.contains(user.getDeptId()))
            {
                names.add(user.getNickName());
            }
        }
        return names;
    }

    /** 生成汇总Excel */
    private String generateConsolidatedExcel(String fileName,
                                              List<CrmContract> contracts,
                                              List<CrmInvoice> invoices,
                                              List<CrmPayment> payments)
    {
        String dirPath = System.getProperty("user.dir") + "/upload/weekly/";
        File dir = new File(dirPath);
        if (!dir.exists()) dir.mkdirs();

        String fullPath = dirPath + fileName;

        try (SXSSFWorkbook wb = new SXSSFWorkbook(100))
        {
            // Sheet 1: 合同新签
            Sheet sheet1 = wb.createSheet("合同新签");
            Row header1 = sheet1.createRow(0);
            String[] contractHeaders = {"负责人", "客户名称", "产品模块", "合同编号", "预计金额", "实际金额", "签署时间", "维护开始", "维护结束", "关注标识"};
            for (int i = 0; i < contractHeaders.length; i++) header1.createCell(i).setCellValue(contractHeaders[i]);
            int rowIdx = 1;
            for (CrmContract c : contracts)
            {
                Row row = sheet1.createRow(rowIdx++);
                row.createCell(0).setCellValue(c.getResponsible() != null ? c.getResponsible() : "");
                row.createCell(1).setCellValue(c.getCustomerName() != null ? c.getCustomerName() : "");
                row.createCell(2).setCellValue(c.getProductMode() != null ? c.getProductMode() : "");
                row.createCell(3).setCellValue(c.getContractNo() != null ? c.getContractNo() : "");
                row.createCell(4).setCellValue(c.getEstimatedAmount() != null ? c.getEstimatedAmount().doubleValue() : 0);
                row.createCell(5).setCellValue(c.getActualAmount() != null ? c.getActualAmount().doubleValue() : 0);
                row.createCell(6).setCellValue(c.getSignDate() != null ? new SimpleDateFormat("yyyy-MM-dd").format(c.getSignDate()) : "");
                row.createCell(7).setCellValue(c.getMaintainStart() != null ? new SimpleDateFormat("yyyy-MM-dd").format(c.getMaintainStart()) : "");
                row.createCell(8).setCellValue(c.getMaintainEnd() != null ? new SimpleDateFormat("yyyy-MM-dd").format(c.getMaintainEnd()) : "");
                row.createCell(9).setCellValue(c.getFocus() != null ? c.getFocus() : "");
            }

            // Sheet 2: 开票管理
            Sheet sheet2 = wb.createSheet("开票管理");
            Row header2 = sheet2.createRow(0);
            String[] invoiceHeaders = {"负责人", "客户名称", "合同编号", "开票金额", "已开票", "开票日期"};
            for (int i = 0; i < invoiceHeaders.length; i++) header2.createCell(i).setCellValue(invoiceHeaders[i]);
            rowIdx = 1;
            for (CrmInvoice inv : invoices)
            {
                Row row = sheet2.createRow(rowIdx++);
                row.createCell(0).setCellValue(inv.getResponsible() != null ? inv.getResponsible() : "");
                row.createCell(1).setCellValue(inv.getCustomerName() != null ? inv.getCustomerName() : "");
                row.createCell(2).setCellValue(inv.getContractNo() != null ? inv.getContractNo() : "");
                row.createCell(3).setCellValue(inv.getInvoiceAmount() != null ? inv.getInvoiceAmount().doubleValue() : 0);
                row.createCell(4).setCellValue(inv.getInvoiced() != null ? inv.getInvoiced() : "");
                row.createCell(5).setCellValue(inv.getInvoiceDate() != null ? new SimpleDateFormat("yyyy-MM-dd").format(inv.getInvoiceDate()) : "");
            }

            // Sheet 3: 回款管理
            Sheet sheet3 = wb.createSheet("回款管理");
            Row header3 = sheet3.createRow(0);
            String[] paymentHeaders = {"负责人", "客户名称", "合同编号", "回款金额", "回款日期", "回款笔次"};
            for (int i = 0; i < paymentHeaders.length; i++) header3.createCell(i).setCellValue(paymentHeaders[i]);
            rowIdx = 1;
            for (CrmPayment p : payments)
            {
                Row row = sheet3.createRow(rowIdx++);
                row.createCell(0).setCellValue(p.getResponsible() != null ? p.getResponsible() : "");
                row.createCell(1).setCellValue(p.getCustomerName() != null ? p.getCustomerName() : "");
                row.createCell(2).setCellValue(p.getContractNo() != null ? p.getContractNo() : "");
                row.createCell(3).setCellValue(p.getAmount() != null ? p.getAmount().doubleValue() : 0);
                row.createCell(4).setCellValue(p.getPaymentDate() != null ? new SimpleDateFormat("yyyy-MM-dd").format(p.getPaymentDate()) : "");
                row.createCell(5).setCellValue(p.getPaymentRound() != null ? p.getPaymentRound() : "");
            }

            try (FileOutputStream fos = new FileOutputStream(fullPath))
            {
                wb.write(fos);
            }
        }
        catch (Exception e)
        {
            throw new RuntimeException("生成汇总Excel失败: " + e.getMessage(), e);
        }
        return fullPath;
    }
}
