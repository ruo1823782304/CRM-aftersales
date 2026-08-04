package com.ruoyi.system.controller;

import java.io.OutputStream;
import java.net.URLEncoder;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.DateUtil;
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
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

@RestController
@RequestMapping("/crm/businessLead")
public class CrmBusinessLeadController extends BaseController
{
    private static final String[] HEADERS = {
        "客户性质", "推广产品", "预计产出\n（金额：万元）", "应完成时间", "时间周期", "是否需要变更",
        "预计变更时间", "变更次数", "异常原因", "当前节点", "打桩日期", "打桩情况", "交流群是否回传",
        "回传日期", "五个桩子执行情况", "五个桩子打桩日期", "五个桩子review日期", "状态分类", "跟进情况说明",
        "线索状态", "线索类型", "线索分类", "客户名称", "线索区域", "业务方向", "业务条线", "线索描述",
        "产品信息", "线索名称", "登记日期", "我方参与人", "外方参与人", "外方参与人职务", "外方参与联系方式",
        "确认线索日期", "发现场景", "预计项目总监", "反馈信息", "登记人", "立项日期", "业务负责人",
        "客户关系负责人", "是否投标", "当前桩子编号", "线索编号", "冻结截止日期", "反馈频度", "后续计划说明"
    };
    private static final String[] CUSTOMER_NATURES = { "无商务客户", "责任商务客户", "新客户", "非责任商务客户" };
    private static final String[] PROMOTION_PRODUCTS = {
        "版本升级类", "新品推广类-S级金数", "新品推广类-跨模块校验", "新品推广类-NUPS金数",
        "新品推广类-其他", "新品推广类-受益所有人", "新品推广类-一表通",
        "制度升级类-26年制度升级", "制度升级类-金数数据质量管理"
    };
    private static final String[] STAGES = { "立项", "交流", "预算", "报价", "投标", "投果-中标", "投果-败标" };
    private static final String[] FIVE_STAKES = {
        "搞清核心决策人", "搞清最主要竞争对手", "谋定更高价格方案", "谋定中标方案", "拿谋定方案去影响核心决策人"
    };
    private static final String[] STATUS_CATEGORIES = {
        "意向沟通", "方案交流", "关系建联", "需求确认", "采购竞争", "价格磋商", "预售沟通", "合同签署"
    };
    private static final String[] YES_NO = { "是", "否" };
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern DATE_TEXT_PATTERN = Pattern.compile(
        "^(\\d{4})\\s*[-/.年]\\s*(\\d{1,2})\\s*[-/.月]\\s*(\\d{1,2})\\s*日?(?:$|[ T].*)");
    @Autowired private ICrmBusinessLeadService service;

    @PreAuthorize("@ss.hasPermi('system:businessLead:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmBusinessLead query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        startPage();
        return getDataTable(service.selectList(query));
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:edit')")
    @Log(title = "线索跟进", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmBusinessLead row)
    {
        CrmBusinessLead existing = row == null || row.getId() == null ? null : service.selectById(row.getId());
        if (existing == null) return error("数据不存在");
        ensureWritable(existing);
        return toAjax(service.updateEditable(row));
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:remove')")
    @Log(title = "线索跟进", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) return error("仅admin可以删除线索跟进数据");
        return toAjax(service.deleteByIds(ids));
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
        CrmDataScopeUtils.setResponsibleScope(query, true);
        ExcelUtil<CrmBusinessLead> excel = new ExcelUtil<>(CrmBusinessLead.class);
        excel.setExportDateFormat("yyyy-MM-dd");
        excel.exportExcel(response, service.selectList(query), "线索跟进数据");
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
            CellStyle greenHeader = headerStyle(wb, IndexedColors.BRIGHT_GREEN);
            Row header = sheet.createRow(0);
            header.setHeightInPoints(36);
            for (int i = 0; i < HEADERS.length; i++)
            {
                Cell cell = header.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(i <= 1 ? orangeHeader : (i == 17 || i == 18 ? greenHeader : yellowHeader));
                sheet.setColumnWidth(i, widthFor(i) * 256);
            }
            DataFormat dataFormat = wb.createDataFormat();
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(dataFormat.getFormat("yyyy-mm-dd"));
            CellStyle amountStyle = wb.createCellStyle();
            amountStyle.setDataFormat(dataFormat.getFormat("0.00"));
            CellStyle integerStyle = wb.createCellStyle();
            integerStyle.setDataFormat(dataFormat.getFormat("0"));
            CellStyle textStyle = wb.createCellStyle();
            textStyle.setDataFormat(dataFormat.getFormat("@"));
            for (int r = 1; r <= 1000; r++)
            {
                Row row = sheet.createRow(r);
                for (int c = 0; c < HEADERS.length; c++)
                {
                    Cell cell = row.createCell(c);
                    if (DATE_COLUMNS_SET.contains(c)) cell.setCellStyle(dateStyle);
                    else if (c == 2) cell.setCellStyle(amountStyle);
                    else if (c == 4 || c == 7) cell.setCellStyle(integerStyle);
                    else cell.setCellStyle(textStyle);
                }
            }
            addListValidation(sheet, 0, CUSTOMER_NATURES);
            addListValidation(sheet, 1, PROMOTION_PRODUCTS);
            addListValidation(sheet, 5, YES_NO);
            addListValidation(sheet, 9, STAGES);
            addListValidation(sheet, 12, YES_NO);
            addListValidation(sheet, 14, FIVE_STAKES);
            addListValidation(sheet, 17, STATUS_CATEGORIES);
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
            for (int i = 0; i < HEADERS.length; i++)
            {
                Row row = guide.createRow(i + 1);
                row.createCell(0).setCellValue(HEADERS[i].replace("\n", ""));
                row.createCell(1).setCellValue(requiredFor(i));
                row.createCell(2).setCellValue(instructionFor(i));
            }
            guide.setColumnWidth(0, 28 * 256);
            guide.setColumnWidth(1, 14 * 256);
            guide.setColumnWidth(2, 90 * 256);
            guide.createFreezePane(0, 1);
            wb.write(out);
        }
    }

    @PreAuthorize("@ss.hasPermi('system:businessLead:import')")
    @Log(title = "线索跟进", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        validateHeaders(file);
        Set<Long> writable = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int successCount = 0;
        List<Map<String, Object>> failures = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(file.getInputStream()))
        {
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
                    if (existing != null && !CrmResponsibleUserUtils.isAnyUserInScope(
                        writable, existing.getResponsibleUserIds(), existing.getResponsibleUserId()))
                        throw new IllegalArgumentException("无权覆盖该线索编号的数据");
                    service.importUpsert(row);
                    successCount++;
                }
                catch (Exception e)
                {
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
        value.setCustomerNature(text(row, 0, formatter));
        value.setPromotionProduct(text(row, 1, formatter));
        value.setExpectedOutputAmount(decimal(row, 2, formatter, "预计产出"));
        value.setExpectedCompletionDate(date(row, 3, formatter, "应完成时间"));
        value.setCycleDays(integer(row, 4, formatter, "时间周期"));
        value.setNeedChange(text(row, 5, formatter));
        value.setExpectedChangeDate(date(row, 6, formatter, "预计变更时间"));
        value.setChangeCount(integer(row, 7, formatter, "变更次数"));
        value.setAnomalyReason(text(row, 8, formatter));
        value.setCurrentStage(text(row, 9, formatter));
        value.setStakeDate(date(row, 10, formatter, "打桩日期"));
        value.setStakeStatus(text(row, 11, formatter));
        value.setGroupChatReturned(text(row, 12, formatter));
        value.setReturnDate(date(row, 13, formatter, "回传日期"));
        value.setFiveStakeExecution(text(row, 14, formatter));
        value.setFiveStakeDate(date(row, 15, formatter, "五个桩子打桩日期"));
        value.setFiveStakeReviewDate(date(row, 16, formatter, "五个桩子review日期"));
        value.setStatusCategory(text(row, 17, formatter));
        value.setFollowUpDescription(text(row, 18, formatter));
        value.setLeadStatus(text(row, 19, formatter));
        value.setLeadType(text(row, 20, formatter));
        value.setLeadCategory(text(row, 21, formatter));
        value.setCustomerName(text(row, 22, formatter));
        value.setLeadRegion(text(row, 23, formatter));
        value.setBusinessDirection(text(row, 24, formatter));
        value.setBusinessLine(text(row, 25, formatter));
        value.setLeadDescription(text(row, 26, formatter));
        value.setProductInfo(text(row, 27, formatter));
        value.setLeadName(text(row, 28, formatter));
        value.setRegistrationDate(date(row, 29, formatter, "登记日期"));
        value.setOurParticipants(text(row, 30, formatter));
        value.setExternalParticipants(text(row, 31, formatter));
        value.setExternalParticipantTitles(text(row, 32, formatter));
        value.setExternalContact(text(row, 33, formatter));
        value.setLeadConfirmationDate(date(row, 34, formatter, "确认线索日期"));
        value.setDiscoveryScenario(text(row, 35, formatter));
        value.setExpectedProjectDirector(text(row, 36, formatter));
        value.setFeedbackInfo(text(row, 37, formatter));
        value.setRegistrant(text(row, 38, formatter));
        value.setProjectApprovalDate(date(row, 39, formatter, "立项日期"));
        value.setBusinessOwner(text(row, 40, formatter));
        value.setCustomerRelationOwner(text(row, 41, formatter));
        value.setBidFlag(text(row, 42, formatter));
        value.setCurrentStakeNumber(text(row, 43, formatter));
        value.setLeadNumber(text(row, 44, formatter));
        value.setFreezeDeadline(date(row, 45, formatter, "冻结截止日期"));
        value.setFeedbackFrequency(text(row, 46, formatter));
        value.setFollowUpPlan(text(row, 47, formatter));
        return value;
    }

    private String text(Row row, int column, DataFormatter formatter)
    {
        Cell cell = row.getCell(column);
        if (cell == null) return null;
        String value = formatter.formatCellValue(cell).trim();
        return value.isEmpty() ? null : value;
    }

    private BigDecimal decimal(Row row, int column, DataFormatter formatter, String label)
    {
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
        Cell cell = row.getCell(column);
        String value = text(row, column, formatter);
        if (value == null) return null;
        try
        {
            org.apache.poi.ss.usermodel.CellType cellType = cell.getCellType();
            if (cellType == org.apache.poi.ss.usermodel.CellType.NUMERIC
                || (cellType == org.apache.poi.ss.usermodel.CellType.FORMULA
                    && cell.getCachedFormulaResultType() == org.apache.poi.ss.usermodel.CellType.NUMERIC))
            {
                double serial = cell.getNumericCellValue();
                if (!DateUtil.isValidExcelDate(serial)) throw new IllegalArgumentException();
                java.util.Date excelDate = DateUtil.getJavaDate(serial, java.util.TimeZone.getTimeZone("Asia/Shanghai"));
                LocalDate localDate = excelDate.toInstant().atZone(CRM_ZONE).toLocalDate();
                return java.sql.Date.valueOf(localDate);
            }
            String normalized = value.replace('／', '/').replace('－', '-').replace('．', '.').trim();
            if (normalized.matches("\\d{8}"))
            {
                return java.sql.Date.valueOf(LocalDate.of(
                    Integer.parseInt(normalized.substring(0, 4)),
                    Integer.parseInt(normalized.substring(4, 6)),
                    Integer.parseInt(normalized.substring(6, 8))));
            }
            Matcher matcher = DATE_TEXT_PATTERN.matcher(normalized);
            if (!matcher.matches()) throw new IllegalArgumentException();
            return java.sql.Date.valueOf(LocalDate.of(
                Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3))));
        }
        catch (Exception e)
        {
            throw new IllegalArgumentException(label + "必须为有效日期，支持Excel日期及yyyy/MM/dd、yyyy-MM-dd等常见格式");
        }
    }

    private boolean isEmptyRow(Row row, DataFormatter formatter)
    {
        if (row == null) return true;
        for (int column = 0; column < HEADERS.length; column++)
        {
            if (text(row, column, formatter) != null) return false;
        }
        return true;
    }

    private void ensureWritable(CrmBusinessLead row)
    {
        if (!CrmResponsibleUserUtils.isAnyUserInScope(CrmDataScopeUtils.getRoleTierWritableUserIds(),
            row.getResponsibleUserIds(), row.getResponsibleUserId()))
            throw new IllegalArgumentException("无权操作该客户关系负责人的数据");
    }

    private void validateHeaders(MultipartFile file) throws Exception
    {
        try (Workbook wb = WorkbookFactory.create(file.getInputStream()))
        {
            Sheet sheet = wb.getSheetAt(0);
            Row row = sheet == null ? null : sheet.getRow(0);
            DataFormatter formatter = new DataFormatter();
            validateHeaderRow(row, formatter);
        }
    }

    void validateHeaderRow(Row row, DataFormatter formatter)
    {
        if (row == null || row.getLastCellNum() != HEADERS.length)
            throw new IllegalArgumentException("模板有误，请重新下载导入模板后重试");
        for (int i = 0; i < HEADERS.length; i++)
        {
            String value = formatter.formatCellValue(row.getCell(i)).trim();
            if (!HEADERS[i].equals(value))
                throw new IllegalArgumentException("模板有误，第" + (i + 1) + "列应为“" + HEADERS[i].replace("\n", "") + "”");
        }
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
        validation.setShowErrorBox(true);
        validation.createErrorBox("填写错误", "请从下拉选项中选择");
        sheet.addValidationData(validation);
    }

    private String requiredFor(int column)
    {
        if (column == 44) return "是（导入必填）";
        if (column == 22 || column == 41) return "提交前必填";
        if (column == 6 || column == 7 || column == 8) return "提交时条件必填";
        return "否";
    }

    private String instructionFor(int column)
    {
        switch (column)
        {
            case 0: return String.join("、", CUSTOMER_NATURES) + "之一";
            case 1: return String.join("、", PROMOTION_PRODUCTS) + "之一";
            case 2: return "非负数，单位万元，最多两位小数";
            case 3: return "周五按打桩日期+时间周期自动计算；其他日期按导入值保存";
            case 4: return "周五按当前节点自动计算；其他日期按导入值保存";
            case 5: return "周五按当前日期是否严格晚于应完成时间自动计算；其他日期按导入值保存";
            case 6: case 7: case 8: return "是否需要变更为“是”时必填";
            case 9: return String.join("、", STAGES) + "之一";
            case 12: return "是或否";
            case 14: return String.join("、", FIVE_STAKES) + "之一";
            case 17: return String.join("、", STATUS_CATEGORIES) + "之一";
            case 22: return "导入时可留空，提交本周数据前必填";
            case 41: return "可填写一人或多人；导入时可留空，提交本周数据前必填";
            case 44: return "唯一业务主键；重复导入时覆盖该编号的其余字段";
            default: return DATE_COLUMNS_SET.contains(column)
                ? "填写有效日期；支持Excel日期及yyyy/MM/dd、yyyy-MM-dd等常见格式"
                : "文本，可留空";
        }
    }

    private static final Set<Integer> DATE_COLUMNS_SET = Set.of(3, 6, 10, 13, 15, 16, 29, 34, 39, 45);

    private int widthFor(int column)
    {
        if (column == 18 || column == 26 || column == 37 || column == 47) return 36;
        if (column == 22 || column == 27 || column == 28) return 28;
        return DATE_COLUMNS_SET.contains(column) ? 18 : 20;
    }

    private String trim(String value)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
    private String rootMessage(Throwable e)
    {
        Throwable current = e;
        while (current.getCause() != null) current = current.getCause();
        return current.getMessage() == null ? "导入失败" : current.getMessage();
    }
}
