package com.ruoyi.system.controller;

import java.net.URLEncoder;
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
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.CrmCustomer;
import com.ruoyi.system.service.ICrmCustomerService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import java.util.Arrays;

@RestController
@RequestMapping("/crm/customer")
public class CrmCustomerController extends BaseController
{
    @Autowired
    private ICrmCustomerService crmCustomerService;

    @PreAuthorize("@ss.hasPermi('system:customer:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmCustomer crmCustomer)
    {
        startPage();
        List<CrmCustomer> list = crmCustomerService.selectCrmCustomerList(crmCustomer);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:customer:export')")
    @Log(title = "客户管理", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, CrmCustomer crmCustomer,
                       @RequestParam(required = false) String ids)
    {
        List<CrmCustomer> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = crmCustomerService.selectCrmCustomerByIds(idArr);
        } else {
            list = crmCustomerService.selectCrmCustomerList(crmCustomer);
        }
        ExcelUtil<CrmCustomer> util = new ExcelUtil<>(CrmCustomer.class);
        util.exportExcel(response, list, "客户管理数据");
    }

    @PreAuthorize("@ss.hasPermi('system:customer:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        return success(crmCustomerService.selectCrmCustomerById(id));
    }

    /** 获取所有客户名称列表（用于下拉选择） */
    @GetMapping("/names")
    public AjaxResult customerNames()
    {
        return success(crmCustomerService.selectAllCustomerNames());
    }

    @PreAuthorize("@ss.hasPermi('system:customer:add')")
    @Log(title = "客户管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmCustomer crmCustomer)
    {
        return toAjax(crmCustomerService.insertCrmCustomer(crmCustomer));
    }

    @PreAuthorize("@ss.hasPermi('system:customer:edit')")
    @Log(title = "客户管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmCustomer crmCustomer)
    {
        return toAjax(crmCustomerService.updateCrmCustomer(crmCustomer));
    }

    @PreAuthorize("@ss.hasPermi('system:customer:remove')")
    @Log(title = "客户管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        return toAjax(crmCustomerService.deleteCrmCustomerByIds(ids));
    }

    /** 下载导入模板 */
    @PreAuthorize("@ss.hasPermi('system:customer:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("客户管理导入");

        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        String[] headers = { "客户经理", "客户名称", "客户机构类型", "客户级别", "客户地区",
                "产品模块", "版本", "是否收费模块", "目前补丁", "维护开始时间", "维护结束时间", "维护金额", "备注" };
        int[] colWidths = { 3000, 6000, 3500, 3000, 4000,
                4000, 3000, 3500, 4000, 4000, 4000, 3500, 5000 };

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
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 7, 7);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("客户管理导入模板.xlsx", "UTF-8"));
        wb.write(response.getOutputStream());
        wb.close();
    }

    /** 导入客户数据 */
    @PreAuthorize("@ss.hasPermi('system:customer:add')")
    @Log(title = "客户管理", businessType = BusinessType.IMPORT)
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
            Cell cell = headerRow.getCell(i);
            if (cell != null) {
                String h = cell.getStringCellValue().trim();
                if (!h.isEmpty()) hMap.put(h, i);
            }
        }

        String[] requiredHeaders = { "客户经理", "客户名称", "客户机构类型", "客户级别", "客户地区",
                "产品模块", "版本", "是否收费模块", "目前补丁", "维护开始时间", "维护结束时间", "维护金额", "备注" };
        for (String rh : requiredHeaders) {
            if (!hMap.containsKey(rh)) {
                wb.close();
                return AjaxResult.error("表样不一致 导入失败");
            }
        }

        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd");

        int successCount = 0;
        List<Map<String, Object>> failDetails = new ArrayList<>();
        List<CrmCustomer> batch = new ArrayList<>();
        int BATCH_SIZE = 500;

        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String customerName = getCellStr(row, hMap.get("客户名称"));
            if (customerName == null || customerName.isEmpty()) continue;

            try {
                String productModule = getCellStr(row, hMap.get("产品模块"));
                if (productModule == null || productModule.isEmpty()) {
                    throw new IllegalArgumentException("产品模块不能为空，客户管理导入主键为客户名称+产品模块");
                }
                CrmCustomer c = new CrmCustomer();
                c.setCustomerManager(getCellStr(row, hMap.get("客户经理")));
                c.setCustomerName(customerName);
                c.setCustomerType(getCellStr(row, hMap.get("客户机构类型")));
                c.setCustomerLevel(getCellStr(row, hMap.get("客户级别")));
                c.setCustomerArea(getCellStr(row, hMap.get("客户地区")));
                c.setProductModule(productModule);
                c.setVersion(getCellStr(row, hMap.get("版本")));
                c.setIsPaidModule(getCellStr(row, hMap.get("是否收费模块")));
                c.setCurrentPatch(getCellStr(row, hMap.get("目前补丁")));
                String maintainStartStr = getCellStr(row, hMap.get("维护开始时间"));
                if (maintainStartStr != null && !maintainStartStr.isEmpty()) {
                    c.setMaintainStart(sdf.parse(maintainStartStr));
                }
                String maintainEndStr = getCellStr(row, hMap.get("维护结束时间"));
                if (maintainEndStr != null && !maintainEndStr.isEmpty()) {
                    c.setMaintainEnd(sdf.parse(maintainEndStr));
                }
                String amountStr = getCellStr(row, hMap.get("维护金额"));
                if (amountStr != null && !amountStr.isEmpty()) {
                    c.setMaintainAmount(new java.math.BigDecimal(amountStr));
                }
                c.setRemark(getCellStr(row, hMap.get("备注")));
                c.setStatus("0");
                batch.add(c);
                successCount++;

                if (batch.size() >= BATCH_SIZE) {
                    crmCustomerService.batchUpsertCrmCustomer(batch);
                    batch.clear();
                }
            } catch (Exception e) {
                Map<String, Object> fail = new HashMap<>();
                fail.put("row", i + 1);
                fail.put("msg", CrmImportUtils.toFriendlyImportMsg(e));
                failDetails.add(fail);
            }
        }
        // 插入剩余不足一批的记录
        if (!batch.isEmpty()) {
            crmCustomerService.batchUpsertCrmCustomer(batch);
            batch.clear();
        }
        wb.close();

        Map<String, Object> resultData = new HashMap<>();
        resultData.put("successCount", successCount);
        resultData.put("failCount", failDetails.size());
        resultData.put("failDetails", failDetails);
        return AjaxResult.success("导入完成", resultData);
    }

    private String getCellStr(Row row, Integer colIdx) {
        if (colIdx == null) return null;
        Cell cell = row.getCell(colIdx);
        if (cell == null) return null;
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue().trim();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return new java.text.SimpleDateFormat("yyyy-MM-dd").format(cell.getDateCellValue());
                }
                double d = cell.getNumericCellValue();
                if (d == Math.floor(d) && !Double.isInfinite(d)) {
                    return String.valueOf((long) d);
                }
                return String.valueOf(d);
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            case FORMULA:
                try {
                    if (DateUtil.isCellDateFormatted(cell)) {
                        return new java.text.SimpleDateFormat("yyyy-MM-dd").format(cell.getDateCellValue());
                    }
                    double dv = cell.getNumericCellValue();
                    if (dv == Math.floor(dv) && !Double.isInfinite(dv)) {
                        return String.valueOf((long) dv);
                    }
                    return String.valueOf(dv);
                } catch (Exception e) {
                    return cell.getStringCellValue().trim();
                }
            default:
                return null;
        }
    }

    private void addDropdown(XSSFSheet sheet, XSSFDataValidationHelper dvHelper,
                             String[] values, int firstRow, int lastRow, int firstCol, int lastCol) {
        XSSFDataValidationConstraint constraint = (XSSFDataValidationConstraint)
            dvHelper.createExplicitListConstraint(values);
        org.apache.poi.ss.util.CellRangeAddressList range =
            new org.apache.poi.ss.util.CellRangeAddressList(firstRow, lastRow, firstCol, lastCol);
        XSSFDataValidation validation = (XSSFDataValidation)dvHelper.createValidation(constraint, range);
        validation.setShowErrorBox(true);
        sheet.addValidationData(validation);
    }
}
