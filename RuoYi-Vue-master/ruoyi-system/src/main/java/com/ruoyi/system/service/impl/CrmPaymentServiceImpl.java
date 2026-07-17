package com.ruoyi.system.service.impl;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmPaymentMapper;
import com.ruoyi.system.mapper.CrmPaymentChangeMapper;
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.service.ICrmPaymentService;
import com.ruoyi.system.service.ICrmPaymentChangeService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmChangeTimeUtils;
import com.ruoyi.system.utils.CrmChangeCountValidator;

/**
 * 回款管理Service业务层处理
 */
@Service
public class CrmPaymentServiceImpl implements ICrmPaymentService
{
    private static final String FOCUS_INACTIVE = "未激活";

    @Autowired
    private CrmPaymentMapper crmPaymentMapper;

    @Autowired
    private CrmPaymentChangeMapper paymentChangeMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private ICrmPaymentChangeService paymentChangeService;

    /**
     * 保存后联动变更：need_change 与 generate_change 都为"是"→触发生成一条变更并把 generate_change 复位为"否"；
     * need_change 为"否"→清理该笔未触动的空变更。复位走轻量 updateGenerateChange，绕开本方法避免二次触发。
     */
    private void syncChangeOnSave(CrmPayment pay)
    {
        if (pay == null || pay.getId() == null) return;
        boolean need = "是".equals(pay.getNeedChange());
        boolean gen  = "是".equals(pay.getGenerateChange());
        if (need && gen) {
            paymentChangeService.triggerChange(pay.getId());
            crmPaymentMapper.updateGenerateChange(pay.getId(), "否");
            pay.setGenerateChange("否");
        } else if (!need) {
            paymentChangeService.cleanupAbandoned(pay.getId());
        }
    }

    /**
     * 根据应回款时间计算关注标识（与开票完全一致）。
     *   <0 → 已超期 | <14 → 2周 | <28 → 4周 | <42 → 6周 | >=42 → 未激活（原“6周以上”已并入未激活）
     */
    public static String calcFocus(Date paymentDueDate)
    {
        if (paymentDueDate == null) return null;
        LocalDate due = paymentDueDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(LocalDate.now(), due);
        if (days < 0)  return "已超期";
        if (days < 14) return "2周";
        if (days < 28) return "4周";
        if (days < 42) return "6周";
        return FOCUS_INACTIVE;
    }

    @Override
    public CrmPayment selectCrmPaymentById(Long id)
    {
        return crmPaymentMapper.selectCrmPaymentById(id);
    }

    @Override
    public List<CrmPayment> selectCrmPaymentList(CrmPayment crmPayment)
    {
        return crmPaymentMapper.selectCrmPaymentList(crmPayment);
    }

    @Override
    public List<CrmPayment> selectCrmPaymentByIds(Long[] ids)
    {
        return crmPaymentMapper.selectCrmPaymentByIds(ids);
    }

    @Override
    public int insertCrmPayment(CrmPayment crmPayment)
    {
        fillResponsibleUserId(crmPayment);
        fillCumulativeChangeTime(crmPayment);
        validateChangeCount(crmPayment);
        // 写入时原样保留来源 focus（导入/新增），不在此刻计算；由每周五定时任务统一修正
        crmPayment.setCreateTime(DateUtils.getNowDate());
        int rows = crmPaymentMapper.insertCrmPayment(crmPayment);
        syncChangeOnSave(crmPayment);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateCrmPayment(CrmPayment crmPayment)
    {
        fillResponsibleUserId(crmPayment);
        fillCumulativeChangeTime(crmPayment);
        validateChangeCount(crmPayment);
        // 写入时原样保留 focus（关注标识仅 admin 可改，校验在 Controller.edit）；由每周五定时任务统一修正
        crmPayment.setUpdateTime(DateUtils.getNowDate());
        int rows = crmPaymentMapper.updateCrmPayment(crmPayment);
        syncChangeOnSave(crmPayment);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows); } catch (Exception ignored) {}
        return rows;
    }

    private void fillCumulativeChangeTime(CrmPayment payment)
    {
        if ("否".equals(payment.getNeedChange())) payment.setExpectedChangeTime(null);
        payment.setCumulativeChangeTime(CrmChangeTimeUtils.calculate(
                payment.getExpectedChangeTime(), payment.getFirstPaymentTime()));
    }

    @Override
    public int deleteCrmPaymentByIds(Long[] ids)
    {
        int rows = crmPaymentMapper.deleteCrmPaymentByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmPaymentById(Long id)
    {
        int rows = crmPaymentMapper.deleteCrmPaymentById(id);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows); } catch (Exception ignored) {}
        return rows;
    }

    /** 导入时 upsert：回款笔次相同则覆盖，否则新增 */
    @Override
    public void upsertCrmPayment(CrmPayment crmPayment)
    {
        String round = crmPayment.getPaymentRound();
        CrmPayment existing = (round != null && !round.isEmpty())
                ? crmPaymentMapper.selectByPaymentRound(round) : null;
        if (existing != null) {
            crmPayment.setId(existing.getId());
            // 导入不修改这些字段（仅更新分支用库中原值覆盖导入值，保留 focus 计算所需的应回款时间为真实值）
            crmPayment.setCustomerName(existing.getCustomerName());
            crmPayment.setContractNo(existing.getContractNo());
            crmPayment.setContractName(existing.getContractName());
            crmPayment.setContractAmount(existing.getContractAmount());
            crmPayment.setAmount(existing.getAmount());
            crmPayment.setPaymentRound(existing.getPaymentRound());
            crmPayment.setPaymentCondition(existing.getPaymentCondition());
            crmPayment.setResponsible(existing.getResponsible());
            crmPayment.setResponsibleUserId(existing.getResponsibleUserId());
            crmPayment.setPaymentDueDate(existing.getPaymentDueDate());
            updateCrmPayment(crmPayment);
        } else {
            insertCrmPayment(crmPayment);
        }
    }

    /** 每周五凌晨 1:20 对全表关注标识统一修正一次（含导入数据）；写入时不计算，仅此处周期性重算 */
    @Scheduled(cron = "0 20 1 * * FRI")
    public void refreshFocusWeekly()
    {
        List<CrmPayment> all = crmPaymentMapper.selectCrmPaymentList(new CrmPayment());
        // 按新的关注标识分组，每组只发一条批量 UPDATE，避免逐行 N 次往返
        Map<String, List<Long>> focusToIds = new HashMap<>();
        for (CrmPayment p : all) {
            if ("已完成".equals(p.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(p.getPaymentDueDate());
            if (newFocus != null && !newFocus.equals(p.getFocus())) {
                focusToIds.computeIfAbsent(newFocus, k -> new ArrayList<>()).add(p.getId());
            }
        }
        for (Map.Entry<String, List<Long>> e : focusToIds.entrySet()) {
            crmPaymentMapper.updateFocusBatch(e.getValue(), e.getKey());
        }
    }

    /**
     * 按责任人姓名解析并回填 responsible_user_id（data_scope 过滤依赖此字段）。
     * 必须以姓名为准重算：admin 把责任人从 A 改成 B 时，前端会带回旧的 responsibleUserId(A)，
     * 若在 id 非空时早返回则会保留 A，导致 B 看不到该数据。故守卫只判姓名是否为空，始终按姓名重算。
     * 与 CrmContractServiceImpl.fillResponsibleUserId 保持一致。
     */
    private void fillResponsibleUserId(CrmPayment crmPayment)
    {
        if (crmPayment == null || StringUtils.isEmpty(crmPayment.getResponsible()))
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmPayment.getResponsible());
        if (userId != null)
        {
            crmPayment.setResponsibleUserId(userId);
        }
    }

    private void validateChangeCount(CrmPayment crmPayment)
    {
        if (crmPayment == null || crmPayment.getChangeCount() == null)
        {
            return;
        }
        Integer maxCompleted = paymentChangeMapper.selectMaxCompletedChangeCountByRound(crmPayment.getPaymentRound());
        CrmChangeCountValidator.validate(crmPayment.getChangeCount(), maxCompleted);
    }
}
