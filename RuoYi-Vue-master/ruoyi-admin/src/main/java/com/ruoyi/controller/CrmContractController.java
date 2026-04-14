package com.ruoyi.system.controller;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.Arrays;
import java.util.stream.Collectors;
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
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.service.ICrmContractService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;

/**
 * 合同管理Controller
 */
@RestController
@RequestMapping("/crm/contract")
public class CrmContractController extends BaseController
{
    @Autowired
    private ICrmContractService crmContractService;

    /** 查询合同管理列表 */
    @PreAuthorize("@ss.hasPermi('system:contract:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmContract crmContract)
    {
        CrmDataScopeUtils.setResponsibleScope(crmContract);
        startPage();
        List<CrmContract> list = crmContractService.selectCrmContractList(crmContract);
        return getDataTable(list);
    }

    /** 导出合同管理列表（ids 有值时只导出选中行，否则按过滤条件导出全部） */
    @PreAuthorize("@ss.hasPermi('system:contract:export')")
    @Log(title = "合同管理", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmContract crmContract,
                       @RequestParam(required = false) String ids)
    {
        CrmDataScopeUtils.setResponsibleScope(crmContract);
        List<CrmContract> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = crmContractService.selectCrmContractByIds(idArr);
        } else {
            list = crmContractService.selectCrmContractList(crmContract);
        }
        ExcelUtil<CrmContract> util = new ExcelUtil<>(CrmContract.class);
        util.exportExcel(response, list, "合同管理数据");
    }

    /** 下载导入模板（含下拉验证） */
    @PreAuthorize("@ss.hasPermi('system:contract:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("合同新签导入");

        // 表头样式
        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        // 表头与导出字段名保持一致（与 @Excel 注解同名）
        String[] headers = {
            "关注标识", "客户经理", "客户名称", "产品模块", "是否已签署",
            "预计签署时间", "预计维护金额", "实际签署金额", "差异金额",
            "维护开始时间", "维护结束时间",
            "90D 任务是否完成", "60D 任务是否完成", "30D 任务是否完成", "0D 任务是否完成",
            "目前进度", "合同编号"
        };
        int[] colWidths = {
            3000, 3000, 4000, 5000, 3500, 4000, 4000, 4000, 3500,
            4000, 4000, 5000, 5000, 5000, 5000, 4000, 4000
        };

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, colWidths[i]);
        }

        // 下拉验证（仅对明确枚举值的列加验证）
        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        int maxRows = 1000;

        addDropdown(sheet, dvHelper, new String[]{"已超期", "2周", "4周", "6周", "60天内", "90天内", "大于90天", "无需关注"}, 1, maxRows, 0, 0);
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 4, 4);
        addDropdown(sheet, dvHelper, new String[]{"是", "否"}, 1, maxRows, 11, 14);
        addDropdown(sheet, dvHelper, new String[]{"方案沟通中", "报价已提交", "合同审批中", "已通过标签", "待签约"}, 1, maxRows, 15, 15);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("合同新签导入模板.xlsx", "UTF-8"));
        wb.write(response.getOutputStream());
        wb.close();
    }

    /**
     * 导入合同数据
     * 按表头名称匹配列（与列顺序无关，兼容历史 Excel 的旧字段名）
     */
    @PreAuthorize("@ss.hasPermi('system:contract:add')")
    @Log(title = "合同管理", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        Workbook wb = WorkbookFactory.create(file.getInputStream());
        Sheet sheet = wb.getSheetAt(0);

        // 读取表头行，建立 列名→列索引 映射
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
            "关注标识", "客户经理", "客户名称", "产品模块", "是否已签署",
            "预计签署时间", "预计维护金额", "实际签署金额", "差异金额",
            "维护开始时间", "维护结束时间",
            "90D 任务是否完成", "60D 任务是否完成", "30D 任务是否完成", "0D 任务是否完成",
            "目前进度", "合同编号"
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

            // 客户名称为必填项，空行跳过
            String customerName = getByHeaders(row, hMap, "客户名称");
            if (customerName == null || customerName.isEmpty()) continue;

            try {
                CrmContract c = new CrmContract();

                // focus 由 service 层根据 maintainEnd 自动计算，此处传入供参考（会被覆盖）
                c.setFocus(getByHeaders(row, hMap, "关注标识"));
                c.setResponsible(getByHeaders(row, hMap, "客户经理", "负责人"));
                c.setCustomerName(customerName);
                c.setProductMode(getByHeaders(row, hMap, "产品模块", "产品模式"));
                c.setIsSigned(getByHeaders(row, hMap, "是否已签署"));
                c.setSignDate(getDateByHeaders(row, hMap, "预计签署时间", "预估签约时间"));
                c.setEstimatedAmount(getDecimalByHeaders(row, hMap, "预计维护金额", "预估维护数量"));
                c.setActualAmount(getDecimalByHeaders(row, hMap, "实际签署金额", "实际签约金额"));
                c.setDiffAmount(getDecimalByHeaders(row, hMap, "差异金额"));
                c.setMaintainStart(getDateByHeaders(row, hMap, "维护开始时间"));
                c.setMaintainEnd(getDateByHeaders(row, hMap, "维护结束时间"));
                c.setTask90d(getByHeaders(row, hMap, "90D 任务是否完成"));
                c.setTask60d(getByHeaders(row, hMap, "60D 任务是否完成"));
                c.setTask30d(getByHeaders(row, hMap, "30D 任务是否完成"));
                c.setTask0d(getByHeaders(row, hMap,  "0D 任务是否完成"));
                c.setCurrentStatus(getByHeaders(row, hMap, "目前进度", "目前状态"));
                c.setContractNo(getByHeaders(row, hMap, "合同编号"));

                crmContractService.upsertCrmContract(c);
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

    /** 获取合同管理详细信息 */
    @PreAuthorize("@ss.hasPermi('system:contract:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        return success(crmContractService.selectCrmContractById(id));
    }

    /** 新增合同管理 */
    @PreAuthorize("@ss.hasPermi('system:contract:add')")
    @Log(title = "合同管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmContract crmContract)
    {
        return toAjax(crmContractService.insertCrmContract(crmContract));
    }

    /** 修改合同管理 */
    @PreAuthorize("@ss.hasPermi('system:contract:edit')")
    @Log(title = "合同管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmContract crmContract)
    {
        return toAjax(crmContractService.updateCrmContract(crmContract));
    }

    /** 删除合同管理 */
    @PreAuthorize("@ss.hasPermi('system:contract:remove')")
    @Log(title = "合同管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        return toAjax(crmContractService.deleteCrmContractByIds(ids));
    }

    /** 查询所有不重复的产品模块（供下拉选择） */
    @GetMapping("/productModes")
    public AjaxResult productModes()
    {
        return success(crmContractService.selectDistinctProductModes());
    }

    /** 刷新所有合同关注标识 */
    @PreAuthorize("@ss.hasPermi('system:contract:list')")
    @GetMapping("/refreshFocus")
    public AjaxResult refreshFocus()
    {
        crmContractService.refreshFocusAll();
        return success("合同关注标识已刷新");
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

    /** 按多个候选表头名依次查找，返回第一个找到的列的值 */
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

    private String getCellStr(Row row, int col)
    {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        switch (cell.getCellType()) {
            case STRING:  return cell.getStringCellValue().trim();
            case NUMERIC: return String.valueOf((long) cell.getNumericCellValue());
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
