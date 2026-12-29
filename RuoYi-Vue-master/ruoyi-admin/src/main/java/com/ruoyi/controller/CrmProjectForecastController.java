package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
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
import com.ruoyi.system.domain.CrmProjectForecast;
import com.ruoyi.system.service.ICrmProjectForecastService;

/** 线索动作预测接口。 */
@RestController
@RequestMapping("/crm/projectForecast")
public class CrmProjectForecastController extends BaseController
{
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern ACTION_HEADER = Pattern.compile("^(?:[1-9]|1[0-2])月份预测动作$");
    private static final String[] FIXED_HEADERS = {
        "完成情况", "线索名称", "客户名称", null, "预计行动日期",
        "行动方式", "客户方联系人", "实际完成日期", "客户经理"
    };
    private static final DataFormatter FORMATTER = new DataFormatter();

    @Autowired private ICrmProjectForecastService service;

    @PreAuthorize("@ss.hasPermi('system:projectForecast:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmProjectForecast query)
    {
        CrmRecordSort.startPage("projectForecast");
        return getDataTable(service.selectList(SecurityUtils.getUserId(), query));
    }

    @PreAuthorize("@ss.hasPermi('system:projectForecast:list')")
    @GetMapping("/options")
    public AjaxResult options()
    {
        return success(service.getOptions(SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasPermi('system:projectForecast:list')")
    @GetMapping("/analysis/summary")
    public AjaxResult summary()
    {
        return success(service.getProgressSummary(SecurityUtils.getUserId()));
    }

    @PreAuthorize("@ss.hasPermi('system:projectForecast:list')")
    @GetMapping("/analysis/detail")
    public AjaxResult detail(@RequestParam String completeStatus)
    {
        return success(service.getProgressDetail(SecurityUtils.getUserId(), completeStatus));
    }

    @PreAuthorize("@ss.hasPermi('system:projectForecast:edit')")
    @Log(title = "线索动作预测", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmProjectForecast row)
    {
        return toAjax(service.updateProgress(SecurityUtils.getUserId(), row));
    }

    @PreAuthorize("@ss.hasPermi('system:projectForecast:remove')")
    @Log(title = "线索动作预测", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        return toAjax(service.deleteByIds(SecurityUtils.getUserId(), ids));
    }

    @PreAuthorize("@ss.hasPermi('system:projectForecast:import')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        service.getOptions(SecurityUtils.getUserId());
        int month = LocalDate.now(CRM_ZONE).getMonthValue();
        String[] headers = headers(month);
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        String fileName = URLEncoder.encode("线索动作预测导入模板.xlsx", StandardCharsets.UTF_8)
            .replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);

        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = response.getOutputStream())
        {
            Sheet sheet = wb.createSheet("线索动作预测");
            Row header = sheet.createRow(0);
            CellStyle headerStyle = wb.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.YELLOW.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font font = wb.createFont();
            font.setBold(true);
            headerStyle.setFont(font);

            for (int i = 0; i < headers.length; i++)
            {
                Cell cell = header.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, new int[] { 14, 28, 28, 36, 18, 18, 22, 18, 18 }[i] * 256);
            }

            DataFormat dataFormat = wb.createDataFormat();
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(dataFormat.getFormat("yyyy-mm-dd"));
            sheet.setDefaultColumnStyle(4, dateStyle);
            sheet.setDefaultColumnStyle(7, dateStyle);
            addDropdown(sheet, 0, new String[] { "待完成", "已完成", "不可完成", "逾期" });
            addDropdown(sheet, 5, new String[] { "远程-微信", "远程-电话", "现场" });
            sheet.createFreezePane(0, 1);
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
            wb.write(out);
        }
    }

    @PreAuthorize("@ss.hasPermi('system:projectForecast:import')")
    @Log(title = "线索动作预测", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(@RequestParam("file") MultipartFile file) throws Exception
    {
        if (file == null || file.isEmpty()) return error("请选择要上传的Excel文件");
        List<CrmProjectForecast> rows = new ArrayList<>();
        Set<String> clues = new HashSet<>();
        try (Workbook wb = WorkbookFactory.create(file.getInputStream()))
        {
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
            if (wb.getNumberOfSheets() == 0) return error("模板有误，请重新下载导入模板后重试");
            Sheet sheet = wb.getSheetAt(0);
            validateHeader(sheet.getRow(0));
            for (int index = 1; index <= sheet.getLastRowNum(); index++)
            {
                Row excelRow = sheet.getRow(index);
                if (excelRow == null || isBlank(excelRow)) continue;
                CrmProjectForecast row = new CrmProjectForecast();
                row.setImportRowNumber(index + 1);
                row.setCompleteStatus(cellText(excelRow, 0));
                row.setClueName(cellText(excelRow, 1));
                row.setCustomerName(cellText(excelRow, 2));
                row.setForecastAction(cellText(excelRow, 3));
                row.setPlannedActionDate(cellDate(excelRow, 4, "预计行动日期"));
                row.setActionMethod(cellText(excelRow, 5));
                row.setCustomerContact(cellText(excelRow, 6));
                row.setActualCompleteDate(cellDate(excelRow, 7, "实际完成日期"));
                row.setCustomerManager(cellText(excelRow, 8));
                String clue = row.getClueName().trim();
                if (!clue.isEmpty() && !clues.add(clue))
                    throw new ServiceException("第" + (index + 1) + "行：线索名称“" + clue + "”在导入文件中重复");
                rows.add(row);
            }
        }
        Map<String, Object> result = service.importRows(SecurityUtils.getUserId(), rows);
        return success(result);
    }

    private void validateHeader(Row header)
    {
        if (header == null) throw new ServiceException("模板有误，请重新下载导入模板后重试");
        for (int i = 0; i < FIXED_HEADERS.length; i++)
        {
            String actual = cellText(header, i);
            if (i == 3)
            {
                if (!ACTION_HEADER.matcher(actual).matches())
                    throw new ServiceException("模板有误，第4列表头应为“X月份预测动作”");
            }
            else if (!FIXED_HEADERS[i].equals(actual))
            {
                throw new ServiceException("模板有误，缺少或错位表头：“" + FIXED_HEADERS[i] + "”");
            }
        }
    }

    private String[] headers(int month)
    {
        return new String[] {
            "完成情况", "线索名称", "客户名称", month + "月份预测动作", "预计行动日期",
            "行动方式", "客户方联系人", "实际完成日期", "客户经理"
        };
    }

    private void addDropdown(Sheet sheet, int column, String[] values)
    {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidationConstraint constraint = helper.createExplicitListConstraint(values);
        DataValidation validation = helper.createValidation(constraint,
            new CellRangeAddressList(1, 1000, column, column));
        validation.setShowErrorBox(true);
        validation.createErrorBox("填写错误", "请从下拉选项中选择");
        sheet.addValidationData(validation);
    }

    private boolean isBlank(Row row)
    {
        for (int i = 0; i < FIXED_HEADERS.length; i++)
            if (!cellText(row, i).isEmpty()) return false;
        return true;
    }

    private String cellText(Row row, int column)
    {
        if (row == null) return "";
        Cell cell = row.getCell(column);
        return cell == null ? "" : FORMATTER.formatCellValue(cell).trim();
    }

    private Date cellDate(Row row, int column, String label)
    {
        return CrmImportUtils.cellDate(row == null ? null : row.getCell(column), label);
    }
}
