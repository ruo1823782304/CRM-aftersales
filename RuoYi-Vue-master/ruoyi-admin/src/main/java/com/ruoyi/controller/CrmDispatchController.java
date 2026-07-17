package com.ruoyi.system.controller;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.*;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmCustomerService;
import com.ruoyi.system.domain.CrmDispatchContract;
import com.ruoyi.system.domain.CrmDispatchTask;
import com.ruoyi.system.service.ICrmCustomerServiceService;
import com.ruoyi.system.service.ICrmDispatchService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/**
 * 任务下发Controller
 */
@RestController
@RequestMapping("/crm/dispatch")
public class CrmDispatchController extends BaseController
{
    @Autowired
    private ICrmDispatchService dispatchService;

    @Autowired
    private ICrmCustomerServiceService customerServiceService;

    private static final String[] CONTRACT_HEADERS = {
        "任务名称", "关注标识", "客户经理", "客户名称", "产品模块", "是否能正常签署",
        "预计签署时间", "预计维护金额", "实际签署金额", "差异金额", "维护开始时间", "维护结束时间",
        "90D 任务是否完成", "60D 任务是否完成", "30D 任务是否完成", "0D 任务是否完成", "目前进度", "合同编号"
    };

    private static final String[] SERVICE_HEADERS = {
        "客户经理", "客户名称", "客户分级", "回访频率", "巡检频率", "问题追踪记录表", "服务报告(年)"
    };

    private int currentYear()
    {
        return Calendar.getInstance().get(Calendar.YEAR);
    }

    // ===================== 新签任务源 列表/导出 =====================

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmDispatchContract query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        startPage();
        List<CrmDispatchContract> list = dispatchService.selectContractList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:export')")
    @Log(title = "任务下发", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmDispatchContract query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        List<CrmDispatchContract> list = dispatchService.selectContractList(query);
        ExcelUtil<CrmDispatchContract> util = new ExcelUtil<>(CrmDispatchContract.class);
        util.exportExcel(response, list, "新签任务数据");
    }

    // ===================== 导入 + 分析 =====================

    @PreAuthorize("@ss.hasPermi('system:dispatch:import')")
    @Log(title = "任务下发", businessType = BusinessType.IMPORT)
    @PostMapping("/importContract")
    public AjaxResult importContract(MultipartFile file) throws Exception
    {
        Workbook wbk = WorkbookFactory.create(file.getInputStream());
        Sheet sheet = wbk.getSheetAt(0);
        Map<String, Integer> hMap = readHeader(sheet);
        if (hMap == null || !headersOk(hMap, CONTRACT_HEADERS))
        {
            wbk.close();
            return AjaxResult.error("模板有误，请重新下载导入模板后重试");
        }

        Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        int year = currentYear();
        int skipNoPermission = 0;
        String lastTaskName = "";
        List<CrmDispatchContract> rows = new ArrayList<>();

        for (int i = 1; i <= sheet.getLastRowNum(); i++)
        {
            Row row = sheet.getRow(i);
            if (row == null) continue;
            String customerName = getStr(row, hMap, "客户名称");
            String taskName = getStr(row, hMap, "任务名称");
            if (taskName != null && !taskName.isEmpty()) lastTaskName = taskName.trim();
            String effectiveTaskName = lastTaskName;
            if ((customerName == null || customerName.isEmpty()) && (effectiveTaskName == null || effectiveTaskName.isEmpty()))
                continue;

            CrmDispatchContract c = new CrmDispatchContract();
            c.setTaskName(effectiveTaskName);
            c.setFocus(getStr(row, hMap, "关注标识"));
            c.setResponsible(getStr(row, hMap, "客户经理"));
            if (operableUserIds != null)
            {
                Long uid = CrmResponsibleUserUtils.resolveUserIdByNickName(c.getResponsible());
                if (!CrmDataScopeUtils.isOperable(operableUserIds, uid)) { skipNoPermission++; continue; }
                c.setResponsibleUserId(uid);
            }
            else
            {
                c.setResponsibleUserId(CrmResponsibleUserUtils.resolveUserIdByNickName(c.getResponsible()));
            }
            c.setCustomerName(customerName);
            c.setProductMode(getStr(row, hMap, "产品模块"));
            c.setCanSign(getStr(row, hMap, "是否能正常签署"));
            c.setSignDate(getDate(row, hMap, "预计签署时间"));
            c.setEstimatedAmount(getDecimal(row, hMap, "预计维护金额"));
            c.setActualAmount(getDecimal(row, hMap, "实际签署金额"));
            c.setDiffAmount(getDecimal(row, hMap, "差异金额"));
            c.setMaintainStart(getDate(row, hMap, "维护开始时间"));
            c.setMaintainEnd(getDate(row, hMap, "维护结束时间"));
            c.setTask90d(getStr(row, hMap, "90D 任务是否完成"));
            c.setTask60d(getStr(row, hMap, "60D 任务是否完成"));
            c.setTask30d(getStr(row, hMap, "30D 任务是否完成"));
            c.setTask0d(getStr(row, hMap, "0D 任务是否完成"));
            c.setCurrentStatus(getStr(row, hMap, "目前进度"));
            c.setContractNo(getStr(row, hMap, "合同编号"));
            c.setTaskYear(year);
            rows.add(c);
        }
        wbk.close();

        int success = dispatchService.importContracts(rows);
        // 导入即重算节点：已填合同编号的任务自动完成签署阶段节点并清理其后续待办
        int generated = dispatchService.generateNodes(year);
        Map<String, Object> data = new HashMap<>();
        data.put("successCount", success);
        data.put("skipCount", skipNoPermission);
        data.put("generatedCount", generated);
        data.put("analysis", dispatchService.analysis(year));
        return AjaxResult.success("导入完成", data);
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:import')")
    @Log(title = "任务下发", businessType = BusinessType.IMPORT)
    @PostMapping("/importService")
    public AjaxResult importService(MultipartFile file) throws Exception
    {
        Workbook wbk = WorkbookFactory.create(file.getInputStream());
        Sheet sheet = wbk.getSheetAt(0);
        Map<String, Integer> hMap = readHeader(sheet);
        if (hMap == null || !headersOk(hMap, SERVICE_HEADERS))
        {
            wbk.close();
            return AjaxResult.error("模板有误，请重新下载导入模板后重试");
        }

        Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        int year = currentYear();
        int skipNoPermission = 0, success = 0;
        Set<Long> importedServiceIds = new LinkedHashSet<>();

        for (int i = 1; i <= sheet.getLastRowNum(); i++)
        {
            Row row = sheet.getRow(i);
            if (row == null) continue;
            String customerName = getStr(row, hMap, "客户名称");
            if (customerName == null || customerName.isEmpty()) continue;

            CrmCustomerService svc = new CrmCustomerService();
            svc.setCustomerName(customerName);
            svc.setResponsible(getStr(row, hMap, "客户经理"));
            if (operableUserIds != null)
            {
                Long uid = CrmResponsibleUserUtils.resolveUserIdByNickName(svc.getResponsible());
                if (!CrmDataScopeUtils.isOperable(operableUserIds, uid)) { skipNoPermission++; continue; }
            }
            svc.setCustomerGrade(getStr(row, hMap, "客户分级"));
            svc.setVisitFreq(getInt(row, hMap, "回访频率"));
            svc.setInspectionFreq(getInt(row, hMap, "巡检频率"));
            svc.setIssueTrackingFreq(getInt(row, hMap, "问题追踪记录表"));
            svc.setServiceReportFreq(getInt(row, hMap, "服务报告(年)"));
            svc.setServiceYear(year);
            customerServiceService.upsert(svc);
            if (svc.getId() != null) importedServiceIds.add(svc.getId());
            success++;
        }
        wbk.close();

        // 与新签任务导入保持一致：导入后立即按最新源数据重算。
        // 仅刷新本次导入的客户，已处理任务保留，未处理任务删除后重新进入待下发。
        int generated = dispatchService.regenerateServiceNodes(year, importedServiceIds);
        Map<String, Object> data = new HashMap<>();
        data.put("successCount", success);
        data.put("skipCount", skipNoPermission);
        data.put("generatedCount", generated);
        data.put("analysis", dispatchService.analysis(year));
        return AjaxResult.success("导入完成", data);
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @GetMapping("/analysis")
    public AjaxResult analysis(@RequestParam(required = false) Integer year)
    {
        return success(dispatchService.analysis(year != null ? year : currentYear()));
    }

    // ===================== 节点生成 / 下发计划 =====================

    @PreAuthorize("@ss.hasPermi('system:dispatch:add')")
    @Log(title = "任务下发", businessType = BusinessType.OTHER)
    @PostMapping("/generate")
    public AjaxResult generate(@RequestParam(required = false) Integer year)
    {
        int n = dispatchService.generateNodes(year != null ? year : currentYear());
        return success("已生成/更新 " + n + " 个任务节点");
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @GetMapping("/years")
    public AjaxResult years()
    {
        return success(dispatchService.taskYearOptions());
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @GetMapping("/plan")
    public AjaxResult plan(@RequestParam(required = false) Integer year,
                           @RequestParam(required = false) String source,
                           @RequestParam(required = false) String status)
    {
        return success(dispatchService.selectPlan(year != null ? year : currentYear(), source, status));
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:edit')")
    @Log(title = "任务下发", businessType = BusinessType.OTHER)
    @PostMapping("/dispatch")
    public AjaxResult dispatch()
    {
        int n = dispatchService.dispatchNow();
        return success("已下发 " + n + " 个到期任务");
    }

    // ===================== 我的任务 / 台账 =====================

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @GetMapping("/myTasks")
    public TableDataInfo myTasks(CrmDispatchTask query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        Set<String> allowedStatuses = new HashSet<>(Arrays.asList("已超期", "即将到期", "待处理", "未触发", "已完成"));
        if (query.getBusinessStatus() == null || !allowedStatuses.contains(query.getBusinessStatus()))
        {
            query.setBusinessStatus("ACTIVE");
        }
        startPage();
        List<CrmDispatchTask> list = dispatchService.selectMyTasks(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @GetMapping("/ledger")
    public TableDataInfo ledger(CrmDispatchTask query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        query.setBusinessStatus("已完成");
        startPage();
        List<CrmDispatchTask> list = dispatchService.selectMyTasks(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:export')")
    @Log(title = "任务下发", businessType = BusinessType.EXPORT)
    @GetMapping("/exportTask")
    public void exportTask(HttpServletResponse response, CrmDispatchTask query)
    {
        CrmDataScopeUtils.setResponsibleScope(query);
        query.setBusinessStatus("已完成");
        List<CrmDispatchTask> list = dispatchService.selectMyTasks(query);
        ExcelUtil<CrmDispatchTask> util = new ExcelUtil<>(CrmDispatchTask.class);
        util.exportExcel(response, list, "任务台账数据");
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:edit')")
    @Log(title = "任务下发", businessType = BusinessType.UPDATE)
    @PutMapping("/process")
    public AjaxResult process(@RequestBody CrmDispatchTask task)
    {
        try
        {
            int n = dispatchService.processTask(task, Collections.singleton(SecurityUtils.getUserId()));
            return n > 0 ? success("处理成功") : error("任务已处理、无权处理或任务不存在");
        }
        catch (IllegalArgumentException e)
        {
            return error(e.getMessage());
        }
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:remove')")
    @Log(title = "任务下发", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        Set<Long> operableUserIds = CrmDataScopeUtils.getOperableUserIds();
        if (operableUserIds != null)
        {
            for (Long id : ids)
            {
                CrmDispatchTask t = dispatchService.selectTaskById(id);
                if (t != null && !CrmDataScopeUtils.isOperable(operableUserIds, t.getResponsibleUserId()))
                {
                    return AjaxResult.error("无权删除他人数据");
                }
            }
        }
        return toAjax(dispatchService.deleteTasks(ids));
    }

    // ===================== 登录到期弹窗 =====================

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @GetMapping("/overdueAlert")
    public AjaxResult overdueAlert()
    {
        return success(dispatchService.overdueAlert(SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @PostMapping("/overdueAlert/snooze")
    public AjaxResult snooze(@RequestBody Map<String, Object> params)
    {
        String source = String.valueOf(params.get("source"));
        int days = params.get("days") == null ? 1 : Integer.parseInt(String.valueOf(params.get("days")));
        if (days < 1) days = 1;
        if (days > 30) days = 30;
        dispatchService.snooze(SecurityUtils.getUserId(), source, days);
        return success();
    }

    // ===================== 导入模板下载 =====================

    @PreAuthorize("@ss.hasPermi('system:dispatch:list')")
    @GetMapping("/importTemplate/{type}")
    public void importTemplate(@PathVariable String type, HttpServletResponse response) throws Exception
    {
        boolean isContract = "contract".equals(type);
        String[] headers = isContract ? CONTRACT_HEADERS : SERVICE_HEADERS;
        String fileName = isContract ? "新签任务导入模板.xlsx" : "客户服务任务导入模板.xlsx";

        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet(isContract ? "新签任务导入" : "客户服务任务导入");
        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font font = wb.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(font);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++)
        {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, 4500);
        }
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment;filename=" + URLEncoder.encode(fileName, "UTF-8"));
        wb.write(response.getOutputStream());
        wb.close();
    }

    // ===================== Excel 辅助方法 =====================

    private Map<String, Integer> readHeader(Sheet sheet)
    {
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) return null;
        Map<String, Integer> hMap = new HashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++)
        {
            String h = getCellStr(headerRow, i);
            if (h != null && !h.isEmpty()) hMap.put(h, i);
        }
        return hMap;
    }

    private boolean headersOk(Map<String, Integer> hMap, String[] required)
    {
        for (String rh : required)
        {
            if (!hMap.containsKey(rh)) return false;
        }
        return true;
    }

    private String getStr(Row row, Map<String, Integer> hMap, String header)
    {
        Integer col = hMap.get(header);
        return col == null ? null : getCellStr(row, col);
    }

    private Integer getInt(Row row, Map<String, Integer> hMap, String header)
    {
        Integer col = hMap.get(header);
        if (col == null) return 0;
        Cell cell = row.getCell(col);
        if (cell == null) return 0;
        if (cell.getCellType() == CellType.NUMERIC) return (int) cell.getNumericCellValue();
        if (cell.getCellType() == CellType.STRING)
        {
            String s = cell.getStringCellValue().trim();
            if (!s.isEmpty()) { try { return Integer.parseInt(s); } catch (Exception ignored) {} }
        }
        return 0;
    }

    private BigDecimal getDecimal(Row row, Map<String, Integer> hMap, String header)
    {
        Integer col = hMap.get(header);
        if (col == null) return null;
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        try
        {
            if (cell.getCellType() == CellType.NUMERIC) return BigDecimal.valueOf(cell.getNumericCellValue());
            if (cell.getCellType() == CellType.STRING)
            {
                String s = cell.getStringCellValue().trim().replace("\t", "").replace(",", "");
                if (!s.isEmpty()) return new BigDecimal(s);
            }
        }
        catch (Exception ignored) {}
        return null;
    }

    private Date getDate(Row row, Map<String, Integer> hMap, String header)
    {
        Integer col = hMap.get(header);
        if (col == null) return null;
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        try
        {
            if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell))
            {
                return cell.getDateCellValue();
            }
            String s = getCellStr(row, col);
            if (s == null || s.isEmpty()) return null;
            s = s.trim().replace("/", "-");
            return new SimpleDateFormat("yyyy-MM-dd").parse(s);
        }
        catch (Exception ignored) {}
        return null;
    }

    private String getCellStr(Row row, int col)
    {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        switch (cell.getCellType())
        {
            case STRING:  return cell.getStringCellValue().trim();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell))
                {
                    return new SimpleDateFormat("yyyy-MM-dd").format(cell.getDateCellValue());
                }
                double d = cell.getNumericCellValue();
                if (d == Math.floor(d)) return String.valueOf((long) d);
                return String.valueOf(d);
            case BOOLEAN: return String.valueOf(cell.getBooleanCellValue());
            default:      return null;
        }
    }
}
