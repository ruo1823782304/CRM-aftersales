package com.ruoyi.system.controller;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.service.ICrmInvoiceService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 发票管理Controller
 */
@RestController
@RequestMapping("/crm/invoice")
public class CrmInvoiceController extends BaseController
{
    @Autowired
    private ICrmInvoiceService crmInvoiceService;

    /** 查询发票管理列表 */
    @PreAuthorize("@ss.hasPermi('system:invoice:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmInvoice crmInvoice)
    {
        CrmDataScopeUtils.setResponsibleScope(crmInvoice);
        applyDefaultFocusFilter(crmInvoice);
        startPage();
        List<CrmInvoice> list = crmInvoiceService.selectCrmInvoiceList(crmInvoice);
        return getDataTable(list);
    }

    /** 导出发票管理列表（ids 有值时只导出选中行） */
    @PreAuthorize("@ss.hasPermi('system:invoice:export')")
    @Log(title = "发票管理", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmInvoice crmInvoice,
                       @RequestParam(required = false) String ids)
    {
        CrmDataScopeUtils.setResponsibleScope(crmInvoice);
        applyDefaultFocusFilter(crmInvoice);
        List<CrmInvoice> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = crmInvoiceService.selectCrmInvoiceByIds(idArr);
        } else {
            list = crmInvoiceService.selectCrmInvoiceList(crmInvoice);
        }
        ExcelUtil<CrmInvoice> util = new ExcelUtil<>(CrmInvoice.class);
        util.exportExcel(response, list, "发票管理数据");
    }

    /** 下载导入模板（含下拉验证） */
    @PreAuthorize("@ss.hasPermi('system:invoice:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("开票信息导入");

        // 表头样式
        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        String[] headers = {
            "款项类型", "是否需要变更", "预计变更时间", "变更原因", "本次变更次数",
            "累积变更时间", "关注标识", "应开票时间", "客户名称", "合同编号",
            "合同名称", "第一次应开票时间", "合同金额", "回款笔次", "支付条件",
            "应付金额", "开票责任人"
        };
        int[] colWidths = {
            3000, 3500, 4000, 6000, 3500,
            4000, 3000, 4000, 4000, 4000,
            5000, 4500, 4000, 3000, 5000,
            4000, 3500
        };

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, colWidths[i]);
        }

        // 下拉验证
        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        int maxRows = 1000;

        // 款项类型 (col 0)
        addDropdown(sheet, dvHelper, new String[]{"维护", "项目尾款", "商务款", "工单", "制度包"}, 1, maxRows, 0, 0);
        // 是否需要变更 (col 1)
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 1, 1);
        // 关注标识 (col 6)
        addDropdown(sheet, dvHelper, new String[]{"未激活", "已超期", "2周", "4周", "6周", "6周以上", "已完成"}, 1, maxRows, 6, 6);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("开票信息导入模板.xlsx", "UTF-8"));
        wb.write(response.getOutputStream());
        wb.close();
    }

    /** 导入发票数据 */
    @PreAuthorize("@ss.hasPermi('system:invoice:add')")
    @Log(title = "发票管理", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Workbook wb = WorkbookFactory.create(file.getInputStream());
        Sheet sheet = wb.getSheetAt(0);

        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            wb.close();
            return AjaxResult.error("表样不一致 导入失败");
        }
        Map<String, Integer> hMap = new HashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            String h = getCellStr(headerRow, i);
            if (h != null && !h.isEmpty()) hMap.put(h, i);
        }

        // 校验表头：系统表头必须存在，否则提示表样不一致
        String[] requiredHeaders = {
            "款项类型", "是否需要变更", "预计变更时间", "变更原因", "本次变更次数",
            "累积变更时间", "关注标识", "应开票时间", "客户名称", "合同编号",
            "合同名称", "第一次应开票时间", "合同金额", "回款笔次", "支付条件",
            "应付金额", "开票责任人"
        };
        for (String rh : requiredHeaders) {
            if (!hMap.containsKey(rh)) {
                wb.close();
                return AjaxResult.error("表样不一致 导入失败");
            }
        }

        int successCount = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();

        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String customerName = getByHeaders(row, hMap, "客户名称");
            if (customerName == null || customerName.isEmpty()) continue;

            try {
                CrmInvoice inv = new CrmInvoice();
                inv.setCustomerName(customerName);
                inv.setPaymentType(getByHeaders(row, hMap, "款项类型"));
                inv.setNeedChange(getByHeaders(row, hMap, "是否需要变更"));
                inv.setExpectedChangeTime(getDateByHeaders(row, hMap, "预计变更时间"));
                inv.setChangeReason(getByHeaders(row, hMap, "变更原因"));
                Integer count = getIntByHeaders(row, hMap, "本次变更次数");
                inv.setChangeCount(count);
                inv.setCumulativeChangeTime(getByHeaders(row, hMap, "累积变更时间"));
                // focus 由 service 自动计算，此处传入供参考
                inv.setFocus(getByHeaders(row, hMap, "关注标识"));
                inv.setInvoiceDueDate(getDateByHeaders(row, hMap, "应开票时间"));
                inv.setContractNo(getByHeaders(row, hMap, "合同编号"));
                inv.setContractName(getByHeaders(row, hMap, "合同名称"));
                inv.setFirstInvoiceTime(getDateByHeaders(row, hMap, "第一次应开票时间"));
                inv.setContractAmount(getDecimalByHeaders(row, hMap, "合同金额"));
                inv.setPaymentRound(getByHeaders(row, hMap, "回款笔次"));
                inv.setPaymentCondition(getByHeaders(row, hMap, "支付条件"));
                inv.setAmount(getDecimalByHeaders(row, hMap, "应付金额"));
                inv.setResponsible(getByHeaders(row, hMap, "开票责任人", "负责人"));

                crmInvoiceService.upsertCrmInvoice(inv);
                successCount++;
            } catch (Exception e) {
                Map<String, Object> fail = new HashMap<>();
                fail.put("row", i + 1);
                fail.put("msg", e.getMessage());
                failDetails.add(fail);
            }
        }
        wb.close();

        Map<String, Object> resultData = new HashMap<>();
        resultData.put("successCount", successCount);
        resultData.put("failCount", failDetails.size());
        resultData.put("failDetails", failDetails);
        return AjaxResult.success("导入完成", resultData);
    }

    /** 获取发票管理详细信息 */
    @PreAuthorize("@ss.hasPermi('system:invoice:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        return success(crmInvoiceService.selectCrmInvoiceById(id));
    }

    /** 新增发票管理 */
    @PreAuthorize("@ss.hasPermi('system:invoice:add')")
    @Log(title = "发票管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmInvoice crmInvoice)
    {
        return toAjax(crmInvoiceService.insertCrmInvoice(crmInvoice));
    }

    /** 修改发票管理 */
    @PreAuthorize("@ss.hasPermi('system:invoice:edit')")
    @Log(title = "发票管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmInvoice crmInvoice)
    {
        return toAjax(crmInvoiceService.updateCrmInvoice(crmInvoice));
    }

    /** 删除发票管理 */
    @PreAuthorize("@ss.hasPermi('system:invoice:remove')")
    @Log(title = "发票管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        return toAjax(crmInvoiceService.deleteCrmInvoiceByIds(ids));
    }

    /** 刷新所有发票关注标识 */
    @PreAuthorize("@ss.hasPermi('system:invoice:list')")
    @GetMapping("/refreshFocus")
    public AjaxResult refreshFocus()
    {
        crmInvoiceService.refreshFocusAll();
        return success("发票关注标识已刷新");
    }

    private void applyDefaultFocusFilter(CrmInvoice crmInvoice)
    {
        if (crmInvoice.getFocus() == null || crmInvoice.getFocus().trim().isEmpty()) {
            crmInvoice.getParams().put("hideInactiveCompleted", true);
        }
    }

    // ===================== Excel 辅助方法 =====================

    private void addDropdown(XSSFSheet sheet, XSSFDataValidationHelper dvHelper,
            String[] options, int firstRow, int lastRow, int firstCol, int lastCol)
    {
        XSSFDataValidationConstraint constraint = (XSSFDataValidationConstraint)
                dvHelper.createExplicitListConstraint(options);
        CellRangeAddressList range = new CellRangeAddressList(firstRow, lastRow, firstCol, lastCol);
        XSSFDataValidation validation = (XSSFDataValidation) dvHelper.createValidation(constraint, range);
        validation.setShowErrorBox(true);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validation.createErrorBox("输入错误", "请从下拉列表中选择");
        sheet.addValidationData(validation);
    }

    private String getByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                String val = getCellStr(row, col);
                if (val != null) return val;
            }
        }
        return null;
    }

    private java.util.Date getDateByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                java.util.Date d = getCellDate(row, col);
                if (d != null) return d;
            }
        }
        return null;
    }

    private BigDecimal getDecimalByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                BigDecimal d = getCellDecimal(row, col);
                if (d != null) return d;
            }
        }
        return null;
    }

    private Integer getIntByHeaders(Row row, Map<String, Integer> hMap, String... headers)
    {
        for (String h : headers) {
            Integer col = hMap.get(h);
            if (col != null) {
                Cell cell = row.getCell(col);
                if (cell == null) continue;
                if (cell.getCellType() == CellType.NUMERIC) {
                    return (int) cell.getNumericCellValue();
                }
                if (cell.getCellType() == CellType.STRING) {
                    String s = cell.getStringCellValue().trim();
                    if (!s.isEmpty()) {
                        try { return Integer.parseInt(s); } catch (Exception ignored) {}
                    }
                }
            }
        }
        return null;
    }

    private String getCellStr(Row row, int col)
    {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        switch (cell.getCellType()) {
            case STRING:  return cell.getStringCellValue().trim();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return new SimpleDateFormat("yyyy-MM-dd").format(cell.getDateCellValue());
                }
                return String.valueOf((long) cell.getNumericCellValue());
            case BOOLEAN: return String.valueOf(cell.getBooleanCellValue());
            default:      return null;
        }
    }

    private java.util.Date getCellDate(Row row, int col)
    {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue();
        }
        if (cell.getCellType() == CellType.STRING) {
            String s = cell.getStringCellValue().trim();
            try { return new SimpleDateFormat("yyyy-MM-dd").parse(s); } catch (Exception ignored) {}
            try { return new SimpleDateFormat("yyyy/MM/dd").parse(s); } catch (Exception ignored) {}
        }
        return null;
    }

    private BigDecimal getCellDecimal(Row row, int col)
    {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        if (cell.getCellType() == CellType.STRING) {
            String s = cell.getStringCellValue().trim().replace(",", "");
            if (!s.isEmpty()) {
                try { return new BigDecimal(s); } catch (Exception ignored) {}
            }
        }
        return null;
    }
}
