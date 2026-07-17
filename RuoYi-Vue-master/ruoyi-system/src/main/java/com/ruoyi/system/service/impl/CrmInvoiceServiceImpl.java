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
import com.ruoyi.system.mapper.CrmInvoiceMapper;
import com.ruoyi.system.mapper.CrmInvoiceChangeMapper;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.service.ICrmInvoiceService;
import com.ruoyi.system.service.ICrmInvoiceChangeService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmChangeTimeUtils;
import com.ruoyi.system.utils.CrmChangeCountValidator;

/**
 * 发票管理Service业务层处理
 */
@Service
public class CrmInvoiceServiceImpl implements ICrmInvoiceService
{
    private static final String FOCUS_INACTIVE = "未激活";

    @Autowired
    private CrmInvoiceMapper crmInvoiceMapper;

    @Autowired
    private CrmInvoiceChangeMapper invoiceChangeMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private ICrmInvoiceChangeService invoiceChangeService;

    /**
     * 保存后联动变更：need_change 与 generate_change 都为"是"→触发生成一条变更并把 generate_change 复位为"否"；
     * need_change 为"否"→清理该笔未触动的空变更。复位走轻量 updateGenerateChange，绕开本方法避免二次触发。
     */
    private void syncChangeOnSave(CrmInvoice inv)
    {
        if (inv == null || inv.getId() == null) return;
        boolean need = "是".equals(inv.getNeedChange());
        boolean gen  = "是".equals(inv.getGenerateChange());
        if (need && gen) {
            invoiceChangeService.triggerChange(inv.getId());
            crmInvoiceMapper.updateGenerateChange(inv.getId(), "否");
            inv.setGenerateChange("否");
        } else if (!need) {
            invoiceChangeService.cleanupAbandoned(inv.getId());
        }
    }

    /**
     * 根据应开票时间计算关注标识。
     * 公式对应 invoiceDueDate - today：
     *   <0 → 已超期 | <14 → 2周 | <28 → 4周 | <42 → 6周 | >=42 → 未激活（原“6周以上”已并入未激活）
     */
    public static String calcFocus(Date invoiceDueDate)
    {
        if (invoiceDueDate == null) return null;
        LocalDate due = invoiceDueDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(LocalDate.now(), due);
        if (days < 0)  return "已超期";
        if (days < 14) return "2周";
        if (days < 28) return "4周";
        if (days < 42) return "6周";
        return FOCUS_INACTIVE;
    }

    @Override
    public CrmInvoice selectCrmInvoiceById(Long id)
    {
        return crmInvoiceMapper.selectCrmInvoiceById(id);
    }

    @Override
    public List<CrmInvoice> selectCrmInvoiceList(CrmInvoice crmInvoice)
    {
        return crmInvoiceMapper.selectCrmInvoiceList(crmInvoice);
    }

    @Override
    public List<CrmInvoice> selectCrmInvoiceByIds(Long[] ids)
    {
        return crmInvoiceMapper.selectCrmInvoiceByIds(ids);
    }

    @Override
    public int insertCrmInvoice(CrmInvoice crmInvoice)
    {
        fillResponsibleUserId(crmInvoice);
        fillCumulativeChangeTime(crmInvoice);
        validateChangeCount(crmInvoice);
        // 写入时原样保留来源 focus（导入/新增），不在此刻计算；由每周五定时任务统一修正
        crmInvoice.setCreateTime(DateUtils.getNowDate());
        int rows = crmInvoiceMapper.insertCrmInvoice(crmInvoice);
        syncChangeOnSave(crmInvoice);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateCrmInvoice(CrmInvoice crmInvoice)
    {
        fillResponsibleUserId(crmInvoice);
        fillCumulativeChangeTime(crmInvoice);
        validateChangeCount(crmInvoice);
        // 写入时原样保留 focus（关注标识仅 admin 可改，校验在 Controller.edit）；由每周五定时任务统一修正
        crmInvoice.setUpdateTime(DateUtils.getNowDate());
        int rows = crmInvoiceMapper.updateCrmInvoice(crmInvoice);
        syncChangeOnSave(crmInvoice);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows); } catch (Exception ignored) {}
        return rows;
    }

    private void fillCumulativeChangeTime(CrmInvoice invoice)
    {
        if ("否".equals(invoice.getNeedChange())) invoice.setExpectedChangeTime(null);
        invoice.setCumulativeChangeTime(CrmChangeTimeUtils.calculate(
                invoice.getExpectedChangeTime(), invoice.getFirstInvoiceTime()));
    }

    @Override
    public int deleteCrmInvoiceByIds(Long[] ids)
    {
        int rows = crmInvoiceMapper.deleteCrmInvoiceByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmInvoiceById(Long id)
    {
        int rows = crmInvoiceMapper.deleteCrmInvoiceById(id);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows); } catch (Exception ignored) {}
        return rows;
    }

    /** 导入时 upsert：回款笔次相同则覆盖，否则新增 */
    @Override
    public void upsertCrmInvoice(CrmInvoice crmInvoice)
    {
        String round = crmInvoice.getPaymentRound();
        CrmInvoice existing = (round != null && !round.isEmpty())
                ? crmInvoiceMapper.selectByPaymentRound(round) : null;
        if (existing != null) {
            crmInvoice.setId(existing.getId());
            // 导入不修改这些字段（仅更新分支用库中原值覆盖导入值，保留 focus 计算所需的应开票时间为真实值）
            crmInvoice.setCustomerName(existing.getCustomerName());
            crmInvoice.setContractNo(existing.getContractNo());
            crmInvoice.setContractName(existing.getContractName());
            crmInvoice.setContractAmount(existing.getContractAmount());
            crmInvoice.setAmount(existing.getAmount());
            crmInvoice.setPaymentRound(existing.getPaymentRound());
            crmInvoice.setPaymentCondition(existing.getPaymentCondition());
            crmInvoice.setResponsible(existing.getResponsible());
            crmInvoice.setResponsibleUserId(existing.getResponsibleUserId());
            crmInvoice.setInvoiceDueDate(existing.getInvoiceDueDate());
            updateCrmInvoice(crmInvoice);
        } else {
            insertCrmInvoice(crmInvoice);
        }
    }

    /** 每周五凌晨 1:10 对全表关注标识统一修正一次（含导入数据）；写入时不计算，仅此处周期性重算 */
    @Scheduled(cron = "0 10 1 * * FRI")
    public void refreshFocusWeekly()
    {
        List<CrmInvoice> all = crmInvoiceMapper.selectCrmInvoiceList(new CrmInvoice());
        // 按新的关注标识分组，每组只发一条批量 UPDATE，避免逐行 N 次往返
        Map<String, List<Long>> focusToIds = new HashMap<>();
        for (CrmInvoice inv : all) {
            if ("已完成".equals(inv.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(inv.getInvoiceDueDate());
            if (newFocus != null && !newFocus.equals(inv.getFocus())) {
                focusToIds.computeIfAbsent(newFocus, k -> new ArrayList<>()).add(inv.getId());
            }
        }
        for (Map.Entry<String, List<Long>> e : focusToIds.entrySet()) {
            crmInvoiceMapper.updateFocusBatch(e.getValue(), e.getKey());
        }
    }

    /**
     * 按责任人姓名解析并回填 responsible_user_id（data_scope 过滤依赖此字段）。
     * 必须以姓名为准重算：admin 把责任人从 A 改成 B 时，前端会带回旧的 responsibleUserId(A)，
     * 若在 id 非空时早返回则会保留 A，导致 B 看不到该数据。故守卫只判姓名是否为空，始终按姓名重算。
     * 与 CrmContractServiceImpl.fillResponsibleUserId 保持一致。
     */
    private void fillResponsibleUserId(CrmInvoice crmInvoice)
    {
        if (crmInvoice == null || StringUtils.isEmpty(crmInvoice.getResponsible()))
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmInvoice.getResponsible());
        if (userId != null)
        {
            crmInvoice.setResponsibleUserId(userId);
        }
    }

    private void validateChangeCount(CrmInvoice crmInvoice)
    {
        if (crmInvoice == null || crmInvoice.getChangeCount() == null)
        {
            return;
        }
        Integer maxCompleted = invoiceChangeMapper.selectMaxCompletedChangeCountByRound(crmInvoice.getPaymentRound());
        CrmChangeCountValidator.validate(crmInvoice.getChangeCount(), maxCompleted);
    }
}
