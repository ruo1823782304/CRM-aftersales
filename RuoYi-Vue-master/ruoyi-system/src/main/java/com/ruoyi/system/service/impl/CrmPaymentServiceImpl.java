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
import com.ruoyi.system.mapper.CrmPaymentMapper;
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.service.ICrmPaymentService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 回款管理Service业务层处理
 */
@Service
public class CrmPaymentServiceImpl implements ICrmPaymentService
{
    private static final String FOCUS_INACTIVE = "未激活";
    private static final String FOCUS_COMPLETED = "已完成";

    @Autowired
    private CrmPaymentMapper crmPaymentMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    /**
     * 根据应回款时间计算关注标识（与开票完全一致）。
     *   >90 → 未激活 | <0 → 已超期 | <14 → 2周 | <28 → 4周 | <42 → 6周 | 其他 → 6周以上
     */
    public static String calcFocus(Date paymentDueDate)
    {
        if (paymentDueDate == null) return null;
        LocalDate due = paymentDueDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        long days = ChronoUnit.DAYS.between(LocalDate.now(), due);
        if (days > 90) return FOCUS_INACTIVE;
        if (days < 0)  return "已超期";
        if (days < 14) return "2周";
        if (days < 28) return "4周";
        if (days < 42) return "6周";
        return "6周以上";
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
        crmPayment.setFocus(calcFocus(crmPayment.getPaymentDueDate()));
        crmPayment.setCreateTime(DateUtils.getNowDate());
        int rows = crmPaymentMapper.insertCrmPayment(crmPayment);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateCrmPayment(CrmPayment crmPayment)
    {
        fillResponsibleUserId(crmPayment);
        CrmPayment existing = crmPayment.getId() != null ? crmPaymentMapper.selectCrmPaymentById(crmPayment.getId()) : null;
        if (existing != null && FOCUS_COMPLETED.equals(existing.getFocus())) {
            crmPayment.setFocus(FOCUS_COMPLETED);
        } else {
            crmPayment.setFocus(calcFocus(crmPayment.getPaymentDueDate()));
        }
        crmPayment.setUpdateTime(DateUtils.getNowDate());
        int rows = crmPaymentMapper.updateCrmPayment(crmPayment);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteCrmPaymentByIds(Long[] ids)
    {
        return crmPaymentMapper.deleteCrmPaymentByIds(ids);
    }

    @Override
    public int deleteCrmPaymentById(Long id)
    {
        return crmPaymentMapper.deleteCrmPaymentById(id);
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
            updateCrmPayment(crmPayment);
        } else {
            insertCrmPayment(crmPayment);
        }
    }

    /** 刷新所有回款记录的关注标识 */
    @Override
    public void refreshFocusAll()
    {
        CrmPayment query = new CrmPayment();
        List<CrmPayment> all = crmPaymentMapper.selectCrmPaymentList(query);
        for (CrmPayment p : all) {
            if (FOCUS_COMPLETED.equals(p.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(p.getPaymentDueDate());
            if (newFocus != null && !newFocus.equals(p.getFocus())) {
                CrmPayment upd = new CrmPayment();
                upd.setId(p.getId());
                upd.setFocus(newFocus);
                upd.setUpdateTime(DateUtils.getNowDate());
                crmPaymentMapper.updateCrmPayment(upd);
            }
        }
    }

    /** 每天凌晨 1:20 刷新所有回款的关注标识 */
    @Scheduled(cron = "0 20 1 * * ?")
    public void refreshFocusDaily()
    {
        refreshFocusAll();
    }

    private void fillResponsibleUserId(CrmPayment crmPayment)
    {
        if (crmPayment == null || crmPayment.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmPayment.getResponsible());
        if (userId != null)
        {
            crmPayment.setResponsibleUserId(userId);
        }
    }
}
