package com.ruoyi.system.service.impl;

import java.io.InputStream;
import java.math.BigDecimal;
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
import org.springframework.web.multipart.MultipartFile;

import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmForecastData;
import com.ruoyi.system.domain.CrmForecastUpload;
import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.system.mapper.CrmForecastDataMapper;
import com.ruoyi.system.mapper.CrmForecastUploadMapper;
import com.ruoyi.system.mapper.SysDeptMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmForecastService;
import com.ruoyi.system.utils.CrmForecastDiffUtils;
import com.ruoyi.system.utils.CrmForecastOverviewUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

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

    private static final String STATUS_UPLOADED = "已上传";
    private static final String STATUS_CONSOLIDATED = "已汇总";
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Long CUSTOMER_SERVICE_2_DEPT_ID = 201L;

    private static final Map<String, String> SHEET_LABELS = new LinkedHashMap<>();
    static {
        SHEET_LABELS.put(SHEET_XINQIAN, "新签");
        SHEET_LABELS.put(SHEET_KAIPIAO, "存量开票");
        SHEET_LABELS.put(SHEET_HUIKUAN, "存量回款");
    }

    /** 各 sheet 的列定义（与导入模板一致；含年份标签列） */
    private static final Map<String, String[]> SHEET_HEADERS = new LinkedHashMap<>();
    static {
        SHEET_HEADERS.put(SHEET_XINQIAN, new String[]{"关注标识","客户经理","客户名称","产品模块","合同类型","预计签署时间","预计开票金额","预计维护金额","维护开始时间","维护结束时间","目前进度","年度日期","全年可确认收入","年度维护占比"});
        SHEET_HEADERS.put(SHEET_KAIPIAO, new String[]{"完成情况","收入","维护开始时间","维护结束时间","年底时间","款项类型","预计开票时间","应开票时间","客户名称","合同编号","合同名称","合同金额","回款笔次","支付条件","应付金额","客户经理"});
        SHEET_HEADERS.put(SHEET_HUIKUAN, new String[]{"完成情况","款项类型","预计回款时间","应回款时间","客户名称","合同编号","合同名称","合同金额","回款笔次","支付条件","应付金额","客户经理"});
    }

    /** 各 sheet 必需列（用于表头校验，容忍年份标签列差异） */
    private static final Map<String, String[]> REQUIRED_HEADERS = new LinkedHashMap<>();
    static {
        REQUIRED_HEADERS.put(SHEET_XINQIAN, new String[]{"客户名称","产品模块","合同类型","预计开票金额","预计维护金额","全年可确认收入"});
        REQUIRED_HEADERS.put(SHEET_KAIPIAO, new String[]{"完成情况","客户名称","合同编号","回款笔次","款项类型","应付金额"});
        REQUIRED_HEADERS.put(SHEET_HUIKUAN, new String[]{"完成情况","客户名称","合同编号","回款笔次","款项类型","应付金额"});
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> ROW_TYPE = new TypeReference<Map<String, Object>>() {};

    // ============================ 导入 ============================

    @Override
    public Map<String, Object> importData(MultipartFile file, String forecastMonth,
                                          Long userId, String userName, Long deptId)
    {
        validateForecastMonth(forecastMonth);
        validateCurrentMonth(forecastMonth, "只能导入当月预测数据，历史月份仅支持查看");
        if (!CrmRoleLevelUtils.isLeader())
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

            Set<Long> writableUserIds = writableForecastUserIds();
            Map<String, List<CrmForecastData>> parsed = new LinkedHashMap<>();
            for (Map.Entry<String, Sheet> entry : matched.entrySet())
            {
                String sheetType = entry.getKey();
                List<CrmForecastData> rows = parseSheet(entry.getValue(), sheetType, batchNo, forecastMonth, writableUserIds);
                parsed.put(sheetType, rows);
            }

            boolean fullReload = CrmRoleLevelUtils.isAdmin();
            if (fullReload)
            {
                dataMapper.deleteByMonth(forecastMonth);
                uploadMapper.deleteByMonth(forecastMonth);
            }

            CrmForecastUpload upload = saveUploadRecord(userId, userName, deptId, batchNo,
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
                int[] counts = saveImportedRows(rows, fullReload);
                inserted += counts[0];
                updated += counts[1];
                result.put(sheetType, rows.size());
            }
            result.put("id", upload.getId());
            result.put("fileName", upload.getFileName());
            result.put("forecastMonth", forecastMonth);
            result.put("inserted", inserted);
            result.put("updated", updated);
            result.put("mode", fullReload ? "fullReload" : "upsert");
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
                                             Set<Long> writableUserIds)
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
        int dataRowCount = 0;
        for (int r = 1; r <= sheet.getLastRowNum(); r++)
        {
            Row row = sheet.getRow(r);
            if (row == null) continue;

            boolean allEmpty = true;
            Map<String, Object> rowData = new LinkedHashMap<>();
            for (int c = 0; c < headers.size(); c++)
            {
                String value = getCellStringValue(row.getCell(c));
                if (value != null && !value.isEmpty()) allEmpty = false;
                rowData.put(headers.get(c), value);
            }
            if (allEmpty) continue;
            normalizeManagerHeader(sheetType, rowData);

            CrmForecastData data = new CrmForecastData();
            data.setBatchNo(batchNo);
            data.setForecastMonth(forecastMonth);
            data.setSheetType(sheetType);
            data.setDataJson(JSON.writeValueAsString(rowData));
            data.setCompleteStatus(normalizeStatus(pickStatus(rowData)));
            fillDenormalized(sheetType, rowData, data, r + 1, writableUserIds);
            rowsByKey.put(sheetType + "||" + data.getResponsibleUserId() + "||" + data.getBusinessKey(), data);
        }
        List<CrmForecastData> rows = new ArrayList<>(rowsByKey.values());
        for (CrmForecastData row : rows)
        {
            row.setRowIndex(++dataRowCount);
        }
        return rows;
    }

    /** 状态列：优先"完成情况"，其次"关注标识" */
    private String pickStatus(Map<String, Object> row)
    {
        String s = str(row.get("完成情况"));
        if (!s.isEmpty()) return s;
        return str(row.get("关注标识"));
    }

    private String normalizeStatus(String raw)
    {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return STATUS_PREDICT;
        if (s.contains("已完成")) return STATUS_DONE;
        if (s.contains("不可")) return STATUS_CANNOT;
        return STATUS_PREDICT;
    }

    private void fillDenormalized(String sheetType, Map<String, Object> row, CrmForecastData data, int excelRowNum,
                                  Set<Long> writableUserIds)
    {
        String responsible = str(row.get("客户经理"));
        if (responsible.isEmpty())
        {
            throw rowError(sheetType, excelRowNum, "客户经理", "不能为空，请检查该单元格");
        }
        SysUser manager = userMapper.selectUserByNickName(responsible);
        if (manager == null)
        {
            throw rowError(sheetType, excelRowNum, "客户经理", "的用户不存在或已停用：" + responsible);
        }
        if (writableUserIds != null && !writableUserIds.contains(manager.getUserId()))
        {
            throw rowError(sheetType, excelRowNum, "客户经理", "超出当前用户可导入范围：" + responsible);
        }

        data.setCustomerName(str(row.get("客户名称")));
        data.setResponsible(manager.getNickName());
        data.setResponsibleUserId(manager.getUserId());
        data.setResponsibleDeptId(manager.getDeptId());
        if (SHEET_XINQIAN.equals(sheetType))
        {
            data.setProductModule(str(row.get("产品模块")));
            if (data.getCustomerName().isEmpty() || data.getProductModule().isEmpty())
            {
                throw rowError(sheetType, excelRowNum, "客户名称/产品模块", "不能为空，请检查对应单元格");
            }
            data.setBusinessKey(key(data.getCustomerName(), data.getProductModule()));
            data.setCategory(str(row.get("合同类型")));
            data.setAmount(num(row.get("预计开票金额")));
            data.setIncome(num(row.get("全年可确认收入")));
            data.setContractNo("");
            data.setPaymentRound("");
        }
        else
        {
            data.setProductModule("");
            data.setContractNo(str(row.get("合同编号")));
            data.setPaymentRound(str(row.get("回款笔次")));
            if (data.getPaymentRound().isEmpty())
            {
                throw rowError(sheetType, excelRowNum, "回款笔次", "不能为空，请检查该单元格");
            }
            data.setBusinessKey(data.getPaymentRound());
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
            cols.add(col);
        }
        return cols;
    }

    @Override
    public int updateStatus(Long userId, Long id, String status)
    {
        validateCurrentRowOwnerAndMonth(userId, id, "历史月份预测数据不可修改");
        String normalized = normalizeStatus(status);
        return dataMapper.updateStatus(id, normalized);
    }

    // ============================ 同步已完成 ============================

    @Override
    public Map<String, Object> syncCompleted(Long userId, String forecastMonth)
    {
        validateForecastMonth(forecastMonth);
        validateCurrentMonth(forecastMonth, "历史月份预测数据不可同步已完成");
        CrmCompletedUpload completed = completedService.getLatestCurrentUpload();
        if (completed == null)
        {
            throw new RuntimeException("暂无最新已完成数据，无法同步");
        }

        // 构建已完成匹配集合
        Set<String> doneXinqian = new HashSet<>();
        for (String sheet : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"})
        {
            for (CrmCompletedData d : completedService.getSheetData(completed.getId(), sheet))
            {
                Map<String, Object> json = parse(d.getDataJson());
                String customer = ("xinqian_product".equals(sheet) || "xinqian_commerce".equals(sheet))
                    ? first(json, "实际客户名称", "客户名称") : first(json, "客户名称");
                String product = first(json, "产品名称");
                if (!customer.isEmpty() && !product.isEmpty()) doneXinqian.add(key(customer, product));
            }
        }
        Set<String> doneKaipiao = roundKeys(completed.getId(), "kaipiao");
        Set<String> doneHuikuan = roundKeys(completed.getId(), "huikuan");

        int matched = 0;
        matched += flipMatched(userId, forecastMonth, SHEET_XINQIAN, doneXinqian, true);
        matched += flipMatched(userId, forecastMonth, SHEET_KAIPIAO, doneKaipiao, false);
        matched += flipMatched(userId, forecastMonth, SHEET_HUIKUAN, doneHuikuan, false);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("matched", matched);
        result.put("completedUploadId", completed.getId());
        result.put("completedFileName", completed.getFileName());
        return result;
    }

    private Set<String> roundKeys(Long uploadId, String sheet)
    {
        Set<String> set = new HashSet<>();
        for (CrmCompletedData d : completedService.getSheetData(uploadId, sheet))
        {
            Map<String, Object> json = parse(d.getDataJson());
            String contractNo = first(json, "合同编号");
            String round = first(json, "回款笔次");
            if (!round.isEmpty()) set.add(key(contractNo, round));
        }
        return set;
    }

    /** 命中且当前为"预测本月完成"的行翻成"已完成"，不动"本月不可完成" */
    private int flipMatched(Long userId, String forecastMonth, String sheetType, Set<String> doneKeys, boolean isXinqian)
    {
        int matched = 0;
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, sheetType, null, null))
        {
            if (!STATUS_PREDICT.equals(row.getCompleteStatus())) continue;
            String k = isXinqian
                ? key(row.getCustomerName(), row.getProductModule())
                : key(row.getContractNo(), row.getPaymentRound());
            if (doneKeys.contains(k))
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
        List<CrmForecastData> rows = selectForecastRows(userId, forecastMonth, null, managerUserIds, deptIds);

        Map<String, BigDecimal[]> byType = new LinkedHashMap<>();
        byType.put(SHEET_XINQIAN, zero4());
        byType.put(SHEET_KAIPIAO, zero4());
        byType.put(SHEET_HUIKUAN, zero4());
        BigDecimal[] xinqianInvoice = zero4();
        BigDecimal[] income = zero4();

        for (CrmForecastData row : rows)
        {
            BigDecimal[] slot = byType.get(row.getSheetType());
            if (slot == null) continue;
            BigDecimal amount = forecastAmount(row);
            addByStatus(slot, row.getCompleteStatus(), amount);
            if (SHEET_XINQIAN.equals(row.getSheetType()))
            {
                addByStatus(xinqianInvoice, row.getCompleteStatus(), nz(row.getAmount()));
            }
            if (row.getIncome() != null) addByStatus(income, row.getCompleteStatus(), row.getIncome());
        }

        List<Map<String, Object>> categories = new ArrayList<>();
        categories.add(metricRow(SHEET_XINQIAN, "新签", byType.get(SHEET_XINQIAN)));
        categories.add(CrmForecastOverviewUtils.invoiceMetric(byType.get(SHEET_KAIPIAO), xinqianInvoice));
        categories.add(metricRow(SHEET_HUIKUAN, "存量回款", byType.get(SHEET_HUIKUAN)));
        categories.add(metricRow("income", "收入", income));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("forecastMonth", forecastMonth);
        result.put("categories", categories);
        return result;
    }

    /** slot: [predicted(全部), done, cannot, pending] */
    private void addByStatus(BigDecimal[] slot, String status, BigDecimal amount)
    {
        slot[0] = slot[0].add(amount);
        if (STATUS_DONE.equals(status)) slot[1] = slot[1].add(amount);
        else if (STATUS_CANNOT.equals(status)) slot[2] = slot[2].add(amount);
        else slot[3] = slot[3].add(amount);
    }

    private Map<String, Object> metricRow(String key, String label, BigDecimal[] slot)
    {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("label", label);
        m.put("predicted", slot[0]);
        m.put("done", slot[1]);
        m.put("cannot", slot[2]);
        m.put("pending", slot[3]);
        m.put("diff", slot[0].subtract(slot[1]));
        return m;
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

    /** 新签汇总：按合同类型 → 预计维护金额 / 预计开票金额 / 全年可确认收入 */
    private Map<String, Object> summarizeXinqian(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds)
    {
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>();
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, SHEET_XINQIAN, managerUserIds, deptIds))
        {
            Map<String, Object> json = parse(row.getDataJson());
            String category = emptyTo(row.getCategory(), "未分类");
            BigDecimal[] v = groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            v[0] = v[0].add(num(json.get("预计维护金额")));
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
        table.put("columns", Arrays.asList("合同类型", "预计维护金额", "预计开票金额", "全年可确认收入"));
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
        if (SHEET_XINQIAN.equals(row.getSheetType())) return num(json.get("预计维护金额"));
        if (SHEET_KAIPIAO.equals(row.getSheetType()) || SHEET_HUIKUAN.equals(row.getSheetType())) return num(json.get("应付金额"));
        return BigDecimal.ZERO;
    }

    // ============================ 差异（本月预测 vs 去年同月完成，聚焦新签） ============================

    @Override
    public Map<String, Object> getDiff(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds)
    {
        YearMonth forecastYm = YearMonth.parse(forecastMonth);
        int year = forecastYm.getYear();
        int lastYear = year - 1;

        Map<String, BigDecimal> monthForecast = forecastXinqianByCategory(userId, forecastMonth, managerUserIds, deptIds);
        Map<String, BigDecimal> lastYearCompleted = historyXinqianByCategory(
                userId, YearMonth.of(lastYear, forecastYm.getMonth()));
        Map<String, Object> diff = CrmForecastDiffUtils.build(monthForecast, lastYearCompleted);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("forecastMonth", forecastMonth);
        result.put("year", year);
        result.put("lastYear", lastYear);
        result.put("monthLabel", year + "." + forecastYm.getMonthValue());
        result.put("lastYearMonthLabel", lastYear + "." + forecastYm.getMonthValue());
        result.putAll(diff);
        return result;
    }

    private Map<String, BigDecimal> historyXinqianByCategory(Long userId, YearMonth targetMonth)
    {
        CrmCompletedUpload upload = findHistoryUpload(userId, targetMonth.getYear());
        Map<String, BigDecimal> result = CrmForecastDiffUtils.emptyCategories();
        if (upload == null) return result;
        for (String sheet : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"})
        {
            for (CrmCompletedData data : completedService.getSheetData(upload.getId(), sheet))
            {
                Map<String, Object> json = parse(data.getDataJson());
                LocalDate signDate = dateOf(completedSignDate(sheet, json));
                BigDecimal amount = "xinqian_standard".equals(sheet)
                        ? num(json.get("维护金额")) : num(json.get("售卖金额"));
                CrmForecastDiffUtils.addCompleted(result, sheet, signDate, targetMonth, amount);
            }
        }
        return result;
    }

    private CrmCompletedUpload findHistoryUpload(Long userId, int year)
    {
        String status = "历史导入-" + year;
        for (CrmCompletedUpload u : completedService.getUploadList(userId, null))
        {
            if (status.equals(u.getStatus())) return u;
        }
        return null;
    }

    private Map<String, BigDecimal> forecastXinqianByCategory(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds)
    {
        Map<String, BigDecimal> map = CrmForecastDiffUtils.emptyCategories();
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, SHEET_XINQIAN, managerUserIds, deptIds))
        {
            String category = row.getCategory() == null ? "" : row.getCategory().trim();
            if (!map.containsKey(category)) continue;
            Map<String, Object> json = parse(row.getDataJson());
            map.merge(category, num(json.get("预计维护金额")), BigDecimal::add);
        }
        return map;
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

        List<Long> sourceDeptIds = normalizeConsolidateDeptIds(deptId, deptIds, level);
        List<Long> sourceUserIds = readableForecastUserIds(userId, null, sourceDeptIds);
        if (sourceUserIds != null)
        {
            sourceUserIds.remove(userId);
        }
        Map<String, CrmForecastData> copiedByKey = new LinkedHashMap<>();
        String batchNo = UUID.randomUUID().toString().replace("-", "");

        if (sourceUserIds != null && !sourceUserIds.isEmpty())
        {
            for (String sheetType : SHEET_HEADERS.keySet())
            {
                for (CrmForecastData source : dataMapper.selectByMonthAndSheet(sourceUserIds, forecastMonth, sheetType, null, null))
                {
                    CrmForecastData target = copyForecastRow(source, batchNo);
                    copiedByKey.put(target.getResponsibleUserId() + "||" + target.getSheetType() + "||" + target.getBusinessKey(), target);
                }
            }
        }

        CrmForecastUpload old = uploadMapper.selectByUploaderAndMonth(userId, forecastMonth);
        if (old != null)
        {
            dataMapper.deleteByUploadId(old.getId());
            uploadMapper.deleteByUploaderAndMonth(userId, forecastMonth);
        }

        CrmForecastUpload upload = new CrmForecastUpload();
        upload.setUploaderId(userId);
        upload.setUploaderName(userName);
        upload.setDeptId(deptId);
        upload.setBatchNo(batchNo);
        upload.setFileName("预测汇总_" + forecastMonth);
        upload.setForecastMonth(forecastMonth);
        upload.setStatus(STATUS_CONSOLIDATED);
        uploadMapper.insertCrmForecastUpload(upload);

        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String sheetType : SHEET_HEADERS.keySet())
        {
            counts.put(sheetType, 0);
        }
        int rowIndex = 0;
        List<CrmForecastData> copied = new ArrayList<>(copiedByKey.values());
        for (CrmForecastData row : copied)
        {
            row.setUploadId(upload.getId());
            row.setRowIndex(++rowIndex);
            counts.put(row.getSheetType(), counts.getOrDefault(row.getSheetType(), 0) + 1);
        }
        batchInsert(copied);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", upload.getId());
        result.put("forecastMonth", forecastMonth);
        result.put("sourceUserCount", sourceUserIds == null ? 0 : sourceUserIds.size());
        result.put("missing", Collections.emptyList());
        result.put("counts", counts);
        result.put("total", copied.size());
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
            validateCurrentMonth(row.getForecastMonth(), "历史月份预测数据不可删除");
        }
        return dataMapper.deleteByIds(ids);
    }

    private CrmForecastData copyForecastRow(CrmForecastData source, String batchNo)
    {
        CrmForecastData target = new CrmForecastData();
        target.setBatchNo(batchNo);
        target.setForecastMonth(source.getForecastMonth());
        target.setSheetType(source.getSheetType());
        target.setDataJson(source.getDataJson());
        target.setCompleteStatus(source.getCompleteStatus());
        target.setBusinessKey(source.getBusinessKey());
        target.setResponsible(source.getResponsible());
        target.setResponsibleUserId(source.getResponsibleUserId());
        target.setResponsibleDeptId(source.getResponsibleDeptId());
        target.setCustomerName(source.getCustomerName());
        target.setProductModule(source.getProductModule());
        target.setContractNo(source.getContractNo());
        target.setPaymentRound(source.getPaymentRound());
        target.setCategory(source.getCategory());
        target.setAmount(source.getAmount());
        target.setIncome(source.getIncome());
        return target;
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

    private void validateCurrentRowOwnerAndMonth(Long userId, Long id, String historyMessage)
    {
        CrmForecastData row = dataMapper.selectById(id);
        if (row == null)
        {
            throw new RuntimeException("预测数据不存在");
        }
        validateCurrentMonth(row.getForecastMonth(), historyMessage);
        if (!canAccessForecastRow(userId, row))
        {
            throw new RuntimeException("无权修改该预测数据");
        }
    }

    private CrmForecastUpload saveUploadRecord(Long userId, String userName, Long deptId, String batchNo,
                                               String fileName, String forecastMonth)
    {
        CrmForecastUpload upload = uploadMapper.selectByUploaderAndMonth(userId, forecastMonth);
        if (upload == null)
        {
            upload = new CrmForecastUpload();
            upload.setUploaderId(userId);
            upload.setUploaderName(userName);
            upload.setDeptId(deptId);
            upload.setBatchNo(batchNo);
            upload.setFileName(fileName);
            upload.setForecastMonth(forecastMonth);
            upload.setStatus(STATUS_UPLOADED);
            uploadMapper.insertCrmForecastUpload(upload);
            return upload;
        }
        upload.setUploaderName(userName);
        upload.setDeptId(deptId);
        upload.setBatchNo(batchNo);
        upload.setFileName(fileName);
        upload.setStatus(STATUS_UPLOADED);
        uploadMapper.updateCrmForecastUpload(upload);
        return upload;
    }

    private int[] saveImportedRows(List<CrmForecastData> rows, boolean fullReload)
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
                row.getForecastMonth(), row.getSheetType(), row.getResponsibleUserId(), row.getBusinessKey());
            if (existing == null)
            {
                inserts.add(row);
                continue;
            }
            row.setId(existing.getId());
            dataMapper.updateByBusinessKey(row);
            dataMapper.deleteDuplicatesByBusinessKey(row.getForecastMonth(), row.getSheetType(),
                row.getResponsibleUserId(), row.getBusinessKey(), row.getId());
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
        return sheetType == null
            ? dataMapper.selectByMonth(visibleUserIds, forecastMonth, null, null)
            : dataMapper.selectByMonthAndSheet(visibleUserIds, forecastMonth, sheetType, null, null);
    }

    private boolean canAccessForecastRow(Long userId, CrmForecastData row)
    {
        if (row == null) return false;
        List<Long> visibleUserIds = readableForecastUserIds(userId, null, null);
        return visibleUserIds == null || visibleUserIds.contains(row.getResponsibleUserId());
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
        if (CrmRoleLevelUtils.isAdmin())
        {
            return null;
        }
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null)
        {
            return Collections.emptySet();
        }
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(level))
        {
            return Collections.singleton(currentUser.getUserId());
        }
        Long scopeDeptId = CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level)
            ? currentUser.getDeptId()
            : businessUnitDeptId(currentUser.getDeptId());
        if (scopeDeptId == null)
        {
            return Collections.singleton(currentUser.getUserId());
        }
        List<Long> users = userMapper.selectUserIdsByDeptIdAndChildren(scopeDeptId);
        Set<Long> result = new LinkedHashSet<>(users == null ? Collections.emptyList() : users);
        result.add(currentUser.getUserId());
        return result;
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
                List<Long> users = userMapper.selectUserIdsByDeptIdAndChildren(deptId);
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
        if (CrmRoleLevelUtils.isAdmin())
        {
            return null;
        }
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null)
        {
            return Collections.emptySet();
        }
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        if (CrmRoleLevelUtils.LEVEL_TEAM_LEAD.equals(level))
        {
            return new HashSet<>(safeIds(userMapper.selectUserIdsByDeptIdAndChildren(currentUser.getDeptId())));
        }
        Long buDeptId = businessUnitDeptId(currentUser.getDeptId());
        if (buDeptId == null)
        {
            return Collections.singleton(currentUser.getUserId());
        }
        return new HashSet<>(safeIds(userMapper.selectUserIdsByDeptIdAndChildren(buDeptId)));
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

    private String key(String a, String b)
    {
        return str(a).trim() + "||" + str(b).trim();
    }

    private RuntimeException rowError(String sheetType, int excelRowNum, String field, String message)
    {
        return new RuntimeException("预测数据导入失败：工作表【" + sheetLabel(sheetType) + "】第 " + excelRowNum + " 行，字段【" + field + "】" + message);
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

    private BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private BigDecimal[] zero4()
    {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private Integer yearOf(String dateStr)
    {
        LocalDate date = dateOf(dateStr);
        return date == null ? null : date.getYear();
    }

    private LocalDate dateOf(String dateStr)
    {
        if (dateStr == null || dateStr.trim().isEmpty()) return null;
        String v = dateStr.trim().replace("/", "-");
        if (v.length() >= 10) v = v.substring(0, 10);
        try { return LocalDate.parse(v); }
        catch (Exception e) { return null; }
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

    private String numericToString(Cell cell)
    {
        if (DateUtil.isCellDateFormatted(cell))
        {
            return new java.text.SimpleDateFormat("yyyy/MM/dd").format(cell.getDateCellValue());
        }
        double d = cell.getNumericCellValue();
        if (d == Math.floor(d) && !Double.isInfinite(d)) return String.valueOf((long) d);
        return String.valueOf(d);
    }
}
