package com.ruoyi.system.service.impl;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.poi.CrmExcelDates;
import com.ruoyi.system.domain.CrmCompletedData;
import com.ruoyi.system.domain.CrmCompletedUpload;
import com.ruoyi.system.domain.CrmContract;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.mapper.CrmCompletedDataMapper;
import com.ruoyi.system.mapper.CrmCompletedUploadMapper;
import com.ruoyi.system.mapper.CrmContractMapper;
import com.ruoyi.system.mapper.CrmInvoiceMapper;
import com.ruoyi.system.mapper.CrmPaymentMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmCompletedTemplateConfig;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/**
 * 已完成数据Service实现
 */
@Service
public class CrmCompletedServiceImpl implements ICrmCompletedService
{
    @Autowired
    private CrmCompletedUploadMapper uploadMapper;

    @Autowired
    private CrmCompletedDataMapper dataMapper;

    @Autowired
    private CrmContractMapper contractMapper;

    @Autowired
    private CrmInvoiceMapper invoiceMapper;

    @Autowired
    private CrmPaymentMapper paymentMapper;

    @Autowired
    private SysUserMapper userMapper;

    private static final String UPLOAD_STATUS_SHARED = "共享快照";
    private static final String HISTORY_STATUS_PREFIX = "历史导入-";
    private static final String SYNC_FIELD_PAYMENT_ROUND = "回款笔次";
    private static final int FORMULA_ERROR_WARNING_LIMIT = 200;

    private static final String[] XINQIAN_SHEET_TYPES =
        { "xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce" };
    private static final String[] HISTORY_PRODUCT_HEADERS = { "合同编号", "合同名称", "实际客户名称", "客户名称",
        "一级编码", "一级名称", "产品编码", "产品名称", "前后期状态", "维护期类型", "产品模块", "产品方案金额",
        "开始日期", "结束日期", "匹配财务表", "匹配财务-市场部门", "匹配财务-责任人", "匹配财务-大客户组",
        "加工后部门", "合同大类", "签署时间" };
    private static final Set<String> HISTORY_PRODUCT_DATES = Set.of("开始日期", "结束日期", "签署时间");


    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importData(MultipartFile file, Long userId, String userName, Long deptId)
    {
        if (!CrmRoleLevelUtils.canImportCompleted())
            throw new RuntimeException("无权限：已完成数据仅组长及以上或部门管理员可导入");
        ParsedWorkbook parsed = parseWorkbook(file);
        // ponytail: 已完成导入共用一把数据库锁；导入吞吐成为瓶颈后再拆分批次/部门锁。
        uploadMapper.lockImport();
        archivePreviousYears(java.time.LocalDate.now(CrmExcelDates.ZONE).getYear());
        CrmCompletedUpload previous = uploadMapper.selectLatestCurrent();
        // 首次升级后，保留当前快照尚可追溯的最近上传来源。
        CrmCompletedUpload initial = importNotice(previous, null);
        SysUser writer = CrmRoleLevelUtils.getCurrentResolvedUser();
        boolean departmental = CrmRoleLevelUtils.isDataEntry(writer);
        boolean global = CrmRoleLevelUtils.isAdmin();
        Map<String, Object> result = departmental
            ? replaceDepartmentSnapshot(parsed, file, null)
            : global ? replaceAllCurrentSnapshots(parsed, file, userId, userName, deptId)
            : mergeCurrentSnapshot(parsed, file, userId, userName, deptId);
        result.put("importMode", departmental ? "replace_department" : global ? "replace_all" : "incremental");
        if (initial != null && initial.getCreateTime() != null) {
            initial.getParams().put("initial", true); uploadMapper.insertImportNotice(initial);
        }
        CrmCompletedUpload saved = uploadMapper.selectById(((Number) result.get("id")).longValue());
        CrmCompletedUpload notice = importNotice(saved, CrmRoleLevelUtils.getCurrentResolvedUser());
        notice.setCreateTime(new Date());
        uploadMapper.insertImportNotice(notice);
        result.put("latestImport", importNoticeInfo(notice));
        appendParseResult(result, parsed, null);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importHistoryData(MultipartFile file, Integer year, Long userId, String userName, Long deptId)
    {
        if (!CrmRoleLevelUtils.isAdmin() && !CrmRoleLevelUtils.isDataEntry(CrmRoleLevelUtils.getCurrentResolvedUser()))
            throw new RuntimeException("无权限：已完成数据仅管理员或部门管理员可导入");
        if (year == null || year < 2000 || year > 2100)
        {
            throw new RuntimeException("历史年份不正确");
        }
        String status = HISTORY_STATUS_PREFIX + year;
        ParsedWorkbook parsed = parseWorkbook(file, year);
        uploadMapper.lockImport();
        if (CrmRoleLevelUtils.isDataEntry(CrmRoleLevelUtils.getCurrentResolvedUser()))
        {
            Map<String, Object> result = replaceDepartmentSnapshot(parsed, file, status);
            result.put("importMode", "history_replace_department");
            appendParseResult(result, parsed, year);
            return result;
        }
        for (CrmCompletedUpload old : uploadMapper.selectByUploaderId(userId))
        {
            if (status.equals(old.getStatus())) dataMapper.deleteByUploadId(old.getId());
        }
        uploadMapper.deleteByUploaderIdAndStatus(userId, status);
        CrmCompletedUpload upload = createUpload(file, userId, userName, deptId, status);
        persistParsedRows(parsed, upload);

        Map<String, Object> result = baseResult(parsed);
        result.put("id", upload.getId());
        result.put("fileName", upload.getFileName());
        result.put("importMode", "history_replace");
        appendParseResult(result, parsed, year);
        return result;
    }

    private ParsedWorkbook parseWorkbook(MultipartFile file)
    {
        return parseWorkbook(file, null);
    }

    private ParsedWorkbook parseWorkbook(MultipartFile file, Integer historyYear)
    {
        ParsedWorkbook parsed = new ParsedWorkbook();
        ObjectMapper jsonMapper = new ObjectMapper();
        try (InputStream is = file.getInputStream();
             Workbook wb = new XSSFWorkbook(is))
        {
            Map<String, Sheet> sheetsByType = new LinkedHashMap<>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++)
            {
                String sheetName = wb.getSheetName(i);
                String sheetType = CrmCompletedTemplateConfig.sheetType(sheetName);
                Sheet sheet = wb.getSheetAt(i);
                Row header = sheet.getRow(0);
                boolean productHistory = historyYear != null && header != null
                    && java.util.stream.IntStream.range(0, header.getLastCellNum())
                        .anyMatch(c -> "产品方案金额".equals(getCellStringValue(header.getCell(c)))
                            || "合同大类".equals(getCellStringValue(header.getCell(c))));
                if (productHistory)
                {
                    if (!sheetsByType.isEmpty()) throw new RuntimeException("历史产品明细与标准已完成模板不能混合导入");
                    parseHistoryProductSheet(sheet, historyYear, parsed);
                }
                else if (sheetType != null)
                {
                    if (totalRows(parsed) > 0) throw new RuntimeException("历史产品明细与标准已完成模板不能混合导入");
                    if (sheetsByType.putIfAbsent(sheetType, wb.getSheetAt(i)) != null)
                    {
                        throw new RuntimeException("工作簿中存在重复业务Sheet页：" + sheetName);
                    }
                }
                else
                {
                    parsed.ignoredSheetNames.add(sheetName);
                }
            }
            if (sheetsByType.isEmpty() && totalRows(parsed) == 0)
            {
                throw new RuntimeException("未找到可导入的模板Sheet页，导入失败");
            }
            for (Map.Entry<String, Sheet> entry : sheetsByType.entrySet())
            {
                String sheetType = entry.getKey();
                Sheet sheet = entry.getValue();
                validateSheetHeaders(sheet, sheetType);
                String[] systemHeaders = CrmCompletedTemplateConfig.headers(sheetType);
                String responsibleField = CrmCompletedTemplateConfig.responsibleField(sheetType);
                Set<String> importedKeys = new HashSet<>();
                List<CrmCompletedData> rows = parsed.rowsBySheet.get(sheetType);
                for (int r = 1; r <= sheet.getLastRowNum(); r++)
                {
                    Row row = sheet.getRow(r);
                    if (row == null) continue;
                    boolean allEmpty = true;
                    Map<String, Object> rowData = new LinkedHashMap<>();
                    for (int c = 0; c < systemHeaders.length; c++)
                    {
                        Cell cell = row.getCell(c);
                        String header = systemHeaders[c];
                        String value = getCellStringValue(cell, sheet.getSheetName(), r + 1, c, header,
                                parsed.formulaErrors, parsed.formulaErrorCount);
                        if (value != null && !value.isEmpty()) allEmpty = false;
                        rowData.put(header, value);
                    }
                    if (allEmpty) continue;
                    if (isTemplateOptionLegend(sheetType, rowData)) continue;
                    normalizeAndValidateRow(sheetType, sheet.getSheetName(), r + 1, row, rowData);
                    String businessKey = CrmCompletedTemplateConfig.businessKey(sheetType, rowData);
                    if (businessKey.isEmpty())
                    {
                        throw rowError(sheet.getSheetName(), r + 1,
                                String.join("、", CrmCompletedTemplateConfig.primaryKeyFields(sheetType)), "主键字段均不能为空");
                    }
                    if (!importedKeys.add(businessKey))
                    {
                        throw rowError(sheet.getSheetName(), r + 1, "业务主键", "在本次导入中重复");
                    }
                    CrmCompletedData data = new CrmCompletedData();
                    data.setSheetType(sheetType);
                    // 解析阶段暂存 Excel 行号；持久化时会改为连续业务行号。
                    data.setRowIndex(r + 1);
                    data.setDataJson(jsonMapper.writeValueAsString(rowData));
                    String responsible = stringValue(rowData.get(responsibleField));
                    data.setResponsible(responsible);
                    if (!responsible.isEmpty())
                    {
                        SysUser owner = userMapper.selectRetainedUserByNickName(responsible);
                        if (isRetainedUser(owner)) data.setResponsibleUserId(owner.getUserId());
                    }
                    rows.add(data);
                }
            }
        }
        catch (RuntimeException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new RuntimeException("解析Excel失败: " + e.getMessage(), e);
        }
        return parsed;
    }

    /** 历史产品明细按合同大类归入现有新签表；统计、下钻继续共用标准字段。 */
    private void parseHistoryProductSheet(Sheet sheet, int year, ParsedWorkbook parsed) throws Exception
    {
        Map<String, Integer> columns = new LinkedHashMap<>();
        Row header = sheet.getRow(0);
        for (int c = 0; c < header.getLastCellNum(); c++)
        {
            String name = getCellStringValue(header.getCell(c));
            if (!name.isEmpty() && columns.putIfAbsent(name, c) != null)
                throw rowError(sheet.getSheetName(), 1, name, "表头重复");
        }
        for (String name : HISTORY_PRODUCT_HEADERS)
            if (!columns.containsKey(name)) throw rowError(sheet.getSheetName(), 1, name, "模板有误，缺少必需表头");
        ObjectMapper jsonMapper = new ObjectMapper();
        Set<String> keys = new HashSet<>();
        for (List<CrmCompletedData> existing : parsed.rowsBySheet.values())
            for (CrmCompletedData data : existing)
                keys.add(data.getSheetType() + ":" + CrmCompletedTemplateConfig.businessKey(data.getSheetType(),
                    jsonMapper.readValue(data.getDataJson(), Map.class)));
        for (int r = 1; r <= sheet.getLastRowNum(); r++)
        {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            Map<String, Object> values = new LinkedHashMap<>();
            for (String name : HISTORY_PRODUCT_HEADERS)
                values.put(name, getCellStringValue(row.getCell(columns.get(name)), sheet.getSheetName(), r + 1,
                    columns.get(name), name, parsed.formulaErrors, parsed.formulaErrorCount));
            if (values.values().stream().allMatch(value -> stringValue(value).isEmpty())) continue;
            String sheetType = switch (stringValue(values.get("合同大类"))) {
                case "标准维护" -> "xinqian_standard";
                case "商务新签" -> "xinqian_commerce";
                case "制度包" -> "xinqian_product";
                default -> throw rowError(sheet.getSheetName(), r + 1, "合同大类", "只能填写：标准维护、商务新签、制度包");
            };
            BigDecimal amount = parseAmount(stringValue(values.get("产品方案金额")));
            if (amount == null) throw rowError(sheet.getSheetName(), r + 1, "产品方案金额",
                "必须填写有效金额，原值：" + values.get("产品方案金额"));
            for (String name : HISTORY_PRODUCT_DATES)
            {
                try {
                    Date date = CrmExcelDates.read(row.getCell(columns.get(name)), name);
                    if ("签署时间".equals(name) && (date == null
                        || java.time.Instant.ofEpochMilli(date.getTime()).atZone(CrmExcelDates.ZONE).getYear() != year))
                        throw new IllegalArgumentException("必须填写" + year + "年的签署时间，原值：" + values.get(name));
                    values.put(name, date == null ? "" : java.time.format.DateTimeFormatter
                        .ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(CrmExcelDates.ZONE)
                        .format(java.time.Instant.ofEpochMilli(date.getTime())));
                } catch (IllegalArgumentException error) {
                    throw rowError(sheet.getSheetName(), r + 1, name, error.getMessage());
                }
            }
            String customer = stringValue(values.get("实际客户名称"));
            if (customer.isEmpty()) customer = stringValue(values.get("客户名称"));
            try { customer = com.ruoyi.system.utils.CrmCustomerNames.require(customer); }
            catch (com.ruoyi.common.exception.ServiceException error) { throw rowError(sheet.getSheetName(), r + 1, "客户名称", error.getMessage()); }
            values.put("实际客户名称", customer);
            values.put("客户名称", customer);
            values.put("客服专员", values.get("匹配财务-责任人"));
            values.put("xinqian_standard".equals(sheetType) ? "维护金额" : "售卖金额", amount);
            values.put("合同签署时间", values.get("签署时间"));
            values.put("维护开始日期", values.get("开始日期"));
            values.put("维护结束日期", values.get("结束日期"));
            values.put("新签性质", "xinqian_standard".equals(sheetType) ? "历史签署" : "历史签署（非本月）");
            String key = CrmCompletedTemplateConfig.businessKey(sheetType, values);
            if (key.isEmpty()) throw rowError(sheet.getSheetName(), r + 1,
                String.join("、", CrmCompletedTemplateConfig.primaryKeyFields(sheetType)), "主键字段均不能为空");
            if (!keys.add(sheetType + ":" + key)) throw rowError(sheet.getSheetName(), r + 1, "业务主键", "在本次导入中重复");
            CrmCompletedData data = new CrmCompletedData();
            data.setSheetType(sheetType);
            data.setRowIndex(r + 1);
            data.setDataJson(jsonMapper.writeValueAsString(values));
            data.setResponsible(stringValue(values.get("客服专员")));
            if (!data.getResponsible().isEmpty())
            {
                SysUser owner = userMapper.selectRetainedUserByNickName(data.getResponsible());
                if (isRetainedUser(owner)) data.setResponsibleUserId(owner.getUserId());
            }
            parsed.rowsBySheet.get(sheetType).add(data);
        }
    }

    private void validateSheetHeaders(Sheet sheet, String sheetType)
    {
        String[] systemHeaders = CrmCompletedTemplateConfig.headers(sheetType);
        Row headerRow = sheet == null ? null : sheet.getRow(0);
        if (systemHeaders == null || headerRow == null || headerRow.getLastCellNum() < systemHeaders.length)
        {
            throw new RuntimeException("工作表【" + (sheet == null ? sheetType : sheet.getSheetName()) + "】表样不一致，导入失败");
        }
        for (int c = 0; c < systemHeaders.length; c++)
        {
            if (!Objects.equals(systemHeaders[c], getCellStringValue(headerRow.getCell(c))))
            {
                throw new RuntimeException("工作表【" + sheet.getSheetName() + "】第 " + (c + 1)
                        + " 列应为【" + systemHeaders[c] + "】，表样不一致，导入失败");
            }
        }
    }

    private Map<String, Object> replaceAllCurrentSnapshots(ParsedWorkbook parsed, MultipartFile file,
                                                            Long userId, String userName, Long deptId)
    {
        for (CrmCompletedUpload old : uploadMapper.selectList(new CrmCompletedUpload()))
        {
            if (!isHistoryUpload(old)) dataMapper.deleteByUploadId(old.getId());
        }
        uploadMapper.deleteAllCurrent();
        CrmCompletedUpload upload = createUpload(file, userId, userName, deptId, UPLOAD_STATUS_SHARED);
        persistParsedRows(parsed, upload);

        Map<String, Object> result = baseResult(parsed);
        result.put("id", upload.getId());
        result.put("fileName", upload.getFileName());
        result.put("status", upload.getStatus());
        result.put("insertedRows", totalRows(parsed));
        result.put("updatedRows", 0);
        return result;
    }

    /** 整份文件先校验，再仅替换本部明细；共享批次保证管理员仍可汇总两部。 */
    private Map<String, Object> replaceDepartmentSnapshot(ParsedWorkbook parsed, MultipartFile file, String historyStatus)
    {
        SysUser writer = CrmRoleLevelUtils.getCurrentResolvedUser();
        Set<Long> owners = CrmDataScopeUtils.getBusinessUnitUserIds(writer);
        if (owners.isEmpty()) throw new RuntimeException("部门管理员必须归属客服一部或客服二部");
        for (Map.Entry<String, List<CrmCompletedData>> entry : parsed.rowsBySheet.entrySet())
            for (CrmCompletedData row : entry.getValue())
                if (row.getResponsibleUserId() == null || !owners.contains(row.getResponsibleUserId()))
                    throw rowError(CrmCompletedTemplateConfig.sheetName(entry.getKey()), row.getRowIndex(),
                        CrmCompletedTemplateConfig.responsibleField(entry.getKey()),
                        "责任人不存在、已删除或不属于本部门：" + stringValue(row.getResponsible()));

        List<CrmCompletedUpload> uploads = uploadMapper.selectList(new CrmCompletedUpload()).stream()
            .filter(item -> historyStatus == null ? !isHistoryUpload(item) : historyStatus.equals(item.getStatus())).toList();
        CrmCompletedUpload upload = uploads.isEmpty()
            ? createUpload(file, writer.getUserId(), writer.getNickName(), writer.getDeptId(),
                historyStatus == null ? UPLOAD_STATUS_SHARED : historyStatus)
            : uploads.get(0);
        for (CrmCompletedUpload old : uploads)
        {
            List<Long> ids = new ArrayList<>();
            List<CrmCompletedData> rows = dataMapper.selectByUploadId(old.getId());
            normalizeFinanceOwners(rows);
            for (CrmCompletedData row : rows)
            {
                Long owner = row.getResponsibleUserId();
                if (owner == null && !Set.of("kaipiao", "huikuan").contains(row.getSheetType()) && row.getResponsible() != null)
                {
                    SysUser resolved = userMapper.selectRetainedUserByNickName(row.getResponsible().trim());
                    if (isRetainedUser(resolved)) owner = resolved.getUserId();
                }
                if (owners.contains(owner)) ids.add(row.getId());
            }
            if (!ids.isEmpty()) dataMapper.deleteByIds(ids);
        }
        persistParsedRows(parsed, upload);
        upload.setUploaderId(writer.getUserId());
        upload.setUploaderName(writer.getNickName());
        upload.setDeptId(writer.getDeptId());
        upload.setFileName(file.getOriginalFilename());
        uploadMapper.updateSharedSnapshot(upload);
        Map<String, Object> result = baseResult(parsed);
        result.put("id", upload.getId());
        result.put("fileName", "本部门已完成数据.xlsx");
        result.put("insertedRows", totalRows(parsed));
        result.put("updatedRows", 0);
        return result;
    }

    /** 普通管理角色只按主键增量更新；先校验整份文件和旧记录归属，不删除现有数据。 */
    private Map<String, Object> mergeCurrentSnapshot(ParsedWorkbook parsed, MultipartFile file,
                                                    Long userId, String userName, Long deptId)
    {
        Set<Long> owners = CrmDataScopeUtils.getOperableUserIds();
        CrmCompletedUpload upload = uploadMapper.selectLatestCurrent();
        Map<String, CrmCompletedData> existing = new HashMap<>();
        Map<String, Integer> lastRows = new HashMap<>();
        Set<String> duplicateKeys = new HashSet<>();
        ObjectMapper json = new ObjectMapper();
        List<CrmCompletedData> existingRows = upload == null ? List.of() : dataMapper.selectByUploadId(upload.getId());
        normalizeFinanceOwners(existingRows);
        for (CrmCompletedData row : existingRows) {
            try {
                String key = row.getSheetType() + ":" + CrmCompletedTemplateConfig.businessKey(row.getSheetType(), json.readValue(row.getDataJson(), Map.class));
                if (existing.putIfAbsent(key, row) != null) duplicateKeys.add(key);
                lastRows.merge(row.getSheetType(), row.getRowIndex() == null ? 0 : row.getRowIndex(), Math::max);
            } catch (java.io.IOException e) { throw new RuntimeException("现有已完成数据格式异常，请联系管理员", e); }
        }
        for (var entry : parsed.rowsBySheet.entrySet()) for (CrmCompletedData row : entry.getValue()) {
            requireImportOwner(row, owners);
            try {
                String key = entry.getKey() + ":" + CrmCompletedTemplateConfig.businessKey(entry.getKey(), json.readValue(row.getDataJson(), Map.class));
                if (duplicateKeys.contains(key)) throw new RuntimeException("现有数据存在重复业务主键，请联系管理员核对后导入");
                CrmCompletedData old = existing.get(key);
                if (old != null) { requireImportOwner(old, owners); row.setId(old.getId()); }
            } catch (java.io.IOException e) { throw new RuntimeException("已完成数据格式异常", e); }
        }
        if (upload == null) upload = createUpload(file, userId, userName, deptId, UPLOAD_STATUS_SHARED);
        int updated = 0;
        List<CrmCompletedData> additions = new ArrayList<>();
        for (List<CrmCompletedData> rows : parsed.rowsBySheet.values()) for (CrmCompletedData row : rows) {
            if (row.getId() != null) { dataMapper.updateCrmCompletedData(row); updated++; }
            else {
                row.setUploadId(upload.getId()); row.setBatchNo(upload.getBatchNo());
                row.setRowIndex(lastRows.merge(row.getSheetType(), 1, Integer::sum));
                additions.add(row);
            }
        }
        for (int start = 0; start < additions.size(); start += 500)
            dataMapper.batchInsert(additions.subList(start, Math.min(start + 500, additions.size())));
        upload.setUploaderId(userId); upload.setUploaderName(userName); upload.setDeptId(deptId);
        upload.setFileName(file.getOriginalFilename()); uploadMapper.updateSharedSnapshot(upload);
        Map<String, Object> result = baseResult(parsed);
        result.put("id", upload.getId()); result.put("fileName", upload.getFileName());
        result.put("insertedRows", additions.size()); result.put("updatedRows", updated);
        return result;
    }

    private void requireImportOwner(CrmCompletedData row, Set<Long> owners)
    {
        Long owner = row.getResponsibleUserId();
        if (owner == null && !Set.of("kaipiao", "huikuan").contains(row.getSheetType()) && row.getResponsible() != null) {
            SysUser user = userMapper.selectRetainedUserByNickName(row.getResponsible().trim());
            if (isRetainedUser(user)) owner = user.getUserId();
        }
        if (owner == null || owners != null && !owners.contains(owner))
            throw rowError(CrmCompletedTemplateConfig.sheetName(row.getSheetType()), row.getRowIndex(),
                CrmCompletedTemplateConfig.responsibleField(row.getSheetType()), "责任人不存在或不在可导入范围：" + stringValue(row.getResponsible()));
    }

    private CrmCompletedUpload createUpload(MultipartFile file, Long userId, String userName, Long deptId, String status)
    {
        CrmCompletedUpload upload = new CrmCompletedUpload();
        upload.setUploaderId(userId);
        upload.setUploaderName(userName);
        upload.setDeptId(deptId);
        upload.setBatchNo(UUID.randomUUID().toString().replace("-", ""));
        upload.setFileName(file.getOriginalFilename());
        upload.setStatus(status);
        uploadMapper.insertCrmCompletedUpload(upload);
        return upload;
    }

    private void persistParsedRows(ParsedWorkbook parsed, CrmCompletedUpload upload)
    {
        for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
        {
            List<CrmCompletedData> batch = new ArrayList<>();
            int rowIndex = 0;
            for (CrmCompletedData data : parsed.rowsBySheet.get(sheetType))
            {
                data.setUploadId(upload.getId());
                data.setBatchNo(upload.getBatchNo());
                data.setRowIndex(++rowIndex);
                batch.add(data);
                if (batch.size() >= 500)
                {
                    dataMapper.batchInsert(batch);
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) dataMapper.batchInsert(batch);
        }
    }

    private void normalizeAndValidateRow(String sheetType, String sheetName, int rowNumber,
                                         Row excelRow, Map<String, Object> rowData)
    {
        String[] headers = CrmCompletedTemplateConfig.headers(sheetType);
        for (int c = 0; c < headers.length; c++)
        {
            String header = headers[c];
            String value = stringValue(rowData.get(header));
            if (value.isEmpty())
            {
                if (CrmCompletedTemplateConfig.isRequiredField(sheetType, header))
                {
                    throw rowError(sheetName, rowNumber, header, "不能为空");
                }
                continue;
            }

            if ("客户名称".equals(header) || "实际客户名称".equals(header))
            {
                try { rowData.put(header, com.ruoyi.system.utils.CrmCustomerNames.require(value)); }
                catch (com.ruoyi.common.exception.ServiceException error) { throw rowError(sheetName, rowNumber, header, error.getMessage()); }
            }

            List<String> options = CrmCompletedTemplateConfig.options(sheetType, header);
            if (!options.isEmpty() && !options.contains(value))
            {
                throw rowError(sheetName, rowNumber, header, "只能填写：" + String.join("、", options));
            }
            if (CrmCompletedTemplateConfig.isDateField(sheetType, header))
            {
                Cell cell = excelRow.getCell(c);
                try {
                    rowData.put(header, com.ruoyi.common.utils.poi.CrmExcelDates.format(
                        com.ruoyi.common.utils.poi.CrmExcelDates.read(cell, header)));
                } catch (IllegalArgumentException error) {
                    throw rowError(sheetName, rowNumber, header, error.getMessage());
                }
            }
        }
    }

    private boolean isTemplateOptionLegend(String sheetType, Map<String, Object> rowData)
    {
        boolean hasValue = false;
        for (Map.Entry<String, Object> entry : rowData.entrySet())
        {
            String value = stringValue(entry.getValue());
            if (value.isEmpty()) continue;
            hasValue = true;
            List<String> options = CrmCompletedTemplateConfig.options(sheetType, entry.getKey());
            if (options.isEmpty() || !options.contains(value)) return false;
        }
        return hasValue;
    }

    private RuntimeException rowError(String sheetName, int rowNumber, String field, String message)
    {
        return new RuntimeException("工作表【" + sheetName + "】第 " + rowNumber + " 行【" + field + "】" + message);
    }

    private boolean isRetainedUser(SysUser user)
    {
        return user != null && "0".equals(user.getDelFlag());
    }

    private int totalRows(ParsedWorkbook parsed)
    {
        int total = 0;
        for (List<CrmCompletedData> rows : parsed.rowsBySheet.values()) total += rows.size();
        return total;
    }

    private Map<String, Object> baseResult(ParsedWorkbook parsed)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
        {
            result.put(sheetType, parsed.rowsBySheet.get(sheetType).size());
        }
        return result;
    }

    private void appendParseResult(Map<String, Object> result, ParsedWorkbook parsed, Integer year)
    {
        result.put("year", year);
        result.put("formulaErrorCount", parsed.formulaErrorCount[0]);
        result.put("formulaErrors", parsed.formulaErrors);
        result.put("formulaErrorTruncated", parsed.formulaErrorCount[0] > parsed.formulaErrors.size());
        result.put("ignoredSheetNames", parsed.ignoredSheetNames);
    }

    private static class ParsedWorkbook
    {
        private final Map<String, List<CrmCompletedData>> rowsBySheet = new LinkedHashMap<>();
        private final List<Map<String, Object>> formulaErrors = new ArrayList<>();
        private final int[] formulaErrorCount = new int[]{0};
        private final List<String> ignoredSheetNames = new ArrayList<>();

        private ParsedWorkbook()
        {
            for (String sheetType : CrmCompletedTemplateConfig.sheetTypes())
            {
                rowsBySheet.put(sheetType, new ArrayList<>());
            }
        }
    }

    @Override
    public List<CrmCompletedUpload> getUploadList(Long userId, Long deptId)
    {
        List<CrmCompletedUpload> result = new ArrayList<>();
        // 调用方和请求中的 userId/deptId 只能缩小范围，不能绕过登录人的明细权限。
        for (CrmCompletedUpload upload : uploadMapper.selectList(new CrmCompletedUpload()))
        {
            CrmCompletedUpload visible = visibleUpload(upload);
            if (visible != null && (deptId == null || getSheetData(upload.getId(), null).stream()
                .anyMatch(row -> {
                    SysUser owner = row.getResponsibleUserId() == null ? null : userMapper.selectUserById(row.getResponsibleUserId());
                    return owner != null && Objects.equals(deptId, CrmDataScopeUtils.businessUnitDeptId(owner.getDeptId()));
                }))) result.add(visible);
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LeadContract> findLeadContracts(String keyword, boolean visibleOnly)
    {
        CrmCompletedUpload upload = getLatestCurrentUpload();
        if (upload == null) return List.of();
        Set<LeadContract> matches = new java.util.LinkedHashSet<>();
        ObjectMapper jsonMapper = new ObjectMapper();
        String term = keyword == null ? "" : keyword.trim().toLowerCase(java.util.Locale.ROOT);
        for (String sheetType : XINQIAN_SHEET_TYPES)
        {
            List<CrmCompletedData> rows = visibleOnly ? getSheetData(upload.getId(), sheetType)
                : dataMapper.selectByUploadIdAndSheet(upload.getId(), sheetType);
            for (CrmCompletedData row : rows)
            {
                if (row.getDataJson() == null || row.getDataJson().isBlank()) continue;
                Map<?, ?> data;
                try
                {
                    data = jsonMapper.readValue(row.getDataJson(), Map.class);
                }
                catch (com.fasterxml.jackson.core.JsonProcessingException e) { continue; }
                String contractNo = stringValue(data.get("合同编号"));
                String customer = pickCustomerName(sheetType, data);
                String product = CrmCompletedTemplateConfig.product(data);
                if (!contractNo.isEmpty() && !customer.isEmpty() && !product.isEmpty()
                    && contractNo.toLowerCase(java.util.Locale.ROOT).contains(term))
                    matches.add(new LeadContract(contractNo, customer, product));
            }
        }
        return List.copyOf(matches);
    }

    /** 读取和替换共用财务归属；历史客户经理冗余值不能参与财务部门判定。 */
    private void normalizeFinanceOwners(List<CrmCompletedData> rows)
    {
        ObjectMapper jsonMapper = new ObjectMapper();
        Map<String, List<Long>> financeOwners = rows.stream().anyMatch(row -> Set.of("kaipiao", "huikuan").contains(row.getSheetType()))
            ? userMapper.selectAllRetainedUserBriefs().stream().collect(java.util.stream.Collectors.groupingBy(user -> stringValue(user.get("nickName")),
                java.util.stream.Collectors.mapping(user -> ((Number)user.get("userId")).longValue(), java.util.stream.Collectors.toList())))
            : Map.of();
        for (CrmCompletedData row : rows)
        {
            if (Set.of("kaipiao", "huikuan").contains(row.getSheetType())) {
                try {
                    Map<String, Object> values = jsonMapper.readValue(row.getDataJson(), Map.class);
                    String owner = stringValue(values.get(CrmCompletedTemplateConfig.responsibleField(row.getSheetType())));
                    List<Long> users = financeOwners.getOrDefault(owner, List.of());
                    // 旧快照曾冗余客户经理；仅保留与责任人一致的已有ID，重名不新猜ID。
                    Long previousId = row.getResponsibleUserId();
                    boolean sameOwner = previousId != null && !owner.isEmpty() && owner.equals(stringValue(row.getResponsible()))
                        && users.contains(previousId);
                    row.setResponsible(owner);
                    row.setResponsibleUserId(sameOwner ? previousId : !owner.isEmpty() && users.size() == 1 ? users.get(0) : null);
                } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
                    throw new IllegalStateException("已完成数据格式异常，记录ID：" + row.getId(), error);
                }
            }
        }
    }

    @Override
    public List<CrmCompletedData> getSheetData(Long uploadId, String sheetType)
    {
        List<CrmCompletedData> rows = sheetType == null ? dataMapper.selectByUploadId(uploadId)
            : dataMapper.selectByUploadIdAndSheet(uploadId, sheetType);
        ObjectMapper jsonMapper = new ObjectMapper();
        int businessYear = CrmCompletedTemplateConfig.snapshotYear(uploadMapper.selectById(uploadId));
        normalizeFinanceOwners(rows);
        for (CrmCompletedData row : rows)
        {
            row.getParams().put("businessYear", businessYear);
            if (!"xinqian_product".equals(row.getSheetType()) && !"xinqian_commerce".equals(row.getSheetType())) continue;
            try {
                Map<String, Object> values = jsonMapper.readValue(row.getDataJson(), Map.class);
                values.put("客户名称", CrmCompletedTemplateConfig.customerName(values));
                values.remove("实际客户名称");
                row.setDataJson(jsonMapper.writeValueAsString(values));
            } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
                throw new IllegalStateException("已完成数据格式异常，记录ID：" + row.getId(), error);
            }
        }
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (currentUser == null) return Collections.emptyList();
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(level)
            && !com.ruoyi.system.utils.CrmContractDashboardScope.active()
            && !com.ruoyi.system.utils.CrmDepartmentReportScope.active())
        {
            if (!CrmDataScopeUtils.getBusinessUnitUserIds(currentUser).contains(currentUser.getUserId())) return Collections.emptyList();
            boolean legacySelf = com.ruoyi.system.utils.CrmResponsibleUserUtils.resolveUserIds(
                userMapper.selectAllRetainedUserBriefs(), currentUser.getNickName()).equals(List.of(currentUser.getUserId()));
            return rows.stream().filter(row -> row.getResponsibleUserId() != null
                ? Objects.equals(row.getResponsibleUserId(), currentUser.getUserId())
                : legacySelf && currentUser.getNickName().trim().equals(row.getResponsible() == null ? "" : row.getResponsible().trim()))
                .collect(java.util.stream.Collectors.toList());
        }
        if (!com.ruoyi.system.utils.CrmContractDashboardScope.active() && !com.ruoyi.system.utils.CrmDepartmentReportScope.active() && !CrmRoleLevelUtils.isDataEntry(currentUser) && (CrmRoleLevelUtils.isAdmin()
            || CrmRoleLevelUtils.LEVEL_DIRECTOR.equals(level) && Long.valueOf(100L).equals(currentUser.getDeptId()))) return rows;
        com.ruoyi.common.core.domain.BaseEntity query = new com.ruoyi.common.core.domain.BaseEntity();
        CrmDataScopeUtils.setResponsibleScope(query);
        if (com.ruoyi.system.utils.CrmContractDashboardScope.active() && com.ruoyi.system.utils.CrmContractDashboardScope.userIds() == null) return rows;
        Set<Long> visibleUserIds = com.ruoyi.system.utils.CrmContractDashboardScope.active()
            ? com.ruoyi.system.utils.CrmContractDashboardScope.userIds() : com.ruoyi.system.utils.CrmDepartmentReportScope.active()
            ? com.ruoyi.system.utils.CrmDepartmentReportScope.userIds() : CrmDataScopeUtils.getBusinessUnitUserIds(currentUser);
        Object readable = query.getParams().get("responsibleUserIdScope");
        if (readable instanceof Collection<?>) visibleUserIds.retainAll((Collection<?>) readable);
        List<String> names = com.ruoyi.system.utils.CrmContractDashboardScope.active()
            ? (List<String>) query.getParams().get("responsibleScope") : userMapper.selectNickNamesByUserIds(new ArrayList<>(visibleUserIds));
        Set<String> visibleNames = names == null ? Collections.emptySet() : new HashSet<>(names);
        List<CrmCompletedData> filtered = new ArrayList<>();
        for (CrmCompletedData row : rows)
        {
            String responsible = row.getResponsible();
            if ((row.getResponsibleUserId() != null && visibleUserIds.contains(row.getResponsibleUserId()))
                    || (row.getResponsibleUserId() == null && !Set.of("kaipiao", "huikuan").contains(row.getSheetType())
                        && responsible != null && visibleNames.contains(responsible.trim())))
            {
                filtered.add(row);
            }
        }
        return filtered;
    }

    @Override
    public List<Map<String, String>> getSheetColumns(String sheetType)
    {
        String[] headers = CrmCompletedTemplateConfig.headers(sheetType);
        if (headers == null) return Collections.emptyList();

        List<Map<String, String>> cols = new ArrayList<>();
        for (String h : headers)
        {
            Map<String, String> col = new LinkedHashMap<>();
            col.put("title", h);
            col.put("dataIndex", h);
            col.put("key", h);
            if (CrmCompletedTemplateConfig.isDateField(sheetType, h)) col.put("type", "date");
            cols.add(col);
        }
        return cols;
    }

    @Override
    public CrmCompletedUpload consolidate(Long userId, String userName, Long deptId)
    {
        CrmCompletedUpload current = getLatestUpload(userId);
        if (current == null) throw new RuntimeException("暂无已完成数据，请先导入");
        return current;
    }

    @Override
    public Map<String, Object> syncCompleted(String type, Long userId)
    {
        CrmCompletedUpload upload = uploadMapper.selectLatestCurrent();
        if (upload == null)
        {
            throw new RuntimeException("暂无已上传的已完成数据");
        }

        if ("contract".equals(type))
        {
            return syncContract(upload.getId());
        }
        if ("invoice".equals(type))
        {
            return syncInvoiceOrPayment(upload.getId(), "kaipiao", true);
        }
        if ("payment".equals(type))
        {
            return syncInvoiceOrPayment(upload.getId(), "huikuan", false);
        }
        throw new RuntimeException("同步类型不正确");
    }

    /** 标准维护按客户、产品、维护开始日期匹配；其余新签表保留合同编号匹配。 */
    private Map<String, Object> syncContract(Long uploadId)
    {
        CrmContract scopeQuery = new CrmContract();
        CrmDataScopeUtils.setResponsibleScope(scopeQuery);
        List<Long> responsibleUserIdScope = getResponsibleUserIdScope(scopeQuery.getParams());

        ObjectMapper jsonMapper = new ObjectMapper();
        int totalRows = 0;
        int updatedRows = 0;

        for (String sheetType : XINQIAN_SHEET_TYPES)
        {
            List<CrmCompletedData> rows = getSheetData(uploadId, sheetType);
            for (CrmCompletedData row : rows)
            {
                if (row.getDataJson() == null || row.getDataJson().isEmpty()) continue;
                Map<?, ?> data;
                try
                {
                    data = jsonMapper.readValue(row.getDataJson(), Map.class);
                }
                catch (Exception e) { continue; }

                String customerName = pickCustomerName(sheetType, data);
                String productMode = CrmCompletedTemplateConfig.product(data);
                String contractNo = stringValue(data.get("合同编号"));
                if (customerName.isEmpty() || productMode.isEmpty()) continue;
                if ("xinqian_standard".equals(sheetType))
                {
                    Date maintainStart = parseDateValue(stringValue(data.get("维护开始日期")));
                    if (maintainStart == null) continue;
                    totalRows++;
                    updatedRows += contractMapper.markCompletedByMaintenanceKey(
                        customerName, productMode, maintainStart, parseAmount(stringValue(data.get("维护金额"))),
                        contractNo, responsibleUserIdScope);
                    continue;
                }
                if (contractNo.isEmpty()) continue;
                totalRows++;

                BigDecimal actualAmount = parseAmount(stringValue(data.get("售卖金额")));
                Date signDate = parseSignDate(sheetType, data);

                updatedRows += contractMapper.markCompletedByContractKey(
                    customerName, productMode, contractNo, actualAmount, signDate, responsibleUserIdScope);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalRows", totalRows);
        result.put("updatedRows", updatedRows);
        return result;
    }

    /** 开票/回款同步：按笔次更新权限内未完成台账的关注标识。 */
    private Map<String, Object> syncInvoiceOrPayment(Long uploadId, String sheetType, boolean isInvoice)
    {
        List<Long> responsibleUserIdScope;
        if (isInvoice)
        {
            CrmInvoice scopeQuery = new CrmInvoice();
            CrmDataScopeUtils.setResponsibleScope(scopeQuery);
            responsibleUserIdScope = getResponsibleUserIdScope(scopeQuery.getParams());
        }
        else
        {
            CrmPayment scopeQuery = new CrmPayment();
            CrmDataScopeUtils.setResponsibleScope(scopeQuery);
            responsibleUserIdScope = getResponsibleUserIdScope(scopeQuery.getParams());
        }

        ObjectMapper jsonMapper = new ObjectMapper();
        List<CrmCompletedData> rows = getSheetData(uploadId, sheetType);
        int totalRows = 0;
        int updatedRows = 0;

        for (CrmCompletedData row : rows)
        {
            if (row.getDataJson() == null || row.getDataJson().isEmpty()) continue;
            Map<?, ?> data;
            try
            {
                data = jsonMapper.readValue(row.getDataJson(), Map.class);
            }
            catch (Exception e) { continue; }

            String paymentRound = stringValue(data.get(SYNC_FIELD_PAYMENT_ROUND));
            if (paymentRound.isEmpty()) continue;
            totalRows++;

            if (isInvoice)
            {
                updatedRows += invoiceMapper.markCompletedByPaymentRoundsAndScope(
                    List.of(paymentRound), responsibleUserIdScope);
            }
            else
            {
                updatedRows += paymentMapper.markCompletedByPaymentRoundsAndScope(
                    List.of(paymentRound), responsibleUserIdScope);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalRows", totalRows);
        result.put("updatedRows", updatedRows);
        return result;
    }

    private String pickCustomerName(String sheetType, Map<?, ?> data)
    {
        return CrmCompletedTemplateConfig.customerName(data);
    }

    /** xinqian_standard / xinqian_work_order 用"签署时间"；xinqian_product / xinqian_commerce 用"合同签署时间"。 */
    private Date parseSignDate(String sheetType, Map<?, ?> data)
    {
        if ("xinqian_product".equals(sheetType) || "xinqian_commerce".equals(sheetType))
        {
            return parseDateValue(stringValue(data.get("合同签署时间")));
        }
        return parseDateValue(stringValue(data.get("签署时间")));
    }

    private String stringValue(Object v)
    {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private BigDecimal parseAmount(String s)
    {
        if (s == null || s.isEmpty()) return null;
        try { return new BigDecimal(s.replace(",", "")); }
        catch (Exception e) { return null; }
    }

    private Date parseDateValue(String s)
    {
        try { return com.ruoyi.common.utils.poi.CrmExcelDates.parse(s, "日期"); }
        catch (IllegalArgumentException error) { return null; }
    }

    @Override
    public CrmCompletedUpload getLatestUpload(Long userId)
    {
        // 当前数据只有一个共享快照；userId 仅保留为接口兼容参数。
        CrmCompletedUpload current = uploadMapper.selectLatestCurrent();
        SysUser viewer = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (current == null || viewer == null) return null;
        CrmCompletedUpload visible = visibleUpload(current);
        CrmCompletedUpload notice = uploadMapper.selectLatestImportNotice(current.getId(), viewer.getUserId());
        if (notice == null) {
            notice = importNotice(current, null);
            if (notice != null && notice.getDeptId() != null && !Objects.equals(notice.getUploaderId(), viewer.getUserId())
                && !userMapper.selectUserIdsByDeptIdAndChildren(notice.getDeptId()).contains(viewer.getUserId())) notice = null;
        }
        if (CrmRoleLevelUtils.LEVEL_STAFF.equals(CrmRoleLevelUtils.getRoleLevel(viewer))
            && notice != null && !Objects.equals(notice.getUploaderId(), viewer.getUserId())) notice = null;
        if (visible == null && notice != null) {
            visible = new CrmCompletedUpload(); visible.setId(current.getId()); visible.setStatus(current.getStatus());
        }
        if (visible != null) visible.setLatestImport(notice == null ? null : importNoticeInfo(notice));
        return visible;
    }

    private CrmCompletedUpload importNotice(CrmCompletedUpload source, SysUser writer)
    {
        if (source == null) return null;
        if (writer == null && source.getUploaderId() != null) writer = userMapper.selectUserById(source.getUploaderId());
        if (writer == null) return null;
        String role = CrmRoleLevelUtils.getRoleLevel(writer);
        CrmCompletedUpload notice = new CrmCompletedUpload();
        notice.setId(source.getId()); notice.setUploaderId(writer.getUserId()); notice.setUploaderName(writer.getUserName());
        notice.setDeptId(writer.isAdmin() || !CrmRoleLevelUtils.isDataEntry(writer)
            && (CrmRoleLevelUtils.LEVEL_ADMIN.equals(role) || CrmRoleLevelUtils.LEVEL_SYSADMIN.equals(role)) ? null
            : CrmRoleLevelUtils.isDataEntry(writer) ? CrmDataScopeUtils.businessUnitDeptId(writer.getDeptId())
            : writer.getDeptId() == null ? -1L : writer.getDeptId());
        if (!writer.isAdmin() && CrmRoleLevelUtils.isDataEntry(writer) && notice.getDeptId() == null) notice.setDeptId(-1L);
        notice.setFileName(source.getFileName());
        notice.setCreateTime(source.getUpdateTime() == null ? source.getCreateTime() : source.getUpdateTime());
        return notice;
    }

    private Map<String, Object> importNoticeInfo(CrmCompletedUpload notice)
    {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("fileName", notice.getFileName()); info.put("uploader", notice.getUploaderName());
        info.put("uploadTime", notice.getCreateTime() == null ? null : java.time.format.DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss").withZone(CrmExcelDates.ZONE).format(java.time.Instant.ofEpochMilli(notice.getCreateTime().getTime())));
        return info;
    }

    @Override
    public CrmCompletedUpload getLatestCurrentUpload()
    {
        return uploadMapper.selectLatestCurrent();
    }

    private CrmCompletedUpload visibleUpload(CrmCompletedUpload upload)
    {
        if (upload == null) return null;
        SysUser viewer = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (viewer == null) return null;
        if (!CrmRoleLevelUtils.isDataEntry(viewer) && (CrmRoleLevelUtils.isAdmin()
            || CrmRoleLevelUtils.LEVEL_DIRECTOR.equals(CrmRoleLevelUtils.getCurrentRoleLevel())
                && Long.valueOf(100L).equals(viewer.getDeptId()))) return upload;
        if (getSheetData(upload.getId(), null).isEmpty()) return null;
        // 共享批次的上传者/文件名可能属于另一部，不对部门账号暴露这些元数据。
        CrmCompletedUpload visible = new CrmCompletedUpload();
        visible.setId(upload.getId());
        visible.setStatus(upload.getStatus());
        visible.setFileName(CrmRoleLevelUtils.LEVEL_STAFF.equals(CrmRoleLevelUtils.getRoleLevel(viewer)) ? "本人已完成数据.xlsx" : "本部门已完成数据.xlsx");
        visible.setCreateTime(upload.getCreateTime());
        visible.setUpdateTime(upload.getUpdateTime());
        return visible;
    }

    /** 年度翻转后的首次当前导入才归档；同年导入保持原有替换/增量规则。 */
    private void archivePreviousYears(int currentYear)
    {
        ObjectMapper json = new ObjectMapper();
        List<CrmCompletedUpload> uploads = uploadMapper.selectList(new CrmCompletedUpload());
        Map<Integer, CrmCompletedUpload> targets = new HashMap<>();
        Map<Integer, Map<String, CrmCompletedData>> indexed = new HashMap<>();
        for (CrmCompletedUpload source : uploads)
        {
            if (isHistoryUpload(source) || CrmCompletedTemplateConfig.snapshotYear(source) >= currentYear) continue;
            for (CrmCompletedData row : dataMapper.selectByUploadId(source.getId()))
            {
                try
                {
                    Map values = json.readValue(row.getDataJson(), Map.class);
                    java.time.LocalDate date = CrmCompletedTemplateConfig.completedDate(row.getSheetType(), values);
                    int year = date == null ? CrmCompletedTemplateConfig.snapshotYear(source) : date.getYear();
                    if (year >= currentYear) continue;
                    CrmCompletedUpload target = targets.get(year);
                    if (target == null)
                    {
                        String status = HISTORY_STATUS_PREFIX + year;
                        target = uploads.stream().filter(item -> status.equals(item.getStatus())).findFirst().orElse(null);
                        if (target == null)
                        {
                            target = new CrmCompletedUpload();
                            target.setUploaderId(source.getUploaderId()); target.setUploaderName(source.getUploaderName());
                            target.setDeptId(source.getDeptId()); target.setFileName(year + "年已完成数据（跨年保留）.xlsx");
                            target.setBatchNo(UUID.randomUUID().toString().replace("-", "")); target.setStatus(status);
                            uploadMapper.insertCrmCompletedUpload(target);
                        }
                        targets.put(year, target);
                        Map<String, CrmCompletedData> keys = new HashMap<>();
                        for (CrmCompletedData existing : dataMapper.selectByUploadId(target.getId()))
                            keys.put(archiveKey(existing, json.readValue(existing.getDataJson(), Map.class)), existing);
                        indexed.put(year, keys);
                    }
                    String key = archiveKey(row, values);
                    CrmCompletedData existing = indexed.get(year).get(key);
                    if (existing != null)
                    {
                        if (!json.readTree(existing.getDataJson()).equals(json.readTree(row.getDataJson())))
                            throw new IllegalArgumentException(year + "年历史数据与当前快照同一业务记录内容冲突，请先核对历史数据后再导入");
                        dataMapper.deleteByIds(List.of(row.getId()));
                    }
                    else
                    {
                        row.setUploadId(target.getId()); row.setBatchNo(target.getBatchNo());
                        row.setRowIndex(indexed.get(year).size() + 1);
                        dataMapper.moveToUpload(row);
                        indexed.get(year).put(key, row);
                    }
                }
                catch (java.io.IOException error) { throw new IllegalArgumentException("已完成快照格式异常，跨年保留失败，本次导入已取消", error); }
            }
        }
    }

    private String archiveKey(CrmCompletedData row, Map values)
    {
        String key = CrmCompletedTemplateConfig.businessKey(row.getSheetType(), values);
        return row.getSheetType() + ":" + (key.isBlank() ? "ROW:" + row.getId() : key);
    }

    @Override
    public CrmCompletedUpload getUploadForYear(int year)
    {
        if (year != java.time.LocalDate.now(CrmExcelDates.ZONE).getYear())
            for (CrmCompletedUpload upload : getUploadList(null, null))
                if ((HISTORY_STATUS_PREFIX + year).equals(upload.getStatus())) return upload;
        return getLatestUpload(null);
    }

    @Override
    public List<CrmCompletedData> getYearData(int year, String sheetType)
    {
        CrmCompletedUpload upload = getUploadForYear(year);
        if (upload == null) return List.of();
        List<CrmCompletedData> result = new ArrayList<>();
        ObjectMapper json = new ObjectMapper();
        for (CrmCompletedData row : getSheetData(upload.getId(), sheetType))
        {
            try
            {
                java.time.LocalDate date = CrmCompletedTemplateConfig.completedDate(row.getSheetType(), json.readValue(row.getDataJson(), Map.class));
                if ((date == null ? CrmCompletedTemplateConfig.snapshotYear(upload) : date.getYear()) == year) result.add(row);
            }
            catch (java.io.IOException error) { throw new IllegalArgumentException("已完成快照格式异常，无法读取年度数据", error); }
        }
        return result;
    }

    private boolean isHistoryUpload(CrmCompletedUpload upload)
    {
        return upload != null && upload.getStatus() != null && upload.getStatus().startsWith(HISTORY_STATUS_PREFIX);
    }

    private List<Long> getResponsibleUserIdScope(Map<String, Object> params)
    {
        SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (CrmNamedDataExemption.usesNamedScope(user))
            return new ArrayList<>(CrmNamedDataExemption.writableUserIds(user));
        if (params == null)
        {
            return null;
        }
        Object value = params.get("responsibleUserIdScope");
        if (!(value instanceof List<?>))
        {
            return null;
        }
        List<Long> scope = new ArrayList<>();
        for (Object item : (List<?>) value)
        {
            if (item instanceof Number)
            {
                scope.add(((Number) item).longValue());
            }
            else if (item != null)
            {
                try
                {
                    scope.add(Long.parseLong(String.valueOf(item)));
                }
                catch (NumberFormatException ignored)
                {
                }
            }
        }
        return scope.isEmpty() ? Collections.singletonList(-1L) : scope;
    }

    private String getCellStringValue(Cell cell)
    {
        return getCellStringValue(cell, null, -1, -1, null, null, null);
    }

    private String getCellStringValue(Cell cell, String sheetName, int rowNumber, int columnIndex, String columnName,
                                      List<Map<String, Object>> formulaErrors, int[] formulaErrorCount)
    {
        if (cell == null) return "";
        switch (cell.getCellType())
        {
            case STRING: return cell.getStringCellValue().trim();
            case NUMERIC:
                return getNumericCellStringValue(cell);
            case BOOLEAN: return String.valueOf(cell.getBooleanCellValue());
            case FORMULA:
                return getFormulaCellStringValue(cell, sheetName, rowNumber, columnIndex, columnName, formulaErrors, formulaErrorCount);
            case ERROR:
                recordFormulaError(sheetName, rowNumber, columnIndex, columnName, cell.getErrorCellValue(), "ERROR", formulaErrors, formulaErrorCount);
                return "";
            default: return "";
        }
    }

    private String getFormulaCellStringValue(Cell cell, String sheetName, int rowNumber, int columnIndex, String columnName,
                                             List<Map<String, Object>> formulaErrors, int[] formulaErrorCount)
    {
        CellType cachedType = cell.getCachedFormulaResultType();
        switch (cachedType)
        {
            case NUMERIC:
                return getNumericCellStringValue(cell);
            case STRING:
                return cell.getStringCellValue().trim();
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            case ERROR:
                recordFormulaError(sheetName, rowNumber, columnIndex, columnName, cell.getErrorCellValue(), "FORMULA", formulaErrors, formulaErrorCount);
                return "";
            case BLANK:
            default:
                return "";
        }
    }

    private void recordFormulaError(String sheetName, int rowNumber, int columnIndex, String columnName, byte errorCode,
                                    String cellType, List<Map<String, Object>> formulaErrors, int[] formulaErrorCount)
    {
        if (formulaErrors == null || formulaErrorCount == null)
        {
            return;
        }
        formulaErrorCount[0]++;
        if (formulaErrors.size() >= FORMULA_ERROR_WARNING_LIMIT)
        {
            return;
        }

        Map<String, Object> warning = new LinkedHashMap<>();
        warning.put("sheetName", sheetName);
        warning.put("rowNumber", rowNumber);
        warning.put("columnIndex", columnIndex + 1);
        warning.put("columnLetter", CellReference.convertNumToColString(columnIndex));
        warning.put("columnName", columnName);
        warning.put("cell", CellReference.convertNumToColString(columnIndex) + rowNumber);
        warning.put("cellType", cellType);
        try
        {
            warning.put("errorValue", FormulaError.forInt(errorCode).getString());
        }
        catch (Exception e)
        {
            warning.put("errorValue", "#" + errorCode);
        }
        formulaErrors.add(warning);
    }

    private String getNumericCellStringValue(Cell cell)
    {
        if (cell.getCellStyle().getDataFormatString().matches("0{2,}.*"))
            return com.ruoyi.common.utils.poi.ExcelUtil.cellText(cell);
        if (DateUtil.isCellDateFormatted(cell))
        {
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy/MM/dd");
            return sdf.format(cell.getDateCellValue());
        }
        double d = cell.getNumericCellValue();
        if (d == Math.floor(d) && !Double.isInfinite(d))
        {
            return String.valueOf((long) d);
        }
        return String.valueOf(d);
    }

}
