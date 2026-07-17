package com.ruoyi.system.service.impl;

import java.io.InputStream;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.ruoyi.common.core.domain.entity.SysDept;
import com.ruoyi.common.core.domain.entity.SysUser;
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
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ISysDeptService;
import com.ruoyi.system.service.ISysUserService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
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
    private ISysDeptService deptService;

    @Autowired
    private ISysUserService userService;

    /** sheet名称 → sheetType映射 */
    private static final LinkedHashMap<String, String> SHEET_MAP = new LinkedHashMap<>();
    static {
        SHEET_MAP.put("新签-标准维护", "xinqian_standard");
        SHEET_MAP.put("新签制度包-产品维度", "xinqian_product");
        SHEET_MAP.put("新签-工单", "xinqian_work_order");
        SHEET_MAP.put("新签-商务", "xinqian_commerce");
        SHEET_MAP.put("开票", "kaipiao");
        SHEET_MAP.put("回款", "huikuan");
    }

    /** 各sheet表头定义 */
    private static final Map<String, String[]> SHEET_HEADERS = new LinkedHashMap<>();
    static {
        SHEET_HEADERS.put("xinqian_standard", new String[]{"新签性质","客户省份","客户名称","客服专员","产品名称","大类","合同编号","维护金额","签署时间","全年可开票金额","维护开始日期","维护结束日期"});
        SHEET_HEADERS.put("xinqian_product", new String[]{"客服专员","合同编号","合同名称","实际客户名称","产品编码","产品名称","前后期状态","售卖金额","客户性质","合同签署时间","新签性质","全年可开票金额"});
        SHEET_HEADERS.put("xinqian_work_order", new String[]{"新签性质","客户省份","客户名称","客服专员","产品名称","大类","合同编号","售卖金额","签署时间","全年可开票金额"});
        SHEET_HEADERS.put("xinqian_commerce", new String[]{"客服专员","合同编号","合同名称","实际客户名称","产品编码","产品名称","前后期状态","售卖金额","客户性质","合同签署时间","新签性质","全年可开票金额"});
        SHEET_HEADERS.put("kaipiao", new String[]{"开票性质","开票大类","开票类型","客户名称","ERP登记日期","签署日期（原件提交）","合同编号","合同名称","合同类型","合同金额","合同毛利","A价","业务部门","交付部","业务条线","售前经理","客户部","客户经理","项目编号","项目名称","立项时间","项目状态","项目经理","项目总监","免费维护期","免费维护到期日","免费维护开始标志","回款笔次","支付条件","应付比例","应付金额","配置项预期达成日期","配置项实际达成日期","配置项是否达成","支付时间差","达成标志","原始应开票时间","应开票时间","开票金额","实开票时间","送达日期","应回款时间","预计回款时间","回款金额","实回款时间","责任分类","开票责任人","回款责任人","沟通备注","开票REVIEW沟通记录","回款Reivew沟通记录","回款类型","配置项名称","配置项项目","签署时间","合同执行状态","笔次是否坏账","开票调整原因","回款调整原因","配置调整原因"});
        SHEET_HEADERS.put("huikuan", new String[]{"回款性质","回款大类","回款类型","客户名称","ERP登记日期","签署日期（原件提交）","合同编号","合同名称","合同类型","合同金额","合同毛利","A价","业务部门","交付部","业务条线","售前经理","客户部","客户经理","项目编号","项目名称","立项时间","项目状态","项目经理","项目总监","免费维护期","免费维护到期日","免费维护开始标志","回款笔次","支付条件","应付比例","应付金额","配置项预期达成日期","配置项实际达成日期","配置项是否达成","支付时间差","达成标志","原始应开票时间","应开票时间","开票金额","实开票时间","送达日期","应回款时间","预计回款时间","回款金额","实回款时间","责任分类","开票责任人","回款责任人","沟通备注","开票REVIEW沟通记录","回款Reivew沟通记录","回款类型","配置项名称","配置项项目","签署时间","合同执行状态","笔次是否坏账","开票调整原因","回款调整原因","配置调整原因"});
    }

    /** 各sheet中"负责人/客服专员"字段名 */
    private static final Map<String, String> RESPONSIBLE_FIELD = new HashMap<>();
    static {
        RESPONSIBLE_FIELD.put("xinqian_standard", "客服专员");
        RESPONSIBLE_FIELD.put("xinqian_product", "客服专员");
        RESPONSIBLE_FIELD.put("xinqian_work_order", "客服专员");
        RESPONSIBLE_FIELD.put("xinqian_commerce", "客服专员");
        RESPONSIBLE_FIELD.put("kaipiao", "客户经理");
        RESPONSIBLE_FIELD.put("huikuan", "客户经理");
    }

    private static final String UPLOAD_STATUS_UPLOADED = "已上传";
    private static final String HISTORY_STATUS_PREFIX = "历史导入-";
    private static final String SYNC_FIELD_PAYMENT_ROUND = "回款笔次";
    private static final int FORMULA_ERROR_WARNING_LIMIT = 200;

    private static final String[] XINQIAN_SHEET_TYPES =
        { "xinqian_standard", "xinqian_product", "xinqian_work_order", "xinqian_commerce" };

    @Override
    public Map<String, Object> importData(MultipartFile file, Long userId, String userName, Long deptId)
    {
        return importDataInternal(file, userId, userName, deptId, UPLOAD_STATUS_UPLOADED, true);
    }

    @Override
    public Map<String, Object> importHistoryData(MultipartFile file, Integer year, Long userId, String userName, Long deptId)
    {
        if (year == null || year < 2000 || year > 2100)
        {
            throw new RuntimeException("历史年份不正确");
        }
        return importDataInternal(file, userId, userName, deptId, HISTORY_STATUS_PREFIX + year, false);
    }

    private Map<String, Object> importDataInternal(MultipartFile file, Long userId, String userName, Long deptId,
                                                   String status, boolean replaceCurrentUploads)
    {
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> formulaErrors = new ArrayList<>();
        int[] formulaErrorCount = new int[] { 0 };
        ObjectMapper jsonMapper = new ObjectMapper();
        for (String sheetType : SHEET_MAP.values())
        {
            result.put(sheetType, 0);
        }

        try (InputStream is = file.getInputStream();
             Workbook wb = new XSSFWorkbook(is))
        {
            // 仅导入模板内的sheet；模板外sheet完全忽略并返回名称供前端提示。
            List<String> validSheetNames = new ArrayList<>();
            List<String> ignoredSheetNames = new ArrayList<>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++)
            {
                String sheetName = wb.getSheetName(i);
                if (SHEET_MAP.containsKey(sheetName))
                {
                    validSheetNames.add(sheetName);
                }
                else
                {
                    ignoredSheetNames.add(sheetName);
                }
            }
            if (validSheetNames.isEmpty())
            {
                throw new RuntimeException("未找到可导入的模板Sheet页，导入失败");
            }

            // 在替换旧快照前完成所有合法sheet的表头校验，避免表样错误导致旧数据丢失。
            for (String sheetName : validSheetNames)
            {
                validateSheetHeaders(wb.getSheet(sheetName), SHEET_MAP.get(sheetName));
            }

            // 删除该用户旧数据。普通导入只替换当前快照；历史导入只替换同一年历史快照。
            List<CrmCompletedUpload> oldUploads = uploadMapper.selectByUploaderId(userId);
            for (CrmCompletedUpload old : oldUploads)
            {
                boolean shouldDelete = replaceCurrentUploads
                    ? !isHistoryUpload(old)
                    : status.equals(old.getStatus());
                if (shouldDelete) dataMapper.deleteByUploadId(old.getId());
            }
            if (!oldUploads.isEmpty())
            {
                if (replaceCurrentUploads)
                {
                    uploadMapper.deleteCurrentByUploaderId(userId);
                }
                else
                {
                    uploadMapper.deleteByUploaderIdAndStatus(userId, status);
                }
            }

            // 创建上传记录
            CrmCompletedUpload upload = new CrmCompletedUpload();
            upload.setUploaderId(userId);
            upload.setUploaderName(userName);
            upload.setDeptId(deptId);
            upload.setBatchNo(batchNo);
            upload.setFileName(file.getOriginalFilename());
            upload.setStatus(status);
            uploadMapper.insertCrmCompletedUpload(upload);

            // 逐sheet解析
            for (Map.Entry<String, String> entry : SHEET_MAP.entrySet())
            {
                String sheetName = entry.getKey();
                String sheetType = entry.getValue();
                Sheet sheet = wb.getSheet(sheetName);
                if (sheet == null) continue;

                String responsibleField = RESPONSIBLE_FIELD.getOrDefault(sheetType, "客服专员");
                String[] systemHeaders = SHEET_HEADERS.get(sheetType);

                // 从第2行开始读数据（第1行为表头）
                List<CrmCompletedData> batch = new ArrayList<>();
                int dataRowCount = 0;
                for (int r = 1; r <= sheet.getLastRowNum(); r++)
                {
                    Row row = sheet.getRow(r);
                    if (row == null) continue;

                    // 检查是否空行
                    boolean allEmpty = true;
                    Map<String, Object> rowData = new LinkedHashMap<>();
                    for (int c = 0; c < systemHeaders.length; c++)
                    {
                        Cell cell = row.getCell(c);
                        String header = systemHeaders[c];
                        String value = getCellStringValue(cell, sheetName, r + 1, c, header, formulaErrors, formulaErrorCount);
                        if (value != null && !value.isEmpty()) allEmpty = false;
                        rowData.put(header, value);
                    }
                    if (allEmpty) continue;

                    CrmCompletedData data = new CrmCompletedData();
                    data.setUploadId(upload.getId());
                    data.setBatchNo(batchNo);
                    data.setSheetType(sheetType);
                    data.setRowIndex(++dataRowCount);
                    data.setDataJson(jsonMapper.writeValueAsString(rowData));
                    data.setResponsible(rowData.getOrDefault(responsibleField, "").toString());
                    batch.add(data);

                    // 批量插入（每500条）
                    if (batch.size() >= 500)
                    {
                        dataMapper.batchInsert(batch);
                        batch.clear();
                    }
                }
                if (!batch.isEmpty())
                {
                    dataMapper.batchInsert(batch);
                }
                result.put(sheetType, dataRowCount);
            }
            result.put("id", upload.getId());
            result.put("fileName", upload.getFileName());
            result.put("year", parseHistoryYear(status));
            result.put("status", status);
            result.put("formulaErrorCount", formulaErrorCount[0]);
            result.put("formulaErrors", formulaErrors);
            result.put("formulaErrorTruncated", formulaErrorCount[0] > formulaErrors.size());
            result.put("ignoredSheetNames", ignoredSheetNames);
        }
        catch (RuntimeException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new RuntimeException("解析Excel失败: " + e.getMessage(), e);
        }
        return result;
    }

    private void validateSheetHeaders(Sheet sheet, String sheetType)
    {
        String[] systemHeaders = SHEET_HEADERS.get(sheetType);
        Row headerRow = sheet == null ? null : sheet.getRow(0);
        if (systemHeaders == null || headerRow == null || headerRow.getLastCellNum() < systemHeaders.length)
        {
            throw new RuntimeException("表样不一致 导入失败");
        }
        for (int c = 0; c < systemHeaders.length; c++)
        {
            if (!Objects.equals(systemHeaders[c], getCellStringValue(headerRow.getCell(c))))
            {
                throw new RuntimeException("表样不一致 导入失败");
            }
        }
    }

    @Override
    public List<CrmCompletedUpload> getUploadList(Long userId, Long deptId)
    {
        CrmCompletedUpload query = new CrmCompletedUpload();
        if (deptId != null)
        {
            query.setDeptId(deptId);
        }
        else if (userId != null)
        {
            query.setUploaderId(userId);
        }
        return uploadMapper.selectList(query);
    }

    @Override
    public List<CrmCompletedData> getSheetData(Long uploadId, String sheetType)
    {
        List<CrmCompletedData> rows = dataMapper.selectByUploadIdAndSheet(uploadId, sheetType);
        CrmCompletedUpload upload = uploadMapper.selectById(uploadId);
        if (!isHistoryUpload(upload))
        {
            return rows;
        }
        if (CrmRoleLevelUtils.isLeader())
        {
            return rows;
        }
        Set<String> visibleNames = visibleNamesByUserScope();
        if (visibleNames == null)
        {
            return rows;
        }
        List<CrmCompletedData> filtered = new ArrayList<>();
        for (CrmCompletedData row : rows)
        {
            String responsible = row.getResponsible();
            if (responsible != null && visibleNames.contains(responsible.trim()))
            {
                filtered.add(row);
            }
        }
        return filtered;
    }

    private Set<String> visibleNamesByUserScope()
    {
        CrmContract tmp = new CrmContract();
        CrmDataScopeUtils.setResponsibleScope(tmp);
        if (tmp.getParams().get("responsibleUserIdScope") == null) return null;
        Set<String> names = new HashSet<>();
        Object scope = tmp.getParams().get("responsibleScope");
        if (scope instanceof Collection)
        {
            for (Object name : (Collection<?>) scope)
            {
                if (name != null) names.add(String.valueOf(name).trim());
            }
        }
        return names.isEmpty() ? Collections.singleton("__IMPOSSIBLE__") : names;
    }

    @Override
    public List<Map<String, String>> getSheetColumns(String sheetType)
    {
        String[] headers = SHEET_HEADERS.get(sheetType);
        if (headers == null) return Collections.emptyList();

        List<Map<String, String>> cols = new ArrayList<>();
        for (String h : headers)
        {
            Map<String, String> col = new LinkedHashMap<>();
            col.put("title", h);
            col.put("dataIndex", h);
            col.put("key", h);
            cols.add(col);
        }
        return cols;
    }

    @Override
    public CrmCompletedUpload consolidate(Long userId, String userName, Long deptId)
    {
        List<CrmCompletedUpload> allUploads = new ArrayList<>();
        if (CrmRoleLevelUtils.isAdmin())
        {
            for (CrmCompletedUpload upload : uploadMapper.selectList(new CrmCompletedUpload()))
            {
                if (isCurrentPersonalUpload(upload))
                {
                    allUploads.add(upload);
                }
            }
        }
        else
        {
            Set<Long> subordinateIds = getSubordinateUserIds(deptId);
            subordinateIds.remove(userId);
            for (Long subId : subordinateIds)
            {
                for (CrmCompletedUpload upload : uploadMapper.selectByUploaderId(subId))
                {
                    if (isCurrentPersonalUpload(upload))
                    {
                        allUploads.add(upload);
                    }
                }
            }
        }

        if (allUploads.isEmpty())
        {
            throw new RuntimeException("下级尚未上传已完成数据");
        }

        String batchNo = UUID.randomUUID().toString().replace("-", "");

        // 删除当前用户旧的汇总数据
        List<CrmCompletedUpload> oldUploads = uploadMapper.selectByUploaderId(userId);
        for (CrmCompletedUpload old : oldUploads)
        {
            if ("已汇总".equals(old.getStatus()))
            {
                dataMapper.deleteByUploadId(old.getId());
            }
        }

        // 创建汇总上传记录
        CrmCompletedUpload consolidatedUpload = new CrmCompletedUpload();
        consolidatedUpload.setUploaderId(userId);
        consolidatedUpload.setUploaderName(userName);
        consolidatedUpload.setDeptId(deptId);
        consolidatedUpload.setBatchNo(batchNo);
        consolidatedUpload.setFileName("汇总-" + userName);
        consolidatedUpload.setStatus("已汇总");
        uploadMapper.insertCrmCompletedUpload(consolidatedUpload);

        // 合并所有下属数据
        for (String sheetType : SHEET_MAP.values())
        {
            List<CrmCompletedData> allData = new ArrayList<>();
            int rowIndex = 0;
            for (CrmCompletedUpload subUpload : allUploads)
            {
                List<CrmCompletedData> subData = dataMapper.selectByUploadIdAndSheet(subUpload.getId(), sheetType);
                for (CrmCompletedData d : subData)
                {
                    CrmCompletedData newData = new CrmCompletedData();
                    newData.setUploadId(consolidatedUpload.getId());
                    newData.setBatchNo(batchNo);
                    newData.setSheetType(sheetType);
                    newData.setRowIndex(++rowIndex);
                    newData.setDataJson(d.getDataJson());
                    newData.setResponsible(d.getResponsible());
                    allData.add(newData);

                    if (allData.size() >= 500)
                    {
                        dataMapper.batchInsert(allData);
                        allData.clear();
                    }
                }
            }
            if (!allData.isEmpty())
            {
                dataMapper.batchInsert(allData);
            }
        }

        return consolidatedUpload;
    }

    @Override
    public Map<String, Object> syncCompleted(String type, Long userId)
    {
        CrmCompletedUpload upload = uploadMapper.selectLatestByUploaderIdAndStatus(userId, UPLOAD_STATUS_UPLOADED);
        if (upload == null)
        {
            throw new RuntimeException("当前账号暂无已上传的已完成数据");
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

    /** 新签同步：按 (客户名称, 产品模块, 合同编号) 复合键，全量回写完成态。 */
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
            List<CrmCompletedData> rows = dataMapper.selectByUploadIdAndSheet(uploadId, sheetType);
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
                String productMode = stringValue(data.get("产品名称"));
                String contractNo = stringValue(data.get("合同编号"));
                if (customerName.isEmpty() || productMode.isEmpty() || contractNo.isEmpty()) continue;
                totalRows++;

                BigDecimal actualAmount = parseAmount(
                    "xinqian_standard".equals(sheetType)
                        ? stringValue(data.get("维护金额"))
                        : stringValue(data.get("售卖金额")));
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

    /** 开票/回款同步：按 payment_round 全量回写完成态。 */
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
        List<CrmCompletedData> rows = dataMapper.selectByUploadIdAndSheet(uploadId, sheetType);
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
                BigDecimal amount = parseAmount(stringValue(data.get("开票金额")));
                Date date = parseDateValue(stringValue(data.get("实开票时间")));
                updatedRows += invoiceMapper.markInvoiceCompletedByPaymentRound(
                    paymentRound, amount, date, responsibleUserIdScope);
            }
            else
            {
                BigDecimal amount = parseAmount(stringValue(data.get("回款金额")));
                Date date = parseDateValue(stringValue(data.get("实回款时间")));
                updatedRows += paymentMapper.markPaymentCompletedByPaymentRound(
                    paymentRound, amount, date, responsibleUserIdScope);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalRows", totalRows);
        result.put("updatedRows", updatedRows);
        return result;
    }

    /** xinqian_standard / xinqian_work_order 用"客户名称"；xinqian_product / xinqian_commerce 用"实际客户名称"。 */
    private String pickCustomerName(String sheetType, Map<?, ?> data)
    {
        if ("xinqian_product".equals(sheetType) || "xinqian_commerce".equals(sheetType))
        {
            return stringValue(data.get("实际客户名称"));
        }
        return stringValue(data.get("客户名称"));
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

    private static final SimpleDateFormat[] DATE_FORMATS = {
        new SimpleDateFormat("yyyy-MM-dd HH:mm:ss"),
        new SimpleDateFormat("yyyy-MM-dd"),
        new SimpleDateFormat("yyyy/MM/dd"),
    };

    private Date parseDateValue(String s)
    {
        if (s == null || s.isEmpty()) return null;
        for (SimpleDateFormat fmt : DATE_FORMATS)
        {
            try { synchronized (fmt) { return fmt.parse(s); } }
            catch (Exception ignored) {}
        }
        return null;
    }

    @Override
    public CrmCompletedUpload getLatestUpload(Long userId)
    {
        if (userId == null)
        {
            CrmCompletedUpload consolidated = uploadMapper.selectLatestCurrentConsolidated();
            return consolidated != null ? consolidated : uploadMapper.selectLatestCurrent();
        }
        List<CrmCompletedUpload> list = uploadMapper.selectByUploaderId(userId);
        return firstCurrentUpload(list);
    }

    @Override
    public CrmCompletedUpload getLatestCurrentUpload()
    {
        return uploadMapper.selectLatestCurrent();
    }

    private CrmCompletedUpload firstCurrentUpload(List<CrmCompletedUpload> list)
    {
        if (list == null) return null;
        for (CrmCompletedUpload upload : list)
        {
            if (!isHistoryUpload(upload)) return upload;
        }
        return null;
    }

    private boolean isCurrentPersonalUpload(CrmCompletedUpload upload)
    {
        return upload != null && !isHistoryUpload(upload) && !"已汇总".equals(upload.getStatus());
    }

    private boolean isHistoryUpload(CrmCompletedUpload upload)
    {
        return upload != null && upload.getStatus() != null && upload.getStatus().startsWith(HISTORY_STATUS_PREFIX);
    }

    private Integer parseHistoryYear(String status)
    {
        if (status == null || !status.startsWith(HISTORY_STATUS_PREFIX)) return null;
        try { return Integer.parseInt(status.substring(HISTORY_STATUS_PREFIX.length())); }
        catch (Exception e) { return null; }
    }

    private List<Long> getResponsibleUserIdScope(Map<String, Object> params)
    {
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

    private Set<Long> getSubordinateUserIds(Long deptId)
    {
        Set<Long> userIds = new HashSet<>();
        if (deptId == null) return userIds;

        SysDept deptQuery = new SysDept();
        List<SysDept> allDepts = deptService.selectDeptList(deptQuery);
        Set<Long> deptIds = new HashSet<>();
        deptIds.add(deptId);
        for (SysDept dept : allDepts)
        {
            if (dept.getAncestors() != null && dept.getAncestors().contains(String.valueOf(deptId)))
            {
                deptIds.add(dept.getDeptId());
            }
        }

        SysUser userQuery = new SysUser();
        List<SysUser> allUsers = userService.selectUserList(userQuery);
        for (SysUser user : allUsers)
        {
            if (user.getDeptId() != null && deptIds.contains(user.getDeptId()))
            {
                userIds.add(user.getUserId());
            }
        }
        return userIds;
    }
}
