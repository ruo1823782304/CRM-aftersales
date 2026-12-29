package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmRecordSort;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import com.ruoyi.common.annotation.Excel;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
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
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.system.domain.CrmBusinessPromotion;
import com.ruoyi.system.service.ICrmBusinessPromotionService;
import com.ruoyi.system.utils.CrmBusinessPromotionPermissionUtils;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

@RestController
@RequestMapping("/crm/businessPromotion")
public class CrmBusinessPromotionController extends BaseController
{
    private static final String[] HEADERS = new ExcelUtil<>(CrmBusinessPromotion.class).getFields().stream()
        .map(field -> (Excel) field[1]).sorted(Comparator.comparingInt(Excel::sort))
        .map(Excel::name).toArray(String[]::new);
    private static final String[] FOLLOW_STATUSES = { "停止跟进", "商务跟进", "客服跟进", "已签署预售", "已签署合同" };
    private static final String[] YES_NO = { "是", "否" };

    @Autowired private ICrmBusinessPromotionService service;

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmBusinessPromotion query)
    {
        CrmBusinessPromotionPermissionUtils.applyReadScope(query);
        CrmRecordSort.startPage("businessPromotion");
        return getDataTable(service.selectList(query));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmBusinessPromotion row = findVisible(id);
        return row == null ? error("数据不存在或无查看权限") : success(row);
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:add')")
    @Log(title = "商务推广", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmBusinessPromotion row)
    {
        defaultManager(row);
        ensureWritableManager(row.getServiceManager());
        return toAjax(service.insert(row));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:edit')")
    @Log(title = "商务推广", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmBusinessPromotion row)
    {
        CrmBusinessPromotion existing = row.getId() == null ? null : service.selectById(row.getId());
        if (existing == null) return error("数据不存在");
        ensureWritable(existing.getResponsibleUserId());
        // 业务主键修改后会改变导入覆盖目标，因此所有角色编辑时均保持原值。
        row.setPublicationName(existing.getPublicationName());
        row.setCustomerName(existing.getCustomerName());
        row.setProductName(existing.getProductName());
        defaultManager(row);
        ensureWritableManager(row.getServiceManager());
        return toAjax(service.update(row));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:remove')")
    @Log(title = "商务推广", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) return error("仅admin可以删除商务推广数据");
        return toAjax(service.deleteByIds(ids));
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:export')")
    @Log(title = "商务推广", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmBusinessPromotion query,
                       @RequestParam(required = false) String ids)
    {
        if (ids != null && !ids.trim().isEmpty())
        {
            List<Long> selected = new ArrayList<>();
            for (String id : ids.split(",")) selected.add(Long.valueOf(id.trim()));
            query.getParams().put("ids", selected);
        }
        CrmBusinessPromotionPermissionUtils.applyReadScope(query);
        CrmRecordSort.startExport("businessPromotion");
        List<CrmBusinessPromotion> rows = service.selectList(query);
        new ExcelUtil<>(CrmBusinessPromotion.class).exportExcel(response, rows, "商务推广数据");
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:import')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        String fileName = URLEncoder.encode("商务推广导入模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + fileName);
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = response.getOutputStream())
        {
            Sheet sheet = wb.createSheet("商务推广");
            CellStyle headerStyle = wb.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++)
            {
                Cell cell = header.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, "进度".equals(HEADERS[i]) ? 60 * 256 : 22 * 256);
            }
            for (String date : new String[]{ "通知时间", "预计签署时间" })
                com.ruoyi.common.utils.poi.CrmExcelDates.styleColumn(sheet, Arrays.asList(HEADERS).indexOf(date), 0);
            CellStyle amountStyle = wb.createCellStyle();
            amountStyle.setDataFormat(wb.createDataFormat().getFormat("0.00"));
            for (int r = 1; r <= 1000; r++)
            {
                Row row = sheet.getRow(r);
                if (row == null) row = sheet.createRow(r);
                for (String date : new String[]{ "通知时间", "预计签署时间" })
                {
                    int column = Arrays.asList(HEADERS).indexOf(date);
                    row.createCell(column).setCellStyle(sheet.getColumnStyle(column));
                }
                for (String amount : new String[]{ "报价", "成交价" })
                    row.createCell(Arrays.asList(HEADERS).indexOf(amount)).setCellStyle(amountStyle);
            }
            addListValidation(sheet, Arrays.asList(HEADERS).indexOf("跟进状态"), FOLLOW_STATUSES);
            for (String field : new String[]{ "是否商务客户", "是否签署预售", "是否签署合同" })
                addListValidation(sheet, Arrays.asList(HEADERS).indexOf(field), YES_NO);
            DataValidationHelper helper = sheet.getDataValidationHelper();
            DataValidationConstraint progressConstraint = helper.createTextLengthConstraint(
                DataValidationConstraint.OperatorType.BETWEEN, "0", "2000");
            int progressColumn = Arrays.asList(HEADERS).indexOf("进度");
            DataValidation progressValidation = helper.createValidation(progressConstraint, new CellRangeAddressList(1, 1000, progressColumn, progressColumn));
            progressValidation.createErrorBox("填写错误", "进度填写时不能超过2000字");
            progressValidation.setShowErrorBox(true);
            sheet.addValidationData(progressValidation);
            sheet.createFreezePane(0, 1);

            Sheet guide = wb.createSheet("填写说明");
            Row guideHeader = guide.createRow(0);
            String[] guideHeaders = { "字段", "是否必填", "填写要求" };
            for (int i = 0; i < guideHeaders.length; i++)
            {
                Cell cell = guideHeader.createCell(i);
                cell.setCellValue(guideHeaders[i]);
                cell.setCellStyle(headerStyle);
            }
            String[][] instructions = {
                { "发文名称", "是", "文本；与客户名称、产品名称共同作为导入覆盖键" },
                { "客户经理", "否（提交前必填）", "留空时归属当前导入人；填写时必须是当前用户可写范围内的有效用户" },
                { "客户名称", "是", "文本；与发文名称、产品名称共同作为导入覆盖键" },
                { "产品名称", "是", "文本；与发文名称、客户名称共同作为导入覆盖键" },
                { "通知时间", "否（提交前必填）", "填写时使用有效日期，格式 yyyy-MM-dd" },
                { "跟进状态", "否（提交前必填）", "填写时为停止跟进、商务跟进、客服跟进、已签署预售、已签署合同之一" },
                { "是否商务客户", "否（提交前必填）", "填写时只能为是或否" },
                { "报价", "否", "非负人民币元，最多保留两位小数" },
                { "成交价", "否", "非负人民币元，最多保留两位小数" },
                { "是否签署预售", "否", "留空或填写是/否" },
                { "是否签署合同", "否（已签署合同提交时必填）", "留空或填写是/否；跟进状态为已签署合同时提交必须为是" },
                { "预计签署时间", "否（客服跟进提交时必填）", "跟进状态为客服跟进时，提交本周数据前必须填写；其他状态可留空" },
                { "合同编号", "否（已签署合同提交时必填）", "文本，不超过100字符；跟进状态为已签署合同时提交必须填写" },
                { "进度", "否（提交前必填）", "填写时不超过2000字" }
            };
            for (int r = 0; r < instructions.length; r++)
            {
                Row row = guide.createRow(r + 1);
                for (int c = 0; c < instructions[r].length; c++) row.createCell(c).setCellValue(instructions[r][c]);
            }
            guide.setColumnWidth(0, 22 * 256);
            guide.setColumnWidth(1, 12 * 256);
            guide.setColumnWidth(2, 72 * 256);
            guide.createFreezePane(0, 1);
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
            wb.write(out);
        }
    }

    @PreAuthorize("@ss.hasPermi('system:businessPromotion:import')")
    @Log(title = "商务推广", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        validateImport(file);
        ExcelUtil<CrmBusinessPromotion> util = new ExcelUtil<>(CrmBusinessPromotion.class);
        List<CrmBusinessPromotion> rows = util.importExcel(file.getInputStream());
        Set<Long> writable = CrmDataScopeUtils.getRoleTierWritableUserIds();
        int successCount = 0;
        List<Map<String, Object>> failures = new ArrayList<>();
        int rowIndex = 2;
        for (CrmBusinessPromotion row : rows)
        {
            try
            {
                if (isBlankRow(row)) { rowIndex++; continue; }
                defaultManager(row);
                Long managerId = CrmResponsibleUserUtils.resolveUserIdByNickName(row.getServiceManager());
                if (!CrmDataScopeUtils.isOperable(writable, managerId)) throw new IllegalArgumentException("客户经理超出当前用户可写范围");
                service.importUpsert(row);
                successCount++;
            }
            catch (Exception e)
            {
                Map<String, Object> failure = new HashMap<>();
                failure.put("row", rowIndex);
                failure.put("msg", rootMessage(e));
                failures.add(failure);
            }
            rowIndex++;
        }
        Map<String, Object> result = new HashMap<>();
        result.put("successCount", successCount);
        result.put("failCount", failures.size());
        result.put("failDetails", failures);
        return AjaxResult.success("导入完成", result);
    }

    private CrmBusinessPromotion findVisible(Long id)
    {
        CrmBusinessPromotion query = new CrmBusinessPromotion();
        query.getParams().put("ids", Arrays.asList(id));
        CrmBusinessPromotionPermissionUtils.applyReadScope(query);
        List<CrmBusinessPromotion> rows = service.selectList(query);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void ensureWritableManager(String manager)
    {
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(manager == null ? null : manager.trim());
        if (userId == null) throw new IllegalArgumentException("未找到客户经理对应的有效用户");
        ensureWritable(userId);
    }

    private void defaultManager(CrmBusinessPromotion row)
    {
        if (row != null && blank(row.getServiceManager()))
        {
            row.setServiceManager(SecurityUtils.getLoginUser().getUser().getNickName());
        }
    }

    private void ensureWritable(Long responsibleUserId)
    {
        if (!CrmDataScopeUtils.isOperable(CrmDataScopeUtils.getRoleTierWritableUserIds(), responsibleUserId))
            throw new IllegalArgumentException("无权操作该客户经理的数据");
    }

    private void validateImport(MultipartFile file) throws Exception
    {
        try (Workbook wb = WorkbookFactory.create(file.getInputStream()))
        {
            com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
            Sheet sheet = wb.getSheetAt(0);
            Row row = sheet == null ? null : sheet.getRow(0);
            DataFormatter formatter = new DataFormatter();
            if (row == null) throw new IllegalArgumentException("模板有误，请重新下载模板");
            Set<String> headers = new HashSet<>();
            for (Cell cell : row) headers.add(formatter.formatCellValue(cell).trim());
            for (String required : HEADERS)
            {
                if (!headers.contains(required)) throw new IllegalArgumentException("模板有误，缺少表头“" + required + "”");
            }
            for (Cell header : row)
                if ("预计签署时间".equals(formatter.formatCellValue(header).trim()))
                    for (Row data : sheet)
                        if (data.getRowNum() > row.getRowNum())
                            CrmImportUtils.cellDate(data.getCell(header.getColumnIndex()), "预计签署时间");
        }
    }

    private void addListValidation(Sheet sheet, int column, String[] options)
    {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidationConstraint constraint = helper.createExplicitListConstraint(options);
        DataValidation validation = helper.createValidation(constraint, new CellRangeAddressList(1, 1000, column, column));
        validation.setShowErrorBox(true);
        sheet.addValidationData(validation);
    }

    private boolean isBlankRow(CrmBusinessPromotion row)
    {
        return row == null || (blank(row.getPublicationName()) && blank(row.getServiceManager())
            && blank(row.getCustomerName()) && blank(row.getProductName()) && row.getNotificationDate() == null
            && row.getExpectedSignDate() == null && blank(row.getFollowStatus()) && blank(row.getContractNo()) && blank(row.getProgress()));
    }

    private boolean blank(String value) { return value == null || value.trim().isEmpty(); }
    private String rootMessage(Exception e)
    {
        return CrmImportUtils.toFriendlyImportMsg(e);
    }
}
