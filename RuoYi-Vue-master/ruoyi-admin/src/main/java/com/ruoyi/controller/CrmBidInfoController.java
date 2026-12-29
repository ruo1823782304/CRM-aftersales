package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import com.ruoyi.system.utils.CrmRecordSort;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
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
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmBidInfo;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmBidInfoService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/** 中标信息接口。 */
@RestController
@RequestMapping("/crm/bidInfo")
public class CrmBidInfoController extends BaseController
{
    static final String[] CURRENT_HEADERS = {
        "中标时间", "中标日期", "客户名称", "线索编号", "线索名称", "客户关系责任人", "中标金额（元）",
        "合同是否已签署", "合同编号", "合同签署日期", "产品名称", "前后期状态"
    };
    static final String[] HISTORY_HEADERS = {
        "客户名称", "线索编号", "线索中标日期", "线索中标金额（系统数据-金额）", "客户关系责任人",
        "合同是否已签署", "合同编号", "合同签署日期", "产品名称", "前后期状态"
    };
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired private ICrmBidInfoService service;
    @Autowired private CrmCustomerMapper customerMapper;
    @Autowired private SysUserMapper userMapper;

    @PreAuthorize("@ss.hasPermi('system:bidInfo:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmBidInfo query)
    {
        ensurePageAccess();
        applyTeamLeadScope(query);
        CrmRecordSort.startPage("bidInfo");
        return getDataTable(service.selectList(query));
    }

    @PreAuthorize("T(com.ruoyi.system.utils.CrmRoleLevelUtils).canSystemSettings()")
    @GetMapping("/reconciliation")
    public AjaxResult reconciliation()
    {
        CrmBidInfo query = new CrmBidInfo(); applyTeamLeadScope(query);
        return success(service.reconcileLeads(query));
    }

    @PreAuthorize("T(com.ruoyi.system.utils.CrmRoleLevelUtils).canSystemSettings()")
    @GetMapping("/signedReconciliation")
    public AjaxResult signedReconciliation()
    {
        return success(service.reconcileSignedContracts());
    }

    @PreAuthorize("@ss.hasPermi('system:bidInfo:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        ensurePageAccess();
        CrmBidInfo row = service.selectById(id);
        if (row != null && !CrmDataScopeUtils.isOperable(CrmDataScopeUtils.getBidInfoTeamLeadUserIds(),
                CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getCustomerRelationOwner())))
            throw new ServiceException("无权查看该责任人的中标信息", 403);
        return row == null ? error("数据不存在") : success(row);
    }

    @PreAuthorize("@ss.hasPermi('system:bidInfo:add')")
    @Log(title = "中标信息", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmBidInfo row)
    {
        ensurePageAccess();
        defaultOwner(row);
        return toAjax(service.insert(row));
    }

    @PreAuthorize("@ss.hasPermi('system:bidInfo:edit')")
    @Log(title = "中标信息", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmBidInfo row)
    {
        ensurePageAccess();
        CrmBidInfo existing = row.getId() == null ? null : service.selectById(row.getId());
        if (existing == null) return error("数据不存在");
        defaultOwner(row);
        row.setImportYear(existing.getImportYear());
        return toAjax(service.update(row));
    }

    @PreAuthorize("@ss.hasPermi('system:bidInfo:remove')")
    @Log(title = "中标信息", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        ensurePageAccess();
        return toAjax(service.deleteByIds(ids));
    }

    @PreAuthorize("@ss.hasPermi('system:bidInfo:export')")
    @Log(title = "中标信息", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmBidInfo query,
                       @RequestParam(required = false) String ids)
    {
        ensurePageAccess();
        if (ids != null && !ids.trim().isEmpty())
        {
            List<Long> selected = new ArrayList<>();
            for (String id : ids.split(",")) selected.add(Long.valueOf(id.trim()));
            query.getParams().put("ids", selected);
        }
        applyTeamLeadScope(query);
        CrmRecordSort.startExport("bidInfo");
        new ExcelUtil<>(CrmBidInfo.class).exportExcel(response, service.selectList(query), "中标信息");
    }

    private void applyTeamLeadScope(CrmBidInfo query)
    {
        Set<Long> ids = CrmDataScopeUtils.getBidInfoTeamLeadUserIds();
        Object scope = query.getParams().get("dataScope");
        String selected = scope == null ? "" : scope.toString();
        if ("self".equals(selected)) selected = "user:" + SecurityUtils.getUserId();
        if (selected.startsWith("user:")) ids = new HashSet<>(CrmDataScopeUtils.requestedUserIds(selected, ids));
        if (ids != null)
        {
            List<Long> userIds = new ArrayList<>(ids);
            if (userIds.isEmpty()) userIds.add(-1L);
            query.getParams().put("responsibleUserIdScope", userIds);
            List<String> names = userMapper.selectNickNamesByUserIds(userIds);
            if (!names.isEmpty()) query.getParams().put("responsibleScope", names);
            else query.getParams().put("responsibleScope", java.util.Collections.singletonList("__IMPOSSIBLE__"));
        }
    }

    /** 生成当年中标导入模板，字段与页面当前维护字段一致。 */
    @PreAuthorize("@ss.hasPermi('system:bidInfo:import')")
    @GetMapping("/template")
    public void template(HttpServletResponse response) throws Exception
    {
        ensurePageAccess();
        int year = LocalDate.now(CRM_ZONE).getYear();
        writeTemplate(response, year, CURRENT_HEADERS, false);
    }

    /** 历史中标只能使用上一自然年的扩展字段模板。 */
    @PreAuthorize("@ss.hasPermi('system:bidInfo:import')")
    @GetMapping("/historyTemplate")
    public void historyTemplate(@RequestParam(required = false) Integer year, HttpServletResponse response) throws Exception
    {
        ensurePageAccess();
        int historyYear = resolveHistoryYear(year);
        writeTemplate(response, historyYear, HISTORY_HEADERS, true);
    }

    private void writeTemplate(HttpServletResponse response, int year, String[] headers, boolean historical) throws Exception
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        String yearText = year + "年";
        String name = URLEncoder.encode(yearText + (historical ? "历史中标" : "中标信息") + "导入模板.xlsx",
            StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + name);
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = response.getOutputStream())
        {
            Sheet sheet = wb.createSheet(yearText + (historical ? "历史中标" : "中标信息"));
            Row title = sheet.createRow(0);
            title.createCell(0).setCellValue(yearText + (historical ? "历史中标明细数据" : "中标信息导入数据")
                + "（产品名称、前后期状态由已完成填报自动关联，无需填写，导入忽略）");

            CellStyle headerStyle = wb.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font bold = wb.createFont();
            bold.setBold(true);
            headerStyle.setFont(bold);

            Row header = sheet.createRow(1);
            for (int i = 0; i < headers.length; i++)
            {
                Cell cell = header.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, Math.min(40, Math.max(18, headers[i].length() * 2 + 4)) * 256);
            }
            DataFormat format = wb.createDataFormat();
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(format.getFormat("yyyy-mm-dd"));
            CellStyle amountStyle = wb.createCellStyle();
            amountStyle.setDataFormat(format.getFormat("0.00"));
            if (historical)
            {
                sheet.setDefaultColumnStyle(2, dateStyle);
                sheet.setDefaultColumnStyle(7, dateStyle);
                sheet.setDefaultColumnStyle(3, amountStyle);
            }
            else
            {
                sheet.setDefaultColumnStyle(1, dateStyle);
                sheet.setDefaultColumnStyle(9, dateStyle);
                sheet.setDefaultColumnStyle(6, amountStyle);
                DataValidationHelper helper = sheet.getDataValidationHelper();
                DataValidationConstraint constraint = helper.createExplicitListConstraint(
                    new String[] { "历史中标", "本周中标" });
                DataValidation validation = helper.createValidation(constraint,
                    new CellRangeAddressList(2, 1001, 0, 0));
                validation.createErrorBox("填写错误", "中标时间只能选择历史中标或本周中标");
                validation.setShowErrorBox(true);
                sheet.addValidationData(validation);
            }
            sheet.createFreezePane(0, 2);
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
            wb.write(out);
        }
    }

    @PreAuthorize("@ss.hasPermi('system:bidInfo:import')")
    @Log(title = "本年中标", businessType = BusinessType.IMPORT)
    @PostMapping("/import")
    public AjaxResult importCurrent(MultipartFile file) throws Exception
    {
        ensurePageAccess();
        int currentYear = LocalDate.now(CRM_ZONE).getYear();
        int successCount = 0;
        List<Map<String, Object>> failures = new ArrayList<>();
        Set<String> managedCustomers = managedCustomerNames();
        try (Workbook wb = WorkbookFactory.create(file.getInputStream()))
        {
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
            Sheet sheet = wb.getSheetAt(0);
            int headerIndex = validateCurrentHeaders(sheet);
            Map<String, Integer> columns = headerColumns(sheet.getRow(headerIndex));
            for (int i = headerIndex + 1; i <= sheet.getLastRowNum(); i++)
            {
                Row excelRow = sheet.getRow(i);
                if (blankRow(excelRow, CURRENT_HEADERS.length)) continue;
                try
                {
                    CrmBidInfo row = currentRow(excelRow);
                    readContractFields(row, excelRow, columns);
                    row.setCustomerName(resolveManagedCustomerName(row.getCustomerName(), managedCustomers));
                    service.importCurrent(row, currentYear);
                    successCount++;
                }
                catch (Exception e)
                {
                    failures.add(failure(i, e));
                }
            }
        }
        return importResult(successCount, failures);
    }

    @PreAuthorize("@ss.hasPermi('system:bidInfo:import')")
    @Log(title = "历史中标", businessType = BusinessType.IMPORT)
    @PostMapping("/historyImport")
    public AjaxResult historyImport(@RequestParam(required = false) Integer year, MultipartFile file) throws Exception
    {
        ensurePageAccess();
        int historyYear = resolveHistoryYear(year);
        int successCount = 0;
        List<Map<String, Object>> failures = new ArrayList<>();
        Set<String> managedCustomers = managedCustomerNames();
        try (Workbook wb = WorkbookFactory.create(file.getInputStream()))
        {
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
            Sheet sheet = wb.getSheetAt(0);
            Map<String, Integer> columns = validateHistoryHeaders(sheet.getRow(1));
            for (int i = 2; i <= sheet.getLastRowNum(); i++)
            {
                Row excelRow = sheet.getRow(i);
                if (blankRow(excelRow, HISTORY_HEADERS.length)) continue;
                try
                {
                    CrmBidInfo row = historyRow(excelRow, columns);
                    row.setCustomerName(resolveManagedCustomerName(row.getCustomerName(), managedCustomers));
                    service.importHistorical(row, historyYear);
                    successCount++;
                }
                catch (Exception e)
                {
                    failures.add(failure(i, e));
                }
            }
        }
        return importResult(successCount, failures);
    }

    private AjaxResult importResult(int successCount, List<Map<String, Object>> failures)
    {
        Map<String, Object> result = new HashMap<>();
        result.put("successCount", successCount);
        result.put("failCount", failures.size());
        result.put("failDetails", failures);
        return AjaxResult.success("导入完成", result);
    }

    private Map<String, Object> failure(int zeroBasedRowIndex, Exception e)
    {
        Map<String, Object> failure = new HashMap<>();
        failure.put("row", zeroBasedRowIndex + 1);
        failure.put("msg", rootMessage(e));
        return failure;
    }

    private CrmBidInfo currentRow(Row row)
    {
        CrmBidInfo result = new CrmBidInfo();
        result.setBidTimeType(text(row, 0));
        result.setBidDate(date(row, 1, "中标日期"));
        result.setCustomerName(text(row, 2));
        result.setLeadNumber(text(row, 3));
        result.setLeadName(text(row, 4));
        result.setCustomerRelationOwner(text(row, 5));
        result.setBidAmount(decimal(row, 6, "中标金额（元）"));
        return result;
    }

    CrmBidInfo historyRow(Row row, Map<String, Integer> columns)
    {
        CrmBidInfo result = new CrmBidInfo();
        result.setCustomerName(text(row, 0));
        result.setLeadNumber(text(row, 1));
        result.setBidDate(date(row, 2, "线索中标日期"));
        result.setBidAmount(decimal(row, 3, "线索中标金额（系统数据-金额）"));
        result.setCustomerRelationOwner(text(row, columns.getOrDefault("客户关系责任人", columns.get("业绩归属"))));
        readContractFields(result, row, columns);
        return result;
    }

    private void readContractFields(CrmBidInfo result, Row row, Map<String, Integer> columns)
    {
        if (columns.containsKey("合同是否已签署")) result.setContractSigned(text(row, columns.get("合同是否已签署")));
        if (columns.containsKey("合同编号")) result.setContractNo(text(row, columns.get("合同编号")));
        if (columns.containsKey("合同签署日期"))
            result.setContractSignDate(optionalDate(row, columns.get("合同签署日期"), "合同签署日期"));
    }

    int validateCurrentHeaders(Sheet sheet)
    {
        // 导出文件首行是表头，导入模板首行是标题。
        int headerIndex = CURRENT_HEADERS[0].equals(text(sheet.getRow(0), 0)) ? 0 : 1;
        Row header = sheet.getRow(headerIndex);
        validateHeaders(header, "合同是否已签署".equals(text(header, 7))
            ? ("产品名称".equals(text(header, 10)) ? CURRENT_HEADERS : Arrays.copyOf(CURRENT_HEADERS, 10))
            : Arrays.copyOf(CURRENT_HEADERS, 7));
        return headerIndex;
    }

    Map<String, Integer> validateHistoryHeaders(Row header)
    {
        Map<String, Integer> columns = headerColumns(header);
        if ("合同编号".equals(text(header, 4)) && columns.containsKey("业绩归属"))
        {
            // 旧历史模板只读取仍使用的字段，原业绩归属列作为客户关系责任人。
            validateHeaders(header, Arrays.copyOf(HISTORY_HEADERS, 4));
            if (!"合同签署日期".equals(text(header, 5)) || !"合同是否已签署".equals(text(header, 6)))
                throw new IllegalArgumentException("模板有误，请重新下载历史导入模板");
        }
        else validateHeaders(header, "产品名称".equals(text(header, 8)) ? HISTORY_HEADERS : Arrays.copyOf(HISTORY_HEADERS, 8));
        return columns;
    }

    private Map<String, Integer> headerColumns(Row header)
    {
        Map<String, Integer> columns = new HashMap<>();
        if (header != null)
            for (int i = 0; i < header.getLastCellNum(); i++) columns.putIfAbsent(text(header, i), i);
        return columns;
    }

    private void validateHeaders(Row header, String[] expectedHeaders)
    {
        if (header == null) throw new IllegalArgumentException("模板有误，请重新下载对应导入模板");
        DataFormatter formatter = new DataFormatter();
        for (int i = 0; i < expectedHeaders.length; i++)
        {
            String value = formatter.formatCellValue(header.getCell(i)).trim();
            // 字段配置会将导出名称“中标金额（元）”还原为“中标金额”。
            if (!expectedHeaders[i].equals(value)
                && !("中标金额（元）".equals(expectedHeaders[i]) && "中标金额".equals(value)))
                throw new IllegalArgumentException("模板有误，第" + (i + 1) + "列应为“" + expectedHeaders[i] + "”");
        }
    }

    private void defaultOwner(CrmBidInfo row)
    {
        if (row != null && blank(row.getCustomerRelationOwner()))
            row.setCustomerRelationOwner(SecurityUtils.getLoginUser().getUser().getNickName());
    }

    private void ensurePageAccess()
    {
        if (!CrmRoleLevelUtils.isLeader())
            throw new ServiceException("中标信息页面仅对组长级以上及管理员开放");
    }

    int resolveHistoryYear(Integer requestedYear)
    {
        int previousYear = LocalDate.now(CRM_ZONE).getYear() - 1;
        if (requestedYear != null && requestedYear != previousYear)
            throw new IllegalArgumentException("历史中标只允许导入" + previousYear + "年模板");
        return previousYear;
    }

    private Set<String> managedCustomerNames()
    {
        Set<String> names = new HashSet<>();
        List<String> managed = customerMapper.selectManagedCustomerNames();
        if (managed != null) for (String name : managed)
        {
            if (name != null && !name.trim().isEmpty()) names.add(name.trim());
        }
        return names;
    }

    String resolveManagedCustomerName(String customerName, Set<String> managedCustomers)
    {
        String normalized = customerName == null ? "" : customerName.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException("客户名称不能为空");
        if (managedCustomers.contains(normalized)) return normalized;
        return com.ruoyi.system.utils.CrmCustomerNames.require(normalized);
    }

    private boolean blankRow(Row row, int columnCount)
    {
        if (row == null) return true;
        for (int i = 0; i < columnCount; i++) if (!text(row, i).isEmpty()) return false;
        return true;
    }
    private String text(Row row, int index)
    {
        if (row == null || row.getCell(index) == null) return "";
        return new DataFormatter().formatCellValue(row.getCell(index)).trim();
    }
    private Date optionalDate(Row row, int index, String label)
    {
        return CrmImportUtils.cellDate(row.getCell(index), label);
    }
    Date date(Row row, int index, String label)
    {
        Date value = CrmImportUtils.cellDate(row.getCell(index), label);
        if (value == null) throw new IllegalArgumentException("第" + (row.getRowNum() + 1) + "行「" + label + "」不能为空");
        return value;
    }
    private BigDecimal decimal(Row row, int index, String label)
    {
        String value = text(row, index).replace(",", "");
        if (value.isEmpty()) throw new IllegalArgumentException(label + "不能为空");
        try { return new BigDecimal(value); }
        catch (NumberFormatException e) { throw new IllegalArgumentException(label + "必须是有效数字"); }
    }
    private boolean blank(String value) { return value == null || value.trim().isEmpty(); }
    private String rootMessage(Exception e)
    {
        return CrmImportUtils.toFriendlyImportMsg(e);
    }
}
