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
    private static final String GROUP_INVOICE = "invoice";
    private static final String GROUP_XINQIAN_INVOICE = "xinqian_invoice";
    private static final String GROUP_INCOME = "income";
    private static final List<String> MATCH_KEY_PRIORITIES = Arrays.asList(
        "contract:", "contractRound:", "round:", "customerProduct:", "customerCategory:");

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
        SHEET_HEADERS.put(SHEET_XINQIAN, new String[]{"关注标识","客户经理","客户名称","产品模块","合同类型","预计签署时间","预计开票金额","预计维护金额","维护开始时间","维护结束时间","目前进度","年度日期","全年可确认收入","年度维护占比","合同编号"});
        SHEET_HEADERS.put(SHEET_KAIPIAO, new String[]{"完成情况","收入","维护开始时间","维护结束时间","年底时间","款项类型","预计开票时间","应开票时间","客户名称","合同编号","合同名称","合同金额","回款笔次","支付条件","应付金额","客户经理"});
        SHEET_HEADERS.put(SHEET_HUIKUAN, new String[]{"完成情况","款项类型","预计回款时间","应回款时间","客户名称","合同编号","合同名称","合同金额","回款笔次","支付条件","应付金额","客户经理"});
    }

    /** 各 sheet 必需列（用于表头校验，容忍年份标签列差异） */
    private static final Map<String, String[]> REQUIRED_HEADERS = new LinkedHashMap<>();
    static {
        REQUIRED_HEADERS.put(SHEET_XINQIAN, new String[]{"客户名称","产品模块","合同类型","预计开票金额","预计维护金额","全年可确认收入","合同编号"});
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
            data.setContractNo(str(row.get("合同编号")));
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
        YearMonth targetMonth = YearMonth.parse(forecastMonth);
        Map<String, List<String>> doneXinqian = new LinkedHashMap<>();
        for (String sheet : new String[]{"xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce"})
        {
            for (CrmCompletedData d : completedService.getSheetData(completed.getId(), sheet))
            {
                Map<String, Object> json = parse(d.getDataJson());
                LocalDate signDate = dateOf(completedSignDate(sheet, json));
                if (signDate == null || !YearMonth.from(signDate).equals(targetMonth)) continue;
                String customer = ("xinqian_product".equals(sheet) || "xinqian_commerce".equals(sheet))
                    ? first(json, "实际客户名称", "客户名称") : first(json, "客户名称");
                String product = completedXinqianSyncProduct(sheet, json);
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
            String contractNo = first(json, "合同编号");
            String round = first(json, "回款笔次");
            if (!round.isEmpty()) set.add(key(contractNo, round));
        }
        return set;
    }

    /** 新签命中后同步完成状态、关注标识及已完成表中的合同编号。 */
    private int flipMatchedXinqian(Long userId, String forecastMonth, Map<String, List<String>> doneRows)
    {
        int matched = 0;
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, SHEET_XINQIAN, null, null))
        {
            if (!STATUS_PREDICT.equals(row.getCompleteStatus()) && !STATUS_DONE.equals(row.getCompleteStatus())) continue;
            String category = forecastXinqianSyncCategory(row.getCategory());
            if (category.isEmpty()) continue;
            String matchKey = xinqianSyncKey(category, row.getCustomerName(), row.getProductModule());
            if (doneRows.containsKey(matchKey))
            {
                String contractNo = completedContractNo(row.getContractNo(), doneRows.get(matchKey));
                Map<String, Object> json = parse(row.getDataJson());
                boolean needsUpdate = !STATUS_DONE.equals(row.getCompleteStatus())
                    || !STATUS_DONE.equals(str(json.get("关注标识")))
                    || !contractNo.equals(str(json.get("合同编号")))
                    || !contractNo.equals(str(row.getContractNo()));
                if (!needsUpdate) continue;
                json.put("关注标识", STATUS_DONE);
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

    private String completedXinqianSyncProduct(String sheet, Map<String, Object> json)
    {
        String productName = first(json, "产品名称");
        if (!"xinqian_product".equals(sheet) && !"xinqian_commerce".equals(sheet))
        {
            return productName;
        }
        String productCode = first(json, "产品编码");
        if (productCode.isEmpty()) return productName;

        // 制度包/商务表的编码在 Excel 中常被按数字读取而丢失前导 0，恢复为预测表的“0编码-名称”格式。
        String normalizedCode = productCode.startsWith("0") ? productCode : "0" + productCode;
        if (productName.isEmpty()) return normalizedCode;
        return normalizedCode + (productName.startsWith("-") ? "" : "-") + productName;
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

    /** 存量命中且当前为"预测本月完成"的行翻成"已完成"，不动"本月不可完成"。 */
    private int flipMatchedStock(Long userId, String forecastMonth, String sheetType, Set<String> doneKeys)
    {
        int matched = 0;
        for (CrmForecastData row : selectForecastRows(userId, forecastMonth, sheetType, null, null))
        {
            if (!STATUS_PREDICT.equals(row.getCompleteStatus())) continue;
            if (doneKeys.contains(key(row.getContractNo(), row.getPaymentRound())))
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

        for (CompletedProgressRow row : completedOutsideRows(userId, forecastMonth, managerUserIds, deptIds, rows))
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
                if (!matchesProgressGroup(row, groupKey, categoryKey) || !matchesMetric(row.getCompleteStatus(), metricKey))
                {
                    continue;
                }
                String effectiveGroup = effectiveForecastGroup(row, groupKey);
                details.add(forecastDetail(row, groupKey, effectiveGroup,
                    completionMatches.matchedRows(effectiveGroup, row.getId())));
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
            case "estimatedAmount": amount = num(json.get("预计维护金额")); break;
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

    private List<CompletedProgressRow> completedOutsideRows(Long userId, String forecastMonth,
                                                            List<Long> managerUserIds, List<Long> deptIds,
                                                            List<CrmForecastData> forecastRows)
    {
        return matchCompletedRows(forecastRows,
            completedProgressRows(userId, forecastMonth, managerUserIds, deptIds)).outsideRows;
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
            // 先跑合同号/回款笔次等精确键，再跑客户+产品/类别兜底键，避免兜底键抢占精确匹配。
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
                                // 同一条预测可能对应拆分后的多条开票/回款，全部视为预测内已完成。
                                if (consumed.add(candidate)) matchedRows.add(candidate);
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
                String customer = ("xinqian_product".equals(sheet) || "xinqian_commerce".equals(sheet))
                    ? first(json, "实际客户名称", "客户名称") : first(json, "客户名称");
                String product = first(json, "产品名称");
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
                actualGroup = isNewInvoiceType(rawCategory) ? GROUP_XINQIAN_INVOICE : SHEET_KAIPIAO;
                category = GROUP_XINQIAN_INVOICE.equals(actualGroup)
                    ? CrmForecastOverviewUtils.normalizeNewInvoiceCompletedCategory(rawCategory)
                    : CrmForecastOverviewUtils.normalizeStockInvoiceCompletedCategory(rawCategory);
                matchKeys = GROUP_XINQIAN_INVOICE.equals(actualGroup)
                    ? newInvoiceMatchKeys(contractNo, customerName, category)
                    : stockMatchKeys(contractNo, paymentRound, category, false);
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

    private boolean isNewInvoiceType(String invoiceType)
    {
        String type = str(invoiceType);
        return "新签商务开票".equals(type) || "新签维护".equals(type)
            || "新签工单".equals(type) || "新签制度包".equals(type)
            || type.startsWith("新签");
    }

    private String completedResponsible(CrmCompletedData data, Map<String, Object> json, String sheet)
    {
        String responsible = str(data.getResponsible());
        if (!responsible.isEmpty()) return responsible;
        return first(json, sheet.startsWith("xinqian_") ? "客服专员" : "客户经理");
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
            return newInvoiceMatchKeys(row.getContractNo(), row.getCustomerName(),
                CrmForecastOverviewUtils.normalizeNewInvoiceForecastCategory(row.getCategory()));
        }
        if (SHEET_KAIPIAO.equals(groupKey) || SHEET_HUIKUAN.equals(groupKey))
        {
            String category = CrmForecastOverviewUtils.normalizeCategory(groupKey, row.getCategory());
            return stockMatchKeys(row.getContractNo(), row.getPaymentRound(), category,
                SHEET_HUIKUAN.equals(groupKey) && "标准维护".equals(category));
        }
        return Collections.emptyList();
    }

    private List<String> xinqianMatchKeys(String contractNo, String customerName, String productName,
                                           String category)
    {
        List<String> keys = new ArrayList<>();
        addMatchKey(keys, "contract:", category, contractNo);
        addMatchKey(keys, "customerProduct:", category, customerName, productName);
        String normalizedProduct = normalizeProductName(productName);
        if (!normalizedProduct.equals(matchIdentity(productName)))
        {
            addMatchKey(keys, "customerProduct:", category, customerName, normalizedProduct);
        }
        // 商务新签的已完成表与预测表产品名称口径不稳定，最后按客户+商务类别兜底。
        if ("商务".equals(category))
        {
            addMatchKey(keys, "customerCategory:", category, customerName);
        }
        return keys;
    }

    private List<String> newInvoiceMatchKeys(String contractNo, String customerName, String category)
    {
        List<String> keys = new ArrayList<>();
        addMatchKey(keys, "contract:", category, contractNo);
        // 旧预测数据没有合同编号时，按客户+归一化类别兜底；不再把金额相等作为匹配前提。
        addMatchKey(keys, "customerCategory:", category, customerName);
        return keys;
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

    private String normalizeProductName(String productName)
    {
        return matchIdentity(productName).replaceFirst("^[a-z0-9]+[-_]+", "");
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

    // ============================ 差异（本月预测 vs 去年同月完成，聚焦新签） ============================

    @Override
    public Map<String, Object> getDiff(Long userId, String forecastMonth, List<Long> managerUserIds, List<Long> deptIds)
    {
        validateForecastMonth(forecastMonth);
        YearMonth forecastYm = YearMonth.parse(forecastMonth);
        int year = forecastYm.getYear();
        int lastYear = year - 1;

        Map<String, BigDecimal> monthForecast = forecastXinqianByCategory(userId, forecastMonth, managerUserIds, deptIds);
        Map<String, BigDecimal> lastYearCompleted = historyXinqianByCategory(
                userId, YearMonth.of(lastYear, forecastYm.getMonth()), managerUserIds, deptIds);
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

    @Override
    public List<Map<String, Object>> getDiffDetails(Long userId, String forecastMonth,
                                                    String category, String metricKey,
                                                    List<Long> managerUserIds, List<Long> deptIds)
    {
        validateForecastMonth(forecastMonth);
        if (!Arrays.asList("monthForecast", "lastYearCompleted", "diff").contains(metricKey))
        {
            throw new RuntimeException("同期差异下钻指标不正确");
        }
        String selectedCategory = category == null ? "" : category.trim();
        if (!selectedCategory.isEmpty() && !CrmForecastDiffUtils.emptyCategories().containsKey(selectedCategory))
        {
            throw new RuntimeException("同期差异下钻类别不正确");
        }

        List<Map<String, Object>> details = new ArrayList<>();
        if (!"lastYearCompleted".equals(metricKey))
        {
            for (CrmForecastData row : selectForecastRows(
                userId, forecastMonth, SHEET_XINQIAN, managerUserIds, deptIds))
            {
                String rowCategory = emptyTo(row.getCategory(), "未分类");
                if (!CrmForecastDiffUtils.emptyCategories().containsKey(rowCategory)
                    || (!selectedCategory.isEmpty() && !selectedCategory.equals(rowCategory)))
                {
                    continue;
                }
                BigDecimal amount = num(parse(row.getDataJson()).get("预计维护金额"));
                Map<String, Object> detail = forecastBaseDetail(row);
                detail.put("source", "本月预测");
                detail.put("category", rowCategory);
                detail.put("predictedAmount", amount);
                detail.put("actualAmount", null);
                detail.put("amount", amount);
                details.add(detail);
            }
        }
        if (!"monthForecast".equals(metricKey))
        {
            YearMonth targetMonth = YearMonth.parse(forecastMonth).minusYears(1);
            details.addAll(historyXinqianDetails(
                userId, targetMonth, selectedCategory, "diff".equals(metricKey),
                managerUserIds, deptIds));
        }
        return details;
    }

    private Map<String, BigDecimal> historyXinqianByCategory(Long userId, YearMonth targetMonth,
                                                              List<Long> managerUserIds, List<Long> deptIds)
    {
        CrmCompletedUpload upload = findHistoryUpload(userId, targetMonth.getYear());
        Map<String, BigDecimal> result = CrmForecastDiffUtils.emptyCategories();
        if (upload == null) return result;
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
                CrmForecastDiffUtils.addCompleted(result, sheet, signDate, targetMonth, amount);
            }
        }
        return result;
    }

    private List<Map<String, Object>> historyXinqianDetails(Long userId, YearMonth targetMonth,
                                                             String selectedCategory, boolean negateAmount,
                                                             List<Long> managerUserIds, List<Long> deptIds)
    {
        CrmCompletedUpload upload = findHistoryUpload(userId, targetMonth.getYear());
        if (upload == null) return Collections.emptyList();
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
                if (signDate == null || !YearMonth.from(signDate).equals(targetMonth)) continue;
                BigDecimal actualAmount = "xinqian_standard".equals(sheet)
                    ? num(json.get("维护金额")) : num(json.get("售卖金额"));
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("id", "history-" + sheet + "-" + data.getId());
                detail.put("source", "去年同期完成");
                detail.put("completeStatus", "已完成");
                detail.put("customerName", ("xinqian_product".equals(sheet) || "xinqian_commerce".equals(sheet))
                    ? first(json, "实际客户名称", "客户名称") : first(json, "客户名称"));
                detail.put("category", category);
                detail.put("productOrPaymentType", first(json, "产品名称"));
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
            case "xinqian_work_order":
            case "xinqian_commerce": return "商务合同";
            default: return "";
        }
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
