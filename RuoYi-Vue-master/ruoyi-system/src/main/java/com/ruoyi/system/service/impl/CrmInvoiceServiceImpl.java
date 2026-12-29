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
import com.ruoyi.system.mapper.CrmInvoiceMapper;
import com.ruoyi.system.mapper.CrmInvoiceChangeMapper;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.service.ICrmInvoiceService;
import com.ruoyi.system.service.ICrmInvoiceChangeService;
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
 * 发票管理Service业务层处理
 */
@Service
public class CrmInvoiceServiceImpl implements ICrmInvoiceService, CrmFridayRefreshTask
{
    private static final String FOCUS_INACTIVE = "未激活";
    private static final ZoneId CRM_ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private CrmInvoiceMapper crmInvoiceMapper;

    @Autowired
    private CrmInvoiceChangeMapper invoiceChangeMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Autowired
    private ICrmInvoiceChangeService invoiceChangeService;

    /** “生成变更”按钮是唯一生成入口；源数据不再满足“是+是”时清理待提交草稿。 */
    private void cleanupChangeDraftOnSave(CrmInvoice inv)
    {
        if (inv == null || inv.getId() == null) return;
        // 导入更新可能只携带部分字段；以落库后的完整记录为准，避免把库中已选“生成变更”误判为空。
        CrmInvoice saved = crmInvoiceMapper.selectCrmInvoiceById(inv.getId());
        if (saved == null) return;
        if (!("是".equals(saved.getNeedChange()) && "是".equals(saved.getGenerateChange())))
        {
            invoiceChangeService.cleanupAbandoned(saved.getId());
        }
    }

    /**
     * 根据应开票时间计算关注标识。
     * 公式对应 invoiceDueDate - today：
     *   <0 → 已超期 | <14 → 2周 | <28 → 4周 | <42 → 6周 | >=42 → 未激活（原“6周以上”已并入未激活）
     */
    public static String calcFocus(Date invoiceDueDate)
    {
        return calcFocus(invoiceDueDate, CrmFridayRefreshPolicy.today());
    }

    static String calcFocus(Date invoiceDueDate, LocalDate today)
    {
        if (invoiceDueDate == null) return null;
        LocalDate due = invoiceDueDate.toInstant().atZone(CRM_ZONE).toLocalDate();
        long days = ChronoUnit.DAYS.between(today, due);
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
    @Transactional(rollbackFor = Exception.class)
    public int insertCrmInvoice(CrmInvoice crmInvoice)
    {
        crmInvoice.setCustomerName(CrmCustomerNames.require(crmInvoice.getCustomerName()));
        validateBusinessKey(crmInvoice);
        validateRequiredChangeFields(crmInvoice);
        fillResponsibleUserId(crmInvoice);
        validateChangeCount(crmInvoice);
        fillFirstInvoiceTime(crmInvoice);
        fillCumulativeChangeTime(crmInvoice);
        // 普通新增原样保存；Excel 导入由 upsert 在周五窗口内预先重算。
        crmInvoice.setCreateTime(DateUtils.getNowDate());
        int rows = crmInvoiceMapper.insertCrmInvoice(crmInvoice);
        cleanupChangeDraftOnSave(crmInvoice);
        recordWeeklyUpdate(crmInvoice, rows);
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateCrmInvoice(CrmInvoice crmInvoice)
    {
        validateBusinessKey(crmInvoice);
        validateRequiredChangeFields(crmInvoice);
        fillResponsibleUserId(crmInvoice);
        validateChangeCount(crmInvoice);
        fillFirstInvoiceTime(crmInvoice);
        fillCumulativeChangeTime(crmInvoice);
        // 普通编辑原样保存；Excel 导入由 upsert 在周五窗口内预先重算。
        crmInvoice.setUpdateTime(DateUtils.getNowDate());
        int rows = crmInvoiceMapper.updateCrmInvoice(crmInvoice);
        cleanupChangeDraftOnSave(crmInvoice);
        recordWeeklyUpdate(crmInvoice, rows);
        return rows;
    }

    private void fillCumulativeChangeTime(CrmInvoice invoice)
    {
        if ("否".equals(invoice.getNeedChange())) invoice.setExpectedChangeTime(null);
        invoice.setCumulativeChangeTime(CrmChangeTimeUtils.calculate(
                invoice.getExpectedChangeTime(), invoice.getFirstInvoiceTime()));
    }

    private void fillFirstInvoiceTime(CrmInvoice invoice)
    {
        Date firstChangeTime = null;
        if (invoice.getChangeCount() != null && invoice.getChangeCount() > 1)
        {
            firstChangeTime = invoiceChangeMapper.selectFirstInvoiceTimeByBusinessKey(
                    invoice.getCustomerName(), invoice.getPaymentRound());
        }
        invoice.setFirstInvoiceTime(resolveFirstInvoiceTime(
                invoice.getChangeCount(), invoice.getInvoiceDueDate(), firstChangeTime));
    }

    static Date resolveFirstInvoiceTime(Integer changeCount, Date invoiceDueDate, Date firstChangeTime)
    {
        return changeCount == null || changeCount <= 1 ? invoiceDueDate : firstChangeTime;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteCrmInvoiceByIds(Long[] ids)
    {
        int rows = crmInvoiceMapper.deleteCrmInvoiceByIds(ids);
        if (ids != null) for (Long id : ids) invoiceChangeService.cleanupAbandoned(id);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteCrmInvoiceById(Long id)
    {
        int rows = crmInvoiceMapper.deleteCrmInvoiceById(id);
        invoiceChangeService.cleanupAbandoned(id);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows); } catch (Exception ignored) {}
        return rows;
    }

    /** 导入时 upsert：客户名称 + 回款笔次相同则覆盖，否则新增。 */
    @Override
    public void upsertCrmInvoice(CrmInvoice crmInvoice)
    {
        crmInvoice.setCustomerName(CrmCustomerNames.require(crmInvoice.getCustomerName()));
        String customerName = crmInvoice.getCustomerName();
        String round = crmInvoice.getPaymentRound();
        CrmInvoice existing = !isBlank(customerName) && !isBlank(round)
                ? crmInvoiceMapper.selectByBusinessKey(customerName, round) : null;
        if (existing != null) {
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(existing.getResponsibleUserId(), existing.getResponsible()));
            crmInvoice.setId(existing.getId());
            // 导入不修改这些字段（仅更新分支用库中原值覆盖导入值，保留 focus 计算所需的应开票时间为真实值）
            crmInvoice.setCustomerName(existing.getCustomerName());
            crmInvoice.setContractNo(existing.getContractNo());
            crmInvoice.setContractName(existing.getContractName());
            crmInvoice.setContractAmount(existing.getContractAmount());
            crmInvoice.setAmount(existing.getAmount());
            crmInvoice.setPaymentRound(existing.getPaymentRound());
            crmInvoice.setPaymentCondition(existing.getPaymentCondition());
            crmInvoice.setInvoiceDueDate(existing.getInvoiceDueDate());
            applyFridayImportFocus(crmInvoice);
            updateCrmInvoice(crmInvoice);
        } else {
            applyFridayImportFocus(crmInvoice);
            insertCrmInvoice(crmInvoice);
        }
    }

    @Override
    public int order()
    {
        return 20;
    }

    @Override
    public String moduleName()
    {
        return "开票信息";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void refreshFriday(LocalDate friday)
    {
        List<CrmInvoice> all = crmInvoiceMapper.selectAllForFocusRefresh();
        // 按新的关注标识分组，每组只发一条批量 UPDATE，避免逐行 N 次往返
        Map<String, List<Long>> focusToIds = new HashMap<>();
        for (CrmInvoice inv : all) {
            if ("已完成".equals(inv.getFocus())) {
                continue;
            }
            String newFocus = calcFocus(inv.getInvoiceDueDate(), friday);
            if (newFocus != null && !newFocus.equals(inv.getFocus())) {
                focusToIds.computeIfAbsent(newFocus, k -> new ArrayList<>()).add(inv.getId());
            }
        }
        for (Map.Entry<String, List<Long>> e : focusToIds.entrySet()) {
            CrmBatchUtils.forEachBatch(e.getValue(), ids -> crmInvoiceMapper.updateFocusBatch(ids, e.getKey()));
        }
    }

    private void applyFridayImportFocus(CrmInvoice invoice)
    {
        LocalDateTime now = CrmFridayRefreshPolicy.now();
        LocalDate today = now.toLocalDate();
        if (CrmFridayRefreshPolicy.shouldRecalculateImport(now, invoice.getFocus(), "已完成"))
        {
            invoice.setFocus(calcFocus(invoice.getInvoiceDueDate(), today));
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
        Integer maxCompleted = invoiceChangeMapper.selectMaxCompletedChangeCountByBusinessKey(
                crmInvoice.getCustomerName(), crmInvoice.getPaymentRound());
        CrmChangeCountValidator.validate(crmInvoice.getChangeCount(), maxCompleted);
    }

    private void validateBusinessKey(CrmInvoice invoice)
    {
        if (invoice == null || isBlank(invoice.getCustomerName()) || isBlank(invoice.getPaymentRound()))
        {
            throw new ServiceException("客户名称和回款笔次不能为空");
        }
        CrmInvoice existing = crmInvoiceMapper.selectByBusinessKey(
                invoice.getCustomerName(), invoice.getPaymentRound());
        if (existing != null && !existing.getId().equals(invoice.getId()))
        {
            throw new ServiceException("相同客户名称和回款笔次的开票信息已存在");
        }
    }

    private void validateRequiredChangeFields(CrmInvoice invoice)
    {
        if (invoice == null || !"是".equals(invoice.getNeedChange())) return;
        if (invoice.getExpectedChangeTime() == null) throw new ServiceException("预计变更时间不能为空");
        if (isBlank(invoice.getChangeReason())) throw new ServiceException("变更原因不能为空");
        if (invoice.getChangeCount() == null) throw new ServiceException("本次变更次数不能为空");
    }

    private boolean isBlank(String value)
    {
        return value == null || value.trim().isEmpty();
    }

    private void recordWeeklyUpdate(CrmInvoice invoice, int rows)
    {
        try
        {
            weeklyReportService.recordUpdate(SecurityUtils.getUserId(),
                    SecurityUtils.getLoginUser().getUser().getNickName(), "invoice", rows);
            for (SysUser target : CrmNamedDataExemption.currentDelegatedSubmitUsers(
                    CrmNamedDataExemption.MODULE_INVOICE))
            {
                if (invoice != null && target.getUserId().equals(invoice.getResponsibleUserId()))
                {
                    weeklyReportService.recordUpdate(target.getUserId(), target.getNickName(), "invoice", rows);
                }
            }
        }
        catch (Exception ignored)
        {
        }
    }
}
