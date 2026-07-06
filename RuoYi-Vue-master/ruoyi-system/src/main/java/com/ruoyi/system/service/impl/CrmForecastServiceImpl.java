package com.ruoyi.system.service.impl;

import java.io.InputStream;
import java.math.BigDecimal;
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
import com.ruoyi.system.mapper.CrmForecastDataMapper;
import com.ruoyi.system.mapper.CrmForecastUploadMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmForecastService;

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

    /** 完成情况归一化值 */
    public static final String STATUS_PREDICT = "预测本月完成";
    public static final String STATUS_DONE = "已完成";
    public static final String STATUS_CANNOT = "本月不可完成";

    public static final String SHEET_XINQIAN = "xinqian";
    public static final String SHEET_KAIPIAO = "kaipiao_stock";
    public static final String SHEET_HUIKUAN = "huikuan_stock";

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
        if (forecastMonth == null || !forecastMonth.matches("\\d{4}-\\d{2}"))
        {
            throw new RuntimeException("预测月份格式不正确（应为 yyyy-MM）");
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
                    throw new RuntimeException("模板有误，请重新下载导入模板后重试");
                }
            }

            // 覆盖同人同月旧数据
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
            upload.setFileName(file.getOriginalFilename());
            upload.setForecastMonth(forecastMonth);
            upload.setStatus("已上传");
            uploadMapper.insertCrmForecastUpload(upload);

            for (Map.Entry<String, Sheet> entry : matched.entrySet())
            {
                String sheetType = entry.getKey();
                int count = parseSheet(entry.getValue(), sheetType, upload, batchNo, forecastMonth);
                result.put(sheetType, count);
            }
            result.put("id", upload.getId());
            result.put("fileName", upload.getFileName());
            result.put("forecastMonth", forecastMonth);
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

    private int parseSheet(Sheet sheet, String sheetType, CrmForecastUpload upload, String batchNo, String forecastMonth)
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
                throw new RuntimeException("模板有误，请重新下载导入模板后重试");
            }
        }

        List<CrmForecastData> batch = new ArrayList<>();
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
            data.setUploadId(upload.getId());
            data.setBatchNo(batchNo);
            data.setForecastMonth(forecastMonth);
            data.setSheetType(sheetType);
            data.setRowIndex(++dataRowCount);
            data.setDataJson(JSON.writeValueAsString(rowData));
            data.setCompleteStatus(normalizeStatus(pickStatus(rowData)));
            fillDenormalized(sheetType, rowData, data);
            batch.add(data);

            if (batch.size() >= 500)
            {
                dataMapper.batchInsert(batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) dataMapper.batchInsert(batch);
        return dataRowCount;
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

    private void fillDenormalized(String sheetType, Map<String, Object> row, CrmForecastData data)
    {
        data.setCustomerName(str(row.get("客户名称")));
        if (SHEET_XINQIAN.equals(sheetType))
        {
            data.setProductModule(str(row.get("产品模块")));
            data.setCategory(str(row.get("合同类型")));
            data.setResponsible(str(row.get("客户经理")));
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
            data.setCategory(str(row.get("款项类型")));
            data.setAmount(num(row.get("应付金额")));
            data.setIncome(SHEET_KAIPIAO.equals(sheetType) ? num(row.get("收入")) : null);
            data.setResponsible(str(row.get("客户经理")));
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
        return uploadMapper.selectMonths(userId);
    }

    @Override
    public List<CrmForecastData> getSheetData(Long userId, String forecastMonth, String sheetType)
    {
        if (forecastMonth == null || forecastMonth.isEmpty()) return Collections.emptyList();
        return dataMapper.selectByMonthAndSheet(userId, forecastMonth, sheetType);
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
    public int updateStatus(Long id, String status)
    {
        String normalized = normalizeStatus(status);
        return dataMapper.updateStatus(id, normalized);
    }

    // ============================ 同步已完成 ============================

    @Override
    public Map<String, Object> syncCompleted(Long userId, String forecastMonth)
    {
        CrmCompletedUpload completed = completedService.getLatestUpload(userId);
        if (completed == null)
        {
            throw new RuntimeException("暂无已上传的已完成数据，无法同步");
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
        for (CrmForecastData row : dataMapper.selectByMonthAndSheet(userId, forecastMonth, sheetType))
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
    public Map<String, Object> getOverview(Long userId, String forecastMonth)
    {
        List<CrmForecastData> rows = dataMapper.selectByMonth(userId, forecastMonth);

        Map<String, BigDecimal[]> byType = new LinkedHashMap<>();
        byType.put(SHEET_XINQIAN, zero4());
        byType.put(SHEET_KAIPIAO, zero4());
        byType.put(SHEET_HUIKUAN, zero4());
        BigDecimal[] income = zero4();

        for (CrmForecastData row : rows)
        {
            BigDecimal[] slot = byType.get(row.getSheetType());
            if (slot == null) continue;
            BigDecimal amount = nz(row.getAmount());
            addByStatus(slot, row.getCompleteStatus(), amount);
            if (row.getIncome() != null) addByStatus(income, row.getCompleteStatus(), row.getIncome());
        }

        List<Map<String, Object>> categories = new ArrayList<>();
        categories.add(metricRow(SHEET_XINQIAN, "新签", byType.get(SHEET_XINQIAN)));
        categories.add(metricRow(SHEET_KAIPIAO, "存量开票", byType.get(SHEET_KAIPIAO)));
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
    public Map<String, Object> getSummary(Long userId, String forecastMonth)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("xinqian", summarizeXinqian(userId, forecastMonth));
        result.put("kaipiao", summarizeStock(userId, forecastMonth, SHEET_KAIPIAO, true));
        result.put("huikuan", summarizeStock(userId, forecastMonth, SHEET_HUIKUAN, false));
        return result;
    }

    /** 新签汇总：按合同类型 → 预计维护金额 / 预计开票金额 / 全年可确认收入 */
    private Map<String, Object> summarizeXinqian(Long userId, String forecastMonth)
    {
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>();
        for (CrmForecastData row : dataMapper.selectByMonthAndSheet(userId, forecastMonth, SHEET_XINQIAN))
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
    private Map<String, Object> summarizeStock(Long userId, String forecastMonth, String sheetType, boolean withIncome)
    {
        Map<String, BigDecimal[]> groups = new LinkedHashMap<>();
        for (CrmForecastData row : dataMapper.selectByMonthAndSheet(userId, forecastMonth, sheetType))
        {
            String category = emptyTo(row.getCategory(), "未分类");
            BigDecimal[] v = groups.computeIfAbsent(category, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            v[0] = v[0].add(nz(row.getAmount()));
            if (withIncome) v[1] = v[1].add(nz(row.getIncome()));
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

    // ============================ 差异（26 预测 vs 25 同期，聚焦新签） ============================

    @Override
    public Map<String, Object> getDiff(Long userId, String forecastMonth)
    {
        int year = Integer.parseInt(forecastMonth.substring(0, 4));

        Map<String, BigDecimal> prevDone = completedXinqianByCategory(userId, year);
        Map<String, BigDecimal> lastYear = historyXinqianByCategory(userId, year - 1);
        Map<String, BigDecimal> monthForecast = forecastXinqianByCategory(userId, forecastMonth);

        Set<String> categories = new LinkedHashSet<>();
        categories.addAll(prevDone.keySet());
        categories.addAll(lastYear.keySet());
        categories.addAll(monthForecast.keySet());

        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal[] total = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        for (String cat : categories)
        {
            BigDecimal done = nz(prevDone.get(cat));
            BigDecimal fc = nz(monthForecast.get(cat));
            BigDecimal predicted = done.add(fc);
            BigDecimal last = nz(lastYear.get(cat));
            BigDecimal diff = predicted.subtract(last);

            Map<String, Object> r = new LinkedHashMap<>();
            r.put("category", cat);
            r.put("doneAccum", done);
            r.put("monthForecast", fc);
            r.put("predicted", predicted);
            r.put("lastYearSame", last);
            r.put("diff", diff);
            rows.add(r);
            total[0] = total[0].add(done);
            total[1] = total[1].add(fc);
            total[2] = total[2].add(predicted);
            total[3] = total[3].add(last);
            total[4] = total[4].add(diff);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("forecastMonth", forecastMonth);
        result.put("year", year);
        result.put("rows", rows);
        result.put("total", Arrays.asList(total[0], total[1], total[2], total[3], total[4]));
        return result;
    }

    private Map<String, BigDecimal> completedXinqianByCategory(Long userId, int year)
    {
        CrmCompletedUpload upload = completedService.getLatestUpload(userId);
        if (upload == null) return new LinkedHashMap<>();
        return aggregateCompletedXinqian(upload.getId(), year);
    }

    private Map<String, BigDecimal> historyXinqianByCategory(Long userId, int year)
    {
        CrmCompletedUpload upload = findHistoryUpload(userId, year);
        if (upload == null) return new LinkedHashMap<>();
        return aggregateCompletedXinqian(upload.getId(), year);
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

    private Map<String, BigDecimal> aggregateCompletedXinqian(Long uploadId, int year)
    {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        for (String sheet : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"})
        {
            String category = completedCategory(sheet);
            for (CrmCompletedData d : completedService.getSheetData(uploadId, sheet))
            {
                Map<String, Object> json = parse(d.getDataJson());
                Integer signYear = yearOf(completedSignDate(sheet, json));
                if (signYear == null || signYear != year) continue;
                BigDecimal amount = "xinqian_standard".equals(sheet) ? num(json.get("维护金额")) : num(json.get("售卖金额"));
                map.merge(category, amount, BigDecimal::add);
            }
        }
        return map;
    }

    private Map<String, BigDecimal> forecastXinqianByCategory(Long userId, String forecastMonth)
    {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        for (CrmForecastData row : dataMapper.selectByMonthAndSheet(userId, forecastMonth, SHEET_XINQIAN))
        {
            String category = mapContractTypeToCategory(row.getCategory());
            Map<String, Object> json = parse(row.getDataJson());
            map.merge(category, num(json.get("预计维护金额")), BigDecimal::add);
        }
        return map;
    }

    private String completedCategory(String sheet)
    {
        switch (sheet)
        {
            case "xinqian_standard": return "标准维护";
            case "xinqian_product": return "制度包";
            case "xinqian_work_order": return "工单";
            case "xinqian_commerce": return "商务新签";
            default: return "其他";
        }
    }

    private String mapContractTypeToCategory(String contractType)
    {
        String s = contractType == null ? "" : contractType;
        if (s.contains("维护")) return "标准维护";
        if (s.contains("商务")) return "商务新签";
        if (s.contains("制度")) return "制度包";
        if (s.contains("工单")) return "工单";
        return "标准维护";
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
        if (dateStr == null || dateStr.trim().isEmpty()) return null;
        String v = dateStr.trim().replace("/", "-");
        if (v.length() >= 4)
        {
            try { return Integer.parseInt(v.substring(0, 4)); }
            catch (Exception e) { return null; }
        }
        return null;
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
