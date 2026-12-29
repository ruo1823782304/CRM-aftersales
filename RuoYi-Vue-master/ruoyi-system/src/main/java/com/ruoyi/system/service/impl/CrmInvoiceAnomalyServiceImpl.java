package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmInvoice;
import com.ruoyi.system.domain.CrmInvoiceAnomaly;
import com.ruoyi.system.mapper.CrmInvoiceAnomalyMapper;
import com.ruoyi.system.mapper.CrmInvoiceMapper;
import com.ruoyi.system.service.ICrmInvoiceAnomalyService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/**
 * 开票异常Service业务层处理
 */
@Service
public class CrmInvoiceAnomalyServiceImpl implements ICrmInvoiceAnomalyService
{
    @Autowired
    private CrmInvoiceAnomalyMapper anomalyMapper;

    @Autowired
    private CrmInvoiceMapper invoiceMapper;

    @Override
    public List<CrmInvoiceAnomaly> selectAnomalyList(CrmInvoiceAnomaly query)
    {
        List<CrmInvoiceAnomaly> rows = anomalyMapper.selectAnomalyList(query);
        Set<Long> delegatedIds = CrmNamedDataExemption.currentDelegatedTargetUserIds(
            CrmNamedDataExemption.MODULE_INVOICE);
        rows.forEach(row -> fillRowPermissions(row, delegatedIds));
        return rows;
    }

    @Override
    public CrmInvoiceAnomaly selectAnomalyById(Long id)
    {
        CrmInvoiceAnomaly row = anomalyMapper.selectAnomalyById(id);
        fillRowPermissions(row, CrmNamedDataExemption.currentDelegatedTargetUserIds(
            CrmNamedDataExemption.MODULE_INVOICE));
        return row;
    }

    @Override
    public int saveDraft(CrmInvoiceAnomaly anomaly)
    {
        CrmInvoiceAnomaly existing = requireExisting(anomaly == null ? null : anomaly.getId());
        Long ownerId = resolveOwnerId(existing);
        if (!canEdit(ownerId, existing.getStatus()))
        {
            throw new ServiceException("无权修改该开票异常记录，或记录状态已变化");
        }
        if (isBlank(anomaly.getAnomalyCategory()) || isBlank(anomaly.getAnomalyDetail()))
        {
            throw new ServiceException("异常类别和异常明细不能为空");
        }
        CrmInvoiceAnomaly update = new CrmInvoiceAnomaly();
        update.setId(existing.getId());
        update.setAnomalyCategory(anomaly.getAnomalyCategory().trim());
        update.setAnomalyDetail(anomaly.getAnomalyDetail().trim());
        update.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(update);
    }

    private String nowStr() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
    }

    private String appendHistory(String existing, String newEntry) {
        if (existing != null && !existing.isEmpty()) {
            return newEntry + "\n" + existing;
        }
        return newEntry;
    }

    @Override
    public int submitProgress(CrmInvoiceAnomaly anomaly)
    {
        CrmInvoiceAnomaly existing = requireExisting(anomaly == null ? null : anomaly.getId());
        Long ownerId = resolveOwnerId(existing);
        if (!canSubmit(ownerId, existing.getStatus()))
        {
            throw new ServiceException("只能提交本人且状态为待提交的开票异常记录");
        }
        if (isBlank(anomaly.getProgress()))
        {
            throw new ServiceException("目前进度不能为空");
        }
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getProgress().trim();
        anomaly.setProgress(appendHistory(existing.getProgress(), entry));
        anomaly.setStatus("已提交");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int submitNote(CrmInvoiceAnomaly anomaly)
    {
        CrmInvoiceAnomaly existing = requireExisting(anomaly == null ? null : anomaly.getId());
        Long ownerId = resolveOwnerId(existing);
        if (!canProcess(ownerId, existing.getStatus()))
        {
            throw new ServiceException("无权处理该开票异常记录，或记录状态已变化");
        }
        if (isBlank(anomaly.getLeaderNote()))
        {
            throw new ServiceException("处理意见不能为空");
        }
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + anomaly.getLeaderNote().trim();
        anomaly.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        anomaly.setStatus("已批注");
        anomaly.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(anomaly);
    }

    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmInvoiceAnomaly existing = requireExisting(id);
        Long ownerId = resolveOwnerId(existing);
        if (!canProcess(ownerId, existing.getStatus()))
        {
            throw new ServiceException("无权处理该开票异常记录，或记录状态已变化");
        }
        if (isBlank(leaderNote))
        {
            throw new ServiceException("处理意见不能为空");
        }
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();
        CrmInvoiceAnomaly upd = new CrmInvoiceAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    private CrmInvoiceAnomaly requireExisting(Long id)
    {
        CrmInvoiceAnomaly existing = id == null ? null : anomalyMapper.selectAnomalyById(id);
        if (existing == null)
        {
            throw new ServiceException("开票异常记录不存在");
        }
        return existing;
    }

    private Long resolveOwnerId(CrmInvoiceAnomaly row)
    {
        return row.getResponsibleUserId() != null ? row.getResponsibleUserId()
            : CrmResponsibleUserUtils.resolveUserIdByNickName(row.getResponsible());
    }

    /** 普通字段编辑：原自有/高层权限 + 颜悦到张瑶瑶的模块特例。 */
    private boolean canEdit(Long ownerId, String status)
    {
        return canEdit(ownerId, status, CrmNamedDataExemption.isCurrentDelegatedTarget(
            CrmNamedDataExemption.MODULE_INVOICE, ownerId));
    }

    private boolean canEdit(Long ownerId, String status, boolean delegated)
    {
        if (!"待提交".equals(status) || ownerId == null) return false;
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        return current != null && (current.getUserId().equals(ownerId)
            || isWorkflowSuper(ownerId)
            || delegated);
    }

    /** 本人或指定代理可提交；代理不可审批或处理。 */
    private boolean canSubmit(Long ownerId, String status)
    {
        return canSubmit(ownerId, status, CrmNamedDataExemption.isCurrentDelegatedTarget(
            CrmNamedDataExemption.MODULE_INVOICE, ownerId));
    }

    private boolean canSubmit(Long ownerId, String status, boolean delegated)
    {
        if (!"待提交".equals(status) || ownerId == null) return false;
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        return current != null && (current.getUserId().equals(ownerId) || isWorkflowSuper(ownerId) || delegated);
    }

    /** 处理沿用组长及以上的原数据范围，但排除实名代理目标。 */
    private boolean canProcess(Long ownerId, String status)
    {
        return canProcess(ownerId, status, CrmNamedDataExemption.isCurrentDelegatedTarget(
            CrmNamedDataExemption.MODULE_INVOICE, ownerId));
    }

    private boolean canProcess(Long ownerId, String status, boolean delegated)
    {
        if (!"已提交".equals(status) || ownerId == null || !CrmRoleLevelUtils.isLeader()
            || delegated) return false;
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        return current != null && (current.getUserId().equals(ownerId)
            || isWorkflowSuper(ownerId)
            || CrmDataScopeUtils.canCurrentUserViewResponsible(ownerId));
    }

    private boolean isWorkflowSuper(Long ownerId)
    {
        String level = CrmRoleLevelUtils.getCurrentRoleLevel();
        return CrmRoleLevelUtils.LEVEL_ADMIN.equals(level)
            || CrmRoleLevelUtils.LEVEL_SYSADMIN.equals(level)
            || CrmRoleLevelUtils.LEVEL_DIRECTOR.equals(level)
            || CrmRoleLevelUtils.LEVEL_DATA_ENTRY.equals(level) && CrmDataScopeUtils.canCurrentUserViewResponsible(ownerId);
    }

    private void fillRowPermissions(CrmInvoiceAnomaly row, Set<Long> delegatedIds)
    {
        if (row == null) return;
        Long ownerId = resolveOwnerId(row);
        boolean delegated = ownerId != null && delegatedIds.contains(ownerId);
        row.setResponsibleUserId(ownerId);
        row.setCanEdit(canEdit(ownerId, row.getStatus(), delegated));
        row.setCanSubmit(canSubmit(ownerId, row.getStatus(), delegated));
        row.setCanProcess(canProcess(ownerId, row.getStatus(), delegated));
    }

    private boolean isBlank(String value)
    {
        return value == null || value.trim().isEmpty();
    }

    /**
     * 定时任务：每天凌晨 1:15 自动扫描发票，为满足异常条件且无活跃异常记录的发票创建异常记录。
     * 异常条件：focus='已超期' 或 距到期<7天 或 变更次数>=3。
     */
    @Override
    @Scheduled(cron = "0 0 9 * * MON", zone = "Asia/Shanghai")
    public synchronized void generateAnomalies()
    {
        // 1. 清理孤儿异常记录（发票已被删除但异常记录残留）
        anomalyMapper.deleteOrphaned();

        // 2. 查询并生成（C-4：生成时按字段自动判定异常类别/明细，用户后续仍可手动改）
        List<CrmInvoice> invoices = invoiceMapper.selectAnomalyInvoices();
        List<CrmInvoiceAnomaly> toInsert = new ArrayList<>();
        for (CrmInvoice inv : invoices) {
            String[] cls = classifyInvoice(inv);
            CrmInvoiceAnomaly existing = anomalyMapper.selectActiveByInvoiceId(inv.getId());
            if (existing == null) {
                CrmInvoiceAnomaly a = new CrmInvoiceAnomaly();
                a.setInvoiceId(inv.getId());
                if (cls != null) { a.setAnomalyCategory(cls[0]); a.setAnomalyDetail(cls[1]); }
                toInsert.add(a);
            } else if (cls != null && "待提交".equals(existing.getStatus())
                    && (existing.getAnomalyCategory() == null || existing.getAnomalyCategory().isEmpty())) {
                CrmInvoiceAnomaly upd = new CrmInvoiceAnomaly();
                upd.setId(existing.getId());
                upd.setAnomalyCategory(cls[0]);
                upd.setAnomalyDetail(cls[1]);
                anomalyMapper.updateAnomaly(upd);
            }
        }
        if (!toInsert.isEmpty()) {
            anomalyMapper.batchInsert(toInsert);
        }
    }

    /**
     * C-4：按发票现有字段自动判定异常「类别 + 明细」。优先级 一类 &gt; 二类 &gt; 三类。
     * 触发条件（见 invoiceAnomalyConditions）：已超期 / 距到期&lt;7天且需变更 / 变更次数&gt;=3。
     */
    private String[] classifyInvoice(CrmInvoice inv)
    {
        if ("已超期".equals(inv.getFocus())) {
            return new String[]{"一类", "已超期且未开出发票"};
        }
        if (inv.getChangeCount() != null && inv.getChangeCount() >= 3) {
            return new String[]{"一类", "变更次数≥3次"};
        }
        if ("是".equals(inv.getNeedChange()) && inv.getInvoiceDueDate() != null) {
            LocalDate due = inv.getInvoiceDueDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            if (ChronoUnit.DAYS.between(LocalDate.now(), due) < 7) {
                return new String[]{"二类", "到期前一周且需要变更开票"};
            }
        }
        return null;
    }
}
