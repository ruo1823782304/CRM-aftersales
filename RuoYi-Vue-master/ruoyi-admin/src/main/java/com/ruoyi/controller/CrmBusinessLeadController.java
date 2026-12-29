package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.function.ToIntFunction;
import com.ruoyi.common.annotation.Excel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.service.ICrmBusinessLeadService;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

@RestController
@RequestMapping("/crm/businessLead")
public class CrmBusinessLeadController extends BaseController
{
    private static final String[] LEGACY_HEADERS = {
        "关注标识", "客户性质", "推广产品", "预计产出（金额：万元）", "应完成时间", "时间周期", "是否需要变更",
        "预计变更时间", "变更次数", "异常原因", "当前节点", "打桩日期", "打桩情况", "交流群是否回传",
        "回传日期", "五个桩子执行情况", "五个桩子打桩日期", "五个桩子review日期", "客户是否有预算",
        "我司是否是意向厂商", "工程是否握手", "状态分类", "跟进情况说明", "客户名称", "线索名称",
        "确认线索日期", "线索编号", "客户关系负责人", "业务负责人"
    };
    private static final List<Excel> CURRENT_FIELDS = Arrays.stream(CrmBusinessLead.class.getDeclaredFields())
        .filter(field -> field.isAnnotationPresent(Excel.class))
        .map(field -> field.getAnnotation(Excel.class)).sorted(Comparator.comparingInt(Excel::sort)).toList();
    private static final String[] CURRENT_HEADERS = CURRENT_FIELDS.stream().map(Excel::name).toArray(String[]::new);

    private static final String[] CUSTOMER_NATURES = { "无商务客户", "责任商务客户", "新客户", "非责任商务客户" };
    private static final String[] PROMOTION_PRODUCTS = {
        "制度升级", "版本升级类", "新品推广-S金数", "新品推广-财务公司EAST", "新品推广-数据治理",
        "新品推广-统一监管报送", "新品推广-一表通", "新品推广-征信", "功能改造类", "接口改造类"
    };
    private static final String[] STAGES = { "立项", "交流", "预算", "报价", "投标", "投果-中标", "投果-败标" };
    private static final String[] CYCLE_DAYS = { "14", "28", "42", "56" };
    private static final String[] STAKE_STATUSES = {
        "预算获取", "A价登记", "正式报价", "方案交流", "日常跟进", "投标结果登记", "投标"
    };
    private static final String[] FIVE_STAKES = {
        "搞清核心决策人", "搞清最主要竞争对手", "谋定更高价格方案", "谋定中标方案", "拿谋定方案去影响核心决策人"
    };
    private static final String[] STATUS_CATEGORIES = {
        "意向沟通", "方案交流", "关系建联", "需求确认", "采购竞争", "价格磋商", "预售沟通", "合同签署"
    };
    private static final Pattern SCIENTIFIC_NUMBER_PATTERN = Pattern.compile(
        "^[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)[eE][+-]?\\d+$");
    @Autowired private ICrmBusinessLeadService service;
    @Autowired private ICrmCompletedService completedService;

    @PreAuthorize("@ss.hasAnyPermi('system:businessLead:list,system:businessLead:edit')")
    @GetMapping("/completedContracts")
    public AjaxResult completedContracts(@RequestParam String keyword)
    {
        String term = keyword.trim();
        return success(term.isEmpty() ? List.of() : completedService.findLeadContracts(term, true).stream().limit(50).toList());
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmBusinessLead query)
    {
        CrmBusinessLeadPermissionUtils.applyReadScope(query);
        CrmRecordSort.startPage("businessLead");
        List<CrmBusinessLead> rows = service.selectList(query);
        CrmBusinessLeadPermissionUtils.populateResolvedOwnerIds(rows);
        return getDataTable(rows);
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:list')")
    @Log(title = "线索跟进", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmBusinessLead row)
    {
        if (service.insert(row) <= 0) return error("新增失败");
        CrmBusinessLead saved = service.selectById(row.getId());
        return success(Map.of("missingBid", saved != null && "中标".equals(saved.getLeadDisposition()) && !saved.isBidLinked()));
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:edit')")
    @Log(title = "线索跟进", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmBusinessLead row)
    {
        CrmBusinessLead existing = row == null || row.getId() == null ? null : service.selectById(row.getId());
        if (existing == null) return error("数据不存在");
        ensureWritable(existing);
        if (service.updateEditable(row) <= 0) return error("修改失败");
        CrmBusinessLead saved = service.selectById(row.getId());
        return success(Map.of("missingBid", saved != null && "中标".equals(saved.getLeadDisposition()) && !saved.isBidLinked()));
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:remove')")
    @Log(title = "线索跟进", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.isLeader()) return error("仅组长及以上可以删除线索跟进数据");
        return toAjax(service.deleteByIds(ids));
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:list')")
    @PostMapping("/{id}/leaderSummary/read")
    public AjaxResult markLeaderSummaryRead(@PathVariable Long id, @RequestBody Map<String, String> body)
    {
        service.markLeaderSummaryRead(id, body.get("version"));
        return success();
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:export')")
    @Log(title = "线索跟进", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmBusinessLead query,
                       @RequestParam(required = false) String ids)
    {
        if (ids != null && !ids.trim().isEmpty())
        {
            List<Long> selected = new ArrayList<>();
            for (String id : ids.split(",")) selected.add(Long.valueOf(id.trim()));
            query.getParams().put("ids", selected);
        }
        CrmBusinessLeadPermissionUtils.applyReadScope(query);
        CrmRecordSort.startExport("businessLead");
        List<CrmBusinessLead> rows = service.selectList(query);
        ExcelUtil<CrmBusinessLead> excel = new ExcelUtil<>(CrmBusinessLead.class);
        excel.setExportDateFormat("yyyy-MM-dd");
        excel.exportExcel(response, rows, "线索跟进数据");
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:import')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        String fileName = URLEncoder.encode("线索跟进导入模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = response.getOutputStream())
        {
            Sheet sheet = wb.createSheet("线索跟进");
            CellStyle yellowHeader = headerStyle(wb, IndexedColors.YELLOW);
            CellStyle orangeHeader = headerStyle(wb, IndexedColors.ORANGE);
            Row header = sheet.createRow(0);
            header.setHeightInPoints(36);
            for (int i = 0; i < CURRENT_HEADERS.length; i++)
            {
                Cell cell = header.createCell(i);
                cell.setCellValue(CURRENT_HEADERS[i]);
                cell.setCellStyle(i <= 2 ? orangeHeader : yellowHeader);
                sheet.setColumnWidth(i, (int) Math.max(18, CURRENT_FIELDS.get(i).width()) * 256);
            }
            DataFormat dataFormat = wb.createDataFormat();
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(dataFormat.getFormat("yyyy-mm-dd"));
            CellStyle amountStyle = wb.createCellStyle();
            amountStyle.setDataFormat(dataFormat.getFormat("0.00"));
            CellStyle textStyle = wb.createCellStyle();
            for (int r = 1; r <= 1000; r++)
            {
                Row row = sheet.createRow(r);
                for (int c = 0; c < CURRENT_HEADERS.length; c++)
                {
                    Cell cell = row.createCell(c);
                    if (!CURRENT_FIELDS.get(c).dateFormat().isEmpty()) cell.setCellStyle(dateStyle);
                    else if (CURRENT_FIELDS.get(c).cellType() == Excel.ColumnType.NUMERIC) cell.setCellStyle(amountStyle);
                    else cell.setCellStyle(textStyle);
                }
            }
            for (int c = 0; c < CURRENT_FIELDS.size(); c++) {
                if (!CURRENT_FIELDS.get(c).dateFormat().isEmpty()) com.ruoyi.common.utils.poi.CrmExcelDates.styleColumn(sheet, c, 0);
                else if (CURRENT_FIELDS.get(c).cellType() == Excel.ColumnType.NUMERIC) sheet.setDefaultColumnStyle(c, amountStyle);
                else com.ruoyi.common.utils.poi.ExcelUtil.styleTextColumn(sheet, c, 0);
                if (CURRENT_FIELDS.get(c).combo().length > 0) addListValidation(sheet, c, CURRENT_FIELDS.get(c).combo());
            }
            sheet.createFreezePane(0, 1);

            Sheet guide = wb.createSheet("填写说明");
            Row guideHeader = guide.createRow(0);
            String[] guideHeaders = { "字段", "是否必填", "填写要求" };
            for (int i = 0; i < guideHeaders.length; i++)
            {
                Cell cell = guideHeader.createCell(i);
                cell.setCellValue(guideHeaders[i]);
                cell.setCellStyle(yellowHeader);
            }
            for (int i = 0; i < CURRENT_HEADERS.length; i++)
            {
                Row row = guide.createRow(i + 1);
                row.createCell(0).setCellValue(CURRENT_HEADERS[i].replace("\n", ""));
                row.createCell(1).setCellValue(switch (CURRENT_HEADERS[i]) {
                    case "线索编号", "当前节点", "状态分类" -> "是";
                    case "是否需要变更", "变更类型", "是否生成变更" -> "剩余≤5天提交必填";
                    case "回传日期" -> "回传为是时必填";
                    case "预计签署时间" -> "中标未签署合同提交必填";
                    case "预计投果时间" -> "跟进中且投标提交必填";
                    default -> requiredFor(legacyColumn(i));
                });
                row.createCell(2).setCellValue(templateInstruction(i));
            }
            guide.setColumnWidth(0, 28 * 256);
            guide.setColumnWidth(1, 14 * 256);
            guide.setColumnWidth(2, 90 * 256);
            guide.createFreezePane(0, 1);
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
            wb.write(out);
        }
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:import')")
    @Log(title = "线索跟进", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        validateHeaders(file);
        int successCount = 0;
        List<Map<String, Object>> failures = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(file.getInputStream()))
        {
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(workbook);
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            for (int index = 1; index <= sheet.getLastRowNum(); index++)
            {
                Row excelRow = sheet.getRow(index);
                if (isEmptyRow(excelRow, formatter)) continue;
                int rowNumber = index + 1;
                try
                {
                    CrmBusinessLead row = parseRow(excelRow, formatter);
                    String leadNumber = trim(row.getLeadNumber());
                    row.setLeadNumber(leadNumber);
                    CrmBusinessLead existing = leadNumber == null ? null : service.selectByLeadNumber(leadNumber);
                    if (existing != null && !CrmBusinessLeadPermissionUtils.canCurrentUserWrite(existing))
                        throw new IllegalArgumentException("无权覆盖该线索编号的数据");
                    service.importUpsert(row);
                    successCount++;
                }
                catch (Exception e)
                {
                    logger.warn("线索跟进导入第{}行失败", rowNumber, e);
                    Map<String, Object> failure = new HashMap<>();
                    failure.put("row", rowNumber);
                    failure.put("msg", rootMessage(e));
                    failures.add(failure);
                }
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put("successCount", successCount);
        result.put("failCount", failures.size());
        result.put("failDetails", failures);
        return AjaxResult.success("导入完成", result);
    }

    CrmBusinessLead parseRow(Row row, DataFormatter formatter)
    {
        CrmBusinessLead value = new CrmBusinessLead();
        Row header = row.getSheet().getRow(0);
        List<String> headers = new ArrayList<>();
        if (header == null) headers.addAll(List.of(LEGACY_HEADERS));
        else for (int i = 0; i < header.getLastCellNum(); i++) headers.add(formatter.formatCellValue(header.getCell(i)).trim());
        ToIntFunction<String> column = headers::indexOf;
        if (headers.contains("跟进情况"))
        {
            String status = text(row, column.applyAsInt("跟进情况"), formatter);
            value.setFollowUpStatus(status == null ? "跟进中" : status);
        }
        else if (headers.contains("线索状态"))
        {
            String status = text(row, 0, formatter);
            value.setLeadDisposition(status == null ? "" : status);
            value.setContractSigned(text(row, column.applyAsInt("是否签署合同"), formatter));
            value.setContractCustomer(text(row, column.applyAsInt("合同客户"), formatter));
            value.setContractProduct(text(row, column.applyAsInt("合同产品"), formatter));
        }
        value.setOutputAmount(decimal(row, column.applyAsInt("产出（金额：万元）"), formatter, "产出"));
        value.setContractNo(identifierText(row, column.applyAsInt("合同编号"), formatter, false));
        value.setExpectedSignDate(date(row, column.applyAsInt("预计签署时间"), formatter, "预计签署时间"));
        value.setExpectedBidResultDate(date(row, column.applyAsInt("预计投果时间"), formatter, "预计投果时间"));
        value.setLeadNumber(identifierText(row, column.applyAsInt("线索编号"), formatter, true));
        value.setCustomerNature(text(row, column.applyAsInt("客户性质"), formatter));
        value.setPromotionProduct(text(row, column.applyAsInt("推广产品"), formatter));
        value.setNeedChange(text(row, column.applyAsInt("是否需要变更"), formatter));
        value.setCurrentStage(text(row, column.applyAsInt("当前节点"), formatter));
        value.setStakeDate(date(row, column.applyAsInt("打桩日期"), formatter, "打桩日期"));
        value.setGroupChatReturned(text(row, column.applyAsInt("交流群是否回传"), formatter));
        value.setReturnDate(date(row, column.applyAsInt("回传日期"), formatter, "回传日期"));
        value.setDecisionMakerStakeDate(date(row, column.applyAsInt("搞清核心决策人打桩日期"), formatter, "搞清核心决策人打桩日期"));
        value.setCompetitorStakeDate(date(row, column.applyAsInt("搞清最主要竞争对手打桩日期"), formatter, "搞清最主要竞争对手打桩日期"));
        value.setHigherPricePlanStakeDate(date(row, column.applyAsInt("谋定更高价格方案打桩日期"), formatter, "谋定更高价格方案打桩日期"));
        value.setWinningPlanStakeDate(date(row, column.applyAsInt("谋定中标方案打桩日期"), formatter, "谋定中标方案打桩日期"));
        value.setInfluenceDecisionMakerStakeDate(date(row, column.applyAsInt("拿谋定方案去影响核心决策人打桩日期"), formatter, "拿谋定方案去影响核心决策人打桩日期"));
        value.setCustomerHasBudget(text(row, column.applyAsInt("客户是否有预算"), formatter));
        value.setOurCompanyIsIntendedVendor(text(row, column.applyAsInt("我司是否是意向厂商"), formatter));
        value.setProjectHasHandshake(text(row, column.applyAsInt("工程是否握手"), formatter));
        value.setStatusCategory(text(row, column.applyAsInt("状态分类"), formatter));
        value.setFollowUpDescription(text(row, column.applyAsInt("跟进情况说明"), formatter));
        value.setCustomerName(text(row, column.applyAsInt("客户名称"), formatter));
        value.setLeadName(text(row, column.applyAsInt("线索名称"), formatter));
        value.setLeadConfirmationDate(date(row, column.applyAsInt("确认线索日期"), formatter, "确认线索日期"));
        value.setCustomerRelationOwner(text(row, column.applyAsInt("客户关系负责人"), formatter));
        value.setBusinessOwner(text(row, column.applyAsInt("业务负责人"), formatter));
        value.setGenerateChange(text(row, column.applyAsInt("是否生成变更"), formatter));
        return value;
    }

    private String text(Row row, int column, DataFormatter formatter)
    {
        if (column < 0) return null;
        Cell cell = row.getCell(column);
        if (cell == null) return null;
        String value = formatter.formatCellValue(cell).trim();
        return value.isEmpty() ? null : value;
    }

    /**
     * 业务编号必须按文本导入。数字单元格不能使用 DataFormatter，否则 Excel 的科学计数
     * 显示格式会把完整编号转成 2.00E+13；这里直接读取底层数值并输出普通十进制文本。
     */
    private String identifierText(Row row, int column, DataFormatter formatter, boolean expandScientificText)
    {
        if (column < 0) return null;
        Cell cell = row.getCell(column);
        if (cell == null) return null;
        CellType type = cell.getCellType();
        if (type == CellType.NUMERIC
            || (type == CellType.FORMULA && cell.getCachedFormulaResultType() == CellType.NUMERIC))
        {
            if (cell.getCellStyle().getDataFormatString().contains("00"))
                return com.ruoyi.common.utils.poi.ExcelUtil.cellText(cell);
            return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
        }
        String value = text(row, column, formatter);
        if (!expandScientificText || value == null || !SCIENTIFIC_NUMBER_PATTERN.matcher(value).matches()) return value;
        try
        {
            return new BigDecimal(value).stripTrailingZeros().toPlainString();
        }
        catch (NumberFormatException ignored)
        {
            return value;
        }
    }

    private BigDecimal decimal(Row row, int column, DataFormatter formatter, String label)
    {
        if (column < 0) return null;
        Cell cell = row.getCell(column);
        if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC)
            return BigDecimal.valueOf(cell.getNumericCellValue());
        String value = text(row, column, formatter);
        if (value == null) return null;
        try { return new BigDecimal(value.replace(",", "")); }
        catch (Exception e) { throw new IllegalArgumentException(label + "必须为有效数值"); }
    }

    private Integer integer(Row row, int column, DataFormatter formatter, String label)
    {
        BigDecimal value = decimal(row, column, formatter, label);
        if (value == null) return null;
        try { return value.intValueExact(); }
        catch (ArithmeticException e) { throw new IllegalArgumentException(label + "必须为整数"); }
    }

    private java.util.Date date(Row row, int column, DataFormatter formatter, String label)
    {
        return column < 0 ? null : CrmImportUtils.cellDate(row.getCell(column), label);
    }

    private boolean isEmptyRow(Row row, DataFormatter formatter)
    {
        if (row == null) return true;
        Row header = row.getSheet().getRow(0);
        String first = header == null ? "" : formatter.formatCellValue(header.getCell(0)).trim();
        for (int column = "跟进情况".equals(first) || "线索状态".equals(first) ? 0 : 1; column < row.getLastCellNum(); column++)
        {
            if (text(row, column, formatter) != null) return false;
        }
        return true;
    }

    private void ensureWritable(CrmBusinessLead row)
    {
        if (!CrmBusinessLeadPermissionUtils.canCurrentUserWrite(row))
            throw new IllegalArgumentException("无权操作该线索负责人的数据");
    }

    private void validateHeaders(MultipartFile file) throws Exception
    {
        try (Workbook wb = WorkbookFactory.create(file.getInputStream()))
        {
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
            Sheet sheet = wb.getSheetAt(0);
            Row row = sheet == null ? null : sheet.getRow(0);
            DataFormatter formatter = new DataFormatter();
            validateHeaderRow(row, formatter);
        }
    }

    void validateHeaderRow(Row row, DataFormatter formatter)
    {
        if (row == null || row.getLastCellNum() != CURRENT_HEADERS.length)
            throw new IllegalArgumentException("模板已更新，请重新下载线索跟进导入模板后重试");
        for (int i = 0; i < CURRENT_HEADERS.length; i++)
            if (!CURRENT_HEADERS[i].equals(formatter.formatCellValue(row.getCell(i)).trim()))
                throw new IllegalArgumentException("模板已更新，第" + (i + 1) + "列应为“" + CURRENT_HEADERS[i] + "”，请重新下载模板");
    }

    private int legacyColumn(int column)
    {
        return List.of(LEGACY_HEADERS).indexOf(CURRENT_HEADERS[column]);
    }

    private String templateInstruction(int column)
    {
        return switch (CURRENT_HEADERS[column]) {
            case "跟进情况" -> "与页面跟进情况一致，留空按跟进中导入";
            case "产出（金额：万元）" -> "中标必填，非负数，单位万元，最多两位小数";
            case "合同编号" -> "中标已签署合同时必填，按文本填写，最多100个字符";
            case "时间周期", "应完成时间", "剩余时间", "截止时间" -> "系统按当前节点和打桩日期自动计算；导入忽略本列，无需填写";
            case "是否需要变更", "是否生成变更" -> "填写是或否；投标或投果-中标剩余≤5天（含超期）时提交本周数据必填";
            case "变更类型" -> "系统自动计算：投标阶段为投标变更，中标为签合变更；导入忽略，无需填写";
            case "回传日期" -> "交流群是否回传为是时必填有效日期";
            case "预计投果时间" -> "跟进中且当前节点为投标时提交本周数据必填；每周四09:00（北京时间）清空，其他情况允许留空";
            case "预计签署时间" -> "中标未签署合同时提交本周数据必填；每周四09:00（北京时间）清空，其他状态允许留空";
            default -> !CURRENT_FIELDS.get(column).dateFormat().isEmpty()
                ? "有效日期，支持文本、Excel数字日期、公式及带时分秒日期，显示为yyyy-MM-dd"
                : instructionFor(legacyColumn(column));
        };
    }

    private CellStyle headerStyle(XSSFWorkbook wb, IndexedColors color)
    {
        CellStyle style = wb.createCellStyle();
        style.setFillForegroundColor(color.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setWrapText(true);
        Font font = wb.createFont();
        font.setBold(true);
        style.setFont(font);
        return style;
    }

    private void addListValidation(Sheet sheet, int column, String[] options)
    {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidationConstraint constraint = helper.createExplicitListConstraint(options);
        DataValidation validation = helper.createValidation(constraint, new CellRangeAddressList(1, 1000, column, column));
        // XSSF/OOXML 中 true 表示显示单元格右侧的下拉箭头。
        validation.setSuppressDropDownArrow(true);
        validation.setShowErrorBox(true);
        validation.createErrorBox("填写错误", "请从下拉选项中选择");
        sheet.addValidationData(validation);
    }

    private String requiredFor(int column)
    {
        if (column == 26) return "是（导入必填）";
        if (column == 18 || column == 19 || column == 20 || column == 23 || column == 27) return "提交前必填";
        if (column == 7 || column == 8 || column == 9) return "提交时条件必填";
        return "否";
    }

    private String instructionFor(int column)
    {
        switch (column)
        {
            case 1: return String.join("、", CUSTOMER_NATURES) + "之一";
            case 2: return String.join("、", PROMOTION_PRODUCTS) + "之一";
            case 3: return "非负数，单位万元，最多两位小数";
            case 4: return "周五01:00后，跟进中或中标未签署合同的线索按打桩日期+时间周期自动计算；其余按导入值保存";
            case 5: return String.join("、", CYCLE_DAYS) + "之一；周五01:00后，跟进中或中标未签署合同的线索按当前节点自动计算；其余按导入值保存";
            case 6: return "周五01:00后，跟进中或中标未签署合同的线索按当前日期是否严格晚于应完成时间自动计算；其余按导入值保存";
            case 7: case 8: case 9: return "是否需要变更为“是”时必填";
            case 10: return String.join("、", STAGES) + "之一";
            case 12: return String.join("、", STAKE_STATUSES) + "之一";
            case 13: return "是或否";
            case 15: return String.join("、", FIVE_STAKES) + "之一";
            case 18: case 19: case 20: return "是或否；提交本周数据前必填";
            case 21: return String.join("、", STATUS_CATEGORIES) + "之一";
            case 23: return "导入时可留空，提交本周数据前必填";
            case 26: return "按文本填写的唯一业务主键；数字或科学计数格式导入时会自动转为普通文本；重复导入时覆盖该编号的其余字段";
            case 27: return "可填写一人或多人；导入时可留空，提交本周数据前必填";
            default: return DATE_COLUMNS_SET.contains(column)
                ? "填写有效日期；支持Excel日期及yyyy/MM/dd、yyyy-MM-dd等常见格式"
                : "文本，可留空";
        }
    }

    private static final Set<Integer> DATE_COLUMNS_SET = Set.of(4, 7, 11, 14, 16, 17, 25);

    private String trim(String value)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
    private String rootMessage(Exception e)
    {
        return CrmImportUtils.toFriendlyImportMsg(e);
    }
}
