package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.exception.ServiceException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.mapper.CrmPaymentMapper;
import com.ruoyi.system.mapper.CrmPaymentChangeMapper;
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.service.ICrmPaymentService;
import com.ruoyi.system.service.ICrmPaymentChangeService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.CrmFridayRefreshTask;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmChangeTimeUtils;
import com.ruoyi.system.utils.CrmChangeCountValidator;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmFridayRefreshPolicy;
import com.ruoyi.system.utils.CrmBatchUtils;
import com.ruoyi.common.core.domain.entity.SysUser;

/**
 * 回款管理Service业务层处理
 */
@Service
public class CrmPaymentServiceImpl implements ICrmPaymentService, CrmFridayRefreshTask
{
    private static final String FOCUS_INACTIVE = "未激活";
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private CrmPaymentMapper crmPaymentMapper;

    @Autowired
    private CrmPaymentChangeMapper paymentChangeMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private ICrmPaymentChangeService paymentChangeService;

    /** “生成变更”按钮是唯一生成入口；源数据不再满足“是+是”时清理待提交草稿。 */
    private void cleanupChangeDraftOnSave(CrmPayment pay)
    {
        if (pay == null || pay.getId() == null) return;
        // 导入更新可能只携带部分字段；以落库后的完整记录为准，避免把库中已选“生成变更”误判为空。
        CrmPayment saved = crmPaymentMapper.selectCrmPaymentById(pay.getId());
        if (saved == null) return;
        if (!("是".equals(saved.getNeedChange()) && "是".equals(saved.getGenerateChange())))
        {
            paymentChangeService.cleanupAbandoned(saved.getId());
        }
    }

    /**
     * 根据应回款时间计算关注标识（与开票完全一致）。
     *   <0 → 已超期 | <14 → 2周 | <28 → 4周 | <42 → 6周 | >=42 → 未激活（原“6周以上”已并入未激活）
     */
    public static String calcFocus(Date paymentDueDate)
    {
        return calcFocus(paymentDueDate, CrmFridayRefreshPolicy.today());
    }

    static String calcFocus(Date paymentDueDate, LocalDate today)
    {
        if (paymentDueDate == null) return null;
        LocalDate due = paymentDueDate.toInstant().atZone(CRM_ZONE).toLocalDate();
        long days = ChronoUnit.DAYS.between(today, due);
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
    @Transactional(rollbackFor = Exception.class)
    public int insertCrmPayment(CrmPayment crmPayment)
    {
        crmPayment.setCustomerName(CrmCustomerNames.require(crmPayment.getCustomerName()));
        validateBusinessKey(crmPayment);
        validateRequiredChangeFields(crmPayment);
        fillResponsibleUserId(crmPayment);
        validateChangeCount(crmPayment);
        fillFirstPaymentTime(crmPayment);
        fillCumulativeChangeTime(crmPayment);
        // 普通新增原样保存；Excel 导入由 upsert 在周五窗口内预先重算。
        crmPayment.setCreateTime(DateUtils.getNowDate());
        int rows = crmPaymentMapper.insertCrmPayment(crmPayment);
        cleanupChangeDraftOnSave(crmPayment);
        recordWeeklyUpdate(crmPayment, rows);
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateCrmPayment(CrmPayment crmPayment)
    {
        validateBusinessKey(crmPayment);
        validateRequiredChangeFields(crmPayment);
        fillResponsibleUserId(crmPayment);
        validateChangeCount(crmPayment);
        fillFirstPaymentTime(crmPayment);
        fillCumulativeChangeTime(crmPayment);
        // 普通编辑原样保存；Excel 导入由 upsert 在周五窗口内预先重算。
        crmPayment.setUpdateTime(DateUtils.getNowDate());
        int rows = crmPaymentMapper.updateCrmPayment(crmPayment);
        cleanupChangeDraftOnSave(crmPayment);
        recordWeeklyUpdate(crmPayment, rows);
        return rows;
    }

    private void fillCumulativeChangeTime(CrmPayment payment)
    {
        if ("否".equals(payment.getNeedChange())) payment.setExpectedChangeTime(null);
        payment.setCumulativeChangeTime(CrmChangeTimeUtils.calculate(
                payment.getExpectedChangeTime(), payment.getFirstPaymentTime()));
    }

    private void fillFirstPaymentTime(CrmPayment payment)
    {
        Date firstChangeTime = null;
        if (payment.getChangeCount() != null && payment.getChangeCount() > 1)
        {
            firstChangeTime = paymentChangeMapper.selectFirstPaymentTimeByBusinessKey(
                    payment.getCustomerName(), payment.getPaymentRound());
        }
        payment.setFirstPaymentTime(resolveFirstPaymentTime(
                payment.getChangeCount(), payment.getPaymentDueDate(), firstChangeTime));
    }

    static Date resolveFirstPaymentTime(Integer changeCount, Date paymentDueDate, Date firstChangeTime)
    {
        return changeCount == null || changeCount <= 1 ? paymentDueDate : firstChangeTime;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteCrmPaymentByIds(Long[] ids)
    {
        int rows = crmPaymentMapper.deleteCrmPaymentByIds(ids);
        if (ids != null) for (Long id : ids) paymentChangeService.cleanupAbandoned(id);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteCrmPaymentById(Long id)
    {
        int rows = crmPaymentMapper.deleteCrmPaymentById(id);
        paymentChangeService.cleanupAbandoned(id);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows); } catch (Exception ignored) {}
        return rows;
    }

    /** 导入时 upsert：客户名称 + 回款笔次相同则覆盖，否则新增。 */
    @Override
    public void upsertCrmPayment(CrmPayment crmPayment)
    {
        crmPayment.setCustomerName(CrmCustomerNames.require(crmPayment.getCustomerName()));
        String customerName = crmPayment.getCustomerName();
        String round = crmPayment.getPaymentRound();
        CrmPayment existing = !isBlank(customerName) && !isBlank(round)
                ? crmPaymentMapper.selectByBusinessKey(customerName, round) : null;
        if (existing != null) {
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(existing.getResponsibleUserId(), existing.getResponsible()));
            crmPayment.setId(existing.getId());
            // 导入不修改这些字段（仅更新分支用库中原值覆盖导入值，保留 focus 计算所需的应回款时间为真实值）
            crmPayment.setCustomerName(existing.getCustomerName());
            crmPayment.setContractNo(existing.getContractNo());
            crmPayment.setContractName(existing.getContractName());
            crmPayment.setContractAmount(existing.getContractAmount());
            crmPayment.setAmount(existing.getAmount());
            crmPayment.setPaymentRound(existing.getPaymentRound());
            crmPayment.setPaymentCondition(existing.getPaymentCondition());
            crmPayment.setPaymentDueDate(existing.getPaymentDueDate());
            applyFridayImportFocus(crmPayment);
            updateCrmPayment(crmPayment);
        } else {
            applyFridayImportFocus(crmPayment);
            insertCrmPayment(crmPayment);
        }
    }

    @Override
    public int order()
    {
        return 30;
    }

    @Override
    public String moduleName()
    {
        return "回款信息";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void refreshFriday(LocalDate friday)
    {
        List<CrmPayment> all = crmPaymentMapper.selectAllForFocusRefresh();
        // 按新的关注标识分组，每组只发一条批量 UPDATE，避免逐行 N 次往返
        Map<String, List<Long>> focusToIds = new HashMap<>();
        for (CrmPayment p : all) {
            if ("已完成".equals(p.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(p.getPaymentDueDate(), friday);
            if (newFocus != null && !newFocus.equals(p.getFocus())) {
                focusToIds.computeIfAbsent(newFocus, k -> new ArrayList<>()).add(p.getId());
            }
        }
        for (Map.Entry<String, List<Long>> e : focusToIds.entrySet()) {
            CrmBatchUtils.forEachBatch(e.getValue(), ids -> crmPaymentMapper.updateFocusBatch(ids, e.getKey()));
        }
    }

    private void applyFridayImportFocus(CrmPayment payment)
    {
        LocalDateTime now = CrmFridayRefreshPolicy.now();
        LocalDate today = now.toLocalDate();
        if (CrmFridayRefreshPolicy.shouldRecalculateImport(now, payment.getFocus(), "已完成"))
        {
            payment.setFocus(calcFocus(payment.getPaymentDueDate(), today));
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
        Integer maxCompleted = paymentChangeMapper.selectMaxCompletedChangeCountByBusinessKey(
                crmPayment.getCustomerName(), crmPayment.getPaymentRound());
        CrmChangeCountValidator.validate(crmPayment.getChangeCount(), maxCompleted);
    }

    private void validateBusinessKey(CrmPayment payment)
    {
        if (payment == null || isBlank(payment.getCustomerName()) || isBlank(payment.getPaymentRound()))
        {
            throw new ServiceException("客户名称和回款笔次不能为空");
        }
        CrmPayment existing = crmPaymentMapper.selectByBusinessKey(
                payment.getCustomerName(), payment.getPaymentRound());
        if (existing != null && !existing.getId().equals(payment.getId()))
        {
            throw new ServiceException("相同客户名称和回款笔次的回款信息已存在");
        }
    }

    private void validateRequiredChangeFields(CrmPayment payment)
    {
        if (payment == null || !"是".equals(payment.getNeedChange())) return;
        if (payment.getExpectedChangeTime() == null) throw new ServiceException("预计变更时间不能为空");
        if (isBlank(payment.getChangeReason())) throw new ServiceException("变更原因不能为空");
        if (payment.getChangeCount() == null) throw new ServiceException("本次变更次数不能为空");
    }

    private boolean isBlank(String value)
    {
        return value == null || value.trim().isEmpty();
    }

    private void recordWeeklyUpdate(CrmPayment payment, int rows)
    {
        try
        {
            weeklyReportService.recordUpdate(SecurityUtils.getUserId(),
                    SecurityUtils.getLoginUser().getUser().getNickName(), "payment", rows);
            for (SysUser target : CrmNamedDataExemption.currentDelegatedSubmitUsers(
                    CrmNamedDataExemption.MODULE_PAYMENT))
            {
                if (payment != null && target.getUserId().equals(payment.getResponsibleUserId()))
                {
                    weeklyReportService.recordUpdate(target.getUserId(), target.getNickName(), "payment", rows);
                }
            }
        }
        catch (Exception ignored)
        {
        }
    }
}
