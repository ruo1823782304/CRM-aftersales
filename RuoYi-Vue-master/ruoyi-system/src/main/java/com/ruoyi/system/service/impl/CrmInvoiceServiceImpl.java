package com.ruoyi.system.service.impl;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmInvoiceMapper;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.service.ICrmInvoiceService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 发票管理Service业务层处理
 */
@Service
public class CrmInvoiceServiceImpl implements ICrmInvoiceService
{
    private static final String FOCUS_INACTIVE = "未激活";
    private static final String FOCUS_COMPLETED = "已完成";

    @Autowired
    private CrmInvoiceMapper crmInvoiceMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    /**
     * 根据应开票时间计算关注标识。
     * 公式对应 invoiceDueDate - today：
     *   >90 → 未激活 | <0 → 已超期 | <14 → 2周 | <28 → 4周 | <42 → 6周 | 其他 → 6周以上
     */
    public static String calcFocus(Date invoiceDueDate)
    {
        if (invoiceDueDate == null) return null;
        LocalDate due = invoiceDueDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(LocalDate.now(), due);
        if (days > 90) return FOCUS_INACTIVE;
        if (days < 0)  return "已超期";
        if (days < 14) return "2周";
        if (days < 28) return "4周";
        if (days < 42) return "6周";
        return "6周以上";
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
        crmInvoice.setFocus(calcFocus(crmInvoice.getInvoiceDueDate()));
        crmInvoice.setCreateTime(DateUtils.getNowDate());
        int rows = crmInvoiceMapper.insertCrmInvoice(crmInvoice);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateCrmInvoice(CrmInvoice crmInvoice)
    {
        fillResponsibleUserId(crmInvoice);
        CrmInvoice existing = crmInvoice.getId() != null ? crmInvoiceMapper.selectCrmInvoiceById(crmInvoice.getId()) : null;
        if (existing != null && FOCUS_COMPLETED.equals(existing.getFocus())) {
            crmInvoice.setFocus(FOCUS_COMPLETED);
        } else {
            crmInvoice.setFocus(calcFocus(crmInvoice.getInvoiceDueDate()));
        }
        crmInvoice.setUpdateTime(DateUtils.getNowDate());
        int rows = crmInvoiceMapper.updateCrmInvoice(crmInvoice);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmInvoiceByIds(Long[] ids)
    {
        return crmInvoiceMapper.deleteCrmInvoiceByIds(ids);
    }

    @Override
    public int deleteCrmInvoiceById(Long id)
    {
        return crmInvoiceMapper.deleteCrmInvoiceById(id);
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
            updateCrmInvoice(crmInvoice);
        } else {
            insertCrmInvoice(crmInvoice);
        }
    }

    /** 刷新所有发票的关注标识 */
    @Override
    public void refreshFocusAll()
    {
        CrmInvoice query = new CrmInvoice();
        List<CrmInvoice> all = crmInvoiceMapper.selectCrmInvoiceList(query);
        for (CrmInvoice inv : all) {
            if (FOCUS_COMPLETED.equals(inv.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(inv.getInvoiceDueDate());
            if (newFocus != null && !newFocus.equals(inv.getFocus())) {
                CrmInvoice upd = new CrmInvoice();
                upd.setId(inv.getId());
                upd.setFocus(newFocus);
                upd.setUpdateTime(DateUtils.getNowDate());
                crmInvoiceMapper.updateCrmInvoice(upd);
            }
        }
    }

    /** 每天凌晨 1:10 刷新所有发票的关注标识 */
    @Scheduled(cron = "0 10 1 * * ?")
    public void refreshFocusDaily()
    {
        refreshFocusAll();
    }

    private void fillResponsibleUserId(CrmInvoice crmInvoice)
    {
        if (crmInvoice == null || crmInvoice.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmInvoice.getResponsible());
        if (userId != null)
        {
            crmInvoice.setResponsibleUserId(userId);
        }
    }
}
