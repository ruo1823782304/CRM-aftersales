package com.ruoyi.system.controller;

import com.ruoyi.system.utils.CrmNamedDataExemption;

import com.ruoyi.system.utils.CrmRecordSort;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import com.ruoyi.system.domain.CrmIssue;
import com.ruoyi.system.service.ICrmIssueService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmFridayRefreshPolicy;

/**
 * 售后问题Controller
 */
@RestController
@RequestMapping("/crm/issue")
public class CrmIssueController extends BaseController
{
    private static final String[] IMPORT_HEADERS = {
        "异常情况", "原因", "后续计划", "问题类型",
        "跟进责任", "问题留存时间", "问题留存性质", "问题状态", "目前进度",
        "首要责任人", "问题编号", "标题", "提出时间", "问题描述",
        "分配人", "客户名称", "产品解决方案", "合同名称", "问题类别",
        "当前状态", "提出人", "分配人解决方案", "登记时间", "关闭时间",
        "解决时间", "预估工时", "登记人"
    };
    private static final String[] ANOMALY_OPTIONS = {
        "补丁未推送导致", "补丁引发问题", "补丁未按期提供", "大批量问题（同客户同产品一周内问题≥5个）",
        "售后解决的需求", "一级故障（宕机等）", "迟报漏报错报", "客诉问题", "客诉风险预警",
        "超期30天未解决", "问题挂起", "验证中问题过多（单人≥10条）", "无问题"
    };
    private static final String[] ISSUE_CATEGORY_OPTIONS = { "问题", "产品优化", "需求工单" };
    private static final String[] FOLLOW_RESPONSIBILITY_OPTIONS = { "技术支持", "客服", "产品" };
    private static final String[] ISSUE_STATUS_OPTIONS = { "待分配", "待解决", "待审核", "待验证", "审核打回到分配人", "验证打回到分配人", "关闭" };

    @Autowired(required = false)
    private com.ruoyi.system.service.CrmFieldMaintenanceService fieldMaintenance;

    @Autowired
    private ICrmIssueService issueService;

    /** 查询问题清单列表 */
    @PreAuthorize("@ss.hasPermi('system:issue:list')")
    @GetMapping("/list")
    public TableDataInfo list(CrmIssue query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startPage("issue");
        List<CrmIssue> list = issueService.selectIssueList(query);
        return getDataTable(list);
    }

    /** 获取问题详情 */
    @PreAuthorize("@ss.hasPermi('system:issue:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        CrmIssue row = issueService.selectIssueById(id);
        if (row != null) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(row.getPrimaryResponsibleUserId(), row.getPrimaryResponsible()), row.getRegistrantUserId());
        return success(row);
    }

    /** 所有登录用户均可手工新增，记录归属由服务层确定。 */
    @PreAuthorize("isAuthenticated()")
    @Log(title = "售后问题", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody CrmIssue issue)
    {
        validateImportChoice(issue.getAnomalySituation(), ANOMALY_OPTIONS, "异常情况");
        validateImportChoice(issue.getIssueCategory(), ISSUE_CATEGORY_OPTIONS, "问题类型");
        validateImportChoice(issue.getFollowResponsibility(), FOLLOW_RESPONSIBILITY_OPTIONS, "跟进责任");
        return toAjax(issueService.insertIssue(issue));
    }

    /** 修改问题 */
    @PreAuthorize("@ss.hasPermi('system:issue:edit')")
    @Log(title = "售后问题", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody CrmIssue issue)
    {
        // 写入范围校验：员工仅本人，管理层（总监/经理/组长）互相可写、不含员工
        java.util.Set<Long> writableUserIds = CrmDataScopeUtils.getRoleTierWritableUserIds();
        if (writableUserIds != null && issue.getId() != null) {
            CrmIssue cur = issueService.selectIssueById(issue.getId());
            if (cur != null
                    && !CrmDataScopeUtils.isOperable(writableUserIds, CrmNamedDataExemption.ownerId(cur.getPrimaryResponsibleUserId(), cur.getPrimaryResponsible()))
                    && !CrmDataScopeUtils.isOperable(writableUserIds, CrmNamedDataExemption.ownerId(cur.getRegistrantUserId(), cur.getRegistrant()))) {
                return AjaxResult.error("无权修改该数据");
            }
        }
        return toAjax(issueService.updateIssue(issue));
    }

    /** 快捷修改系统共享星标；服务层执行记录级权限校验。 */
    @PreAuthorize("@ss.hasPermi('system:issue:edit')")
    @PutMapping("/{id}/star")
    public AjaxResult updateStar(@PathVariable Long id, @RequestBody CrmIssue issue)
    {
        return toAjax(issueService.updateStar(id, issue.getStarred()));
    }

    /** 删除问题 */
    @PreAuthorize("@ss.hasPermi('system:issue:remove')")
    @Log(title = "售后问题", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        if (!CrmRoleLevelUtils.canDelete()) { return AjaxResult.error("无操作权限"); }
        return toAjax(issueService.deleteByIds(ids));
    }

    /** 导出 */
    @PreAuthorize("@ss.hasPermi('system:issue:export')")
    @Log(title = "售后问题", businessType = BusinessType.EXPORT)
    @GetMapping("/export")
    public void export(HttpServletResponse response, CrmIssue query,
                       @RequestParam(required = false) String ids)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        List<CrmIssue> list;
        if (ids != null && !ids.isEmpty()) {
            Long[] idArr = Arrays.stream(ids.split(","))
                    .map(s -> Long.parseLong(s.trim()))
                    .toArray(Long[]::new);
            list = issueService.selectIssueByIds(idArr);
            for (CrmIssue selected : list) CrmNamedDataExemption.checkRead(CrmNamedDataExemption.ownerId(selected.getPrimaryResponsibleUserId(), selected.getPrimaryResponsible()), selected.getRegistrantUserId());
        } else {
            CrmRecordSort.startExport("issue");
            list = issueService.selectIssueList(query);
        }
        ExcelUtil<CrmIssue> util = new ExcelUtil<>(CrmIssue.class);
        util.exportExcel(response, list, "售后问题数据");
    }

    /** 下载导入模板（含下拉验证） */
    @PreAuthorize("@ss.hasPermi('system:issue:list')")
    @GetMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response) throws Exception
    {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("售后问题导入");

        CellStyle headerStyle = wb.createCellStyle();
        headerStyle.setFillForegroundColor(IndexedColors.CORNFLOWER_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        int[] colWidths = {
            3500, 8000, 8000, 3000,
            3000, 3500, 4000, 4000, 4000,
            3000, 3500, 5000, 4000, 8000,
            3000, 5000, 5000, 6000, 3500,
            3000, 3000, 5000, 4000, 4000,
            4000, 3000, 3000
        };

        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < IMPORT_HEADERS.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(IMPORT_HEADERS[i]);
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, colWidths[i]);
        }

        XSSFDataValidationHelper dvHelper = new XSSFDataValidationHelper(sheet);
        int maxRows = 1000;

        // 异常情况
        addDropdown(sheet, dvHelper, ANOMALY_OPTIONS, 1, maxRows, 0, 0);
        // 问题类型
        addDropdown(sheet, dvHelper, ISSUE_CATEGORY_OPTIONS, 1, maxRows, 3, 3);
        // 跟进责任
        addDropdown(sheet, dvHelper, FOLLOW_RESPONSIBILITY_OPTIONS, 1, maxRows, 4, 4);
        // 问题状态
        addDropdown(sheet, dvHelper, ISSUE_STATUS_OPTIONS, 1, maxRows, 7, 7);

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition",
            "attachment;filename=" + URLEncoder.encode("售后问题导入模板.xlsx", "UTF-8"));
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.apply(wb);
        wb.write(response.getOutputStream());
        wb.close();
    }

    /**
     * 导入问题数据
     * admin 替换全系统；部门管理员替换本部门；其他用户按问题编号更新或新增。
     * 按表头名称匹配列，忽略不认识的列
     */
    @PreAuthorize("@ss.hasPermi('system:issue:add')")
    @Log(title = "售后问题", businessType = BusinessType.IMPORT)
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        LocalDate importDate = CrmFridayRefreshPolicy.today();
        boolean recalculateRetention = CrmFridayRefreshPolicy.isFriday(importDate);
        Workbook wb = WorkbookFactory.create(file.getInputStream());
        com.ruoyi.common.utils.poi.CrmFieldWorkbookHook.normalizeImport(wb);
        Sheet sheet = wb.getSheetAt(0);

        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            wb.close();
            return AjaxResult.error("Excel 格式错误：未找到表头行");
        }

        Map<String, Integer> hMap = new HashMap<>();
        for (int i = 0; i < headerRow.getLastCellNum(); i++) {
            String h = getCellStr(headerRow, i);
            if (h != null && !h.isEmpty()) hMap.put(h.trim(), i);
        }
        List<String> missingHeaders = new ArrayList<>();
        for (String header : IMPORT_HEADERS) {
            if (!hMap.containsKey(header)) missingHeaders.add(header);
        }
        if (!missingHeaders.isEmpty()) {
            wb.close();
            return AjaxResult.error("Excel 格式错误：缺少表头“" + String.join("、", missingHeaders) + "”");
        }

        List<CrmIssue> list = new ArrayList<>();
        List<Map<String, Object>> failDetails = new ArrayList<>();
        Set<String> seenNos = new HashSet<>();

        // 数据权限门禁：仅允许导入首要责任人在当前用户可写范围内的行
        // （staff=仅本人 / 管理层=本人+全部管理层、不含员工 / admin=不限）
        boolean fullImport = issueService.isFullImportUser();
        Set<Long> writableUserIds = fullImport ? null : CrmDataScopeUtils.getRoleTierWritableUserIds();
        int skipNoPermission = 0;

        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String issueNo = getByHeaders(row, hMap, "问题编号");
            String customerName = getByHeaders(row, hMap, "客户名称");
            // 编号与客户名均为空视为空白行，跳过
            if ((issueNo == null || issueNo.isEmpty()) && (customerName == null || customerName.isEmpty())) continue;

            // 问题编号必填校验
            if (issueNo == null || issueNo.isEmpty()) {
                Map<String, Object> fail = new HashMap<>();
                fail.put("row", i + 1);
                fail.put("msg", "问题编号不能为空（必填）");
                failDetails.add(fail);
                continue;
            }
            // 问题编号批次内唯一校验
            if (!seenNos.add(issueNo)) {
                Map<String, Object> fail = new HashMap<>();
                fail.put("row", i + 1);
                fail.put("msg", "问题编号重复：" + issueNo);
                failDetails.add(fail);
                continue;
            }

            try {
                CrmIssue c = new CrmIssue();
                String anomalySituation = getByHeaders(row, hMap, "异常情况");
                String issueCategory = getByHeaders(row, hMap, "问题类型");
                String followResponsibility = getByHeaders(row, hMap, "跟进责任");
                String issueStatus = getByHeaders(row, hMap, "问题状态");
                validateImportChoice(anomalySituation, ANOMALY_OPTIONS, "异常情况");
                validateImportChoice(issueCategory, ISSUE_CATEGORY_OPTIONS, "问题类型");
                validateImportChoice(followResponsibility, FOLLOW_RESPONSIBILITY_OPTIONS, "跟进责任");
                if (CrmRoleLevelUtils.isAdmin()) validateOptionalChoice(issueStatus, ISSUE_STATUS_OPTIONS, "问题状态");
                c.setAnomalySituation(anomalySituation);
                c.setCause(getByHeaders(row, hMap, "原因"));
                c.setFollowUpPlan(getByHeaders(row, hMap, "后续计划"));
                c.setIssueCategory(issueCategory);
                c.setFollowResponsibility(followResponsibility);
                if (!recalculateRetention) {
                    c.setRetainDays(getLongByHeaders(row, hMap, "问题留存时间"));
                    c.setRetainNature(getByHeaders(row, hMap, "问题留存性质"));
                }
                c.setIssueStatus(issueStatus);
                c.setCurrentProgress(getByHeaders(row, hMap, "目前进度"));
                c.setPrimaryResponsible(getByHeaders(row, hMap, "首要责任人"));
                // 首要责任人或登记人至少一人须在当前用户可写范围内，否则跳过。
                c.setRegistrant(getByHeaders(row, hMap, "登记人"));
                if (writableUserIds != null) {
                    Long respUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(c.getPrimaryResponsible());
                    Long registrantUserId = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIdByNickName(c.getRegistrant());
                    if (!CrmDataScopeUtils.isOperable(writableUserIds, respUserId)
                            && !CrmDataScopeUtils.isOperable(writableUserIds, registrantUserId)) {
                        skipNoPermission++;
                        continue;
                    }
                }
                c.setIssueNo(issueNo);
                c.setTitle(getByHeaders(row, hMap, "标题"));
                c.setSubmitTime(getDateByHeaders(row, hMap, "提出时间"));
                c.setDescription(getByHeaders(row, hMap, "问题描述"));
                c.setAssigner(getByHeaders(row, hMap, "分配人"));
                c.setCustomerName(customerName);
                c.setProductSolution(getByHeaders(row, hMap, "产品解决方案"));
                c.setContractName(getByHeaders(row, hMap, "合同名称"));
                c.setIssueType(getByHeaders(row, hMap, "问题类别"));
                c.setCurrentStatus(getByHeaders(row, hMap, "当前状态"));
                c.setSubmitter(getByHeaders(row, hMap, "提出人"));
                c.setAssignerSolution(getByHeaders(row, hMap, "分配人解决方案"));
                c.setRegisterTime(getDateByHeaders(row, hMap, "登记时间"));
                c.setCloseTime(getDateByHeaders(row, hMap, "关闭时间"));
                c.setResolveTime(getDateByHeaders(row, hMap, "解决时间", "解决时间 "));
                c.setEstimatedHours(getDecimalByHeaders(row, hMap, "预估工时"));

                // 异常情况为空保持空白，不做转换（空值=待triage，按业务规则算异常）

                list.add(c);
            } catch (Exception e) {
                Map<String, Object> fail = new HashMap<>();
                fail.put("row", i + 1);
                fail.put("msg", CrmImportUtils.toFriendlyImportMsg(e));
                failDetails.add(fail);
            }
        }
        wb.close();

        if (fullImport && !failDetails.isEmpty()) {
            Map<String, Object> first = failDetails.get(0);
            return AjaxResult.error("全量导入校验失败，未清空历史数据：共 " + failDetails.size()
                + " 条错误，第 " + first.get("row") + " 行：" + first.get("msg"), failDetails);
        }

        Map<String, Object> imp = issueService.importIssues(list, importDate);
        int inserted = (Integer) imp.get("inserted");
        @SuppressWarnings("unchecked")
        List<String> skipped = (List<String>) imp.get("skipped");

        Map<String, Object> resultData = new HashMap<>();
        resultData.put("successCount", inserted);
        resultData.put("failCount", failDetails.size());
        resultData.put("failDetails", failDetails);
        // 保留服务层兼容的跳过统计，并计入数据权限门禁跳过的行。
        resultData.put("skipCount", skipped.size() + skipNoPermission);
        resultData.put("skipDetails", skipped);
        if (skipNoPermission > 0) {
            resultData.put("skipSummary", "首要责任人和登记人均超出可写范围 " + skipNoPermission + " 条");
        }
        return AjaxResult.success("导入完成", resultData);
    }

    /** 查询所有不重复的产品解决方案（供下拉选择） */
    @GetMapping("/productSolutions")
    public AjaxResult productSolutions()
    {
        return success(issueService.selectDistinctProductSolutions());
    }

    /** 查询所有不重复的客户名称（供下拉选择） */
    @GetMapping("/customerNames")
    public AjaxResult customerNames()
    {
        return success(issueService.selectDistinctCustomerNames());
    }

    // ========== 异常相关接口 ==========

    /** 查询异常列表 */
    @PreAuthorize("@ss.hasPermi('system:issue:list')")
    @GetMapping("/anomaly/list")
    public TableDataInfo anomalyList(CrmIssue query)
    {
        CrmDataScopeUtils.setResponsibleScope(query, true);
        CrmRecordSort.startPage("issue");
        List<CrmIssue> list = issueService.selectAnomalyList(query);
        return getDataTable(list);
    }

    /** 生成异常：异常情况非'无'且未进入流程的问题置为待提交 */
    @PreAuthorize("@ss.hasPermi('system:issue:edit')")
    @Log(title = "售后问题", businessType = BusinessType.UPDATE)
    @GetMapping("/anomaly/generate")
    public AjaxResult generateAnomalies()
    {
        int count = issueService.generateAnomalies();
        return AjaxResult.success("已生成 " + count + " 条异常", count);
    }

    /** 标记异常 */
    @PreAuthorize("@ss.hasPermi('system:issue:edit')")
    @PutMapping("/anomaly/markAnomaly")
    public AjaxResult markAnomaly(@RequestBody CrmIssue issue)
    {
        CrmIssue current = issueService.selectIssueById(issue.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(current.getPrimaryResponsibleUserId(), current.getPrimaryResponsible()), current.getRegistrantUserId());
        return toAjax(issueService.markAnomaly(issue.getId(), issue.getAnomalySituation()));
    }

    /** 下属提交进度 */
    @PreAuthorize("@ss.hasPermi('system:issue:edit')")
    @PutMapping("/anomaly/progress")
    public AjaxResult submitProgress(@RequestBody CrmIssue issue)
    {
        CrmIssue current = issueService.selectIssueById(issue.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(current.getPrimaryResponsibleUserId(), current.getPrimaryResponsible()), current.getRegistrantUserId());
        return toAjax(issueService.submitProgress(issue));
    }

    /** 领导提交批注 */
    @PreAuthorize("@ss.hasPermi('system:issue:edit')")
    @PutMapping("/anomaly/note")
    public AjaxResult submitNote(@RequestBody CrmIssue issue)
    {
        CrmIssue current = issueService.selectIssueById(issue.getId());
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(current.getPrimaryResponsibleUserId(), current.getPrimaryResponsible()), current.getRegistrantUserId());
        return toAjax(issueService.submitNote(issue));
    }

    /** 下发 */
    @PreAuthorize("@ss.hasPermi('system:issue:edit')")
    @PutMapping("/anomaly/dispatch/{id}")
    public AjaxResult dispatch(@PathVariable Long id, @RequestBody CrmIssue issue)
    {
        CrmIssue current = issueService.selectIssueById(id);
        if (current == null) return error("记录不存在");
        CrmNamedDataExemption.checkManagement(CrmNamedDataExemption.ownerId(current.getPrimaryResponsibleUserId(), current.getPrimaryResponsible()), current.getRegistrantUserId());
        return toAjax(issueService.dispatch(id, issue.getLeaderNote()));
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

    private void validateImportChoice(String value, String[] options, String label)
    {
        if (fieldMaintenance != null && fieldMaintenance.validateConfiguredLabel("issue", label, value)) return;
        validateOptionalChoice(value, options, label);
    }

    static void validateOptionalChoice(String value, String[] options, String label)
    {
        if (value == null || value.trim().isEmpty()) return;
        String normalized = value.trim();
        if (!Arrays.asList(options).contains(normalized))
            throw new IllegalArgumentException("“" + label + "”值“" + normalized + "”不在模板下拉选项中");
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
                java.util.Date d = getCellDate(row, col, h);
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
                BigDecimal d = getCellDecimal(row, col, h);
                if (d != null) return d;
            }
        }
        return null;
    }

    private Long getLongByHeaders(Row row, Map<String, Integer> hMap, String header)
    {
        Integer col = hMap.get(header);
        if (col == null) return null;
        String value = getCellStr(row, col);
        if (value == null || value.trim().isEmpty()) return null;
        String normalized = value.trim();
        if (normalized.endsWith("天")) normalized = normalized.substring(0, normalized.length() - 1).trim();
        try
        {
            return new BigDecimal(normalized).longValueExact();
        }
        catch (Exception e)
        {
            throw new IllegalArgumentException("“" + header + "”必须填写整数天数，当前填写“" + value + "”");
        }
    }

    private String getCellStr(Row row, int col)
    {
        return row == null ? null : CrmImportUtils.cellText(row.getCell(col), null);
    }

    private java.util.Date getCellDate(Row row, int col, String fieldName)
    {
        return CrmImportUtils.cellDate(row.getCell(col), fieldName);
    }

    private BigDecimal getCellDecimal(Row row, int col, String fieldName)
    {
        return CrmImportUtils.cellDecimal(row.getCell(col), fieldName);
    }
}
