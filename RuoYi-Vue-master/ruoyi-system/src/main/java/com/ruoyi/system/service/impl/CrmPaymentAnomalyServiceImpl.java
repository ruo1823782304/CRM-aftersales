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
import com.ruoyi.system.domain.CrmPayment;
import com.ruoyi.system.domain.CrmPaymentAnomaly;
import com.ruoyi.system.mapper.CrmPaymentAnomalyMapper;
import com.ruoyi.system.mapper.CrmPaymentMapper;
import com.ruoyi.system.service.ICrmPaymentAnomalyService;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

/**
 * 回款异常Service业务层处理
 */
@Service
public class CrmPaymentAnomalyServiceImpl implements ICrmPaymentAnomalyService
{
    @Autowired
    private CrmPaymentAnomalyMapper anomalyMapper;

    @Autowired
    private CrmPaymentMapper paymentMapper;

    @Override
    public List<CrmPaymentAnomaly> selectAnomalyList(CrmPaymentAnomaly query)
    {
        List<CrmPaymentAnomaly> rows = anomalyMapper.selectAnomalyList(query);
        Set<Long> delegatedIds = CrmNamedDataExemption.currentDelegatedTargetUserIds(
            CrmNamedDataExemption.MODULE_PAYMENT);
        rows.forEach(row -> fillRowPermissions(row, delegatedIds));
        return rows;
    }

    @Override
    public CrmPaymentAnomaly selectAnomalyById(Long id)
    {
        CrmPaymentAnomaly row = anomalyMapper.selectAnomalyById(id);
        fillRowPermissions(row, CrmNamedDataExemption.currentDelegatedTargetUserIds(
            CrmNamedDataExemption.MODULE_PAYMENT));
        return row;
    }

    @Override
    public int saveDraft(CrmPaymentAnomaly anomaly)
    {
        CrmPaymentAnomaly existing = requireExisting(anomaly == null ? null : anomaly.getId());
        Long ownerId = resolveOwnerId(existing);
        if (!canEdit(ownerId, existing.getStatus()))
        {
            throw new ServiceException("无权修改该回款异常记录，或记录状态已变化");
        }
        if (isBlank(anomaly.getAnomalyCategory()) || isBlank(anomaly.getAnomalyDetail()))
        {
            throw new ServiceException("异常类别和异常明细不能为空");
        }
        CrmPaymentAnomaly update = new CrmPaymentAnomaly();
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
    public int submitProgress(CrmPaymentAnomaly anomaly)
    {
        CrmPaymentAnomaly existing = requireExisting(anomaly == null ? null : anomaly.getId());
        Long ownerId = resolveOwnerId(existing);
        if (!canSubmit(ownerId, existing.getStatus()))
        {
            throw new ServiceException("只能提交本人且状态为待提交的回款异常记录");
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
    public int submitNote(CrmPaymentAnomaly anomaly)
    {
        CrmPaymentAnomaly existing = requireExisting(anomaly == null ? null : anomaly.getId());
        Long ownerId = resolveOwnerId(existing);
        if (!canProcess(ownerId, existing.getStatus()))
        {
            throw new ServiceException("无权处理该回款异常记录，或记录状态已变化");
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
        CrmPaymentAnomaly existing = requireExisting(id);
        Long ownerId = resolveOwnerId(existing);
        if (!canProcess(ownerId, existing.getStatus()))
        {
            throw new ServiceException("无权处理该回款异常记录，或记录状态已变化");
        }
        if (isBlank(leaderNote))
        {
            throw new ServiceException("处理意见不能为空");
        }
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();
        CrmPaymentAnomaly upd = new CrmPaymentAnomaly();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return anomalyMapper.updateAnomaly(upd);
    }

    private CrmPaymentAnomaly requireExisting(Long id)
    {
        CrmPaymentAnomaly existing = id == null ? null : anomalyMapper.selectAnomalyById(id);
        if (existing == null)
        {
            throw new ServiceException("回款异常记录不存在");
        }
        return existing;
    }

    private Long resolveOwnerId(CrmPaymentAnomaly row)
    {
        return row.getResponsibleUserId() != null ? row.getResponsibleUserId()
            : CrmResponsibleUserUtils.resolveUserIdByNickName(row.getResponsible());
    }

    private boolean canEdit(Long ownerId, String status)
    {
        return canEdit(ownerId, status, CrmNamedDataExemption.isCurrentDelegatedTarget(
            CrmNamedDataExemption.MODULE_PAYMENT, ownerId));
    }

    private boolean canEdit(Long ownerId, String status, boolean delegated)
    {
        if (!"待提交".equals(status) || ownerId == null) return false;
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        return current != null && (current.getUserId().equals(ownerId)
            || isWorkflowSuper(ownerId)
            || delegated);
    }

    private boolean canSubmit(Long ownerId, String status)
    {
        return canSubmit(ownerId, status, CrmNamedDataExemption.isCurrentDelegatedTarget(
            CrmNamedDataExemption.MODULE_PAYMENT, ownerId));
    }

    private boolean canSubmit(Long ownerId, String status, boolean delegated)
    {
        if (!"待提交".equals(status) || ownerId == null) return false;
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        return current != null && (current.getUserId().equals(ownerId) || isWorkflowSuper(ownerId) || delegated);
    }

    private boolean canProcess(Long ownerId, String status)
    {
        return canProcess(ownerId, status, CrmNamedDataExemption.isCurrentDelegatedTarget(
            CrmNamedDataExemption.MODULE_PAYMENT, ownerId));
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

    private void fillRowPermissions(CrmPaymentAnomaly row, Set<Long> delegatedIds)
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
     * 定时任务：每天凌晨 1:25 自动扫描回款记录，为满足异常条件且无活跃异常记录的回款创建异常记录。
     * 异常条件：focus='已超期' 或 距到期<7天 或 变更次数>=3。
     */
    @Override
    @Scheduled(cron = "0 0 9 * * MON", zone = "Asia/Shanghai")
    public synchronized void generateAnomalies()
    {
        // 1. 清理孤儿异常记录（回款已被删除但异常记录残留）
        anomalyMapper.deleteOrphaned();

        // 2. 查询并生成（C-4：生成时按字段自动判定异常类别/明细，用户后续仍可手动改）
        List<CrmPayment> payments = paymentMapper.selectAnomalyPayments();
        List<CrmPaymentAnomaly> toInsert = new ArrayList<>();
        for (CrmPayment pay : payments) {
            String[] cls = classifyPayment(pay);
            CrmPaymentAnomaly existing = anomalyMapper.selectActiveByPaymentId(pay.getId());
            if (existing == null) {
                CrmPaymentAnomaly a = new CrmPaymentAnomaly();
                a.setPaymentId(pay.getId());
                if (cls != null) { a.setAnomalyCategory(cls[0]); a.setAnomalyDetail(cls[1]); }
                toInsert.add(a);
            } else if (cls != null && "待提交".equals(existing.getStatus())
                    && (existing.getAnomalyCategory() == null || existing.getAnomalyCategory().isEmpty())) {
                CrmPaymentAnomaly upd = new CrmPaymentAnomaly();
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
     * C-4：按回款现有字段自动判定异常「类别 + 明细」。优先级 一类 &gt; 二类 &gt; 三类。
     * 触发条件（见 paymentAnomalyConditions）：已超期 / 距到期&lt;7天 / 变更次数&gt;=3。
     */
    private String[] classifyPayment(CrmPayment pay)
    {
        if ("已超期".equals(pay.getFocus())) {
            return new String[]{"一类", "已超期且未回款"};
        }
        if (pay.getChangeCount() != null && pay.getChangeCount() >= 3) {
            return new String[]{"一类", "变更次数≥3次"};
        }
        if (pay.getPaymentDueDate() != null) {
            LocalDate due = pay.getPaymentDueDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            if (ChronoUnit.DAYS.between(LocalDate.now(), due) < 7) {
                return new String[]{"二类", "到期前一周且需要变更回款"};
            }
        }
        return null;
    }
}
