package com.ruoyi.system.utils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.CrmBusinessLead;

/** 签合日期及变更开关：页面、导入、周报和审批共用。 */
public final class CrmSigningChangeRules
{
    private CrmSigningChangeRules() {}

    public static boolean isUnsigned(CrmBusinessLead row)
    {
        return row != null && "中标".equals(row.getLeadDisposition()) && !"是".equals(row.getContractSigned());
    }

    public static LocalDate firstDeadline(CrmBusinessLead row)
    {
        LocalDate award = row.getUnsignedAwardDate();
        if ("投果-中标".equals(row.getCurrentStage()) && row.getStakeDate() != null)
            award = row.getStakeDate() instanceof java.sql.Date sqlDate ? sqlDate.toLocalDate()
                : row.getStakeDate().toInstant().atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
        return award == null ? null : award.plusDays(42);
    }

    public static String changeType(CrmBusinessLead row)
    {
        if (row == null || "放弃".equals(row.getLeadDisposition()) || "是".equals(row.getContractSigned())) return null;
        if ("中标".equals(row.getLeadDisposition()) || "投果-中标".equals(row.getCurrentStage())) return "签合变更";
        return "投标".equals(row.getCurrentStage()) ? "投标变更" : null;
    }

    public static boolean isEligible(CrmBusinessLead row) { return changeType(row) != null; }

    public static LocalDate deadline(CrmBusinessLead row)
    {
        return row.getSigningDueDate() == null ? completion(row) : row.getSigningDueDate();
    }

    public static Integer cycleForStage(String stage)
    {
        return switch (stage == null ? "" : stage.trim()) {
            case "立项", "交流", "预算" -> 28;
            case "报价" -> 56;
            case "投标" -> 14;
            case "投果-中标" -> 42;
            default -> null;
        };
    }

    public static LocalDate completion(CrmBusinessLead row)
    {
        Integer days = cycleForStage(row.getCurrentStage());
        return row.getStakeDate() == null || days == null ? null
            : java.time.Instant.ofEpochMilli(row.getStakeDate().getTime()).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate().plusDays(days);
    }

    public static Integer remainingDays(CrmBusinessLead row, LocalDate today)
    {
        if (!isEligible(row)) return null;
        if (!java.util.Set.of("投标", "投果-中标").contains(java.util.Objects.toString(row.getCurrentStage(), ""))) return null;
        LocalDate completion = deadline(row);
        return completion == null ? null : (int) ChronoUnit.DAYS.between(today, completion);
    }

    public static boolean requiresDecision(CrmBusinessLead row, LocalDate today)
    {
        Integer remaining = remainingDays(row, today);
        return remaining != null && remaining <= 5;
    }

    /** 保存允许暂缺，必填在提交周报时统一校验；已填选项仍须有效。 */
    public static void validateDecision(CrmBusinessLead row, LocalDate today)
    {
        row.setChangeType(changeType(row));
        if (!isEligible(row)) { row.setGenerateChange(null); return; }
        if (row.getGenerateChange() != null && !java.util.Set.of("是", "否").contains(row.getGenerateChange()))
            throw new ServiceException("是否生成变更只能选择是或否");
        if (row.getChangeType() != null && !java.util.Set.of("投标变更", "签合变更").contains(row.getChangeType()))
            throw new ServiceException("变更类型只能选择投标变更或签合变更");
        if ("是".equals(row.getGenerateChange()) && !"是".equals(row.getNeedChange()))
            throw new ServiceException("生成变更前，是否需要变更必须为是");
        if ("是".equals(row.getGenerateChange()) && row.getChangeType() == null)
            throw new ServiceException("生成变更前请选择变更类型");
    }
}
