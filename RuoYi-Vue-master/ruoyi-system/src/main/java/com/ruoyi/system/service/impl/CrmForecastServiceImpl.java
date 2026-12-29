package com.ruoyi.system.service.impl;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmForecastData;
import com.ruoyi.system.domain.CrmForecastUpload;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.system.mapper.CrmForecastDataMapper;
import com.ruoyi.system.mapper.CrmForecastUploadMapper;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmForecastService;
import com.ruoyi.system.utils.CrmForecastDiffUtils;
import com.ruoyi.system.utils.CrmCompletedTemplateConfig;
import com.ruoyi.system.utils.CrmForecastOverviewUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.utils.poi.CrmExcelDates;

/**
 * 月度预测Service实现
 */
@Service
public class CrmForecastServiceImpl implements ICrmForecastService
{
    @Autowired
    private CrmForecastUploadMapper uploadMapper;

    @Autowired
    private CrmForecastDataMapper dataMapper;

    @Autowired
    private CrmCustomerMapper customerMapper;

    @Autowired
    private ICrmCompletedService completedService;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private SysDeptMapper deptMapper;

    /** 完成情况归一化值 */
    public static final String STATUS_PREDICT = "预测本月完成";
    public static final String STATUS_DONE = "已完成";
    public static final String STATUS_CANNOT = "本月不可完成";

    public static final String SHEET_XINQIAN = "xinqian";
    public static final String SHEET_KAIPIAO = "kaipiao_stock";
    public static final String SHEET_HUIKUAN = "huikuan_stock";
    private static final String GROUP_INVOICE = "invoice";
    private static final String GROUP_XINQIAN_INVOICE = "xinqian_invoice";
    private static final String GROUP_INCOME = "income";
    private static final List<String> MATCH_KEY_PRIORITIES = Arrays.asList(
        "invoiceRound:", "invoiceCustomer:", "contractProduct:", "contract:", "contractRound:", "round:",
        "customerProduct:", "customerCategory:");

    private static final String STATUS_SHARED = "共享快照";
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Long CUSTOMER_SERVICE_2_DEPT_ID = 201L;

    private static final Map<String, String> SHEET_LABELS = new LinkedHashMap<>();
    static {
        SHEET_LABELS.put(SHEET_XINQIAN, "预测新签");
        SHEET_LABELS.put(SHEET_KAIPIAO, "预测存量开票");
        SHEET_LABELS.put(SHEET_HUIKUAN, "预测存量回款");
    }

    /** 各 sheet 的列定义（与导入模板一致；含年份标签列） */
    private static final Map<String, String[]> SHEET_HEADERS = new LinkedHashMap<>();
    static {
        SHEET_HEADERS.put(SHEET_XINQIAN, new String[]{"完成情况","客户经理","客户名称","产品模块","合同类型","预计签署时间","预计开票金额","预测维护金额","维护开始时间","维护结束时间","目前进度","年度日期","全年可确认收入","年度维护占比","合同编号","年初日期","预测填报时间"});
        SHEET_HEADERS.put(SHEET_KAIPIAO, new String[]{"完成情况","收入","维护开始时间","维护结束时间","年底时间","款项类型","预计开票时间","应开票时间","客户名称","合同编号","合同名称","合同金额","回款笔次","支付条件","应付金额","客户经理","预测填报时间"});
        SHEET_HEADERS.put(SHEET_HUIKUAN, new String[]{"完成情况","款项类型","预计回款时间","应回款时间","客户名称","合同编号","合同名称","合同金额","回款笔次","支付条件","应付金额","客户经理","预测填报时间"});
    }

    private static final Set<String> DATE_HEADERS = Set.of("预计签署时间", "维护开始时间", "维护结束时间",
        "年度日期", "年初日期", "年底时间", "预计开票时间", "应开票时间", "预计回款时间", "应回款时间");
    private static final Set<String> NUMBER_HEADERS = Set.of("预计开票金额", "预测维护金额", "全年可确认收入",
        "年度维护占比", "收入", "合同金额", "应付金额");
    private static final List<String> CONTRACT_TYPES = List.of("维护合同", "制度合同", "商务合同");
    private static final List<String> PAYMENT_TYPES = List.of("项目尾款", "维护", "制度包", "商务");

    /** 各 sheet 必需列（用于表头校验，容忍年份标签列差异） */
    private static final Map<String, String[]> REQUIRED_HEADERS = new LinkedHashMap<>();
    static {
        REQUIRED_HEADERS.put(SHEET_XINQIAN, new String[]{"客户名称","产品模块","合同类型","预计开票金额","预测维护金额","合同编号"});
        REQUIRED_HEADERS.put(SHEET_KAIPIAO, new String[]{"客户名称","合同编号","回款笔次","款项类型","应付金额"});
        REQUIRED_HEADERS.put(SHEET_HUIKUAN, new String[]{"客户名称","合同编号","回款笔次","款项类型","应付金额"});
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> ROW_TYPE = new TypeReference<Map<String, Object>>() {};

    // ============================ 导入 ============================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importData(MultipartFile file, String forecastMonth,
                                          Long userId, String userName, Long deptId)
    {
        validateForecastMonth(forecastMonth);
        validateCurrentMonth(forecastMonth, "只能导入当月预测数据，历史月份仅支持查看");
        String roleLevel = CrmRoleLevelUtils.getCurrentRoleLevel();
        boolean fullReplacement = com.ruoyi.system.utils.CrmDataScopeUtils.hasGlobalDataAccess(CrmRoleLevelUtils.getCurrentResolvedUser());
        boolean teamIncremental = !fullReplacement && !CrmRoleLevelUtils.LEVEL_STAFF.equals(roleLevel);
        if (!teamIncremental && !fullReplacement)
        {
            throw new RuntimeException("仅组长及以上可导入预测数据");
        }

        String batchNo = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> result = new LinkedHashMap<>();

        try (InputStream is = file.getInputStream();
             Workbook wb = new XSSFWorkbook(is))
        {
            // 按关键字匹配 3 张表（容忍月份前缀及多余 sheet）
            Map<String, Sheet> matched = matchSheets(wb);
            for (String type : SHEET_HEADERS.keySet())
            {
                if (!matched.containsKey(type))
                {
                    throw new RuntimeException("预测数据导入失败：缺少工作表【" + sheetLabel(type) + "】，请重新下载导入模板后重试");
                }
            }

            // 只有全局账号可替换全库快照；部门导入校验新归属和命中的旧记录。
            Set<Long> writableUserIds = writableForecastUserIds();
            Set<String> activeCustomerNames = activeCustomerNames();
            Map<String, List<CrmForecastData>> parsed = new LinkedHashMap<>();
            for (Map.Entry<String, Sheet> entry : matched.entrySet())
            {
                String sheetType = entry.getKey();
                List<CrmForecastData> rows = parseSheet(entry.getValue(), sheetType, batchNo, forecastMonth,
                    writableUserIds, activeCustomerNames);
                parsed.put(sheetType, rows);
            }

            if (fullReplacement)
            {
                dataMapper.deleteByMonth(forecastMonth);
                uploadMapper.deleteByMonth(forecastMonth);
            }

            CrmForecastUpload upload = saveSharedUploadRecord(userId, userName, deptId, batchNo,
                file.getOriginalFilename(), forecastMonth);

            int inserted = 0;
            int updated = 0;
            for (Map.Entry<String, List<CrmForecastData>> entry : parsed.entrySet())
            {
                String sheetType = entry.getKey();
                List<CrmForecastData> rows = entry.getValue();
                for (CrmForecastData row : rows)
                {
                    row.setUploadId(upload.getId());
                }
                int[] counts = saveImportedRows(rows, fullReplacement, writableUserIds);
                inserted += counts[0];
                updated += counts[1];
                result.put(sheetType, rows.size());
            }
            result.put("id", upload.getId());
            result.put("fileName", upload.getFileName());
            result.put("forecastMonth", forecastMonth);
            result.put("inserted", inserted);
            result.put("updated", updated);
            result.put("mode", fullReplacement ? "replace_all" : "incremental");
        }
        catch (RuntimeException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new RuntimeException("解析Excel失败: " + e.getMessage(), e);
        }
        return result;
    }

    /** 按关键字匹配 sheet：含"新签"→xinqian；含"存量开票"→kaipiao_stock；含"存量回款"→huikuan_stock */
    private Map<String, Sheet> matchSheets(Workbook wb)
    {
        Map<String, Sheet> matched = new LinkedHashMap<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++)
        {
            String name = wb.getSheetName(i);
            if (name == null) continue;
            if (name.contains("存量开票")) matched.putIfAbsent(SHEET_KAIPIAO, wb.getSheetAt(i));
            else if (name.contains("存量回款")) matched.putIfAbsent(SHEET_HUIKUAN, wb.getSheetAt(i));
            else if (name.contains("新签")) matched.putIfAbsent(SHEET_XINQIAN, wb.getSheetAt(i));
        }
        return matched;
    }

    private List<CrmForecastData> parseSheet(Sheet sheet, String sheetType, String batchNo, String forecastMonth,
                                             Set<Long> writableUserIds, Set<String> activeCustomerNames)
        throws Exception
    {
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) throw new RuntimeException("模板有误，请重新下载导入模板后重试");

        List<String> headers = new ArrayList<>();
        for (int c = 0; c < headerRow.getLastCellNum(); c++)
        {
            headers.add(getCellStringValue(headerRow.getCell(c)));
        }
        // 表头校验：必需列必须存在
        Set<String> headerSet = new HashSet<>(headers);
        for (String req : REQUIRED_HEADERS.get(sheetType))
        {
            if (!headerSet.contains(req))
            {
                throw new RuntimeException("预测数据导入失败：工作表【" + sheetLabel(sheetType) + "】缺少表头【" + req + "】，请重新下载导入模板后重试");
            }
        }

        Map<String, CrmForecastData> rowsByKey = new LinkedHashMap<>();
        Map<String, Integer> firstExcelRowByKey = new LinkedHashMap<>();
        int dataRowCount = 0;
        for (int r = 1; r <= sheet.getLastRowNum(); r++)
        {
            Row row = sheet.getRow(r);
            if (row == null) continue;

            boolean allEmpty = true;
            String originalCustomerName = "";
            Map<String, Object> rowData = new LinkedHashMap<>();
            for (int c = 0; c < headers.size(); c++)
            {
                Cell cell = row.getCell(c);
                String value;
                if (DATE_HEADERS.contains(headers.get(c)))
                {
                    Date date = CrmExcelDates.read(cell, headers.get(c));
                    value = date == null ? "" : java.time.format.DateTimeFormatter
                        .ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(CRM_ZONE)
                        .format(java.time.Instant.ofEpochMilli(date.getTime()));
                }
                else value = getCellStringValue(cell);
                if (value != null && !value.isEmpty()) allEmpty = false;
                if ("客户名称".equals(headers.get(c))) originalCustomerName = getCellOriginalStringValue(cell);
                rowData.put(headers.get(c), value);
            }
            if (allEmpty) continue;
            normalizeManagerHeader(sheetType, rowData);

            CrmForecastData data = new CrmForecastData();
            data.setBatchNo(batchNo);
            data.setForecastMonth(forecastMonth);
            data.setSheetType(sheetType);
            String status = pickStatus(rowData);
            try { data.setCompleteStatus(status.isEmpty() ? null : normalizeStatus(status)); }
            catch (IllegalArgumentException error) { throw rowError(sheetType, r + 1, "完成情况", error.getMessage()); }
            fillDenormalized(sheetType, rowData, data, r + 1, writableUserIds,
                activeCustomerNames, originalCustomerName);
            if (data.getCompleteStatus() == null)
            {
                // 全量替换删除旧行前，按同月同表业务键保留未填写的状态。
                CrmForecastData existing = dataMapper.selectByBusinessKey(forecastMonth, sheetType, data.getBusinessKey());
                data.setCompleteStatus(normalizeStatus(existing == null ? "" : existing.getCompleteStatus()));
            }
            rowData.remove("完成情况");
            rowData.remove("完成情况(系统)");
            rowData.remove("关注标识");
            data.setDataJson(JSON.writeValueAsString(rowData));
            String importKey = sheetType + "||" + data.getBusinessKey();
            Integer firstExcelRow = firstExcelRowByKey.putIfAbsent(importKey, r + 1);
            if (firstExcelRow != null)
            {
                throw rowError(sheetType, r + 1, "业务唯一键", "与本批次第 " + firstExcelRow + " 行重复，请修正后重新导入");
            }
            rowsByKey.put(importKey, data);
        }
        List<CrmForecastData> rows = new ArrayList<>(rowsByKey.values());
        for (CrmForecastData row : rows)
        {
            row.setRowIndex(++dataRowCount);
        }
        return rows;
    }

    /** 兼容旧导出：系统列才是当时的有效状态，原明细列可能已过期。 */
    private String pickStatus(Map<String, Object> row)
    {
        String s = str(row.get("完成情况(系统)"));
        if (!s.isEmpty()) return s;
        return str(row.get("完成情况"));
    }

    private String normalizeStatus(String raw)
    {
        String s = raw == null ? "" : raw.trim();
        return switch (s)
        {
            case "", "预计可完成", "预测可完成", STATUS_PREDICT -> STATUS_PREDICT;
            case STATUS_DONE -> STATUS_DONE;
            case STATUS_CANNOT -> STATUS_CANNOT;
            default -> throw new IllegalArgumentException("仅可选择预测本月完成、已完成、本月不可完成，原值：" + s);
        };
    }

    private void fillDenormalized(String sheetType, Map<String, Object> row, CrmForecastData data, int excelRowNum,
                                  Set<Long> writableUserIds, Set<String> activeCustomerNames,
                                  String originalCustomerName)
    {
        try { row.put("预测填报时间", normalizeReportingTime(row.get("预测填报时间"))); }
        catch (IllegalArgumentException error) { throw rowError(sheetType, excelRowNum, "预测填报时间", error.getMessage()); }
        String responsible = str(row.get("客户经理"));
        if (responsible.isEmpty())
        {
            throw rowError(sheetType, excelRowNum, "客户经理", "不能为空，请检查该单元格");
        }
        SysUser manager = userMapper.selectRetainedUserByNickName(responsible);
        if (manager == null)
        {
            throw rowError(sheetType, excelRowNum, "客户经理", "的用户不存在或已删除：" + responsible);
        }
        if (writableUserIds != null && !writableUserIds.contains(manager.getUserId()))
        {
            throw rowError(sheetType, excelRowNum, "客户经理", "超出当前用户可导入范围：" + responsible);
        }

        try { data.setCustomerName(com.ruoyi.system.utils.CrmCustomerNames.require(str(row.get("客户名称")))); }
        catch (com.ruoyi.common.exception.ServiceException error) { throw rowError(sheetType, excelRowNum, "客户名称", error.getMessage()); }
        row.put("客户名称", data.getCustomerName());
        if (!activeCustomerNames.contains(data.getCustomerName()))
        {
            throw rowError(sheetType, excelRowNum, "客户名称",
                "不存在于有效客户主数据，原始值：" + originalCustomerName);
        }
        data.setResponsible(manager.getNickName());
        data.setResponsibleUserId(manager.getUserId());
        data.setResponsibleDeptId(manager.getDeptId());
        String contractType = str(row.get("合同类型"));
        if (!contractType.isEmpty() && !CONTRACT_TYPES.contains(contractType))
            throw rowError(sheetType, excelRowNum, "合同类型", "仅可选择维护合同、制度合同、商务合同");
        if (SHEET_XINQIAN.equals(sheetType))
        {
            data.setProductModule(str(row.get("产品模块")));
            data.setCategory(str(row.get("合同类型")));
            String maintenanceAmountKey;
            try
            {
                maintenanceAmountKey = amountKey(row.get("预测维护金额"));
            }
            catch (NumberFormatException e)
            {
                throw rowError(sheetType, excelRowNum, "预测维护金额", "必须为数字");
            }
            if (data.getCustomerName().isEmpty() || data.getProductModule().isEmpty()
                || data.getCategory().isEmpty() || maintenanceAmountKey.isEmpty())
            {
                throw rowError(sheetType, excelRowNum, "客户名称/产品模块/合同类型/预测维护金额", "不能为空，请检查对应单元格");
            }
            data.setBusinessKey(key(data.getCustomerName(), data.getProductModule(), data.getCategory(), maintenanceAmountKey));
            data.setAmount(num(row.get("预计开票金额")));
            try { calculateXinqian(row, data); }
            catch (IllegalArgumentException error) { throw rowError(sheetType, excelRowNum, "自动计算", error.getMessage()); }
            data.setContractNo(str(row.get("合同编号")));
            data.setPaymentRound("");
        }
        else
        {
            String paymentType = str(row.get("款项类型"));
            if ((excelRowNum > 0 || !paymentType.isEmpty()) && !PAYMENT_TYPES.contains(paymentType))
                throw rowError(sheetType, excelRowNum, "款项类型", "仅可选择项目尾款、维护、制度包、商务");
            data.setProductModule("");
            data.setContractNo(str(row.get("合同编号")));
            data.setPaymentRound(str(row.get("回款笔次")));
            if (data.getPaymentRound().isEmpty())
            {
                throw rowError(sheetType, excelRowNum, "回款笔次", "不能为空，请检查该单元格");
            }
            data.setBusinessKey(key(data.getCustomerName(), data.getPaymentRound()));
            data.setCategory(str(row.get("款项类型")));
            data.setAmount(num(row.get("应付金额")));
            data.setIncome(SHEET_KAIPIAO.equals(sheetType) ? num(row.get("收入")) : null);
        }
    }

    /** 新模板统一为“客户经理”，旧预测表头仍可导入。 */
    private void normalizeManagerHeader(String sheetType, Map<String, Object> row)
    {
        if (!SHEET_KAIPIAO.equals(sheetType) && !SHEET_HUIKUAN.equals(sheetType)) return;
        if (!str(row.get("客户经理")).isEmpty()) return;
        String oldHeader = SHEET_KAIPIAO.equals(sheetType) ? "开票责任人" : "回款责任人";
        row.put("客户经理", str(row.get(oldHeader)));
    }

    /** 与月度预测 Excel 的日期差口径一致；维护占比限定在 0～100%，其他合同收入保留手工值。 */
    private void calculateXinqian(Map<String, Object> row, CrmForecastData data)
    {
        Date annual = CrmExcelDates.parse(str(row.get("年度日期")), "年度日期");
        Date start = CrmExcelDates.parse(str(row.get("维护开始时间")), "维护开始时间");
        Date yearStart = CrmExcelDates.parse(str(row.get("年初日期")), "年初日期");
        if (yearStart == null && annual != null)
        {
            LocalDate firstDay = LocalDate.parse(CrmExcelDates.format(annual)).withDayOfYear(1);
            yearStart = Date.from(firstDay.atStartOfDay(CRM_ZONE).toInstant());
            row.put("年初日期", firstDay.toString());
        }
        BigDecimal ratio = null;
        if (annual != null && start != null && yearStart != null)
        {
            long days = annual.getTime() - yearStart.getTime();
            if (days <= 0) throw new IllegalArgumentException("「年度日期」必须晚于「年初日期」，原值："
                + row.get("年度日期") + " / " + row.get("年初日期"));
            ratio = BigDecimal.valueOf(annual.getTime() - start.getTime())
                .divide(BigDecimal.valueOf(days), MathContext.DECIMAL128).max(BigDecimal.ZERO).min(BigDecimal.ONE);
        }
        row.put("年度维护占比", ratio);
        if ("维护合同".equals(str(row.get("合同类型"))))
        {
            String maintenance = calculationAmount(first(row, "预测维护金额", "预计维护金额"), "预测维护金额");
            String invoice = calculationAmount(row.get("预计开票金额"), "预计开票金额");
            row.put("全年可确认收入", ratio == null || maintenance.isEmpty() || invoice.isEmpty() ? null
                : new BigDecimal(maintenance).multiply(ratio).min(new BigDecimal(invoice))
                    .divide(new BigDecimal("1.06"), MathContext.DECIMAL128));
        }
        data.setIncome(str(row.get("全年可确认收入")).isEmpty() ? null : num(row.get("全年可确认收入")));
    }

    private String calculationAmount(Object value, String field)
    {
        try { return amountKey(value); }
        catch (NumberFormatException error) { throw new IllegalArgumentException("「" + field + "」必须为数字，原值：" + value, error); }
    }

    // ============================ 查询 ============================

    @Override
    public List<String> getMonths(Long userId)
    {
        List<Long> visibleUserIds = readableForecastUserIds(userId, null, null);
        if (visibleUserIds != null && visibleUserIds.isEmpty()) return Collections.emptyList();
        return dataMapper.selectMonthsByResponsibleUserIds(visibleUserIds);
    }

    @Override
    public List<CrmForecastData> getSheetData(Long userId, String forecastMonth, String sheetType,
                                              List<Long> managerUserIds, List<Long> deptIds)
    {
        if (forecastMonth == null || forecastMonth.isEmpty()) return Collections.emptyList();
        return selectForecastRows(userId, forecastMonth, sheetType, managerUserIds, deptIds);
    }

    @Override
    public List<Map<String, String>> getSheetColumns(String sheetType)
    {
        String[] headers = SHEET_HEADERS.get(sheetType);
        if (headers == null) return Collections.emptyList();
        List<Map<String, String>> cols = new ArrayList<>();
        for (String h : headers)
        {
            Map<String, String> col = new LinkedHashMap<>();
            col.put("title", h);
            col.put("dataIndex", h);
            col.put("key", h);
            if ("完成情况".equals(h)) col.put("options", String.join(",", STATUS_PREDICT, STATUS_DONE, STATUS_CANNOT));
            if (DATE_HEADERS.contains(h)) col.put("type", "date");
            else if (NUMBER_HEADERS.contains(h)) col.put("type", "number");
            if ("年初日期".equals(h)) col.put("hidden", "true");
            if ("合同类型".equals(h)) col.put("options", String.join(",", CONTRACT_TYPES));
            if ("款项类型".equals(h)) col.put("options", String.join(",", PAYMENT_TYPES));
            cols.add(col);
        }
        return cols;
    }

    @Override
    public int updateStatus(Long userId, Long id, String status)
    {
        validateEditableRowOwnerAndMonth(userId, id, "该月份预测数据已过修改期限");
        if (str(status).isEmpty()) throw new IllegalArgumentException("完成情况不能为空");
        String normalized = normalizeStatus(status);
        return dataMapper.updateStatus(id, normalized);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateEditableFields(Long userId, Long id, String customerName, String productModule, String reportingTime, String contractType, String paymentType)
    {
        CrmForecastData row = dataMapper.selectById(id);
        if (row == null)
        {
            throw new RuntimeException("预测数据不存在");
        }
        validateEditableMonth(row.getForecastMonth(), "该月份预测数据已过修改期限");
        if (!canAccessForecastRow(userId, row))
        {
            throw new RuntimeException("无权修改该预测数据");
        }

        String normalizedCustomer = str(customerName);
        if (normalizedCustomer.isEmpty() || !activeCustomerNames().contains(normalizedCustomer))
        {
            throw new RuntimeException("客户名称必须精确匹配有效客户主数据，原始值：" + (customerName == null ? "" : customerName));
        }

        String normalizedProduct = str(productModule);
        String nextBusinessKey = row.getBusinessKey();
        Map<String, Object> json = parse(row.getDataJson());
        if (reportingTime != null) json.put("预测填报时间", normalizeReportingTime(reportingTime));
        if (paymentType != null && !SHEET_XINQIAN.equals(row.getSheetType()))
        {
            String type = str(paymentType);
            if (!type.isEmpty() && !PAYMENT_TYPES.contains(type))
                throw new IllegalArgumentException("款项类型仅可选择项目尾款、维护、制度包、商务");
            json.put("款项类型", type); row.setCategory(type);
        }
        if (contractType != null && SHEET_XINQIAN.equals(row.getSheetType()))
        {
            String type = str(contractType);
            if (!type.isEmpty() && !CONTRACT_TYPES.contains(type))
                throw new IllegalArgumentException("合同类型仅可选择维护合同、制度合同、商务合同");
            if (type.isEmpty())
                throw new IllegalArgumentException("合同类型不能为空");
            json.put("合同类型", type);
            row.setCategory(type);
        }
        json.put("客户名称", normalizedCustomer);
        if (SHEET_XINQIAN.equals(row.getSheetType()))
        {
            if (normalizedProduct.isEmpty())
            {
                throw new RuntimeException("产品模块不能为空");
            }
            json.put("产品模块", normalizedProduct);
            nextBusinessKey = key(normalizedCustomer, normalizedProduct, row.getCategory(),
                amountKey(maintenanceAmount(json)));
        }
        else
        {
            nextBusinessKey = key(normalizedCustomer, row.getPaymentRound());
        }

        CrmForecastData conflict = dataMapper.selectByBusinessKey(
            row.getForecastMonth(), row.getSheetType(), nextBusinessKey);
        if (conflict != null && !Objects.equals(conflict.getId(), row.getId()))
        {
            throw new RuntimeException("修改后的客户/产品与现有预测数据重复，冲突数据ID：" + conflict.getId());
        }

        try
        {
            if (SHEET_XINQIAN.equals(row.getSheetType())) calculateXinqian(json, row);
            row.setDataJson(JSON.writeValueAsString(json));
        }
        catch (Exception e)
        {
            throw new RuntimeException("更新预测数据失败：" + e.getMessage(), e);
        }
        row.setCustomerName(normalizedCustomer);
        if (SHEET_XINQIAN.equals(row.getSheetType()))
        {
            row.setProductModule(normalizedProduct);
        }
        row.setBusinessKey(nextBusinessKey);
        return dataMapper.updateByBusinessKey(row);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int createRow(Long userId, String userName, Long deptId, String forecastMonth, String sheetType, Map<String, Object> values)
    {
        if (!CrmRoleLevelUtils.isLeader()) throw new RuntimeException("仅组长及以上可新增预测数据");
        validateForecastMonth(forecastMonth);
        validateEditableMonth(forecastMonth, "该月份预测数据已过新增期限");
        String[] headers = SHEET_HEADERS.get(sheetType);
        if (headers == null || values == null) throw new IllegalArgumentException("请选择有效的预测工作表并填写数据");
        if (!new HashSet<>(Arrays.asList(headers)).containsAll(values.keySet()))
            throw new IllegalArgumentException("包含当前工作表不支持的字段，请刷新后重试");
        Map<String, Object> json = new LinkedHashMap<>();
        for (String header : headers)
        {
            String value = str(values.get(header));
            if (DATE_HEADERS.contains(header))
            {
                Date date = CrmExcelDates.parse(value, header);
                json.put(header, date == null ? "" : java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
                    .withZone(CRM_ZONE).format(java.time.Instant.ofEpochMilli(date.getTime())));
            }
            else if (NUMBER_HEADERS.contains(header))
            {
                try { json.put(header, amountKey(value)); }
                catch (NumberFormatException error) { throw new IllegalArgumentException("「" + header + "」必须为数字"); }
            }
            else json.put(header, value);
        }
        CrmForecastData row = new CrmForecastData();
        row.setForecastMonth(forecastMonth);
        row.setSheetType(sheetType);
        row.setBatchNo(UUID.randomUUID().toString().replace("-", ""));
        row.setCompleteStatus(normalizeStatus(str(json.remove("完成情况"))));
        fillDenormalized(sheetType, json, row, 0, writableForecastUserIds(), activeCustomerNames(), str(values.get("客户名称")));
        if (dataMapper.selectByBusinessKey(forecastMonth, sheetType, row.getBusinessKey()) != null)
            throw new IllegalArgumentException("同月同工作表已存在相同业务主键，请编辑已有记录");
        try { row.setDataJson(JSON.writeValueAsString(json)); }
        catch (Exception error) { throw new IllegalArgumentException("保存预测数据失败", error); }
        CrmForecastUpload upload = uploadMapper.selectLatestByMonth(forecastMonth);
        if (upload == null) upload = saveSharedUploadRecord(userId, userName, deptId, row.getBatchNo(), "手工新增", forecastMonth);
        row.setUploadId(upload.getId());
        List<CrmForecastData> existing = dataMapper.selectByMonthAndSheet(null, forecastMonth, sheetType, null, null);
        row.setRowIndex(existing.stream().map(CrmForecastData::getRowIndex).filter(Objects::nonNull).max(Integer::compareTo).orElse(0) + 1);
        dataMapper.batchInsert(List.of(row));
        return 1;
    }

    private String normalizeReportingTime(Object value)
    {
        String time = str(value);
        if (!time.isEmpty() && !Set.of("月初预测", "月中预测").contains(time))
            throw new IllegalArgumentException("预测填报时间只能选择月初预测或月中预测");
        return time;
    }

    // ============================ 同步已完成 ============================

    @Override
    public Map<String, Object> syncCompleted(Long userId, String forecastMonth)
    {
        validateForecastMonth(forecastMonth);
        validateEditableMonth(forecastMonth, "该月份预测数据已过修改期限，不可同步已完成");
        CrmCompletedUpload completed = completedService.getLatestCurrentUpload();
        if (completed == null)
        {
            throw new RuntimeException("暂无最新已完成数据，无法同步");
        }

        // 构建已完成匹配集合
        YearMonth targetMonth = YearMonth.parse(forecastMonth);
        Map<String, List<String>> doneXinqian = new LinkedHashMap<>();
        for (String sheet : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"})
        {
            for (CrmCompletedData d : completedService.getSheetData(completed.getId(), sheet))
            {
                Map<String, Object> json = parse(d.getDataJson());
                LocalDate signDate = dateOf(completedSignDate(sheet, json));
                if (signDate == null || !YearMonth.from(signDate).equals(targetMonth)) continue;
                String customer = CrmCompletedTemplateConfig.customerName(json);
                String product = CrmCompletedTemplateConfig.product(json);
                if (!customer.isEmpty() && !product.isEmpty())
                {
                    List<String> contractNos = doneXinqian.computeIfAbsent(
                        xinqianSyncKey(completedXinqianSyncCategory(sheet), customer, product),
                        k -> new ArrayList<>());
                    String contractNo = first(json, "合同编号");
                    if (!contractNo.isEmpty() && !contractNos.contains(contractNo)) contractNos.add(contractNo);
                }
            }
        }
        Set<String> doneKaipiao = roundKeys(completed.getId(), "kaipiao", targetMonth);
        Set<String> doneHuikuan = roundKeys(completed.getId(), "huikuan", targetMonth);

        int matched = 0;
        matched += flipMatchedXinqian(userId, forecastMonth, doneXinqian);
        matched += flipMatchedStock(userId, forecastMonth, SHEET_KAIPIAO, doneKaipiao);
        matched += flipMatchedStock(userId, forecastMonth, SHEET_HUIKUAN, doneHuikuan);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("matched", matched);
        result.put("completedUploadId", completed.getId());
        result.put("completedFileName", completed.getFileName());
        return result;
    }

    private Set<String> roundKeys(Long uploadId, String sheet, YearMonth targetMonth)
    {
        Set<String> set = new HashSet<>();
        boolean invoice = "kaipiao".equals(sheet);
        for (CrmCompletedData d : completedService.getSheetData(uploadId, sheet))
        {
            Map<String, Object> json = parse(d.getDataJson());
            LocalDate actualDate = dateOf(first(json, invoice ? "实开票时间" : "实回款时间"));
            if (actualDate == null || !YearMonth.from(actualDate).equals(targetMonth)) continue;
            if (invoice)
            {
                LocalDate erpDate = dateOf(first(json, "ERP登记日期"));
                if (erpDate == null || YearMonth.from(erpDate).equals(targetMonth)) continue;
            }
            String contractNo = first(json, "合同编号");
            String round = first(json, "回款笔次");
            if (!round.isEmpty()) set.add(invoice ? matchIdentity(round) : key(contractNo, round));
        }
        return set;
    }

    /** 新签命中后同步完成状态及已完成表中的合同编号。 */
    private int flipMatchedXinqian(Long userId, String forecastMonth, Map<String, List<String>> doneRows)
    {
        int matched = 0;
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, SHEET_XINQIAN, null, null))
        {
            String category = forecastXinqianSyncCategory(row.getCategory());
            if (category.isEmpty()) continue;
            String matchKey = xinqianSyncKey(category, row.getCustomerName(), row.getProductModule());
            if (doneRows.containsKey(matchKey))
            {
                String contractNo = completedContractNo(row.getContractNo(), doneRows.get(matchKey));
                Map<String, Object> json = parse(row.getDataJson());
                boolean needsUpdate = !STATUS_DONE.equals(row.getCompleteStatus())
                    || !contractNo.equals(str(json.get("合同编号")))
                    || !contractNo.equals(str(row.getContractNo()));
                if (!needsUpdate) continue;
                json.put("合同编号", contractNo);
                try
                {
                    row.setDataJson(JSON.writeValueAsString(json));
                }
                catch (Exception e)
                {
                    throw new RuntimeException("同步新签已完成状态失败: " + e.getMessage(), e);
                }
                row.setCompleteStatus(STATUS_DONE);
                row.setContractNo(contractNo);
                dataMapper.updateByBusinessKey(row);
                matched++;
            }
        }
        return matched;
    }

    private String completedXinqianSyncCategory(String sheet)
    {
        switch (sheet)
        {
            case "xinqian_standard": return "维护";
            case "xinqian_product": return "制度包";
            case "xinqian_work_order":
            case "xinqian_commerce": return "商务";
            default: return "";
        }
    }

    private String forecastXinqianSyncCategory(String contractType)
    {
        String category = CrmForecastOverviewUtils.normalizeCategory(SHEET_XINQIAN, contractType);
        if ("维护".equals(category)) return "维护";
        if ("制度包".equals(category)) return "制度包";
        if ("商务".equals(category) || "工单".equals(category)) return "商务";
        return "";
    }

    private String xinqianSyncKey(String category, String customer, String product)
    {
        return category + "\u0001" + key(customer, product);
    }

    private String completedContractNo(String forecastContractNo, List<String> completedContractNos)
    {
        String current = str(forecastContractNo);
        if (completedContractNos == null || completedContractNos.isEmpty()) return current;
        if (!current.isEmpty() && completedContractNos.contains(current)) return current;
        return completedContractNos.get(0);
    }

    /** 实际完成事实优先，存量命中后统一改为已完成。 */
    private int flipMatchedStock(Long userId, String forecastMonth, String sheetType, Set<String> doneKeys)
    {
        int matched = 0;
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, sheetType, null, null))
        {
            if (STATUS_DONE.equals(row.getCompleteStatus())) continue;
            String matchKey = SHEET_KAIPIAO.equals(sheetType)
                ? matchIdentity(row.getPaymentRound()) : key(row.getContractNo(), row.getPaymentRound());
            if (doneKeys.contains(matchKey))
            {
                dataMapper.updateStatus(row.getId(), STATUS_DONE);
                matched++;
            }
        }
        return matched;
    }

    // ============================ 概览 ============================

    @Override
    public Map<String, Object> getOverview(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds)
    {
        validateForecastMonth(forecastMonth);
        List<CrmForecastData> rows = selectForecastRows(userId, forecastMonth, null, managerUserIds, deptIds);
        CompletionMatchResult completionMatches = matchCompletedRows(rows,
            completedProgressRows(userId, forecastMonth, managerUserIds, deptIds));

        Map<String, LinkedHashMap<String, BigDecimal[]>> groups = progressGroups();
        BigDecimal[] income = zero4();

        for (CrmForecastData row : rows)
        {
            LinkedHashMap<String, BigDecimal[]> categorySlots = groups.get(row.getSheetType());
            if (categorySlots != null)
            {
                String category = CrmForecastOverviewUtils.normalizeCategory(row.getSheetType(), row.getCategory());
                BigDecimal amount = forecastAmount(row);
                if (!"其他".equals(category) || amount.compareTo(BigDecimal.ZERO) != 0)
                {
                    addByStatus(categorySlots.computeIfAbsent(category, k -> zero5()),
                        row.getCompleteStatus(), amount);
                }
            }
            if (SHEET_XINQIAN.equals(row.getSheetType()))
            {
                String invoiceCategory = CrmForecastOverviewUtils.normalizeNewInvoiceForecastCategory(row.getCategory());
                BigDecimal invoiceAmount = forecastNewInvoiceAmount(row);
                if (!"其他".equals(invoiceCategory) || invoiceAmount.compareTo(BigDecimal.ZERO) != 0)
                {
                    addByStatus(groups.get(GROUP_XINQIAN_INVOICE).computeIfAbsent(invoiceCategory, k -> zero5()),
                        row.getCompleteStatus(), invoiceAmount);
                }
            }
            if (row.getIncome() != null) addByStatus(income, row.getCompleteStatus(), row.getIncome());
        }

        // 开票的“预测-已完成”按已完成开票的 ERP 月份和业务键实时匹配，不再只看预测状态。
        for (BigDecimal[] slot : groups.get(SHEET_KAIPIAO).values()) slot[1] = BigDecimal.ZERO;
        for (BigDecimal[] slot : groups.get(GROUP_XINQIAN_INVOICE).values()) slot[1] = BigDecimal.ZERO;
        for (CrmForecastData row : rows)
        {
            if (SHEET_KAIPIAO.equals(row.getSheetType())
                && !completionMatches.matchedRows(SHEET_KAIPIAO, row.getId()).isEmpty())
            {
                String category = CrmForecastOverviewUtils.normalizeCategory(SHEET_KAIPIAO, row.getCategory());
                groups.get(SHEET_KAIPIAO).computeIfAbsent(category, k -> zero5())[1] =
                    groups.get(SHEET_KAIPIAO).get(category)[1].add(forecastAmount(row));
            }
            if (SHEET_XINQIAN.equals(row.getSheetType())
                && !completionMatches.matchedRows(GROUP_XINQIAN_INVOICE, row.getId()).isEmpty())
            {
                String category = CrmForecastOverviewUtils.normalizeNewInvoiceForecastCategory(row.getCategory());
                groups.get(GROUP_XINQIAN_INVOICE).computeIfAbsent(category, k -> zero5())[1] =
                    groups.get(GROUP_XINQIAN_INVOICE).get(category)[1].add(forecastNewInvoiceAmount(row));
            }
        }

        for (CompletedProgressRow row : completionMatches.outsideRows)
        {
            LinkedHashMap<String, BigDecimal[]> categorySlots = groups.get(row.groupKey);
            if (categorySlots != null)
            {
                if ("其他".equals(row.categoryKey) && row.actualAmount.compareTo(BigDecimal.ZERO) == 0) continue;
                BigDecimal[] slot = categorySlots.computeIfAbsent(row.categoryKey, k -> zero5());
                slot[4] = slot[4].add(row.actualAmount);
            }
        }

        List<Map<String, Object>> categories = new ArrayList<>();
        categories.add(CrmForecastOverviewUtils.groupMetric(SHEET_XINQIAN, "新签", groups.get(SHEET_XINQIAN)));
        Map<String, Object> stockInvoice = CrmForecastOverviewUtils.groupMetric(
            SHEET_KAIPIAO, "存量开票", groups.get(SHEET_KAIPIAO), "存量-");
        Map<String, Object> newInvoice = CrmForecastOverviewUtils.groupMetric(
            GROUP_XINQIAN_INVOICE, "新签开票", groups.get(GROUP_XINQIAN_INVOICE), "新签-");
        categories.add(CrmForecastOverviewUtils.parentMetric(
            GROUP_INVOICE, "开票", Arrays.asList(stockInvoice, newInvoice)));
        categories.add(CrmForecastOverviewUtils.groupMetric(SHEET_HUIKUAN, "回款", groups.get(SHEET_HUIKUAN)));
        categories.add(CrmForecastOverviewUtils.metricRow(GROUP_INCOME, "收入", null, income, true));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("forecastMonth", forecastMonth);
        result.put("categories", categories);
        return result;
    }

    @Override
    public List<Map<String, Object>> getProgressDetails(Long userId, String forecastMonth,
                                                        String groupKey, String categoryKey, String metricKey,
                                                        List<Long> managerUserIds, List<Long> deptIds)
    {
        validateForecastMonth(forecastMonth);
        if (!Arrays.asList(SHEET_XINQIAN, GROUP_INVOICE, GROUP_XINQIAN_INVOICE,
            SHEET_KAIPIAO, SHEET_HUIKUAN, GROUP_INCOME).contains(groupKey))
        {
            throw new RuntimeException("预测进度类别不正确");
        }
        if (!Arrays.asList("predicted", "done", "pending", "cannot", "diff", "outsideDone", "totalDone").contains(metricKey))
        {
            throw new RuntimeException("预测进度指标不正确");
        }
        if (GROUP_INCOME.equals(groupKey) && "outsideDone".equals(metricKey))
        {
            return Collections.emptyList();
        }

        List<CrmForecastData> forecastRows = selectForecastRows(userId, forecastMonth, null, managerUserIds, deptIds);
        List<CompletedProgressRow> completedRows = GROUP_INCOME.equals(groupKey)
            ? Collections.emptyList()
            : completedProgressRows(userId, forecastMonth, managerUserIds, deptIds);
        CompletionMatchResult completionMatches = matchCompletedRows(forecastRows, completedRows);
        List<Map<String, Object>> details = new ArrayList<>();
        if (!"outsideDone".equals(metricKey))
        {
            for (CrmForecastData row : forecastRows)
            {
                if (!matchesProgressGroup(row, groupKey, categoryKey))
                {
                    continue;
                }
                String effectiveGroup = effectiveForecastGroup(row, groupKey);
                List<CompletedProgressRow> matchedRows = completionMatches.matchedRows(effectiveGroup, row.getId());
                if (!matchesProgressMetric(row.getCompleteStatus(), effectiveGroup, metricKey, matchedRows)) continue;
                details.add(forecastDetail(row, groupKey, effectiveGroup, matchedRows));
            }
        }
        if (("outsideDone".equals(metricKey) || "totalDone".equals(metricKey)) && !GROUP_INCOME.equals(groupKey))
        {
            for (CompletedProgressRow row : completionMatches.outsideRows)
            {
                if (matchesCompletedGroup(row, groupKey)
                    && (categoryKey == null || categoryKey.trim().isEmpty() || categoryKey.equals(row.categoryKey)))
                {
                    details.add(row.toMap());
                }
            }
        }
        return details;
    }

    /** slot: [predicted(全部), done, cannot, pending, outsideDone] */
    private void addByStatus(BigDecimal[] slot, String status, BigDecimal amount)
    {
        slot[0] = slot[0].add(amount);
        if (STATUS_DONE.equals(status)) slot[1] = slot[1].add(amount);
        else if (STATUS_CANNOT.equals(status)) slot[2] = slot[2].add(amount);
        else slot[3] = slot[3].add(amount);
    }

    private Map<String, LinkedHashMap<String, BigDecimal[]>> progressGroups()
    {
        Map<String, LinkedHashMap<String, BigDecimal[]>> groups = new LinkedHashMap<>();
        groups.put(SHEET_XINQIAN, categorySlots("维护", "制度包", "工单", "商务"));
        groups.put(SHEET_KAIPIAO, categorySlots("标准维护", "商务款项", "项目尾款", "制度升级"));
        groups.put(GROUP_XINQIAN_INVOICE, categorySlots("标准维护", "商务款项", "制度升级"));
        groups.put(SHEET_HUIKUAN, categorySlots("标准维护", "商务款项", "项目尾款", "制度升级"));
        return groups;
    }

    private LinkedHashMap<String, BigDecimal[]> categorySlots(String... categories)
    {
        LinkedHashMap<String, BigDecimal[]> result = new LinkedHashMap<>();
        for (String category : categories) result.put(category, zero5());
        return result;
    }

    // ============================ 汇总 ============================

    @Override
    public Map<String, Object> getSummary(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("xinqian", summarizeXinqian(userId, forecastMonth, managerUserIds, deptIds));
        result.put("kaipiao", summarizeStock(userId, forecastMonth, SHEET_KAIPIAO, true, managerUserIds, deptIds));
        result.put("huikuan", summarizeStock(userId, forecastMonth, SHEET_HUIKUAN, false, managerUserIds, deptIds));
        return result;
    }

    @Override
    public List<Map<String, Object>> getSummaryDetails(Long userId, String forecastMonth,
                                                       String sheetType, String category, String metricKey,
                                                       List<Long> managerUserIds, List<Long> deptIds)
    {
        validateForecastMonth(forecastMonth);
        validateSummaryMetric(sheetType, metricKey);
        List<Map<String, Object>> details = new ArrayList<>();
        for (CrmForecastData row : selectForecastRows(
            userId, forecastMonth, sheetType, managerUserIds, deptIds))
        {
            String rowCategory = emptyTo(row.getCategory(), "未分类");
            if (category != null && !category.trim().isEmpty() && !category.trim().equals(rowCategory))
            {
                continue;
            }
            details.add(forecastSummaryDetail(row, rowCategory, metricKey));
        }
        return details;
    }

    private void validateSummaryMetric(String sheetType, String metricKey)
    {
        boolean valid = false;
        if (SHEET_XINQIAN.equals(sheetType))
        {
            valid = Arrays.asList("estimatedAmount", "invoiceAmount", "income").contains(metricKey);
        }
        else if (SHEET_KAIPIAO.equals(sheetType))
        {
            valid = Arrays.asList("payableAmount", "income").contains(metricKey);
        }
        else if (SHEET_HUIKUAN.equals(sheetType))
        {
            valid = "payableAmount".equals(metricKey);
        }
        if (!valid) throw new RuntimeException("汇总下钻指标不正确");
    }

    private Map<String, Object> forecastSummaryDetail(CrmForecastData row, String category, String metricKey)
    {
        Map<String, Object> json = parse(row.getDataJson());
        BigDecimal amount;
        switch (metricKey)
        {
            case "estimatedAmount": amount = maintenanceAmount(json); break;
            case "invoiceAmount": amount = num(json.get("预计开票金额")); break;
            case "income": amount = num(json.get(SHEET_XINQIAN.equals(row.getSheetType())
                ? "全年可确认收入" : "收入")); break;
            case "payableAmount": amount = num(json.get("应付金额")); break;
            default: amount = BigDecimal.ZERO;
        }
        Map<String, Object> detail = forecastBaseDetail(row);
        detail.put("source", "预测填报");
        detail.put("category", category);
        detail.put("predictedAmount", amount);
        detail.put("actualAmount", null);
        detail.put("amount", amount);
        return detail;
    }

    /** 新签汇总：按合同类型 → 预测维护金额 / 预计开票金额 / 全年可确认收入 */
    private Map<String, Object> summarizeXinqian(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds)
    {
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>();
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, SHEET_XINQIAN, managerUserIds, deptIds))
        {
            Map<String, Object> json = parse(row.getDataJson());
            String category = emptyTo(row.getCategory(), "未分类");
            BigDecimal[] v = groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            v[0] = v[0].add(maintenanceAmount(json));
            v[1] = v[1].add(num(json.get("预计开票金额")));
            v[2] = v[2].add(num(json.get("全年可确认收入")));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal[] total = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        for (Map.Entry<String, BigDecimal[]> e : groups.entrySet())
        {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("category", e.getKey());
            r.put("col1", e.getValue()[0]);
            r.put("col2", e.getValue()[1]);
            r.put("col3", e.getValue()[2]);
            rows.add(r);
            for (int i = 0; i < 3; i++) total[i] = total[i].add(e.getValue()[i]);
        }
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("columns", Arrays.asList("合同类型", "预测维护金额", "预计开票金额", "全年可确认收入"));
        table.put("rows", rows);
        table.put("total", Arrays.asList(total[0], total[1], total[2]));
        return table;
    }

    /** 存量汇总：按款项类型 → 应付金额 (+收入) */
    private Map<String, Object> summarizeStock(Long userId, String forecastMonth, String sheetType, boolean withIncome,
                                               List<Long> managerUserIds, List<Long> deptIds)
    {
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>();
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, sheetType, managerUserIds, deptIds))
        {
            Map<String, Object> json = parse(row.getDataJson());
            String category = emptyTo(row.getCategory(), "未分类");
            BigDecimal[] v = groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            v[0] = v[0].add(num(json.get("应付金额")));
            if (withIncome) v[1] = v[1].add(num(json.get("收入")));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal[] total = {BigDecimal.ZERO, BigDecimal.ZERO};
        for (Map.Entry<String, BigDecimal[]> e : groups.entrySet())
        {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("category", e.getKey());
            r.put("col1", e.getValue()[0]);
            if (withIncome) r.put("col2", e.getValue()[1]);
            rows.add(r);
            total[0] = total[0].add(e.getValue()[0]);
            total[1] = total[1].add(e.getValue()[1]);
        }
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("columns", withIncome ? Arrays.asList("款项类型", "应付金额", "收入") : Arrays.asList("款项类型", "应付金额"));
        table.put("rows", rows);
        table.put("total", withIncome ? Arrays.asList(total[0], total[1]) : Collections.singletonList(total[0]));
        return table;
    }

    private BigDecimal forecastAmount(CrmForecastData row)
    {
        Map<String, Object> json = parse(row.getDataJson());
        if (SHEET_XINQIAN.equals(row.getSheetType())) return maintenanceAmount(json);
        if (SHEET_KAIPIAO.equals(row.getSheetType()) || SHEET_HUIKUAN.equals(row.getSheetType())) return num(json.get("应付金额"));
        return BigDecimal.ZERO;
    }

    private BigDecimal forecastNewInvoiceAmount(CrmForecastData row)
    {
        Map<String, Object> json = parse(row.getDataJson());
        return num(json.get("预计开票金额"));
    }

    private String effectiveForecastGroup(CrmForecastData row, String requestedGroup)
    {
        if (GROUP_INVOICE.equals(requestedGroup))
        {
            return SHEET_XINQIAN.equals(row.getSheetType()) ? GROUP_XINQIAN_INVOICE : SHEET_KAIPIAO;
        }
        return requestedGroup;
    }

    private String forecastGroupCategory(CrmForecastData row, String groupKey)
    {
        if (GROUP_XINQIAN_INVOICE.equals(groupKey))
        {
            return CrmForecastOverviewUtils.normalizeNewInvoiceForecastCategory(row.getCategory());
        }
        return CrmForecastOverviewUtils.normalizeCategory(row.getSheetType(), row.getCategory());
    }

    private BigDecimal forecastGroupAmount(CrmForecastData row, String groupKey)
    {
        return GROUP_XINQIAN_INVOICE.equals(groupKey) ? forecastNewInvoiceAmount(row) : forecastAmount(row);
    }

    private String progressCategoryLabel(String groupKey, String category)
    {
        if (GROUP_XINQIAN_INVOICE.equals(groupKey)) return "新签-" + category;
        if (SHEET_KAIPIAO.equals(groupKey)) return "存量-" + category;
        return category;
    }

    private boolean matchesCompletedGroup(CompletedProgressRow row, String requestedGroup)
    {
        if (GROUP_INVOICE.equals(requestedGroup))
        {
            return SHEET_KAIPIAO.equals(row.groupKey) || GROUP_XINQIAN_INVOICE.equals(row.groupKey);
        }
        return requestedGroup.equals(row.groupKey);
    }

    private boolean matchesProgressGroup(CrmForecastData row, String groupKey, String categoryKey)
    {
        if (GROUP_INCOME.equals(groupKey))
        {
            return row.getIncome() != null;
        }
        if (GROUP_INVOICE.equals(groupKey))
        {
            return SHEET_XINQIAN.equals(row.getSheetType()) || SHEET_KAIPIAO.equals(row.getSheetType());
        }
        if (GROUP_XINQIAN_INVOICE.equals(groupKey))
        {
            if (!SHEET_XINQIAN.equals(row.getSheetType())) return false;
            return categoryKey == null || categoryKey.trim().isEmpty()
                || categoryKey.equals(CrmForecastOverviewUtils.normalizeNewInvoiceForecastCategory(row.getCategory()));
        }
        if (!groupKey.equals(row.getSheetType()))
        {
            return false;
        }
        return categoryKey == null || categoryKey.trim().isEmpty()
            || categoryKey.equals(CrmForecastOverviewUtils.normalizeCategory(groupKey, row.getCategory()));
    }

    private boolean matchesMetric(String status, String metricKey)
    {
        switch (metricKey)
        {
            case "done":
            case "totalDone":
                return STATUS_DONE.equals(status);
            case "pending":
                return STATUS_PREDICT.equals(status) || status == null || status.trim().isEmpty();
            case "cannot":
                return STATUS_CANNOT.equals(status);
            case "diff":
                return !STATUS_DONE.equals(status);
            case "predicted":
                return true;
            default:
                return false;
        }
    }

    private boolean matchesProgressMetric(String status, String effectiveGroup, String metricKey,
                                          List<CompletedProgressRow> completedRows)
    {
        if (SHEET_KAIPIAO.equals(effectiveGroup) || GROUP_XINQIAN_INVOICE.equals(effectiveGroup))
        {
            boolean matched = completedRows != null && !completedRows.isEmpty();
            if ("done".equals(metricKey) || "totalDone".equals(metricKey)) return matched;
            if ("diff".equals(metricKey)) return !matched;
        }
        return matchesMetric(status, metricKey);
    }

    private Map<String, Object> forecastDetail(CrmForecastData row, String requestedGroup,
                                                String effectiveGroup,
                                                List<CompletedProgressRow> completedRows)
    {
        String contractNo = str(row.getContractNo());
        String paymentRound = str(row.getPaymentRound());
        BigDecimal actualAmount = null;
        if (completedRows != null && !completedRows.isEmpty())
        {
            LinkedHashSet<String> completedContractNos = new LinkedHashSet<>();
            LinkedHashSet<String> completedPaymentRounds = new LinkedHashSet<>();
            actualAmount = BigDecimal.ZERO;
            for (CompletedProgressRow completedRow : completedRows)
            {
                if (!str(completedRow.contractNo).isEmpty()) completedContractNos.add(completedRow.contractNo);
                if (!str(completedRow.paymentRound).isEmpty()) completedPaymentRounds.add(completedRow.paymentRound);
                actualAmount = actualAmount.add(completedRow.actualAmount);
            }
            if (!completedContractNos.isEmpty()) contractNo = String.join("、", completedContractNos);
            if (!completedPaymentRounds.isEmpty()) paymentRound = String.join("、", completedPaymentRounds);
        }

        BigDecimal predictedAmount = GROUP_INCOME.equals(requestedGroup)
            ? nz(row.getIncome()) : forecastGroupAmount(row, effectiveGroup);
        Map<String, Object> detail = forecastBaseDetail(row);
        detail.put("source", "预测内");
        detail.put("category", GROUP_INCOME.equals(requestedGroup)
            ? "收入" : progressCategoryLabel(effectiveGroup, forecastGroupCategory(row, effectiveGroup)));
        detail.put("contractNo", contractNo);
        detail.put("paymentRound", paymentRound);
        detail.put("predictedAmount", predictedAmount);
        detail.put("actualAmount", actualAmount);
        detail.put("amount", predictedAmount);
        return detail;
    }

    private Map<String, Object> forecastBaseDetail(CrmForecastData row)
    {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("id", "forecast-" + row.getId());
        detail.put("completeStatus", row.getCompleteStatus());
        detail.put("customerName", row.getCustomerName());
        detail.put("productOrPaymentType", SHEET_XINQIAN.equals(row.getSheetType())
            ? row.getProductModule() : row.getCategory());
        detail.put("contractNo", row.getContractNo());
        detail.put("paymentRound", row.getPaymentRound());
        detail.put("responsible", row.getResponsible());
        return detail;
    }

    private CompletionMatchResult matchCompletedRows(List<CrmForecastData> forecastRows,
                                                      List<CompletedProgressRow> completedRows)
    {
        Map<String, List<CompletedProgressRow>> available = new LinkedHashMap<>();
        if (completedRows != null)
        {
            for (CompletedProgressRow row : completedRows)
            {
                for (String matchKey : row.matchKeys)
                {
                    available.computeIfAbsent(matchSlot(row.groupKey, matchKey), key -> new ArrayList<>())
                        .add(row);
                }
            }
        }

        Map<String, List<CompletedProgressRow>> matchedByForecast = new HashMap<>();
        Set<CompletedProgressRow> consumed = Collections.newSetFromMap(new IdentityHashMap<>());
        if (forecastRows != null)
        {
            // 先按合同+客户+产品拆分同合同的多产品，再跑合同号/回款笔次及客户+产品等兜底键。
            for (String priority : MATCH_KEY_PRIORITIES)
            {
                for (CrmForecastData forecastRow : forecastRows)
                {
                    List<String> groups = SHEET_XINQIAN.equals(forecastRow.getSheetType())
                        ? Arrays.asList(SHEET_XINQIAN, GROUP_XINQIAN_INVOICE)
                        : Collections.singletonList(forecastRow.getSheetType());
                    for (String group : groups)
                    {
                        List<CompletedProgressRow> matchedRows = matchedByForecast.computeIfAbsent(
                            forecastSlot(group, forecastRow.getId()), key -> new ArrayList<>());
                        for (String matchKey : forecastMatchKeys(forecastRow, group))
                        {
                            if (!matchKey.startsWith(priority)) continue;
                            List<CompletedProgressRow> candidates = available.get(matchSlot(group, matchKey));
                            if (candidates == null) continue;
                            for (CompletedProgressRow candidate : candidates)
                            {
                                boolean invoiceGroup = SHEET_KAIPIAO.equals(group)
                                    || GROUP_XINQIAN_INVOICE.equals(group);
                                // 开票采用“是否存在匹配”口径：实际记录不进预测外，同客户的预测行各自只计一次。
                                if (invoiceGroup)
                                {
                                    consumed.add(candidate);
                                    if (!matchedRows.contains(candidate)) matchedRows.add(candidate);
                                }
                                // 其他类别保持原来的一对一消费规则。
                                else if (consumed.add(candidate)) matchedRows.add(candidate);
                            }
                        }
                    }
                }
            }
        }

        List<CompletedProgressRow> outsideRows = new ArrayList<>();
        if (completedRows != null)
        {
            for (CompletedProgressRow row : completedRows)
            {
                if (!consumed.contains(row)) outsideRows.add(row);
            }
        }
        return new CompletionMatchResult(matchedByForecast, outsideRows);
    }

    private String matchSlot(String groupKey, String matchKey)
    {
        return groupKey + "\u0001" + matchKey;
    }

    private String forecastSlot(String groupKey, Long forecastId)
    {
        return groupKey + "\u0001" + forecastId;
    }

    private List<CompletedProgressRow> completedProgressRows(Long userId, String forecastMonth,
                                                             List<Long> managerUserIds, List<Long> deptIds)
    {
        CrmCompletedUpload completed = completedService.getLatestCurrentUpload();
        if (completed == null) return Collections.emptyList();

        Set<String> visibleNames = visibleResponsibleNames(userId, managerUserIds, deptIds);

        YearMonth targetMonth = YearMonth.parse(forecastMonth);
        List<CompletedProgressRow> result = new ArrayList<>();
        for (String sheet : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"})
        {
            for (CrmCompletedData data : completedService.getSheetData(completed.getId(), sheet))
            {
                Map<String, Object> json = parse(data.getDataJson());
                String responsible = completedResponsible(data, json, sheet);
                if (visibleNames != null && !visibleNames.contains(responsible)) continue;
                LocalDate actualDate = dateOf(completedSignDate(sheet, json));
                if (actualDate == null || !YearMonth.from(actualDate).equals(targetMonth)) continue;
                String customer = CrmCompletedTemplateConfig.customerName(json);
                String product = CrmCompletedTemplateConfig.product(json);
                String category = completedXinqianCategory(sheet);
                String contractNo = first(json, "合同编号");
                BigDecimal amount = "xinqian_standard".equals(sheet)
                    ? num(json.get("维护金额")) : num(json.get("售卖金额"));
                result.add(new CompletedProgressRow(data.getId(), SHEET_XINQIAN, category,
                    customer, product, contractNo, "", responsible, amount,
                    xinqianMatchKeys(contractNo, customer, product, category)));
            }
        }
        collectStockCompleted(result, completed.getId(), "kaipiao", SHEET_KAIPIAO, targetMonth, visibleNames);
        collectStockCompleted(result, completed.getId(), "huikuan", SHEET_HUIKUAN, targetMonth, visibleNames);
        return result;
    }

    private Set<String> visibleResponsibleNames(Long userId, List<Long> managerUserIds, List<Long> deptIds)
    {
        List<Long> visibleUserIds = readableForecastUserIds(userId, managerUserIds, deptIds);
        if (visibleUserIds == null) return null;
        List<String> names = visibleUserIds.isEmpty()
            ? Collections.emptyList() : userMapper.selectNickNamesByUserIds(visibleUserIds);
        Set<String> visibleNames = new HashSet<>();
        if (names != null)
        {
            for (String name : names)
            {
                if (name != null && !name.trim().isEmpty()) visibleNames.add(name.trim());
            }
        }
        return visibleNames;
    }

    private boolean isVisibleResponsible(CrmCompletedData data, Map<String, Object> json, String sheet,
                                         Set<String> visibleNames)
    {
        return visibleNames == null || visibleNames.contains(completedResponsible(data, json, sheet));
    }

    private void collectStockCompleted(List<CompletedProgressRow> result, Long uploadId, String completedSheet,
                                       String groupKey, YearMonth targetMonth, Set<String> visibleNames)
    {
        boolean invoice = "kaipiao".equals(completedSheet);
        for (CrmCompletedData data : completedService.getSheetData(uploadId, completedSheet))
        {
            Map<String, Object> json = parse(data.getDataJson());
            String responsible = completedResponsible(data, json, completedSheet);
            if (visibleNames != null && !visibleNames.contains(responsible)) continue;
            LocalDate actualDate = dateOf(first(json, invoice ? "实开票时间" : "实回款时间"));
            if (actualDate == null || !YearMonth.from(actualDate).equals(targetMonth)) continue;
            String contractNo = first(json, "合同编号");
            String paymentRound = first(json, "回款笔次");
            BigDecimal amount = num(json.get(invoice ? "开票金额" : "回款金额"));
            String customerName = first(json, "客户名称");
            String actualGroup = groupKey;
            String rawCategory;
            String category;
            List<String> matchKeys;
            if (invoice)
            {
                rawCategory = first(json, "开票类型", "开票大类", "款项类型");
                actualGroup = classifyCompletedInvoiceGroup(first(json, "ERP登记日期"),
                    targetMonth.toString(), rawCategory);
                if (actualGroup.isEmpty()) continue;
                category = GROUP_XINQIAN_INVOICE.equals(actualGroup)
                    ? CrmForecastOverviewUtils.normalizeNewInvoiceCompletedCategory(rawCategory)
                    : CrmForecastOverviewUtils.normalizeStockInvoiceCompletedCategory(rawCategory);
                matchKeys = GROUP_XINQIAN_INVOICE.equals(actualGroup)
                    ? invoiceCustomerMatchKeys(customerName)
                    : invoiceRoundMatchKeys(paymentRound);
            }
            else
            {
                rawCategory = first(json, "回款大类", "回款类型", "款项类型");
                category = CrmForecastOverviewUtils.normalizeCategory(groupKey, rawCategory);
                matchKeys = stockMatchKeys(contractNo, paymentRound, category,
                    "标准维护".equals(category));
            }
            result.add(new CompletedProgressRow(data.getId(), actualGroup, category,
                customerName, rawCategory, contractNo, paymentRound, responsible, amount, matchKeys));
        }
    }

    static String classifyCompletedInvoiceGroup(String erpDateValue, String forecastMonth, String invoiceType)
    {
        LocalDate erpDate = dateOf(erpDateValue);
        if (erpDate == null) return "";
        YearMonth targetMonth;
        try { targetMonth = YearMonth.parse(forecastMonth); }
        catch (Exception e) { return ""; }
        if (!YearMonth.from(erpDate).equals(targetMonth)) return SHEET_KAIPIAO;
        return isNewInvoiceType(invoiceType) ? GROUP_XINQIAN_INVOICE : "";
    }

    private static boolean isNewInvoiceType(String invoiceType)
    {
        String type = invoiceType == null ? "" : invoiceType.trim();
        return Arrays.asList("新签维护", "新签工单", "新签产品推广", "新签制度包", "新签商务开票").contains(type);
    }

    private String completedResponsible(CrmCompletedData data, Map<String, Object> json, String sheet)
    {
        if (Set.of("kaipiao", "huikuan").contains(sheet)) return first(json, CrmCompletedTemplateConfig.responsibleField(sheet));
        String responsible = str(data.getResponsible());
        return responsible.isEmpty() ? first(json, "客服专员") : responsible;
    }

    private List<String> forecastMatchKeys(CrmForecastData row, String groupKey)
    {
        if (SHEET_XINQIAN.equals(groupKey))
        {
            return xinqianMatchKeys(row.getContractNo(), row.getCustomerName(), row.getProductModule(),
                CrmForecastOverviewUtils.normalizeCategory(SHEET_XINQIAN, row.getCategory()));
        }
        if (GROUP_XINQIAN_INVOICE.equals(groupKey))
        {
            return invoiceCustomerMatchKeys(row.getCustomerName());
        }
        if (SHEET_KAIPIAO.equals(groupKey))
        {
            return invoiceRoundMatchKeys(row.getPaymentRound());
        }
        if (SHEET_HUIKUAN.equals(groupKey))
        {
            String category = CrmForecastOverviewUtils.normalizeCategory(groupKey, row.getCategory());
            return stockMatchKeys(row.getContractNo(), row.getPaymentRound(), category,
                "标准维护".equals(category));
        }
        return Collections.emptyList();
    }

    private List<String> xinqianMatchKeys(String contractNo, String customerName, String productName,
                                           String category)
    {
        List<String> keys = new ArrayList<>();
        addMatchKey(keys, "contractProduct:", category, contractNo, customerName, productName);
        addMatchKey(keys, "customerProduct:", category, customerName, productName);
        return keys;
    }

    private List<String> invoiceCustomerMatchKeys(String customerName)
    {
        String customer = matchIdentity(customerName);
        return customer.isEmpty() ? Collections.emptyList()
            : Collections.singletonList("invoiceCustomer:" + customer);
    }

    private List<String> invoiceRoundMatchKeys(String paymentRound)
    {
        String round = matchIdentity(paymentRound);
        return round.isEmpty() ? Collections.emptyList()
            : Collections.singletonList("invoiceRound:" + round);
    }

    private List<String> stockMatchKeys(String contractNo, String paymentRound, String category,
                                        boolean allowRoundFallback)
    {
        List<String> keys = new ArrayList<>();
        addMatchKey(keys, "contractRound:", category, contractNo, paymentRound);
        if (allowRoundFallback)
        {
            // 标准维护回款以回款笔次为业务主键，合同编号填错时仍需剔除同一笔数据。
            addMatchKey(keys, "round:", category, paymentRound);
        }
        return keys;
    }

    private void addMatchKey(List<String> keys, String prefix, String category, String... values)
    {
        String normalizedCategory = matchIdentity(category);
        if (normalizedCategory.isEmpty()) return;
        StringBuilder value = new StringBuilder(prefix).append(normalizedCategory);
        for (String item : values)
        {
            String normalized = matchIdentity(item);
            if (normalized.isEmpty()) return;
            value.append("||").append(normalized);
        }
        String matchKey = value.toString();
        if (!keys.contains(matchKey)) keys.add(matchKey);
    }

    private String matchIdentity(String value)
    {
        return str(value).toLowerCase(Locale.ROOT)
            .replace('（', '(').replace('）', ')')
            .replace('－', '-').replace('—', '-').replace('–', '-')
            .replaceAll("[\\s\\u00a0\\u3000]+", "");
    }

    private String completedXinqianCategory(String sheet)
    {
        switch (sheet)
        {
            case "xinqian_standard": return "维护";
            case "xinqian_product": return "制度包";
            case "xinqian_work_order": return "工单";
            case "xinqian_commerce": return "商务";
            default: return "其他";
        }
    }

    // ============================ 差异（本年截至当月预测 vs 去年同期累计完成，聚焦新签） ============================

    @Override
    public Map<String, Object> getDiff(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds)
    {
        validateForecastMonth(forecastMonth);
        YearMonth forecastYm = YearMonth.parse(forecastMonth);
        int year = forecastYm.getYear();
        int lastYear = year - 1;

        List<CrmForecastData> forecastRows = selectForecastRows(userId, forecastMonth, SHEET_XINQIAN, managerUserIds, deptIds);
        Map<String, BigDecimal> monthForecast = forecastXinqianByCategory(forecastRows, false);
        Map<String, BigDecimal> monthForecastDone = forecastXinqianByCategory(forecastRows, true);
        YearMonth currentStart = YearMonth.of(year, 1);
        YearMonth currentCompletedEnd = forecastYm.minusMonths(1);
        CrmCompletedUpload currentUpload = completedService.getLatestCurrentUpload();
        Map<String, BigDecimal> yearToDateForecast = new LinkedHashMap<>(monthForecast);
        mergeAmounts(yearToDateForecast, completedXinqianByCategory(currentUpload, currentStart,
            currentCompletedEnd, userId, managerUserIds, deptIds));
        YearMonth lastYearStart = YearMonth.of(lastYear, 1);
        YearMonth lastYearEnd = YearMonth.of(lastYear, forecastYm.getMonth());
        CrmCompletedUpload lastYearUpload = findHistoryUpload(lastYear);
        Map<String, BigDecimal> lastYearMonthCompleted = completedXinqianByCategory(
            lastYearUpload, lastYearEnd, lastYearEnd, userId, managerUserIds, deptIds);
        Map<String, BigDecimal> lastYearCompleted = completedXinqianByCategory(
            lastYearUpload, lastYearStart, lastYearEnd, userId, managerUserIds, deptIds);
        Map<String, Object> diff = CrmForecastDiffUtils.build(
            monthForecast, monthForecastDone, lastYearMonthCompleted, yearToDateForecast, lastYearCompleted);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("forecastMonth", forecastMonth);
        result.put("year", year);
        result.put("lastYear", lastYear);
        result.put("monthLabel", year + "." + forecastYm.getMonthValue());
        result.put("lastYearMonthLabel", lastYear + "." + forecastYm.getMonthValue());
        result.put("monthForecastLabel", year + "年" + forecastYm.getMonthValue() + "月预测");
        result.put("lastYearMonthCompletedLabel", lastYear + "年" + forecastYm.getMonthValue() + "月已完成");
        result.put("monthDiffLabel", "差值（" + year + "年" + forecastYm.getMonthValue() + "月预测-"
            + lastYear + "年" + forecastYm.getMonthValue() + "月完成）");
        result.put("forecastRangeLabel", year + "年1-" + forecastYm.getMonthValue() + "月预测（1-"
            + Math.max(0, forecastYm.getMonthValue() - 1) + "月已完成+" + forecastYm.getMonthValue() + "月预测）");
        result.put("lastYearRangeLabel", lastYear + "年1-" + forecastYm.getMonthValue() + "月完成");
        result.putAll(diff);
        return result;
    }

    @Override
    public List<Map<String, Object>> getDiffDetails(Long userId, String forecastMonth,
                                                    String category, String metricKey,
                                                    List<Long> managerUserIds, List<Long> deptIds)
    {
        validateForecastMonth(forecastMonth);
        if (!Arrays.asList("monthForecast", "monthForecastDone", "monthForecastPending", "lastYearMonthCompleted", "monthDiff", "yearToDateForecast",
            "lastYearCompleted", "diff").contains(metricKey))
        {
            throw new RuntimeException("同期差异下钻指标不正确");
        }
        String selectedCategory = category == null ? "" : category.trim();
        if (!selectedCategory.isEmpty() && !CrmForecastDiffUtils.emptyCategories().containsKey(selectedCategory))
        {
            throw new RuntimeException("同期差异下钻类别不正确");
        }

        List<Map<String, Object>> details = new ArrayList<>();
        boolean includeCurrentForecast = Arrays.asList("monthForecast", "monthForecastDone", "monthForecastPending", "monthDiff", "yearToDateForecast", "diff")
            .contains(metricKey);
        boolean includeCurrentCompleted = "yearToDateForecast".equals(metricKey) || "diff".equals(metricKey);
        if (includeCurrentCompleted)
        {
            YearMonth currentMonth = YearMonth.parse(forecastMonth);
            details.addAll(completedXinqianDetails(completedService.getLatestCurrentUpload(),
                YearMonth.of(currentMonth.getYear(), 1), currentMonth.minusMonths(1), selectedCategory,
                false, "本年截止上月已完成", userId, managerUserIds, deptIds));
        }
        if (includeCurrentForecast)
        {
            List<CrmForecastData> forecastRows = selectForecastRows(
                userId, forecastMonth, SHEET_XINQIAN, managerUserIds, deptIds);
            CompletionMatchResult matches = matchCompletedRows(forecastRows.stream()
                .filter(row -> STATUS_DONE.equals(row.getCompleteStatus())).toList(),
                completedProgressRows(userId, forecastMonth, managerUserIds, deptIds));
            for (CrmForecastData row : forecastRows)
            {
                if ("monthForecastDone".equals(metricKey) && !STATUS_DONE.equals(row.getCompleteStatus())
                    || "monthForecastPending".equals(metricKey) && STATUS_DONE.equals(row.getCompleteStatus())) continue;
                String rowCategory = forecastDiffCategory(row);
                if (!CrmForecastDiffUtils.emptyCategories().containsKey(rowCategory)
                    || (!selectedCategory.isEmpty() && !selectedCategory.equals(rowCategory)))
                {
                    continue;
                }
                BigDecimal amount = maintenanceAmount(parse(row.getDataJson()));
                Map<String, Object> detail = forecastDetail(row, SHEET_XINQIAN, SHEET_XINQIAN,
                    matches.matchedRows(SHEET_XINQIAN, row.getId()));
                detail.put("source", "本月预测");
                detail.put("category", rowCategory);
                detail.put("predictedAmount", amount);
                detail.put("amount", amount);
                details.add(detail);
            }
        }
        if ("lastYearMonthCompleted".equals(metricKey) || "monthDiff".equals(metricKey))
        {
            YearMonth targetMonth = YearMonth.parse(forecastMonth).minusYears(1);
            details.addAll(completedXinqianDetails(findHistoryUpload(targetMonth.getYear()),
                targetMonth, targetMonth, selectedCategory, "monthDiff".equals(metricKey), "去年同月已完成",
                userId, managerUserIds, deptIds));
        }
        if ("lastYearCompleted".equals(metricKey) || "diff".equals(metricKey))
        {
            YearMonth targetMonth = YearMonth.parse(forecastMonth).minusYears(1);
            details.addAll(completedXinqianDetails(findHistoryUpload(targetMonth.getYear()),
                YearMonth.of(targetMonth.getYear(), 1), targetMonth, selectedCategory,
                "diff".equals(metricKey), "去年同期完成", userId, managerUserIds, deptIds));
        }
        return details;
    }

    private Map<String, BigDecimal> completedXinqianByCategory(CrmCompletedUpload upload,
                                                               YearMonth startMonth, YearMonth endMonth,
                                                               Long userId, List<Long> managerUserIds,
                                                               List<Long> deptIds)
    {
        Map<String, BigDecimal> result = CrmForecastDiffUtils.emptyCategories();
        if (upload == null || endMonth.isBefore(startMonth)) return result;
        Set<String> visibleNames = visibleResponsibleNames(userId, managerUserIds, deptIds);
        for (String sheet : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"})
        {
            for (CrmCompletedData data : completedService.getSheetData(upload.getId(), sheet))
            {
                Map<String, Object> json = parse(data.getDataJson());
                if (!isVisibleResponsible(data, json, sheet, visibleNames)) continue;
                LocalDate signDate = dateOf(completedSignDate(sheet, json));
                BigDecimal amount = "xinqian_standard".equals(sheet)
                        ? num(json.get("维护金额")) : num(json.get("售卖金额"));
                CrmForecastDiffUtils.addCompletedRange(result, sheet, signDate, startMonth, endMonth, amount);
            }
        }
        return result;
    }

    private List<Map<String, Object>> completedXinqianDetails(CrmCompletedUpload upload,
                                                              YearMonth startMonth, YearMonth endMonth,
                                                              String selectedCategory, boolean negateAmount,
                                                              String source, Long userId,
                                                              List<Long> managerUserIds, List<Long> deptIds)
    {
        if (upload == null || endMonth.isBefore(startMonth)) return Collections.emptyList();
        Set<String> visibleNames = visibleResponsibleNames(userId, managerUserIds, deptIds);
        List<Map<String, Object>> details = new ArrayList<>();
        for (String sheet : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"})
        {
            String category = diffCategory(sheet);
            if (category.isEmpty() || (!selectedCategory.isEmpty() && !selectedCategory.equals(category))) continue;
            for (CrmCompletedData data : completedService.getSheetData(upload.getId(), sheet))
            {
                Map<String, Object> json = parse(data.getDataJson());
                if (!isVisibleResponsible(data, json, sheet, visibleNames)) continue;
                LocalDate signDate = dateOf(completedSignDate(sheet, json));
                if (signDate == null || YearMonth.from(signDate).isBefore(startMonth)
                    || YearMonth.from(signDate).isAfter(endMonth)) continue;
                BigDecimal actualAmount = "xinqian_standard".equals(sheet)
                    ? num(json.get("维护金额")) : num(json.get("售卖金额"));
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("id", "history-" + sheet + "-" + data.getId());
                detail.put("source", source);
                detail.put("completeStatus", "已完成");
                detail.put("customerName", CrmCompletedTemplateConfig.customerName(json));
                detail.put("category", category);
                detail.put("productOrPaymentType", CrmCompletedTemplateConfig.product(json));
                detail.put("contractNo", first(json, "合同编号"));
                detail.put("paymentRound", "");
                detail.put("responsible", completedResponsible(data, json, sheet));
                detail.put("predictedAmount", null);
                detail.put("actualAmount", actualAmount);
                detail.put("amount", negateAmount ? actualAmount.negate() : actualAmount);
                details.add(detail);
            }
        }
        return details;
    }

    private String diffCategory(String sheet)
    {
        switch (sheet)
        {
            case "xinqian_standard": return "维护合同";
            case "xinqian_product": return "制度包";
            case "xinqian_work_order": return "工单合同";
            case "xinqian_commerce": return "商务合同";
            default: return "";
        }
    }

    private CrmCompletedUpload findHistoryUpload(int year)
    {
        String status = "历史导入-" + year;
        for (CrmCompletedUpload u : completedService.getUploadList(null, null))
        {
            if (status.equals(u.getStatus())) return u;
        }
        return null;
    }

    private void mergeAmounts(Map<String, BigDecimal> target, Map<String, BigDecimal> source)
    {
        if (target == null || source == null) return;
        source.forEach((key, value) -> target.merge(key,
            value == null ? BigDecimal.ZERO : value, BigDecimal::add));
    }

    private Map<String, BigDecimal> forecastXinqianByCategory(List<CrmForecastData> rows, boolean completedOnly)
    {
        Map<String, BigDecimal> map = CrmForecastDiffUtils.emptyCategories();
        for (CrmForecastData row : rows)
        {
            if (completedOnly && !STATUS_DONE.equals(row.getCompleteStatus())) continue;
            String category = forecastDiffCategory(row);
            if (!map.containsKey(category)) continue;
            Map<String, Object> json = parse(row.getDataJson());
            map.merge(category, maintenanceAmount(json), BigDecimal::add);
        }
        return map;
    }

    private String forecastDiffCategory(CrmForecastData row)
    {
        String category = CrmForecastOverviewUtils.normalizeCategory(SHEET_XINQIAN, row.getCategory());
        return "制度包".equals(category) ? category : category + "合同";
    }

    // ============================ 汇总 / 删除 ============================

    @Override
    public Map<String, Object> consolidate(String forecastMonth, Long userId, String userName, Long deptId,
                                           List<Long> deptIds)
    {
        validateForecastMonth(forecastMonth);
        validateCurrentMonth(forecastMonth, "只能汇总当月预测数据，历史月份仅支持查看");
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        if (CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level) || CrmRoleLevelUtils.LEVEL_STAFF.equals(level))
        {
            throw new RuntimeException("仅部门经理及以上可汇总预测数据");
        }
        CrmForecastUpload upload = uploadMapper.selectLatestByMonth(forecastMonth);
        if (upload == null)
        {
            throw new RuntimeException("暂无预测数据，请先导入");
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        int total = 0;
        for (String sheetType : SHEET_HEADERS.keySet())
        {
            int count = selectForecastRows(userId, forecastMonth, sheetType, null, deptIds).size();
            counts.put(sheetType, count);
            total += count;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", upload.getId());
        result.put("forecastMonth", forecastMonth);
        result.put("sourceUserCount", 0);
        result.put("missing", Collections.emptyList());
        result.put("counts", counts);
        result.put("total", total);
        result.put("mode", "shared_snapshot");
        return result;
    }

    @Override
    public int deleteByIds(Long userId, Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete())
        {
            throw new RuntimeException("仅管理员可删除预测数据");
        }
        if (ids == null || ids.length == 0)
        {
            return 0;
        }
        for (Long id : ids)
        {
            CrmForecastData row = dataMapper.selectById(id);
            if (row == null)
            {
                continue;
            }
            validateEditableMonth(row.getForecastMonth(), "该月份预测数据已过修改期限，不可删除");
            if (!canAccessForecastRow(userId, row)) throw new com.ruoyi.common.exception.ServiceException("无权删除其他部门或不可维护的预测数据", 403);
        }
        return dataMapper.deleteByIds(ids);
    }

    private String completedSignDate(String sheet, Map<String, Object> json)
    {
        if ("xinqian_product".equals(sheet) || "xinqian_commerce".equals(sheet))
        {
            return first(json, "合同签署时间", "签署时间");
        }
        return first(json, "签署时间");
    }

    // ============================ 公共小工具 ============================

    private void validateForecastMonth(String forecastMonth)
    {
        if (forecastMonth == null || !forecastMonth.matches("\\d{4}-\\d{2}"))
        {
            throw new RuntimeException("预测月份格式不正确（应为 yyyy-MM）");
        }
    }

    private void validateCurrentMonth(String forecastMonth, String message)
    {
        String currentMonth = YearMonth.now(CRM_ZONE).toString();
        if (!currentMonth.equals(forecastMonth))
        {
            throw new RuntimeException(message);
        }
    }

    private void validateEditableMonth(String forecastMonth, String message)
    {
        if (!isForecastMonthEditable(forecastMonth, LocalDate.now(CRM_ZONE)))
        {
            throw new RuntimeException(message);
        }
    }

    static boolean isForecastMonthEditable(String forecastMonth, LocalDate today)
    {
        YearMonth currentMonth = YearMonth.from(today);
        YearMonth targetMonth = YearMonth.parse(forecastMonth);
        return targetMonth.equals(currentMonth)
            || (today.getDayOfMonth() <= 5 && targetMonth.equals(currentMonth.minusMonths(1)));
    }

    private void validateEditableRowOwnerAndMonth(Long userId, Long id, String historyMessage)
    {
        CrmForecastData row = dataMapper.selectById(id);
        if (row == null)
        {
            throw new RuntimeException("预测数据不存在");
        }
        validateEditableMonth(row.getForecastMonth(), historyMessage);
        if (!canAccessForecastRow(userId, row))
        {
            throw new RuntimeException("无权修改该预测数据");
        }
    }

    private CrmForecastUpload saveSharedUploadRecord(Long userId, String userName, Long deptId, String batchNo,
                                                     String fileName, String forecastMonth)
    {
        CrmForecastUpload upload = uploadMapper.selectLatestByMonth(forecastMonth);
        if (upload == null)
        {
            upload = new CrmForecastUpload();
            upload.setUploaderId(userId);
            upload.setUploaderName(userName);
            upload.setDeptId(deptId);
            upload.setBatchNo(batchNo);
            upload.setFileName(fileName);
            upload.setForecastMonth(forecastMonth);
            upload.setStatus(STATUS_SHARED);
            uploadMapper.insertCrmForecastUpload(upload);
            return upload;
        }
        upload.setUploaderId(userId);
        upload.setUploaderName(userName);
        upload.setDeptId(deptId);
        upload.setBatchNo(batchNo);
        upload.setFileName(fileName);
        upload.setStatus(STATUS_SHARED);
        uploadMapper.updateCrmForecastUpload(upload);
        return upload;
    }

    private int[] saveImportedRows(List<CrmForecastData> rows, boolean fullReload,
                                   Set<Long> writableUserIds)
    {
        if (rows == null || rows.isEmpty()) return new int[]{0, 0};
        if (fullReload)
        {
            batchInsert(rows);
            return new int[]{rows.size(), 0};
        }

        List<CrmForecastData> inserts = new ArrayList<>();
        int updated = 0;
        for (CrmForecastData row : rows)
        {
            CrmForecastData existing = dataMapper.selectByBusinessKey(
                row.getForecastMonth(), row.getSheetType(), row.getBusinessKey());
            if (existing == null)
            {
                inserts.add(row);
                continue;
            }
            if (writableUserIds != null && !writableUserIds.contains(existing.getResponsibleUserId()))
            {
                throw new RuntimeException("无权限修改工作表【" + sheetLabel(row.getSheetType())
                        + "】中主键为【" + displayBusinessKey(row.getBusinessKey()) + "】的数据");
            }
            row.setId(existing.getId());
            dataMapper.updateByBusinessKey(row);
            dataMapper.deleteDuplicatesByBusinessKey(row.getForecastMonth(), row.getSheetType(),
                row.getBusinessKey(), row.getId(), writableUserIds == null ? null : new ArrayList<>(writableUserIds));
            updated++;
        }
        batchInsert(inserts);
        return new int[]{inserts.size(), updated};
    }

    private void batchInsert(List<CrmForecastData> rows)
    {
        if (rows == null || rows.isEmpty()) return;
        List<CrmForecastData> batch = new ArrayList<>();
        for (CrmForecastData row : rows)
        {
            batch.add(row);
            if (batch.size() >= 500)
            {
                dataMapper.batchInsert(batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty())
        {
            dataMapper.batchInsert(batch);
        }
    }

    private List<CrmForecastData> selectForecastRows(Long userId, String forecastMonth, String sheetType,
                                                     List<Long> managerUserIds, List<Long> deptIds)
    {
        List<Long> visibleUserIds = readableForecastUserIds(userId, managerUserIds, deptIds);
        if (visibleUserIds != null && visibleUserIds.isEmpty()) return Collections.emptyList();
        List<CrmForecastData> rows = sheetType == null
            ? dataMapper.selectByMonth(visibleUserIds, forecastMonth, null, null)
            : dataMapper.selectByMonthAndSheet(visibleUserIds, forecastMonth, sheetType, null, null);
        for (CrmForecastData row : rows)
        {
            Map<String, Object> json = parse(row.getDataJson());
            json.remove("完成情况");
            json.remove("完成情况(系统)");
            json.remove("关注标识");
            if (SHEET_XINQIAN.equals(row.getSheetType())) calculateXinqian(json, row);
            try { row.setDataJson(JSON.writeValueAsString(json)); }
            catch (Exception error) { throw new RuntimeException("读取预测数据失败，数据ID：" + row.getId(), error); }
        }
        return rows;
    }

    private boolean canAccessForecastRow(Long userId, CrmForecastData row)
    {
        if (row == null) return false;
        Set<Long> writable = writableForecastUserIds();
        return writable == null || writable.contains(row.getResponsibleUserId());
    }

    private List<Long> safeIds(List<Long> ids)
    {
        if (ids == null || ids.isEmpty()) return null;
        List<Long> result = new ArrayList<>();
        for (Long id : ids)
        {
            if (id != null) result.add(id);
        }
        return result.isEmpty() ? null : result;
    }

    private List<Long> readableForecastUserIds(Long userId, List<Long> requestedManagerUserIds, List<Long> requestedDeptIds)
    {
        Set<Long> visible = baseReadableForecastUserIds(userId);
        Set<Long> requested = requestedForecastUserIds(requestedManagerUserIds, requestedDeptIds);
        if (visible == null)
        {
            return requested == null ? null : new ArrayList<>(requested);
        }
        if (requested != null)
        {
            visible.retainAll(requested);
        }
        return new ArrayList<>(visible);
    }

    private Set<Long> baseReadableForecastUserIds(Long userId)
    {
        var user = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (user != null && !user.isAdmin() && CrmRoleLevelUtils.LEVEL_STAFF.equals(CrmRoleLevelUtils.getRoleLevel(user)))
        {
            Set<Long> ids = com.ruoyi.system.utils.CrmDataScopeUtils.getBusinessUnitUserIds(user);
            ids.retainAll(Collections.singleton(user.getUserId()));
            return ids;
        }
        return com.ruoyi.system.utils.CrmDataScopeUtils.getReadableUserIds(user);
    }

    private Set<Long> requestedForecastUserIds(List<Long> requestedManagerUserIds, List<Long> requestedDeptIds)
    {
        Set<Long> requested = null;
        List<Long> managerIds = safeIds(requestedManagerUserIds);
        if (managerIds != null)
        {
            requested = new LinkedHashSet<>(managerIds);
        }
        List<Long> deptIds = safeIds(requestedDeptIds);
        if (deptIds != null)
        {
            Set<Long> deptUsers = new LinkedHashSet<>();
            for (Long deptId : deptIds)
            {
                List<Long> users = CrmNamedDataExemption.reportingDeptUserIds(deptId);
                if (users != null) deptUsers.addAll(users);
            }
            if (requested == null)
            {
                requested = deptUsers;
            }
            else
            {
                requested.retainAll(deptUsers);
            }
        }
        return requested;
    }

    private Set<Long> writableForecastUserIds()
    {
        if (CrmRoleLevelUtils.isDataEntry(CrmRoleLevelUtils.getCurrentResolvedUser()))
            return com.ruoyi.system.utils.CrmDataScopeUtils.getBusinessUnitUserIds(CrmRoleLevelUtils.getCurrentResolvedUser());
        if (com.ruoyi.system.utils.CrmDataScopeUtils.hasGlobalDataAccess(CrmRoleLevelUtils.getCurrentResolvedUser()))
        {
            return null;
        }
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null)
        {
            return Collections.emptySet();
        }
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(CrmRoleLevelUtils.getRoleLevel(currentUser)))
            return Collections.singleton(currentUser.getUserId());
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        if (CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level))
        {
            List<Long> users = safeIds(userMapper.selectUserIdsByDeptIdAndChildren(currentUser.getDeptId()));
            Set<Long> writable = new LinkedHashSet<>(users == null ? Collections.emptyList() : users);
            writable.add(currentUser.getUserId());
            writable = CrmNamedDataExemption.extendCurrentUserIds(
                    CrmNamedDataExemption.MODULE_FORECAST, writable);
            writable.retainAll(com.ruoyi.system.utils.CrmDataScopeUtils.getBusinessUnitUserIds(currentUser));
            return writable;
        }
        if (CrmNamedDataExemption.usesNamedScope(currentUser))
            return CrmNamedDataExemption.writableUserIds(currentUser);
        Long buDeptId = businessUnitDeptId(currentUser.getDeptId());
        if (buDeptId == null)
        {
            return CrmNamedDataExemption.extendCurrentUserIds(
                    CrmNamedDataExemption.MODULE_FORECAST,
                    Collections.singleton(currentUser.getUserId()));
        }
        List<Long> users = safeIds(userMapper.selectUserIdsByDeptIdAndChildren(buDeptId));
        return CrmNamedDataExemption.extendCurrentUserIds(
                CrmNamedDataExemption.MODULE_FORECAST,
                users == null ? Collections.emptyList() : users);
    }

    private Set<String> activeCustomerNames()
    {
        List<String> names = customerMapper.selectAllCustomerNames();
        Set<String> result = new LinkedHashSet<>();
        if (names != null)
        {
            for (String name : names)
            {
                String normalized = str(name);
                if (!normalized.isEmpty()) result.add(normalized);
            }
        }
        return result;
    }

    private List<Long> normalizeConsolidateDeptIds(Long currentDeptId, List<Long> requestedDeptIds, String level)
    {
        List<Long> requested = safeIds(requestedDeptIds);
        if (CrmRoleLevelUtils.isAdmin())
        {
            return requested != null ? requested : Collections.singletonList(CUSTOMER_SERVICE_2_DEPT_ID);
        }
        Long buDeptId = businessUnitDeptId(currentDeptId);
        if (buDeptId == null)
        {
            return Collections.emptyList();
        }
        if (requested == null)
        {
            return Collections.singletonList(buDeptId);
        }
        List<Long> allowed = new ArrayList<>();
        for (Long deptId : requested)
        {
            if (isDeptInTree(deptId, buDeptId))
            {
                allowed.add(deptId);
            }
        }
        return allowed;
    }

    private Long businessUnitDeptId(Long deptId)
    {
        if (deptId == null) return null;
        SysDept dept = deptMapper.selectDeptById(deptId);
        if (dept == null || dept.getAncestors() == null) return deptId;
        String[] parts = dept.getAncestors().split(",");
        for (int i = 0; i < parts.length; i++)
        {
            if ("100".equals(parts[i].trim()))
            {
                return (i + 1 < parts.length) ? Long.parseLong(parts[i + 1].trim()) : deptId;
            }
        }
        return deptId;
    }

    private boolean isDeptInTree(Long deptId, Long parentDeptId)
    {
        if (deptId == null || parentDeptId == null) return false;
        if (deptId.equals(parentDeptId)) return true;
        SysDept dept = deptMapper.selectDeptById(deptId);
        return dept != null && dept.getAncestors() != null
            && Arrays.asList(dept.getAncestors().split(",")).contains(String.valueOf(parentDeptId));
    }

    private Map<String, Object> parse(String json)
    {
        if (json == null || json.isEmpty()) return new LinkedHashMap<>();
        try { return JSON.readValue(json, ROW_TYPE); }
        catch (Exception e) { return new LinkedHashMap<>(); }
    }

    private String first(Map<String, Object> row, String... keys)
    {
        for (String k : keys)
        {
            String v = str(row.get(k));
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    private String key(String... parts)
    {
        StringJoiner joiner = new StringJoiner("||");
        for (String part : parts) joiner.add(str(part).trim());
        return joiner.toString();
    }

    private String amountKey(Object value)
    {
        String raw = str(value).replace(",", "").replace("，", "");
        return raw.isEmpty() ? "" : new BigDecimal(raw).stripTrailingZeros().toPlainString();
    }

    private String displayBusinessKey(String businessKey)
    {
        return businessKey == null ? "" : businessKey.replace("||", " / ");
    }

    private RuntimeException rowError(String sheetType, int excelRowNum, String field, String message)
    {
        return new RuntimeException((excelRowNum == 0 ? "预测数据保存失败：" : "预测数据导入失败：") + "工作表【" + sheetLabel(sheetType)
            + "】" + (excelRowNum == 0 ? "" : "第 " + excelRowNum + " 行，") + "字段【" + field + "】" + message);
    }

    private String sheetLabel(String sheetType)
    {
        return SHEET_LABELS.getOrDefault(sheetType, sheetType);
    }

    private String str(Object v)
    {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private String emptyTo(String v, String fallback)
    {
        return v == null || v.trim().isEmpty() ? fallback : v.trim();
    }

    private BigDecimal num(Object v)
    {
        if (v == null) return BigDecimal.ZERO;
        if (v instanceof BigDecimal) return (BigDecimal) v;
        if (v instanceof Number) return BigDecimal.valueOf(((Number) v).doubleValue());
        try { return new BigDecimal(String.valueOf(v).replace(",", "").replace("，", "").trim()); }
        catch (Exception e) { return BigDecimal.ZERO; }
    }

    /** 新导入只接受新表头；读取历史已入库 JSON 时兼容旧键，避免存量预测数据归零。 */
    private BigDecimal maintenanceAmount(Map<String, Object> row)
    {
        Object value = row == null ? null : row.get("预测维护金额");
        if (value == null || String.valueOf(value).trim().isEmpty())
        {
            value = row == null ? null : row.get("预计维护金额");
        }
        return num(value);
    }

    private BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private BigDecimal[] zero4()
    {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private BigDecimal[] zero5()
    {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private static final class CompletionMatchResult
    {
        private final Map<String, List<CompletedProgressRow>> matchedByForecast;
        private final List<CompletedProgressRow> outsideRows;

        private CompletionMatchResult(Map<String, List<CompletedProgressRow>> matchedByForecast,
                                      List<CompletedProgressRow> outsideRows)
        {
            this.matchedByForecast = matchedByForecast;
            this.outsideRows = outsideRows;
        }

        private List<CompletedProgressRow> matchedRows(String groupKey, Long forecastId)
        {
            return matchedByForecast.getOrDefault(
                groupKey + "\u0001" + forecastId, Collections.emptyList());
        }
    }

    private static final class CompletedProgressRow
    {
        private final Long id;
        private final String groupKey;
        private final String categoryKey;
        private final String customerName;
        private final String productOrPaymentType;
        private final String contractNo;
        private final String paymentRound;
        private final String responsible;
        private final BigDecimal actualAmount;
        private final List<String> matchKeys;

        private CompletedProgressRow(Long id, String groupKey, String categoryKey, String customerName,
                                     String productOrPaymentType, String contractNo, String paymentRound,
                                     String responsible, BigDecimal actualAmount, List<String> matchKeys)
        {
            this.id = id;
            this.groupKey = groupKey;
            this.categoryKey = categoryKey;
            this.customerName = customerName;
            this.productOrPaymentType = productOrPaymentType;
            this.contractNo = contractNo;
            this.paymentRound = paymentRound;
            this.responsible = responsible;
            this.actualAmount = actualAmount == null ? BigDecimal.ZERO : actualAmount;
            this.matchKeys = matchKeys == null ? Collections.emptyList() : matchKeys;
        }

        private Map<String, Object> toMap()
        {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("id", "completed-" + id);
            detail.put("source", "预测外已完成");
            detail.put("completeStatus", "已完成");
            detail.put("customerName", customerName);
            String category = categoryKey;
            if (GROUP_XINQIAN_INVOICE.equals(groupKey)) category = "新签-" + categoryKey;
            else if (SHEET_KAIPIAO.equals(groupKey)) category = "存量-" + categoryKey;
            detail.put("category", category);
            detail.put("productOrPaymentType", productOrPaymentType);
            detail.put("contractNo", contractNo);
            detail.put("paymentRound", paymentRound);
            detail.put("responsible", responsible);
            detail.put("predictedAmount", null);
            detail.put("actualAmount", actualAmount);
            detail.put("amount", actualAmount);
            return detail;
        }
    }

    private Integer yearOf(String dateStr)
    {
        LocalDate date = dateOf(dateStr);
        return date == null ? null : date.getYear();
    }

    private static LocalDate dateOf(String dateStr)
    {
        Date date = CrmExcelDates.parse(dateStr, "业务日期");
        return date == null ? null : LocalDate.parse(CrmExcelDates.format(date));
    }

    private String getCellStringValue(Cell cell)
    {
        if (cell == null) return "";
        switch (cell.getCellType())
        {
            case STRING: return cell.getStringCellValue().trim();
            case NUMERIC: return numericToString(cell);
            case BOOLEAN: return String.valueOf(cell.getBooleanCellValue());
            case FORMULA:
                try
                {
                    CellType cached = cell.getCachedFormulaResultType();
                    if (cached == CellType.NUMERIC) return numericToString(cell);
                    if (cached == CellType.STRING) return cell.getStringCellValue().trim();
                    if (cached == CellType.BOOLEAN) return String.valueOf(cell.getBooleanCellValue());
                }
                catch (Exception ignored) {}
                return "";
            default: return "";
        }
    }

    private String getCellOriginalStringValue(Cell cell)
    {
        if (cell == null) return "";
        if (cell.getCellType() == CellType.STRING) return cell.getStringCellValue();
        if (cell.getCellType() == CellType.FORMULA
            && cell.getCachedFormulaResultType() == CellType.STRING)
        {
            return cell.getStringCellValue();
        }
        return getCellStringValue(cell);
    }

    private String numericToString(Cell cell)
    {
        if (cell.getCellStyle().getDataFormatString().matches("0{2,}.*"))
            return com.ruoyi.common.utils.poi.ExcelUtil.cellText(cell);
        if (DateUtil.isCellDateFormatted(cell))
        {
            return new java.text.SimpleDateFormat("yyyy/MM/dd").format(cell.getDateCellValue());
        }
        double d = cell.getNumericCellValue();
        if (d == Math.floor(d) && !Double.isInfinite(d)) return String.valueOf((long) d);
        return String.valueOf(d);
    }
}
