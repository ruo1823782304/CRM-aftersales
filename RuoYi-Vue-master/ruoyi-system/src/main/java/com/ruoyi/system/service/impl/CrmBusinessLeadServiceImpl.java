package com.ruoyi.system.service.impl;

import java.math.BigDecimal;
import java.time.DayOfWeek;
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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.CrmBusinessLead;
import com.ruoyi.system.mapper.CrmBusinessLeadMapper;
import com.ruoyi.system.service.ICrmBusinessLeadService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

@Service
public class CrmBusinessLeadServiceImpl implements ICrmBusinessLeadService
{
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<String> CUSTOMER_NATURES = setOf("无商务客户", "责任商务客户", "新客户", "非责任商务客户");
    private static final Set<String> PROMOTION_PRODUCTS = setOf(
        "版本升级类", "新品推广类-S级金数", "新品推广类-跨模块校验", "新品推广类-NUPS金数",
        "新品推广类-其他", "新品推广类-受益所有人", "新品推广类-一表通",
        "制度升级类-26年制度升级", "制度升级类-金数数据质量管理");
    private static final Set<String> STAGES = setOf("立项", "交流", "预算", "报价", "投标", "投果-中标", "投果-败标");
    private static final Set<String> FIVE_STAKES = setOf(
        "搞清核心决策人", "搞清最主要竞争对手", "谋定更高价格方案", "谋定中标方案", "拿谋定方案去影响核心决策人");
    private static final Set<String> STATUS_CATEGORIES = setOf(
        "意向沟通", "方案交流", "关系建联", "需求确认", "采购竞争", "价格磋商", "预售沟通", "合同签署");
    private static final Set<String> YES_NO = setOf("是", "否");

    @Autowired private CrmBusinessLeadMapper mapper;
    @Autowired private ICrmWeeklyReportService weeklyReportService;

    @Override public List<CrmBusinessLead> selectList(CrmBusinessLead query) { return mapper.selectList(query); }
    @Override public CrmBusinessLead selectById(Long id) { return mapper.selectById(id); }
    @Override public List<CrmBusinessLead> selectByIds(Long[] ids) { return mapper.selectByIds(ids); }
    @Override public CrmBusinessLead selectByLeadNumber(String leadNumber) { return mapper.selectByLeadNumber(leadNumber); }

    @Override
    @Transactional
    public int updateEditable(CrmBusinessLead row)
    {
        if (row == null || row.getId() == null) throw new ServiceException("线索数据不存在");
        CrmBusinessLead existing = mapper.selectById(row.getId());
        if (existing == null) throw new ServiceException("线索数据不存在");
        normalizeAll(row);
        applyFridayCalculation(row, LocalDate.now(CRM_ZONE));
        validateEditable(row);
        resolveResponsibleUsers(row);
        fillDatabaseRequiredText(row);
        row.setUpdateBy(SecurityUtils.getUsername());
        row.setUpdateTime(DateUtils.getNowDate());
        int count = mapper.updateEditable(row);
        recordUpdates(existing, row, count);
        return count;
    }

    @Override
    @Transactional
    public int importUpsert(CrmBusinessLead row)
    {
        normalizeAll(row);
        applyFridayCalculation(row, LocalDate.now(CRM_ZONE));
        validateImport(row);
        resolveResponsibleUsers(row);
        fillDatabaseRequiredText(row);
        CrmBusinessLead existing = mapper.selectByLeadNumber(row.getLeadNumber());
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
        recordUpdates(existing, row, count);
        return count;
    }

    @Override
    @Transactional
    public int deleteByIds(Long[] ids)
    {
        List<CrmBusinessLead> rows = mapper.selectByIds(ids);
        int count = mapper.deleteByIds(ids);
        if (count > 0 && rows != null)
        {
            for (CrmBusinessLead row : rows) recordUpdates(row, null, 1);
        }
        return count;
    }

    /** 与客户服务已完成一致：周五凌晨刷新存量，周五后续写入也走同一计算函数。 */
    @Scheduled(cron = "0 45 1 * * FRI", zone = "Asia/Shanghai")
    @Transactional
    public void refreshCalculatedFieldsWeekly()
    {
        refreshCalculatedFieldsForFriday(LocalDate.now(CRM_ZONE));
    }

    void refreshCalculatedFieldsForFriday(LocalDate friday)
    {
        for (CrmBusinessLead row : mapper.selectCalculationRows())
        {
            applyFridayCalculation(row, friday);
            mapper.updateCalculatedFields(row);
        }
    }

    static void applyFridayCalculation(CrmBusinessLead row, LocalDate today)
    {
        if (row == null || today == null || today.getDayOfWeek() != DayOfWeek.FRIDAY) return;
        String stage = trim(row.getCurrentStage());
        Integer days = cycleForStage(stage);
        if (days == null)
        {
            row.setCycleDays(null);
            row.setExpectedCompletionDate(null);
            row.setNeedChange("否");
            return;
        }
        row.setCycleDays(days);
        if (row.getStakeDate() == null)
        {
            row.setExpectedCompletionDate(null);
            row.setNeedChange("否");
            return;
        }
        LocalDate completion = toLocalDate(row.getStakeDate()).plusDays(days);
        row.setExpectedCompletionDate(toDate(completion));
        row.setNeedChange(today.isAfter(completion) ? "是" : "否");
    }

    static Integer cycleForStage(String stage)
    {
        if ("立项".equals(stage) || "交流".equals(stage) || "预算".equals(stage)) return 28;
        if ("报价".equals(stage)) return 56;
        if ("投标".equals(stage)) return 14;
        if ("投果-中标".equals(stage)) return 42;
        return null;
    }

    void validateImport(CrmBusinessLead row)
    {
        require(row.getLeadNumber(), "线索编号");
    }

    private void validateEditable(CrmBusinessLead row)
    {
        validateOption(row.getCustomerNature(), CUSTOMER_NATURES, "客户性质");
        validateOption(row.getPromotionProduct(), PROMOTION_PRODUCTS, "推广产品");
        validateOption(row.getCurrentStage(), STAGES, "当前节点");
        validateOption(row.getGroupChatReturned(), YES_NO, "交流群是否回传");
        validateOption(row.getFiveStakeExecution(), FIVE_STAKES, "五个桩子执行情况");
        validateOption(row.getStatusCategory(), STATUS_CATEGORIES, "状态分类");
        validateOption(row.getNeedChange(), YES_NO, "是否需要变更");
        validateNonNegative(row.getExpectedOutputAmount(), "预计产出");
        if (row.getExpectedOutputAmount() != null && row.getExpectedOutputAmount().scale() > 2)
            throw new ServiceException("预计产出最多保留两位小数");
        if (row.getCycleDays() != null && row.getCycleDays() < 0) throw new ServiceException("时间周期不能小于0");
        if (row.getChangeCount() != null && row.getChangeCount() < 0) throw new ServiceException("变更次数不能小于0");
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
        row.setStatusCategory(trim(row.getStatusCategory()));
        row.setFollowUpDescription(trim(row.getFollowUpDescription()));
    }

    private void normalizeAll(CrmBusinessLead row)
    {
        normalizeEditable(row);
        row.setLeadStatus(trim(row.getLeadStatus()));
        row.setLeadType(trim(row.getLeadType()));
        row.setLeadCategory(trim(row.getLeadCategory()));
        row.setCustomerName(trim(row.getCustomerName()));
        row.setLeadRegion(trim(row.getLeadRegion()));
        row.setBusinessDirection(trim(row.getBusinessDirection()));
        row.setBusinessLine(trim(row.getBusinessLine()));
        row.setLeadDescription(trim(row.getLeadDescription()));
        row.setProductInfo(trim(row.getProductInfo()));
        row.setLeadName(trim(row.getLeadName()));
        row.setOurParticipants(trim(row.getOurParticipants()));
        row.setExternalParticipants(trim(row.getExternalParticipants()));
        row.setExternalParticipantTitles(trim(row.getExternalParticipantTitles()));
        row.setExternalContact(trim(row.getExternalContact()));
        row.setDiscoveryScenario(trim(row.getDiscoveryScenario()));
        row.setExpectedProjectDirector(trim(row.getExpectedProjectDirector()));
        row.setFeedbackInfo(trim(row.getFeedbackInfo()));
        row.setRegistrant(trim(row.getRegistrant()));
        row.setBusinessOwner(trim(row.getBusinessOwner()));
        row.setCustomerRelationOwner(trim(row.getCustomerRelationOwner()));
        row.setBidFlag(trim(row.getBidFlag()));
        row.setCurrentStakeNumber(trim(row.getCurrentStakeNumber()));
        row.setLeadNumber(trim(row.getLeadNumber()));
        row.setFeedbackFrequency(trim(row.getFeedbackFrequency()));
        row.setFollowUpPlan(trim(row.getFollowUpPlan()));
    }

    private void resolveResponsibleUsers(CrmBusinessLead row)
    {
        List<Long> userIds = CrmResponsibleUserUtils.resolveUserIdsByOwnerText(row.getCustomerRelationOwner());
        row.setResponsibleUserIds(CrmResponsibleUserUtils.joinUserIds(userIds));
        row.setResponsibleUserId(userIds.isEmpty() ? null : userIds.get(0));
    }

    private void recordUpdates(CrmBusinessLead before, CrmBusinessLead after, int count)
    {
        if (count <= 0) return;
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

    private static void validateOption(String value, Set<String> options, String label)
    {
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
}
