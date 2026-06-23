package com.ruoyi.system.service.impl;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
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

import com.ruoyi.common.annotation.Excel;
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

    @Autowired
    private CrmProjectHandoverMapper projectHandoverMapper;

    @Autowired
    private CrmIssueMapper issueMapper;

    @Autowired
    private CrmPatchMapper patchMapper;

    @Autowired
    private CrmCustomerServiceDoneMapper customerServiceDoneMapper;

    @Autowired
    private CrmMojiadiMapper mojiadiMapper;

    private static final String[] MODULE_TYPES = {"contract", "invoice", "payment", "issue", "patch", "customer_service", "handover", "mojiadi"};
    private static final String[] MODULE_NAMES = {"合同新签", "开票管理", "回款管理", "售后问题", "补丁推送", "客户关怀", "结项转售后", "摸家底"};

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
            // 提交后又修改数据 → 自动回退为未提交，需重新点提交
            existing.setSubmitted(0);
            existing.setSubmitTime(null);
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
            log.setSubmitted(0);
            updateLogMapper.insertCrmWeeklyUpdateLog(log);
        }
    }

    @Override
    public void submitWeek(Long userId, String userName, String moduleType)
    {
        String weekKey = getCurrentWeekKey();
        CrmWeeklyUpdateLog existing = updateLogMapper.selectByUserModuleWeek(userId, moduleType, weekKey);
        if (existing != null)
        {
            existing.setSubmitted(1);
            existing.setSubmitTime(new Date());
            updateLogMapper.updateCrmWeeklyUpdateLog(existing);
        }
        else
        {
            // 本周未改过任何数据也允许提交（确认"本周无变化"）
            CrmWeeklyUpdateLog log = new CrmWeeklyUpdateLog();
            log.setUserId(userId);
            log.setUserName(userName);
            log.setModuleType(moduleType);
            log.setWeekKey(weekKey);
            log.setRecordCount(0);
            log.setHasChange(0);
            log.setSubmitted(1);
            log.setSubmitTime(new Date());
            updateLogMapper.insertCrmWeeklyUpdateLog(log);
        }
    }

    @Override
    public List<Map<String, Object>> getMatrix(String weekKey, Long deptId)
    {
        if (StringUtils.isEmpty(weekKey))
        {
            weekKey = getCurrentWeekKey();
        }

        // 本周已"显式提交"的日志：userId -> (已提交 moduleType 集合)
        List<CrmWeeklyUpdateLog> logs = updateLogMapper.selectByWeekKey(weekKey);
        Map<Long, Set<String>> submittedByUser = new HashMap<>();
        for (CrmWeeklyUpdateLog log : logs)
        {
            if (log.getUserId() == null) continue;
            // 二态：仅 submitted=1 才算"已提交"（绿）；改过但未点提交不算
            if (log.getSubmitted() == null || log.getSubmitted() != 1) continue;
            submittedByUser
                .computeIfAbsent(log.getUserId(), k -> new HashSet<>())
                .add(log.getModuleType());
        }

        // 行 = 当前组长本部门 + 子部门的全部下属（含未提交者）
        List<SysUser> subordinates = getSubordinateUsers(deptId);

        List<Map<String, Object>> result = new ArrayList<>();
        for (SysUser user : subordinates)
        {
            Set<String> submitted = submittedByUser.getOrDefault(user.getUserId(), Collections.emptySet());

            Map<String, String> modules = new LinkedHashMap<>();
            int greenCount = 0;
            for (int i = 0; i < MODULE_TYPES.length; i++)
            {
                boolean done = submitted.contains(MODULE_TYPES[i]);
                modules.put(MODULE_NAMES[i], done ? "submitted_changed" : "not_submitted");
                if (done) greenCount++;
            }

            String status;
            if (greenCount == MODULE_TYPES.length) status = "已提交";
            else if (greenCount > 0) status = "部分提交";
            else status = "未提交";

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", user.getNickName());
            row.put("modules", modules);
            row.put("status", status);
            result.add(row);
        }
        return result;
    }

    @Override
    public List<Map<String, Object>> getModuleSummary(String weekKey, Long deptId)
    {
        // 与 getMatrix 口径一致：空字符串/ null 都回退到当前周，避免提交人数恒为 0
        if (StringUtils.isEmpty(weekKey))
        {
            weekKey = getCurrentWeekKey();
        }
        LocalDate now = LocalDate.now();
        // 本周一和下周一
        LocalDate weekStart = now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate weekEnd = weekStart.plusDays(7);
        String wsStr = weekStart.toString() + " 00:00:00";
        String weStr = weekEnd.toString() + " 00:00:00";

        List<Map<String, Object>> result = new ArrayList<>();
        int[][] counts = new int[8][3]; // [total, new, changed]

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

        counts[6][0] = trendMapper.countHandoverTotal();
        counts[6][1] = trendMapper.countHandoverNewByWeek(wsStr, weStr);
        counts[6][2] = trendMapper.countHandoverChangedByWeek(wsStr, weStr);

        // 摸家底：仅统计「本周调整」，计入增量(changed)列
        counts[7][0] = trendMapper.countMojiadiTotal();
        counts[7][1] = 0;
        counts[7][2] = trendMapper.countMojiadiThisWeekAdjust();

        // 提交口径与矩阵一致：仅统计当前组长/经理本部门+子部门的下属
        Set<Long> subIds = getSubordinateUsers(deptId).stream()
            .map(SysUser::getUserId)
            .collect(Collectors.toSet());
        int totalPeople = subIds.size();

        List<CrmWeeklyUpdateLog> thisWeekLogs = updateLogMapper.selectByWeekKey(weekKey);

        for (int i = 0; i < MODULE_TYPES.length; i++)
        {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("module", MODULE_NAMES[i]);
            item.put("moduleType", MODULE_TYPES[i]);
            item.put("stock", counts[i][0]);
            item.put("increment", counts[i][1] + counts[i][2]);
            item.put("added", counts[i][1]);
            item.put("changed", counts[i][2]);

            // 本模块本周已"显式提交"的下属人数（去重）
            final int idx = i;
            long submittedCount = thisWeekLogs.stream()
                .filter(l -> MODULE_TYPES[idx].equals(l.getModuleType()) && subIds.contains(l.getUserId())
                    && l.getSubmitted() != null && l.getSubmitted() == 1)
                .map(CrmWeeklyUpdateLog::getUserId)
                .distinct()
                .count();
            item.put("submittedCount", submittedCount);
            item.put("totalCount", totalPeople);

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

        // 仅纳入"已显式提交对应模块"的下属数据：moduleType -> 已提交下属姓名集合
        Map<String, Set<String>> submittedNamesByModule = getSubmittedNamesByModule(weekKey, deptId);
        Set<String> contractSubmitters = submittedNamesByModule.getOrDefault("contract", Collections.emptySet());
        Set<String> invoiceSubmitters = submittedNamesByModule.getOrDefault("invoice", Collections.emptySet());
        Set<String> paymentSubmitters = submittedNamesByModule.getOrDefault("payment", Collections.emptySet());
        Set<String> issueSubmitters = submittedNamesByModule.getOrDefault("issue", Collections.emptySet());
        Set<String> patchSubmitters = submittedNamesByModule.getOrDefault("patch", Collections.emptySet());
        Set<String> csSubmitters = submittedNamesByModule.getOrDefault("customer_service", Collections.emptySet());
        Set<String> handoverSubmitters = submittedNamesByModule.getOrDefault("handover", Collections.emptySet());
        Set<String> mojiadiSubmitters = submittedNamesByModule.getOrDefault("mojiadi", Collections.emptySet());

        // 查询各模块数据
        Map<String, Object> summaryData = new LinkedHashMap<>();

        // 合同新签
        CrmContract cq = new CrmContract();
        List<CrmContract> contracts = contractMapper.selectCrmContractList(cq);
        List<CrmContract> filteredContracts = contracts.stream()
            .filter(c -> contractSubmitters.contains(c.getResponsible()))
            .collect(Collectors.toList());
        summaryData.put("contract_count", filteredContracts.size());

        // 开票
        CrmInvoice iq = new CrmInvoice();
        List<CrmInvoice> invoices = invoiceMapper.selectCrmInvoiceList(iq);
        List<CrmInvoice> filteredInvoices = invoices.stream()
            .filter(inv -> invoiceSubmitters.contains(inv.getResponsible()))
            .collect(Collectors.toList());
        summaryData.put("invoice_count", filteredInvoices.size());

        // 回款
        CrmPayment pq = new CrmPayment();
        List<CrmPayment> payments = paymentMapper.selectCrmPaymentList(pq);
        List<CrmPayment> filteredPayments = payments.stream()
            .filter(p -> paymentSubmitters.contains(p.getResponsible()))
            .collect(Collectors.toList());
        summaryData.put("payment_count", filteredPayments.size());

        // 售后问题
        CrmIssue isq = new CrmIssue();
        List<CrmIssue> issues = issueMapper.selectIssueList(isq);
        List<CrmIssue> filteredIssues = issues.stream()
            .filter(s -> issueSubmitters.contains(s.getPrimaryResponsible()))
            .collect(Collectors.toList());
        summaryData.put("issue_count", filteredIssues.size());

        // 补丁推送
        CrmPatch ptq = new CrmPatch();
        List<CrmPatch> patches = patchMapper.selectCrmPatchList(ptq);
        List<CrmPatch> filteredPatches = patches.stream()
            .filter(p -> patchSubmitters.contains(p.getServiceManager()))
            .collect(Collectors.toList());
        summaryData.put("patch_count", filteredPatches.size());

        // 客户关怀（客户服务已完成）
        CrmCustomerServiceDone csq = new CrmCustomerServiceDone();
        List<CrmCustomerServiceDone> customerServices = customerServiceDoneMapper.selectList(csq);
        List<CrmCustomerServiceDone> filteredCustomerServices = customerServices.stream()
            .filter(c -> csSubmitters.contains(c.getResponsible()))
            .collect(Collectors.toList());
        summaryData.put("customer_service_count", filteredCustomerServices.size());

        // 结项转售后
        CrmProjectHandover hq = new CrmProjectHandover();
        List<CrmProjectHandover> handovers = projectHandoverMapper.selectList(hq);
        List<CrmProjectHandover> filteredHandovers = handovers.stream()
            .filter(h -> handoverSubmitters.contains(h.getServiceManager()))
            .collect(Collectors.toList());
        summaryData.put("handover_count", filteredHandovers.size());

        // 摸家底（仅纳入已提交下属，且仅统计「本周调整」）
        CrmMojiadi mq = new CrmMojiadi();
        List<CrmMojiadi> mojiadis = mojiadiMapper.selectList(mq);
        List<CrmMojiadi> filteredMojiadis = mojiadis.stream()
            .filter(m -> mojiadiSubmitters.contains(m.getServiceManager()) && "本周调整".equals(m.getFocusType()))
            .collect(Collectors.toList());
        summaryData.put("mojiadi_count", filteredMojiadis.size());

        // 生成Excel文件
        String fileName = "weekly_" + weekKey + "_" + userId + "_" + System.currentTimeMillis() + ".xlsx";
        String filePath = generateConsolidatedExcel(fileName, filteredContracts, filteredInvoices, filteredPayments,
            filteredIssues, filteredPatches, filteredCustomerServices, filteredHandovers, filteredMojiadis);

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
            {trendMapper.countHandoverTotal(), trendMapper.countHandoverNewByWeek(wsStr, weStr), trendMapper.countHandoverChangedByWeek(wsStr, weStr)},
            {trendMapper.countMojiadiTotal(), 0, trendMapper.countMojiadiThisWeekAdjust()},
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

    /** 本周各模块"已显式提交"的下属姓名集合：moduleType -> Set<nickName> */
    @Override
    public Map<String, Set<String>> getSubmittedNamesByModule(String weekKey, Long deptId)
    {
        Map<String, Set<String>> result = new HashMap<>();

        // 下属 userId -> nickName
        Map<Long, String> idToName = new HashMap<>();
        for (SysUser u : getSubordinateUsers(deptId))
        {
            idToName.put(u.getUserId(), u.getNickName());
        }

        List<CrmWeeklyUpdateLog> logs = updateLogMapper.selectByWeekKey(weekKey);
        for (CrmWeeklyUpdateLog log : logs)
        {
            if (log.getSubmitted() == null || log.getSubmitted() != 1) continue;
            String name = idToName.get(log.getUserId());
            if (name == null) continue; // 非本部门/子部门下属
            result.computeIfAbsent(log.getModuleType(), k -> new HashSet<>()).add(name);
        }
        return result;
    }

    /** 获取本部门及所有子部门下的用户（提交矩阵按此列行） */
    private List<SysUser> getSubordinateUsers(Long deptId)
    {
        List<SysUser> result = new ArrayList<>();
        if (deptId == null)
        {
            SysUser userQuery = new SysUser();
            return userService.selectUserList(userQuery);
        }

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
                result.add(user);
            }
        }
        return result;
    }

    /** 生成汇总Excel */
    private String generateConsolidatedExcel(String fileName,
                                              List<CrmContract> contracts,
                                              List<CrmInvoice> invoices,
                                              List<CrmPayment> payments,
                                              List<CrmIssue> issues,
                                              List<CrmPatch> patches,
                                              List<CrmCustomerServiceDone> customerServices,
                                              List<CrmProjectHandover> handovers,
                                              List<CrmMojiadi> mojiadis)
    {
        String dirPath = System.getProperty("user.dir") + "/upload/weekly/";
        File dir = new File(dirPath);
        if (!dir.exists()) dir.mkdirs();

        String fullPath = dirPath + fileName;

        try (SXSSFWorkbook wb = new SXSSFWorkbook(100))
        {
            // 每个 Sheet 的表头/列顺序/日期格式全部取自实体 @Excel 注解，
            // 与各业务模块的导入模版、单模块导出列完全一致，避免汇总字段与模版不符
            writeSheetByExcelAnno(wb, "合同新签", CrmContract.class, contracts);
            writeSheetByExcelAnno(wb, "开票管理", CrmInvoice.class, invoices);
            writeSheetByExcelAnno(wb, "回款管理", CrmPayment.class, payments);
            writeSheetByExcelAnno(wb, "售后问题", CrmIssue.class, issues);
            writeSheetByExcelAnno(wb, "补丁推送", CrmPatch.class, patches);
            writeSheetByExcelAnno(wb, "客户关怀", CrmCustomerServiceDone.class, customerServices);
            writeSheetByExcelAnno(wb, "结项转售后", CrmProjectHandover.class, handovers);
            writeSheetByExcelAnno(wb, "摸家底", CrmMojiadi.class, mojiadis);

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

    /**
     * 按实体 @Excel 注解生成一个 Sheet。
     * 列名、列顺序（按 @Excel sort 升序）、日期格式均取自注解，
     * 保证汇总表字段与对应模块的导入模版/导出列一致。
     */
    private void writeSheetByExcelAnno(SXSSFWorkbook wb, String sheetName, Class<?> clazz, List<?> data)
    {
        Sheet sheet = wb.createSheet(sheetName);

        // 收集带 @Excel 的字段并按 sort 升序排列
        List<Field> fields = new ArrayList<>();
        for (Field f : clazz.getDeclaredFields())
        {
            if (f.isAnnotationPresent(Excel.class)) fields.add(f);
        }
        fields.sort(Comparator.comparingInt(f -> f.getAnnotation(Excel.class).sort()));

        // 表头
        Row header = sheet.createRow(0);
        for (int i = 0; i < fields.size(); i++)
        {
            header.createCell(i).setCellValue(fields.get(i).getAnnotation(Excel.class).name());
        }

        // 数据行
        int rowIdx = 1;
        for (Object obj : data)
        {
            Row row = sheet.createRow(rowIdx++);
            for (int i = 0; i < fields.size(); i++)
            {
                Field f = fields.get(i);
                f.setAccessible(true);
                Object v;
                try { v = f.get(obj); } catch (IllegalAccessException e) { v = null; }

                Cell cell = row.createCell(i);
                if (v == null)
                {
                    cell.setCellValue("");
                }
                else if (v instanceof Date)
                {
                    String fmt = f.getAnnotation(Excel.class).dateFormat();
                    if (StringUtils.isEmpty(fmt)) fmt = "yyyy-MM-dd";
                    cell.setCellValue(new SimpleDateFormat(fmt).format((Date) v));
                }
                else if (v instanceof Number)
                {
                    cell.setCellValue(((Number) v).doubleValue());
                }
                else
                {
                    cell.setCellValue(v.toString());
                }
            }
        }
    }
}
