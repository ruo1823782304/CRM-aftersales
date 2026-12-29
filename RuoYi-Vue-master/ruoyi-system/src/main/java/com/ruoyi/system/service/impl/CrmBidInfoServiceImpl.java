package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.ruoyi.system.domain.CrmCompletedData;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmBidInfo;
import com.ruoyi.system.mapper.CrmBidInfoMapper;
import com.ruoyi.system.mapper.CrmBusinessLeadMapper;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmCompletedService.LeadContract;
import java.util.HashSet;
import java.util.TreeMap;
import java.util.Map;
import com.ruoyi.system.service.ICrmBidInfoService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils;

@Service
public class CrmBidInfoServiceImpl implements ICrmBidInfoService
{
    private static final String CURRENT_WEEK = "本周中标";
    private static final String HISTORY = "历史中标";
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired(required = false) private com.ruoyi.system.service.CrmFieldMaintenanceService fieldMaintenance;

    @Autowired private CrmBidInfoMapper mapper;
    @Autowired private CrmBusinessLeadMapper leadMapper;
    @Autowired private com.ruoyi.system.mapper.CrmCustomerMapper customerMapper;
    @Autowired private ICrmCompletedService completedService;
    @Autowired private ICrmWeeklyReportService weeklyReportService;

    @Override
    public List<CrmBidInfo> selectList(CrmBidInfo query)
    {
        List<CrmBidInfo> rows = mapper.selectList(query);
        rows.forEach(row -> row.setContractNeedsReview("是".equals(row.getContractSigned())
            && (blank(row.getContractNo()) || row.getContractSignDate() == null)));
        List<String> leadNumbers = rows.stream().filter(row -> "是".equals(row.getContractSigned()))
            .map(CrmBidInfo::getLeadNumber).filter(number -> !blank(number)).distinct().toList();
        if (leadNumbers.isEmpty()) return rows;
        Map<String, CrmBusinessLead> links = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        leadMapper.selectSignedForBid(leadNumbers).forEach(row -> links.put(row.getLeadNumber(), row));
        if (!links.isEmpty())
        {
            Set<LeadContract> current = new HashSet<>(completedService.findLeadContracts(null, false).stream()
                .map(contract -> new LeadContract(contract.contractNo(), contract.customer(), null)).toList());
            for (CrmBidInfo row : rows)
            {
                CrmBusinessLead lead = blank(row.getLeadNumber()) ? null : links.get(row.getLeadNumber());
                if (lead != null && (!java.util.Objects.equals(row.getContractNo(), lead.getContractNo())
                    || !current.contains(CrmBusinessLeadServiceImpl.contractKey(lead)))) row.setContractNeedsReview(true);
            }
        }
        return rows;
    }
    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> reconcileLeads(CrmBidInfo query)
    {
        var leadQuery = new CrmBusinessLead();
        CrmBusinessLeadPermissionUtils.applyReadScope(leadQuery);
        return compareLeadBids(leadMapper.selectForReconciliation(leadQuery), mapper.selectList(query),
            customerMapper::selectNamesByNameOrShortName);
    }

    static List<Map<String, Object>> compareLeadBids(List<CrmBusinessLead> leadRows, List<CrmBidInfo> bids,
        java.util.function.Function<String, List<String>> customerNames)
    {
        Map<String, CrmBusinessLead> leads = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (var lead : leadRows) leads.put(value(lead.getLeadNumber()), lead);

        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> bidNumbers = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (var bid : bids)
        {
            String number = value(bid.getLeadNumber());
            bidNumbers.add(number);
            var lead = number.isEmpty() ? null : leads.get(number);
            if (lead == null)
            {
                result.add(reconciliationRow(null, bid, number.isEmpty() ? "中标信息未填写线索编号"
                    : "在你可查看的线索跟进记录中，未找到此线索编号"));
                continue;
            }

            List<String> reasons = new ArrayList<>();
            if (!"中标".equals(value(lead.getLeadDisposition()))) reasons.add("中标信息已登记，但线索跟进尚未标记为中标");
            if (!normalized(lead.getCustomerName()).equalsIgnoreCase(normalized(bid.getCustomerName())))
            {
                var left = value(lead.getCustomerName()).isEmpty() ? List.<String>of() : customerNames.apply(value(lead.getCustomerName()));
                var right = value(bid.getCustomerName()).isEmpty() ? List.<String>of() : customerNames.apply(value(bid.getCustomerName()));
                if (left.size() != 1 || right.size() != 1 || !normalized(left.get(0)).equalsIgnoreCase(normalized(right.get(0))))
                    compareField(reasons, "客户名称", lead.getCustomerName(), bid.getCustomerName());
            }
            compareField(reasons, "线索名称", lead.getLeadName(), bid.getLeadName());
            compareField(reasons, "客户关系责任人", lead.getCustomerRelationOwner(), bid.getCustomerRelationOwner());
            if ("投果-中标".equals(lead.getCurrentStage()))
                compareField(reasons, "中标日期", localDate(lead.getStakeDate()), localDate(bid.getBidDate()));
            if (lead.getOutputAmount() == null) reasons.add("线索产出未填写");
            else if (bid.getBidAmount() == null) reasons.add("中标金额未填写");
            else if (lead.getOutputAmount().movePointRight(4).setScale(2, RoundingMode.HALF_UP)
                .compareTo(bid.getBidAmount().setScale(2, RoundingMode.HALF_UP)) != 0)
                reasons.add("线索产出换算为元后，与中标金额不一致，请核对两边金额");
            compareField(reasons, "是否签署合同", lead.getContractSigned(), bid.getContractSigned());
            compareField(reasons, "合同编号", lead.getContractNo(), bid.getContractNo());
            if (!reasons.isEmpty()) result.add(reconciliationRow(lead, bid, String.join("\n", reasons)));
        }
        for (var lead : leads.values())
        {
            String number = value(lead.getLeadNumber());
            if ("中标".equals(value(lead.getLeadDisposition())) && (number.isEmpty() || !bidNumbers.contains(number)))
                result.add(reconciliationRow(lead, null, number.isEmpty() ? "已中标线索未填写编号"
                    : "线索已标记中标，但在你可查看的中标信息中未找到此线索编号"));
        }
        return result;
    }

    private static void compareField(List<String> reasons, String label, Object lead, Object bid)
    {
        String left = value(lead);
        String right = value(bid);
        if (!normalized(left).equalsIgnoreCase(normalized(right)))
            reasons.add(label + "不一致：线索跟进为「" + (left.isEmpty() ? "未填写" : left)
                + "」，中标信息为「" + (right.isEmpty() ? "未填写" : right) + "」");
    }

    private static String normalized(Object raw)
    { return Normalizer.normalize(value(raw), Normalizer.Form.NFKC).replaceAll("(?U)\\s+", ""); }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> reconcileSignedContracts()
    {
        CrmBusinessLead query = new CrmBusinessLead();
        query.setLeadDisposition("中标");
        CrmBusinessLeadPermissionUtils.applyReadScope(query);
        var upload = completedService.getLatestCurrentUpload();
        List<CrmCompletedData> completed = new ArrayList<>();
        if (upload != null)
        {
            completed.addAll(completedService.getSheetData(upload.getId(), "xinqian_commerce"));
            completed.addAll(completedService.getSheetData(upload.getId(), "xinqian_work_order"));
        }
        return compareSignedAmounts(leadMapper.selectForReconciliation(query), completed);
    }

    private record SigningAmount(String reference, BigDecimal amount) {}

    static List<Map<String, Object>> compareSignedAmounts(List<CrmBusinessLead> leads, List<CrmCompletedData> completed)
    {
        Map<String, List<SigningAmount>> signedLeads = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, List<SigningAmount>> signedRecords = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        List<Map<String, Object>> result = new ArrayList<>();
        for (var lead : leads)
        {
            if (!"中标".equals(lead.getLeadDisposition()) || !"是".equals(lead.getContractSigned())) continue;
            String contract = value(lead.getContractNo());
            BigDecimal amount = lead.getOutputAmount() == null ? null : lead.getOutputAmount().movePointRight(4);
            var row = new SigningAmount(value(lead.getLeadNumber()), amount);
            if (contract.isEmpty()) result.add(signedAmountRow("", List.of(row), List.of(), "已签署线索缺合同编号"));
            else signedLeads.computeIfAbsent(contract, key -> new ArrayList<>()).add(row);
        }
        ObjectMapper jsonMapper = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
        for (var item : completed)
        {
            try
            {
                Map<?, ?> raw = jsonMapper.readValue(item.getDataJson(), Map.class);
                if (raw == null) throw new IllegalArgumentException("缺少已完成记录");
                String contract = value(raw.get("合同编号"));
                BigDecimal amount = null;
                try { amount = new BigDecimal(value(raw.get("售卖金额")).replace(",", "").replace("，", "")); }
                catch (NumberFormatException ignored) { /* 缺失或无法解析，保留为待核对。 */ }
                var row = new SigningAmount(String.valueOf(item.getId()), amount);
                if (contract.isEmpty()) result.add(signedAmountRow("", List.of(), List.of(row), "已完成商务或工单缺合同编号"));
                else signedRecords.computeIfAbsent(contract, key -> new ArrayList<>()).add(row);
            }
            catch (com.fasterxml.jackson.core.JsonProcessingException | IllegalArgumentException e)
            {
                result.add(signedAmountRow("", List.of(), List.of(new SigningAmount(String.valueOf(item.getId()), null)), "已完成记录无法读取"));
            }
        }
        Set<String> contracts = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        contracts.addAll(signedRecords.keySet());
        contracts.addAll(signedLeads.keySet());
        for (String contract : contracts)
        {
            var row = signedAmountRow(contract, signedLeads.getOrDefault(contract, List.of()),
                signedRecords.getOrDefault(contract, List.of()), null);
            if (!"金额一致".equals(row.get("status"))) result.add(row);
        }
        return result;
    }

    private static Map<String, Object> signedAmountRow(String contract, List<SigningAmount> leads, List<SigningAmount> completed, String reason)
    {
        BigDecimal leadAmount = signingTotal(leads);
        BigDecimal completedAmount = signingTotal(completed);
        BigDecimal difference = leadAmount == null || completedAmount == null ? null : completedAmount.subtract(leadAmount);
        String status = reason != null ? reason : leads.isEmpty() ? "未找到对应的已中标且已签署线索"
            : completed.isEmpty() ? "未找到对应的已完成商务或工单记录"
            : difference == null ? "金额未填写或不是有效数字" : difference.signum() == 0 ? "金额一致" : "合同签署金额不一致";
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("key", contract.isEmpty() ? status + ":" + (completed.isEmpty() ? leads.get(0) : completed.get(0)).reference() : contract);
        row.put("contractNo", contract);
        row.put("leadNumbers", String.join("、", leads.stream().map(SigningAmount::reference).toList()));
        row.put("completedCount", completed.size());
        row.put("leadAmount", leadAmount);
        row.put("completedAmount", completedAmount);
        row.put("difference", difference);
        row.put("status", status);
        row.put("suggestion", switch (status) {
            case "未找到对应的已中标且已签署线索" -> "请在线索跟进中核对合同编号、是否中标及是否已签署，并确认你有权查看对应线索。";
            case "未找到对应的已完成商务或工单记录" -> "请在已完成填报的商务或工单中补充对应合同，或核对合同编号是否填写一致。";
            case "已签署线索缺合同编号" -> "请在线索跟进中补全已签署合同的合同编号。";
            case "已完成商务或工单缺合同编号" -> "请在已完成填报的商务或工单中补全合同编号。";
            case "已完成记录无法读取" -> "请检查已完成填报中的原始记录，修正后重新导入。";
            case "金额未填写或不是有效数字" -> "请补全线索产出及商务、工单各条明细的售卖金额，并检查金额格式。";
            case "合同签署金额不一致" -> "请核对线索产出与商务、工单售卖金额合计；差额＝已完成金额－线索产出（均为元）。";
            default -> "";
        });
        return row;
    }

    private static BigDecimal signingTotal(List<SigningAmount> rows)
    {
        if (rows.isEmpty() || rows.stream().anyMatch(row -> row.amount() == null)) return null;
        return rows.stream().map(SigningAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    }

    private static String value(Object raw)
    {
        return raw == null ? "" : raw.toString().strip();
    }

    private static Map<String, Object> reconciliationRow(CrmBusinessLead lead, CrmBidInfo bid, String reason)
    {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("key", bid == null ? "lead:" + lead.getId() : "bid:" + bid.getId());
        row.put("leadNumber", bid == null ? lead.getLeadNumber() : bid.getLeadNumber());
        row.put("leadCustomerName", lead == null ? null : lead.getCustomerName());
        row.put("bidCustomerName", bid == null ? null : bid.getCustomerName());
        row.put("match", lead == null ? "缺少线索跟进" : bid == null ? "缺少中标信息" : "信息不一致");
        row.put("bidAmount", bid == null ? null : bid.getBidAmount());
        row.put("leadAmount", lead == null || lead.getOutputAmount() == null ? null : lead.getOutputAmount().movePointRight(4));
        row.put("reason", reason);
        row.put("suggestion", lead == null ? "请核对线索编号，并在线索跟进中补充对应记录或确认查看权限。"
            : bid == null ? "请核对线索编号，并在中标信息中补充对应记录或确认查看权限。"
            : "请按上述字段对照原始资料，在「线索跟进」或「中标信息」中修正后重新核查。");
        return row;
    }

    @Override public CrmBidInfo selectById(Long id) { return mapper.selectById(id); }
    @Override public List<CrmBidInfo> selectByIds(Long[] ids) { return mapper.selectByIds(ids); }

    @Override
    @Transactional
    public int insert(CrmBidInfo row)
    {
        row.setCustomerName(CrmCustomerNames.require(row.getCustomerName()));
        normalize(row);
        validateRequired(row);
        validateContract(row);
        ensureLeadNumberAvailable(row.getLeadNumber(), null);
        fillResponsibleUser(row);
        Date now = DateUtils.getNowDate();
        row.setCreateBy(SecurityUtils.getUsername());
        row.setCreateTime(now);
        row.setUpdateBy(SecurityUtils.getUsername());
        row.setUpdateTime(now);
        int count = mapper.insert(row);
        recordUpdate(row, count);
        return count;
    }

    @Override
    @Transactional
    public int update(CrmBidInfo row)
    {
        normalize(row);
        validateRequired(row);
        validateContract(row);
        CrmBidInfo previous = row.getId() == null ? null : mapper.selectById(row.getId());
        if (previous == null) throw new ServiceException("中标信息不存在");
        checkWritableOwner(previous);
        ensureLeadNumberAvailable(row.getLeadNumber(), row.getId());
        fillResponsibleUser(row);
        row.setUpdateBy(SecurityUtils.getUsername());
        row.setUpdateTime(DateUtils.getNowDate());
        int count = mapper.update(row);
        recordUpdate(row, count);
        if (previous != null && previous.getResponsibleUserId() != null
            && !previous.getResponsibleUserId().equals(row.getResponsibleUserId()))
        {
            recordUpdate(previous, 1);
        }
        return count;
    }

    @Override
    @Transactional
    public int importCurrent(CrmBidInfo row, int year)
    {
        row.setCustomerName(CrmCustomerNames.require(row.getCustomerName()));
        normalize(row);
        int currentYear = LocalDate.now(CRM_ZONE).getYear();
        if (year != currentYear)
            throw new ServiceException("本年中标只允许导入" + currentYear + "年模板");
        LocalDate bidDate = localDate(row.getBidDate());
        if (bidDate == null || bidDate.getYear() != currentYear)
            throw new ServiceException("中标日期必须在" + currentYear + "年内");
        row.setImportYear(null);
        validateRequired(row);
        fillResponsibleUser(row);
        return upsertImported(row);
    }

    @Override
    @Transactional
    public int importHistorical(CrmBidInfo row, int year)
    {
        row.setCustomerName(CrmCustomerNames.require(row.getCustomerName()));
        normalize(row);
        int previousYear = LocalDate.now(CRM_ZONE).getYear() - 1;
        if (year != previousYear)
            throw new ServiceException("历史中标只允许导入" + previousYear + "年模板");
        row.setImportYear(year);
        LocalDate bidDate = localDate(row.getBidDate());
        row.setBidTimeType(HISTORY);
        validateRequired(row);
        if (bidDate == null || bidDate.getYear() != year)
            throw new ServiceException("线索中标日期必须在" + year + "年内");
        fillResponsibleUser(row);
        return upsertImported(row);
    }

    private int upsertImported(CrmBidInfo row)
    {
        CrmBidInfo existing = mapper.selectByLeadNumber(row.getLeadNumber());
        if (existing != null) checkWritableOwner(existing);
        // 本年旧模板没有合同列，重复导入基础信息时保留已维护的合同数据。
        if (existing != null && row.getImportYear() == null && row.getContractSigned() == null
            && row.getContractNo() == null && row.getContractSignDate() == null)
        {
            row.setContractSigned(existing.getContractSigned());
            row.setContractNo(existing.getContractNo());
            row.setContractSignDate(existing.getContractSignDate());
        }
        validateContract(row);
        Date now = DateUtils.getNowDate();
        int count;
        if (existing == null)
        {
            row.setCreateBy(SecurityUtils.getUsername());
            row.setCreateTime(now);
            row.setUpdateBy(SecurityUtils.getUsername());
            row.setUpdateTime(now);
            count = mapper.insert(row);
        }
        else
        {
            row.setId(existing.getId());
            row.setUpdateBy(SecurityUtils.getUsername());
            row.setUpdateTime(now);
            count = mapper.update(row);
        }
        recordUpdate(row, count);
        if (existing != null && existing.getResponsibleUserId() != null
            && !existing.getResponsibleUserId().equals(row.getResponsibleUserId()))
        {
            recordUpdate(existing, 1);
        }
        return count;
    }

    @Override
    @Transactional
    public int deleteByIds(Long[] ids)
    {
        Set<Long> allowed = CrmDataScopeUtils.getBidInfoTeamLeadUserIds();
        List<CrmBidInfo> rows = mapper.selectByIdsForUpdate(ids);
        if (allowed != null)
        {
            for (CrmBidInfo row : rows)
            {
                Long ownerId = CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getCustomerRelationOwner());
                if (!CrmDataScopeUtils.isOperable(allowed, ownerId))
                    throw new ServiceException("无权删除该责任人的中标信息", 403);
            }
        }
        int count = mapper.deleteByIds(ids);
        if (count > 0 && rows != null) for (CrmBidInfo row : rows) recordUpdate(row, 1);
        return count;
    }

    private void validateRequired(CrmBidInfo row)
    {
        if (row == null) throw new ServiceException("中标信息不能为空");
        if (!(fieldMaintenance != null && fieldMaintenance.validateConfigured("bidInfo", "bidTimeType", row.getBidTimeType())) && !CURRENT_WEEK.equals(row.getBidTimeType()) && !HISTORY.equals(row.getBidTimeType()))
            throw new ServiceException("中标时间只能填写历史中标或本周中标");
        if (row.getBidDate() == null) throw new ServiceException("中标日期不能为空");
        require(row.getCustomerName(), "客户名称");
        require(row.getLeadNumber(), "线索编号");
        require(row.getCustomerRelationOwner(), "客户关系责任人");
        validateAmount(row.getBidAmount(), "中标金额");
        validateStakeBidDate(leadMapper.selectByLeadNumberForUpdate(row.getLeadNumber()), row);
    }

    static void validateStakeBidDate(CrmBusinessLead lead, CrmBidInfo bid)
    {
        if (lead == null || bid == null || !"投果-中标".equals(lead.getCurrentStage())) return;
        LocalDate stakeDate = localDate(lead.getStakeDate());
        LocalDate bidDate = localDate(bid.getBidDate());
        if (stakeDate == null || bidDate == null || !stakeDate.equals(bidDate))
            throw new ServiceException("当前节点为投果-中标时，线索[" + lead.getLeadNumber() + "]的打桩日期（"
                + (stakeDate == null ? "未填写" : stakeDate) + "）必须与中标信息中的中标日期（"
                + (bidDate == null ? "未填写" : bidDate) + "）一致");
    }

    private static void validateContract(CrmBidInfo row)
    {
        if (row.getContractSigned() != null && !"是".equals(row.getContractSigned()) && !"否".equals(row.getContractSigned()))
            throw new ServiceException("合同是否已签署只能填写是或否");
        if ("是".equals(row.getContractSigned()))
        {
            require(row.getContractNo(), "合同编号");
            if (row.getContractSignDate() == null) throw new ServiceException("合同签署日期不能为空");
        }
        if (row.getContractNo() != null && row.getContractNo().length() > 100)
            throw new ServiceException("合同编号最多100个字符");
    }

    private void fillResponsibleUser(CrmBidInfo row)
    {
        List<Long> userIds = CrmResponsibleUserUtils.resolveUserIdsByOwnerText(row.getCustomerRelationOwner());
        if (userIds.isEmpty()) throw new ServiceException("未找到客户关系责任人对应的有效用户：" + row.getCustomerRelationOwner());
        row.setResponsibleUserId(userIds.get(0));
        checkWritableOwner(row);
    }

    /** 中标信息仅对组长及以上开放，专属规则：可见即可写，不套用其它模块的实名只读限制。 */
    private void checkWritableOwner(CrmBidInfo row)
    {
        if (!com.ruoyi.system.utils.CrmRoleLevelUtils.isLeader()
                || !CrmDataScopeUtils.isOperable(CrmDataScopeUtils.getBidInfoTeamLeadUserIds(),
                    CrmNamedDataExemption.ownerId(row.getResponsibleUserId(), row.getCustomerRelationOwner())))
            throw new ServiceException("无权修改该责任人的中标信息", 403);
    }

    private void ensureLeadNumberAvailable(String leadNumber, Long currentId)
    {
        CrmBidInfo existing = mapper.selectByLeadNumber(leadNumber);
        if (existing != null && (currentId == null || !currentId.equals(existing.getId())))
            throw new ServiceException("线索编号“" + leadNumber + "”已存在");
    }

    private void recordUpdate(CrmBidInfo row, int count)
    {
        if (count <= 0 || row == null || row.getResponsibleUserId() == null) return;
        try { weeklyReportService.recordUpdate(row.getResponsibleUserId(), row.getCustomerRelationOwner(), "bid_info", count); }
        catch (Exception ignored) { }
    }

    private void normalize(CrmBidInfo row)
    {
        if (row == null) return;
        String bidTimeType = trim(row.getBidTimeType());
        row.setBidTimeType("本周新增".equals(bidTimeType) ? CURRENT_WEEK : bidTimeType);
        row.setCustomerName(trim(row.getCustomerName()));
        row.setLeadNumber(trim(row.getLeadNumber()));
        row.setLeadName(trim(row.getLeadName()));
        row.setCustomerRelationOwner(trim(row.getCustomerRelationOwner()));
        row.setContractNo(trim(row.getContractNo()));
        row.setContractSigned(trim(row.getContractSigned()));
    }

    private static LocalDate localDate(Date date)
    {
        if (date == null) return null;
        if (date instanceof java.sql.Date) return ((java.sql.Date) date).toLocalDate();
        return date.toInstant().atZone(CRM_ZONE).toLocalDate();
    }
    private static void require(String value, String label)
    {
        if (blank(value)) throw new ServiceException(label + "不能为空");
    }
    private static void validateAmount(BigDecimal value, String label)
    {
        if (value == null) throw new ServiceException(label + "不能为空");
        if (value.signum() < 0) throw new ServiceException(label + "不能小于0");
        if (value.scale() > 2) throw new ServiceException(label + "最多保留两位小数");
        if (value.precision() - value.scale() > 16) throw new ServiceException(label + "金额过大");
    }
    private static boolean blank(String value) { return value == null || value.trim().isEmpty(); }
    private static String trim(String value)
    {
        if (value == null) return null;
        String text = value.trim();
        return text.isEmpty() ? null : text;
    }
}
