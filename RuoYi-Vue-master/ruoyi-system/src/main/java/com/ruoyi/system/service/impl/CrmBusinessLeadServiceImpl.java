package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmBusinessLeadPermissionUtils;
import com.ruoyi.system.utils.CrmSigningChangeRules;
import com.ruoyi.system.service.ICrmSigningChangeService;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.system.utils.CrmLeadModificationSummary;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import com.ruoyi.system.mapper.CrmBidInfoMapper;
import com.ruoyi.system.service.ICrmCompletedService;
import com.ruoyi.system.service.ICrmCompletedService.LeadContract;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.mapper.CrmBusinessLeadMapper;
import com.ruoyi.system.service.ICrmBusinessLeadService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.CrmFridayRefreshTask;
import com.ruoyi.system.service.CrmFieldMaintenanceService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmBatchUtils;

@Service
public class CrmBusinessLeadServiceImpl implements ICrmBusinessLeadService, CrmFridayRefreshTask
{
    @Autowired(required = false)
    private CrmFieldMaintenanceService fieldMaintenance;
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<String> CUSTOMER_NATURES = setOf("无商务客户", "责任商务客户", "新客户", "非责任商务客户");
    private static final Set<String> PROMOTION_PRODUCTS = setOf(
        "制度升级", "版本升级类", "新品推广-S金数", "新品推广-财务公司EAST", "新品推广-数据治理",
        "新品推广-统一监管报送", "新品推广-一表通", "新品推广-征信", "功能改造类", "接口改造类");
    private static final Set<String> STAGES = setOf("立项", "交流", "预算", "报价", "投标", "投果-中标", "投果-败标");
    private static final Set<Integer> CYCLE_DAYS = new HashSet<>(Arrays.asList(14, 28, 42, 56));
    private static final Set<String> STATUS_CATEGORIES = setOf(
        "意向沟通", "方案交流", "关系建联", "需求确认", "采购竞争", "价格磋商", "预售沟通", "合同签署");
    private static final Set<String> YES_NO = setOf("是", "否");

    @Autowired private CrmBusinessLeadMapper mapper;
    @Autowired private CrmBidInfoMapper bidInfoMapper;
    @Autowired private ICrmCompletedService completedService;
    @Autowired private ICrmWeeklyReportService weeklyReportService;
    @Autowired private ICrmSigningChangeService signingChangeService;

    @Override
    public List<CrmBusinessLead> selectList(CrmBusinessLead query)
    {
        List<CrmBusinessLead> rows = mapper.selectList(query);
        var summaryUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        String summaryLevel = CrmLeadModificationSummary.level(summaryUser);
        LocalDate today = LocalDate.now(CRM_ZONE);
        rows.forEach(row -> row.setLeaderSummaries(CrmLeadModificationSummary.visible(row.getLeaderSummaryJson(), summaryLevel, today)));
        List<Long> summaryIds = rows.stream().filter(row -> !row.getLeaderSummaries().isEmpty()).map(CrmBusinessLead::getId).toList();
        if (!summaryIds.isEmpty()) {
            java.util.Map<Long, String> reads = new java.util.HashMap<>();
            for (var receipt : mapper.selectLeaderSummaryReads(summaryUser.getUserId(), summaryIds))
                reads.put(((Number) receipt.get("leadId")).longValue(), (String) receipt.get("version"));
            for (CrmBusinessLead row : rows) {
                String version = CrmLeadModificationSummary.version(row.getLeaderSummaries());
                row.setLeaderSummaryVersion(version);
                row.setLeaderSummaryRead(version != null && version.equals(reads.get(row.getId())));
            }
        }
        rows.forEach(row -> applySigningWarning(row, today));
        if (rows.stream().anyMatch(row -> "是".equals(row.getContractSigned())))
        {
            Set<LeadContract> current = new HashSet<>(completedService.findLeadContracts(null, false).stream()
                .map(contract -> new LeadContract(contract.contractNo(), contract.customer(), null)).toList());
            for (CrmBusinessLead row : rows)
                row.setContractNeedsReview("是".equals(row.getContractSigned()) && !current.contains(contractKey(row)));
        }
        return rows;
    }

    @Override
    @Transactional
    public void markLeaderSummaryRead(Long id, String version)
    {
        if (id == null || version == null || !version.matches("[0-9a-f]{64}")) throw new ServiceException("修改总结版本无效");
        CrmBusinessLead row = mapper.selectByIdForUpdate(id);
        if (row == null) throw new ServiceException("数据不存在或无权查看");
        CrmBusinessLead query = new CrmBusinessLead();
        query.getParams().put("ids", List.of(id));
        CrmBusinessLeadPermissionUtils.applyReadScope(query);
        if (mapper.selectList(query).isEmpty()) throw new ServiceException("数据不存在或无权查看");
        var summaryUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        var summaries = CrmLeadModificationSummary.visible(row.getLeaderSummaryJson(), CrmLeadModificationSummary.level(summaryUser));
        if (!version.equals(CrmLeadModificationSummary.version(summaries))) throw new ServiceException("修改总结已更新，请刷新后查看");
        mapper.markLeaderSummaryRead(id, summaryUser.getUserId(), version);
    }
    static CrmBusinessLead applySigningWarning(CrmBusinessLead row, LocalDate today)
    {
        if (row == null) return null;
        row.setChangeType(CrmSigningChangeRules.changeType(row));
        row.setStageRemainingDays(CrmSigningChangeRules.remainingDays(row, today));
        row.setStageDeadline(CrmSigningChangeRules.isEligible(row) && CrmSigningChangeRules.deadline(row) != null
            ? CrmSigningChangeRules.deadline(row).toString() : null);
        return row;
    }

    @Override public CrmBusinessLead selectById(Long id) { return applySigningWarning(mapper.selectById(id), LocalDate.now(CRM_ZONE)); }
    @Override public List<CrmBusinessLead> selectByIds(Long[] ids) {
        List<CrmBusinessLead> rows = mapper.selectByIds(ids);
        rows.forEach(row -> applySigningWarning(row, LocalDate.now(CRM_ZONE)));
        return rows;
    }
    @Override public CrmBusinessLead selectByLeadNumber(String leadNumber) { return applySigningWarning(mapper.selectByLeadNumber(leadNumber), LocalDate.now(CRM_ZONE)); }

    @Override
    @Transactional
    public int updateEditable(CrmBusinessLead row)
    {
        if (row == null || row.getId() == null) throw new ServiceException("线索数据不存在");
        CrmBusinessLead existing = mapper.selectByIdForUpdate(row.getId());
        if (existing == null) throw new ServiceException("线索数据不存在");
        assertNamedWritable(existing);
        row.setLeadNumber(existing.getLeadNumber());
        boolean outcomeEdited = prepareOutcome(row, existing);
        normalizeAll(row);
        row.setExpectedSignDate(preserveDateTime(row.getExpectedSignDate(), existing.getExpectedSignDate()));
        row.setExpectedBidResultDate(preserveDateTime(row.getExpectedBidResultDate(), existing.getExpectedBidResultDate()));
        row.setDecisionMakerStakeDate(preserveDateTime(row.getDecisionMakerStakeDate(), existing.getDecisionMakerStakeDate()));
        row.setCompetitorStakeDate(preserveDateTime(row.getCompetitorStakeDate(), existing.getCompetitorStakeDate()));
        row.setHigherPricePlanStakeDate(preserveDateTime(row.getHigherPricePlanStakeDate(), existing.getHigherPricePlanStakeDate()));
        row.setWinningPlanStakeDate(preserveDateTime(row.getWinningPlanStakeDate(), existing.getWinningPlanStakeDate()));
        row.setInfluenceDecisionMakerStakeDate(preserveDateTime(row.getInfluenceDecisionMakerStakeDate(), existing.getInfluenceDecisionMakerStakeDate()));
        applyFridayCalculation(row, LocalDate.now(CRM_ZONE));
        prepareSigningChange(row, existing);
        validateEditable(row);
        resolveResponsibleUsers(row);
        assertNamedWritable(row);
        fillDatabaseRequiredText(row);
        row.setUpdateBy(SecurityUtils.getUsername());
        row.setUpdateTime(DateUtils.getNowDate());
        int count = mapper.updateEditable(row);
        if (outcomeEdited) syncBid(row);
        syncSigningChange(row);
        recordLeaderSummary(existing, row.getId(), count);
        recordUpdates(existing, row, count);
        return count;
    }

    @Override
    @Transactional
    public int insert(CrmBusinessLead row)
    {
        if (row == null) throw new ServiceException("请填写线索数据");
        row.setCustomerName(CrmCustomerNames.require(row.getCustomerName()));
        row.setId(null);
        normalizeAll(row);
        applyFridayCalculation(row, LocalDate.now(CRM_ZONE));
        require(row.getLeadNumber(), "线索编号");
        if (row.getLeadNumber().length() > 100) throw new ServiceException("线索编号不能超过100个字符");
        if (row.getCustomerRelationOwner() == null && row.getBusinessOwner() == null)
            row.setCustomerRelationOwner(SecurityUtils.getLoginUser().getUser().getNickName());
        prepareOutcome(row, null);
        validateEditable(row);
        prepareSigningChange(row, null);
        resolveResponsibleUsers(row);
        assertNamedWritable(row);
        fillDatabaseRequiredText(row);
        row.setCreateBy(SecurityUtils.getUsername());
        row.setCreateTime(DateUtils.getNowDate());
        row.setUpdateBy(row.getCreateBy());
        row.setUpdateTime(row.getCreateTime());
        int count;
        try { count = mapper.insert(row); }
        catch (DuplicateKeyException e) { throw new ServiceException("线索编号已存在：" + row.getLeadNumber()); }
        syncBid(row);
        syncSigningChange(row);
        recordUpdates(null, row, count);
        return count;
    }

    @Override
    @Transactional
    public int importUpsert(CrmBusinessLead row)
    {
        row.setCustomerName(CrmCustomerNames.require(row.getCustomerName()));
        normalizeAll(row);
        applyFridayCalculation(row, LocalDate.now(CRM_ZONE));
        require(row.getLeadNumber(), "线索编号");
        CrmBusinessLead existing = mapper.selectByLeadNumberForUpdate(row.getLeadNumber());
        if (existing != null) assertNamedWritable(existing);
        boolean outcomeEdited = prepareOutcome(row, existing);
        String[] automaticFields = { "expectedCompletionDate", "cycleDays" };
        validateImport(row);
        prepareSigningChange(row, existing);
        resolveResponsibleUsers(row);
        assertNamedWritable(row);
        fillDatabaseRequiredText(row);
        int count;
        try
        {
            if (existing == null)
            {
                row.setCreateBy(SecurityUtils.getUsername());
                row.setCreateTime(DateUtils.getNowDate());
                row.setUpdateBy(SecurityUtils.getUsername());
                row.setUpdateTime(DateUtils.getNowDate());
                count = mapper.insert(row);
            }
            else
            {
                row.setId(existing.getId());
                row.setUpdateBy(SecurityUtils.getUsername());
                row.setUpdateTime(DateUtils.getNowDate());
                count = mapper.updateAll(row);
            }
        }
        catch (DuplicateKeyException e)
        {
            throw new ServiceException("线索编号已存在：" + row.getLeadNumber());
        }
        if (outcomeEdited) syncBid(row);
        syncSigningChange(row);
        recordLeaderSummary(existing, row.getId(), count, automaticFields);
        recordUpdates(existing, row, count);
        return count;
    }

    private void recordLeaderSummary(CrmBusinessLead previous, Long id, int count, String... automaticFields)
    {
        if (previous == null || count <= 0) return;
        var actor = CrmRoleLevelUtils.getCurrentResolvedUser();
        String level = CrmLeadModificationSummary.level(actor);
        String summary = CrmLeadModificationSummary.merge(previous, mapper.selectById(id), level, actor, automaticFields);
        if (summary != null) mapper.updateLeaderSummary(id, summary);
    }

    private void prepareSigningChange(CrmBusinessLead row, CrmBusinessLead existing)
    {
        row.setSigningDueDate(null);
        if (existing != null) {
            row.setSigningDueDate(java.util.Objects.equals(row.getCurrentStage(), existing.getCurrentStage())
                && java.util.Objects.equals(row.getStakeDate(), existing.getStakeDate()) ? existing.getSigningDueDate() : null);
            row.setUnsignedAwardDate(existing.getUnsignedAwardDate());
        }
        row.setGenerateChange(trim(row.getGenerateChange()));
        row.setChangeType(CrmSigningChangeRules.changeType(row));
        CrmSigningChangeRules.validateDecision(row, LocalDate.now(CRM_ZONE));
    }

    private void syncSigningChange(CrmBusinessLead row)
    {
        if (CrmSigningChangeRules.isEligible(row) && "是".equals(row.getNeedChange()) && "是".equals(row.getGenerateChange()))
            signingChangeService.triggerChange(row.getId());
        else signingChangeService.cleanupAbandoned(row.getId());
    }

    boolean prepareOutcome(CrmBusinessLead row, CrmBusinessLead existing)
    {
        String status = row.getFollowUpStatus();
        if (status != null)
        {
            switch (status)
            {
                case "线索放弃" -> { row.setLeadDisposition("放弃"); row.setContractSigned(null); }
                case "跟进中" -> { row.setLeadDisposition(""); row.setContractSigned(null); }
                case "中标未签署合同" -> { row.setLeadDisposition("中标"); row.setContractSigned("否"); }
                case "中标已签署合同" -> { row.setLeadDisposition("中标"); row.setContractSigned("是"); }
                default -> throw new ServiceException("请选择有效的跟进情况");
            }
        }
        if ("是".equals(row.getContractSigned()) || (row.getLeadDisposition() == null && existing != null && "是".equals(existing.getContractSigned())))
        {
            row.setStatusCategory("合同签署");
            row.setExpectedSignDate(existing == null ? null : existing.getExpectedSignDate());
        }
        if (row.getLeadDisposition() == null && existing != null)
        {
            row.setLeadDisposition(existing.getLeadDisposition());
            row.setOutputAmount(existing.getOutputAmount());
            row.setContractSigned(existing.getContractSigned());
            row.setContractNo(existing.getContractNo());
            row.setContractCustomer(existing.getContractCustomer());
            row.setContractProduct(existing.getContractProduct());
            return false;
        }

        row.setLeadDisposition(trim(row.getLeadDisposition()));
        row.setContractSigned(trim(row.getContractSigned()));
        row.setContractNo(trim(row.getContractNo()));
        row.setContractCustomer(trim(row.getContractCustomer()));
        row.setContractProduct(trim(row.getContractProduct()));
        if (row.getLeadDisposition() != null && !Set.of("中标", "放弃").contains(row.getLeadDisposition()))
            throw new ServiceException("线索状态只能选择中标或放弃");
        validateNonNegative(row.getOutputAmount(), "产出");
        if (row.getOutputAmount() != null && (row.getOutputAmount().scale() > 2
            || row.getOutputAmount().precision() - row.getOutputAmount().scale() > 16))
            throw new ServiceException("产出最多保留两位小数，整数部分最多16位");
        if ("中标".equals(row.getLeadDisposition()))
        {
            if (row.getOutputAmount() == null) throw new ServiceException("中标线索必须填写产出");
            if (!"是".equals(row.getContractSigned()) && !"否".equals(row.getContractSigned()))
                throw new ServiceException("中标线索必须填写是否签署合同");
        }
        if (row.getContractSigned() != null && !YES_NO.contains(row.getContractSigned()))
            throw new ServiceException("是否签署合同只能选择是或否");
        if ("是".equals(row.getContractSigned()))
        {
            require(row.getContractNo(), "合同编号");
            if (row.getContractNo().codePointCount(0, row.getContractNo().length()) > 100)
                throw new ServiceException("合同编号不能超过100个字符");
            if (existing != null && row.getContractNo().equals(trim(existing.getContractNo())))
            {
                if (row.getContractCustomer() == null) row.setContractCustomer(existing.getContractCustomer());
                if (row.getContractProduct() == null) row.setContractProduct(existing.getContractProduct());
            }
        }
        else
        {
            row.setContractNo(null);
            row.setContractCustomer(null);
            row.setContractProduct(null);
        }
        return true;
    }

    static LeadContract contractKey(CrmBusinessLead row)
    {
        return new LeadContract(trim(row.getContractNo()), trim(row.getCustomerName()), null);
    }

    private void syncBid(CrmBusinessLead row)
    {
        if ("中标".equals(row.getLeadDisposition())) bidInfoMapper.updateLeadContract(row);
    }

    @Scheduled(cron = CrmContractServiceImpl.EXPECTED_SIGN_CLEAR_CRON, zone = "Asia/Shanghai")
    @Transactional
    public void clearUnsignedEveryThursday()
    {
        if (mapper.claimSignRollover(weeklyReportService.getCurrentWeekKey()) == 0) return;
        mapper.clearUnsignedFill();
        List<CrmBusinessLead> affected = mapper.selectExpectedSignDatesForRollover();
        mapper.clearExpectedSignDates();
        // 日期清空后撤回原周报提交状态，要求责任人重新补填、提交。
        for (CrmBusinessLead row : affected) recordUpdates(row, null, 1);
    }

    @Override
    @Transactional
    public int deleteByIds(Long[] ids)
    {
        List<CrmBusinessLead> rows = mapper.selectByIds(ids);
        for (CrmBusinessLead row : rows) assertNamedWritable(row);
        for (Long id : ids) signingChangeService.cleanupAbandoned(id);
        int count = mapper.deleteByIds(ids);
        if (count > 0) mapper.deleteLeaderSummaryReads(ids);
        if (count > 0 && rows != null)
        {
            for (CrmBusinessLead row : rows) recordUpdates(row, null, 1);
        }
        return count;
    }

    @Override
    public int order()
    {
        return 60;
    }

    @Override
    public String moduleName()
    {
        return "商机线索";
    }

    @Override
    @Transactional
    public void refreshFriday(LocalDate friday)
    {
        List<CrmBusinessLead> rows = mapper.selectCalculationRows();
        for (CrmBusinessLead row : rows)
        {
            applyFridayCalculation(row, friday);
        }
        CrmBatchUtils.forEachBatch(rows, mapper::batchUpdateCalculatedFields);
    }

    static void applyFridayCalculation(CrmBusinessLead row, LocalDate today)
    {
        if (row == null || today == null) return;
        row.setCycleDays(cycleForStage(trim(row.getCurrentStage())));
        LocalDate completion = CrmSigningChangeRules.completion(row);
        row.setExpectedCompletionDate(completion == null ? null : toDate(completion));
    }

    static Integer cycleForStage(String stage) { return CrmSigningChangeRules.cycleForStage(stage); }

    private static Date preserveDateTime(Date incoming, Date existing)
    {
        return incoming != null && existing != null && toLocalDate(incoming).equals(toLocalDate(existing)) ? existing : incoming;
    }

    void validateImport(CrmBusinessLead row)
    {
        require(row.getLeadNumber(), "线索编号");
        validateEditable(row);
    }

    private void validateEditable(CrmBusinessLead row)
    {
        if (row.getLeadConfirmationDate() == null) throw new ServiceException("确认线索日期必填");
        validateOption(row.getCustomerNature(), CUSTOMER_NATURES, "客户性质");
        validateOption(row.getPromotionProduct(), PROMOTION_PRODUCTS, "推广产品");
        require(row.getCurrentStage(), "当前节点");
        require(row.getStatusCategory(), "状态分类");
        if ("是".equals(row.getGroupChatReturned()) && row.getReturnDate() == null)
            throw new ServiceException("交流群已回传时，回传日期必填");
        validateOption(row.getCurrentStage(), STAGES, "当前节点");
        validateOption(row.getGroupChatReturned(), YES_NO, "交流群是否回传");
        validateOption(row.getCustomerHasBudget(), YES_NO, "客户是否有预算");
        validateOption(row.getOurCompanyIsIntendedVendor(), YES_NO, "我司是否是意向厂商");
        validateOption(row.getProjectHasHandshake(), YES_NO, "工程是否握手");
        validateOption(row.getStatusCategory(), STATUS_CATEGORIES, "状态分类");
        validateOption(row.getNeedChange(), YES_NO, "是否需要变更");
        if (row.getCycleDays() != null && !CYCLE_DAYS.contains(row.getCycleDays()))
            throw new ServiceException("时间周期只能选择14、28、42或56");
        if ("投果-中标".equals(row.getCurrentStage()))
            CrmBidInfoServiceImpl.validateStakeBidDate(row, bidInfoMapper.selectByLeadNumberForUpdate(row.getLeadNumber()));
    }

    private void normalizeEditable(CrmBusinessLead row)
    {
        row.setCustomerNature(trim(row.getCustomerNature()));
        row.setPromotionProduct(trim(row.getPromotionProduct()));
        row.setNeedChange(trim(row.getNeedChange()));
        row.setAnomalyReason(trim(row.getAnomalyReason()));
        row.setCurrentStage(trim(row.getCurrentStage()));
        row.setStakeStatus(trim(row.getStakeStatus()));
        row.setGroupChatReturned(trim(row.getGroupChatReturned()));
        row.setFiveStakeExecution(trim(row.getFiveStakeExecution()));
        row.setCustomerHasBudget(trim(row.getCustomerHasBudget()));
        row.setOurCompanyIsIntendedVendor(trim(row.getOurCompanyIsIntendedVendor()));
        row.setProjectHasHandshake(trim(row.getProjectHasHandshake()));
        row.setStatusCategory(trim(row.getStatusCategory()));
        row.setFollowUpDescription(trim(row.getFollowUpDescription()));
    }

    private void normalizeAll(CrmBusinessLead row)
    {
        normalizeEditable(row);
        row.setCustomerName(trim(row.getCustomerName()));
        row.setLeadName(trim(row.getLeadName()));
        row.setBusinessOwner(trim(row.getBusinessOwner()));
        row.setCustomerRelationOwner(trim(row.getCustomerRelationOwner()));
        row.setLeadNumber(trim(row.getLeadNumber()));
    }

    private void resolveResponsibleUsers(CrmBusinessLead row)
    {
        List<Long> userIds = CrmResponsibleUserUtils.resolveUserIdsByOwnerTexts(
            row.getCustomerRelationOwner(), row.getBusinessOwner());
        row.setResponsibleUserIds(CrmResponsibleUserUtils.joinUserIds(userIds));
        row.setResponsibleUserId(userIds.isEmpty() ? null : userIds.get(0));
    }

    private void recordUpdates(CrmBusinessLead before, CrmBusinessLead after, int count)
    {
        if (count <= 0) return;
        if (after != null) {
            var changes = CrmLeadModificationSummary.changes(before, mapper.selectById(after.getId()),
                "expectedCompletionDate", "cycleDays", "stageDeadline", "stageRemainingDays", "changeType");
            if (!changes.isEmpty()) mapper.insertActivity(after.getId(), SecurityUtils.getUsername(),
                com.alibaba.fastjson2.JSON.toJSONString(changes));
        }
        Set<Long> userIds = new LinkedHashSet<>();
        addResponsibleUserIds(userIds, before);
        addResponsibleUserIds(userIds, after);
        String userName = after != null ? after.getCustomerRelationOwner()
            : (before == null ? null : before.getCustomerRelationOwner());
        for (Long userId : userIds)
        {
            try { weeklyReportService.recordUpdate(userId, userName, "business_lead", count); }
            catch (Exception ignored) { }
        }
    }

    private static void addResponsibleUserIds(Set<Long> target, CrmBusinessLead row)
    {
        if (row == null) return;
        Set<Long> rowUserIds = CrmResponsibleUserUtils.parseUserIds(row.getResponsibleUserIds());
        if (rowUserIds.isEmpty() && row.getResponsibleUserId() != null) rowUserIds.add(row.getResponsibleUserId());
        target.addAll(rowUserIds);
    }

    /**
     * 历史表结构中这两列为 NOT NULL；业务上允许导入、修改时留空，提交周报时再校验。
     */
    static void fillDatabaseRequiredText(CrmBusinessLead row)
    {
        if (row.getCustomerName() == null) row.setCustomerName("");
        if (row.getCustomerRelationOwner() == null) row.setCustomerRelationOwner("");
    }

    private static void require(String value, String label)
    {
        if (value == null || value.trim().isEmpty()) throw new ServiceException(label + "不能为空");
    }

    private void validateOption(String value, Set<String> options, String label)
    {
        if (fieldMaintenance != null && fieldMaintenance.validateConfiguredLabel("businessLead", label, value)) return;
        if (value != null && !value.isEmpty() && !options.contains(value)) throw new ServiceException(label + "填写不正确");
    }

    private static void validateNonNegative(BigDecimal value, String label)
    {
        if (value != null && value.signum() < 0) throw new ServiceException(label + "不能小于0");
    }

    private static String trim(String value)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static LocalDate toLocalDate(Date date)
    {
        if (date instanceof java.sql.Date) return ((java.sql.Date) date).toLocalDate();
        return Instant.ofEpochMilli(date.getTime()).atZone(CRM_ZONE).toLocalDate();
    }

    private static Date toDate(LocalDate date)
    {
        return java.sql.Date.valueOf(date);
    }

    private static Set<String> setOf(String... values)
    {
        return new HashSet<>(Arrays.asList(values));
    }
    private void assertNamedWritable(CrmBusinessLead row)
    {
        if (SecurityUtils.getAuthentication() != null
                && !CrmBusinessLeadPermissionUtils.canCurrentUserWrite(row))
            throw new ServiceException("无权修改该线索责任人的数据");
    }

}
