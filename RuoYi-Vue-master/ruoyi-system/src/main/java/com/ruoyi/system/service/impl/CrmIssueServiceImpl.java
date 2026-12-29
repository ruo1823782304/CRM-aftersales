package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmIssue;
import com.ruoyi.system.mapper.CrmIssueMapper;
import com.ruoyi.system.service.ICrmIssueService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.service.CrmFridayRefreshTask;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.utils.CrmDataScopeUtils;
import com.ruoyi.system.utils.CrmRoleLevelUtils;
import com.ruoyi.system.utils.CrmFridayRefreshPolicy;

/**
 * 售后问题Service业务层处理
 */
@Service
public class CrmIssueServiceImpl implements ICrmIssueService, CrmFridayRefreshTask
{
    @Autowired
    private CrmIssueMapper issueMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Override
    public CrmIssue selectIssueById(Long id)
    {
        CrmIssue row = issueMapper.selectIssueById(id);
        fillStarPermission(row);
        return row;
    }

    @Override
    public List<CrmIssue> selectIssueList(CrmIssue query)
    {
        List<CrmIssue> rows = issueMapper.selectIssueList(query);
        rows.forEach(this::fillStarPermission);
        return rows;
    }

    @Override
    public List<CrmIssue> selectIssueByIds(Long[] ids)
    {
        return issueMapper.selectIssueByIds(ids);
    }

    /** 手工新增只接收录入字段，不接受客户端指定归属、状态、星标或异常流程。 */
    @Override
    @Transactional
    public int insertIssue(CrmIssue input)
    {
        if (input.getIssueNo() == null || input.getIssueNo().isBlank() || input.getIssueNo().trim().length() > 100)
            throw new ServiceException("请填写100字以内的问题编号");
        if (input.getTitle() == null || input.getTitle().isBlank() || input.getTitle().trim().length() > 200)
            throw new ServiceException("请填写200字以内的问题标题");
        if (issueMapper.selectByIssueNo(input.getIssueNo().trim()) != null)
            throw new ServiceException("问题编号已存在，请勿重复新增");
        SysUser user = SecurityUtils.getLoginUser().getUser();
        CrmIssue issue = new CrmIssue();
        issue.setIssueNo(input.getIssueNo().trim());
        issue.setTitle(input.getTitle().trim());
        issue.setCustomerName(com.ruoyi.system.utils.CrmCustomerNames.require(input.getCustomerName()));
        issue.setProductSolution(input.getProductSolution());
        issue.setContractName(input.getContractName());
        issue.setDescription(input.getDescription());
        issue.setAnomalySituation(input.getAnomalySituation());
        issue.setCause(input.getCause());
        issue.setFollowUpPlan(input.getFollowUpPlan());
        issue.setIssueCategory(input.getIssueCategory());
        issue.setFollowResponsibility(input.getFollowResponsibility());
        issue.setCurrentProgress(input.getCurrentProgress());
        issue.setPrimaryResponsible(user.getNickName());
        issue.setPrimaryResponsibleUserId(user.getUserId());
        issue.setRegistrant(user.getNickName());
        issue.setRegistrantUserId(user.getUserId());
        issue.setIssueStatus("待分配");
        issue.setRegisterTime(DateUtils.getNowDate());
        int rows = issueMapper.insertIssue(issue);
        if (rows > 0) issueMapper.generateAnomalies(issue.getId(), null);
        try { weeklyReportService.recordUpdate(user.getUserId(), user.getNickName(), "issue", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    @Transactional
    public int updateIssue(CrmIssue issue)
    {
        CrmIssue existing = issue.getId() == null ? null : issueMapper.selectIssueById(issue.getId());
        if (existing == null) throw new ServiceException("问题记录不存在");
        keepImportedStatus(issue, existing);
        CrmNamedDataExemption.checkWrite(
                CrmNamedDataExemption.ownerId(existing.getPrimaryResponsibleUserId(), existing.getPrimaryResponsible()),
                CrmNamedDataExemption.ownerId(existing.getRegistrantUserId(), existing.getRegistrant()));
        // 局部更新不携带归属字段时，按数据库中保留的责任人校验，不能将缺省当成清空。
        if (issue.getPrimaryResponsible() == null) {
            issue.setPrimaryResponsible(existing.getPrimaryResponsible());
            issue.setPrimaryResponsibleUserId(existing.getPrimaryResponsibleUserId());
        } else issue.setPrimaryResponsibleUserId(null);
        if (issue.getRegistrant() == null) {
            issue.setRegistrant(existing.getRegistrant());
            issue.setRegistrantUserId(existing.getRegistrantUserId());
        } else issue.setRegistrantUserId(null);
        fillUserIds(issue);
        CrmNamedDataExemption.checkWrite(issue.getPrimaryResponsibleUserId(), issue.getRegistrantUserId());
        issue.setUpdateTime(DateUtils.getNowDate());
        int rows = issueMapper.updateIssue(issue);
        if (rows > 0) issueMapper.generateAnomalies(issue.getId(), null);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "issue", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int updateStar(Long id, Integer starred)
    {
        CrmIssue existing = issueMapper.selectIssueById(id);
        if (existing == null) throw new ServiceException("问题记录不存在");
        if (!canStar(existing)) throw new ServiceException("无权修改该问题的共享星标");
        CrmIssue update = new CrmIssue();
        update.setId(id);
        update.setStarred(Integer.valueOf(1).equals(starred) ? 1 : 0);
        return issueMapper.updateStar(update);
    }

    @Override
    public int deleteByIds(Long[] ids)
    {
        int rows = issueMapper.deleteByIds(ids);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "issue", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public boolean isFullImportUser()
    {
        SysUser user = CrmRoleLevelUtils.getCurrentResolvedUser();
        return user != null && (user.isAdmin() || CrmRoleLevelUtils.isDataEntry(user));
    }

    /**
     * 导入：
     * - admin：替换全系统；部门管理员：替换所属部门（含下属组），不保留旧星标和异常处理记录。
     * - 其他账号：按问题编号 upsert（存在则更新、不存在则新增），不清空、不影响文件外的历史数据。
     * 返回 {inserted: 实际处理条数, skipped: 空列表（保留字段供前端兼容）}。
     */
    @Override
    @Transactional
    public Map<String, Object> importIssues(List<CrmIssue> list, LocalDate importDate)
    {
        SysUser currentUser = CrmRoleLevelUtils.getCurrentResolvedUser();
        boolean fullImport = isFullImportUser();
        boolean canImportStatus = CrmRoleLevelUtils.isAdmin();
        if (fullImport && (list == null || list.isEmpty())) throw new ServiceException("没有可导入的问题数据，未清空历史数据");
        int processed = 0;
        if (list != null) for (CrmIssue issue : list)
            issue.setCustomerName(com.ruoyi.system.utils.CrmCustomerNames.require(issue.getCustomerName()));

        if (list != null && CrmFridayRefreshPolicy.isFriday(importDate))
        {
            for (CrmIssue issue : list)
            {
                refreshRetention(issue, importDate);
            }
        }

        if (fullImport)
        {
            CrmIssue scope = new CrmIssue();
            java.util.Set<Long> departmentUsers = null;
            if (!currentUser.isAdmin())
            {
                Long departmentId = CrmDataScopeUtils.businessUnitDeptId(currentUser.getDeptId());
                if (departmentId == null) throw new ServiceException("部门管理员未分配有效部门，未清空历史数据");
                scope.getParams().put("issueImportDeptId", departmentId);
                departmentUsers = new java.util.HashSet<>(com.ruoyi.common.utils.spring.SpringUtils
                    .getBean(com.ruoyi.system.mapper.SysUserMapper.class).selectUserIdsByDeptIdAndChildren(departmentId));
            }
            List<CrmIssue> toInsert = new ArrayList<>();
            if (list != null && !list.isEmpty())
            {
                for (CrmIssue issue : list)
                {
                    fillUserIds(issue);
                    if (departmentUsers != null && !departmentUsers.contains(issue.getPrimaryResponsibleUserId())
                            && !departmentUsers.contains(issue.getRegistrantUserId()))
                        throw new ServiceException("问题 " + issue.getIssueNo() + " 的首要责任人和登记人均不属于本部门，未清空历史数据");
                    prepareImportedStatus(issue, null, canImportStatus);
                    issue.setStarred(0);
                    toInsert.add(issue);
                }
                if (!toInsert.isEmpty())
                {
                    // 先完成校验，再在同一事务中清空相同范围并重插；部门范围不受页面筛选影响。
                    issueMapper.deleteIssuesInScope(scope);
                    issueMapper.batchInsert(toInsert);
                    issueMapper.generateAnomalies(null, scope.getParams());
                }
            }
            processed = toInsert.size();
        }
        else if (list != null && !list.isEmpty())
        {
            // 其他账号：按问题编号 upsert，不清空历史
            for (CrmIssue issue : list)
            {
                fillUserIds(issue);
                CrmIssue existing = issue.getIssueNo() != null ? issueMapper.selectByIssueNo(issue.getIssueNo()) : null;
                prepareImportedStatus(issue, existing, canImportStatus);
                CrmNamedDataExemption.checkWrite(issue.getPrimaryResponsibleUserId(), issue.getRegistrantUserId());
                if (existing != null)
                {
                    CrmNamedDataExemption.checkWrite(existing.getPrimaryResponsibleUserId(), existing.getRegistrantUserId());
                    issue.setId(existing.getId());
                    issue.setStarred(existing.getStarred());
                    preserveAnomalyWorkflow(issue, existing);
                    if (!canImportStatus) issue.setIssueStatus(null);
                    issue.setUpdateTime(DateUtils.getNowDate());
                    issueMapper.updateIssue(issue);
                    issueMapper.updateImportRetentionById(issue);
                }
                else
                {
                    issueMapper.insertIssue(issue);
                }
                if (issue.getId() != null) issueMapper.generateAnomalies(issue.getId(), null);
                processed++;
            }
        }

        Map<String, Object> result = new HashMap<>();
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), currentUser.getNickName(), "issue", processed); } catch (Exception ignored) {}
        result.put("inserted", processed);
        result.put("skipped", new ArrayList<String>());
        return result;
    }

    private void preserveAnomalyWorkflow(CrmIssue issue, CrmIssue previous)
    {
        if (previous == null) return;
        if (previous.getSubmitStatus() != null && !previous.getSubmitStatus().isBlank())
            issue.setSubmitStatus(previous.getSubmitStatus());
        if (issue.getLeaderNote() == null || issue.getLeaderNote().isBlank()) issue.setLeaderNote(previous.getLeaderNote());
        if (issue.getCloseTime() == null) issue.setCloseTime(previous.getCloseTime());
        if (issue.getCause() == null || issue.getCause().isBlank()) issue.setCause(previous.getCause());
        if (issue.getFollowUpPlan() == null || issue.getFollowUpPlan().isBlank()) issue.setFollowUpPlan(previous.getFollowUpPlan());
    }

    private void fillStarPermission(CrmIssue issue)
    {
        if (issue != null) issue.setCanStar(canStar(issue));
    }

    private boolean canStar(CrmIssue issue)
    {
        SysUser current = CrmRoleLevelUtils.getCurrentResolvedUser();
        if (current == null || issue == null) return false;
        if (CrmRoleLevelUtils.isAdmin()) return true;
        Long ownerId = issue.getPrimaryResponsibleUserId();
        if (ownerId == null)
        {
            ownerId = CrmResponsibleUserUtils.resolveUserIdByNickName(issue.getPrimaryResponsible());
        }
        if (current.getUserId().equals(ownerId)) return true;
        Long registrantId = issue.getRegistrantUserId();
        if (registrantId == null)
        {
            registrantId = CrmResponsibleUserUtils.resolveUserIdByNickName(issue.getRegistrant());
        }
        if (current.getUserId().equals(registrantId)) return true;
        return CrmRoleLevelUtils.isLeader()
            && (CrmDataScopeUtils.canCurrentUserViewResponsible(ownerId)
                || CrmDataScopeUtils.canCurrentUserViewResponsible(registrantId));
    }

    @Override
    public List<String> selectDistinctProductSolutions()
    {
        return issueMapper.selectDistinctProductSolutions();
    }

    @Override
    public List<String> selectDistinctCustomerNames()
    {
        return issueMapper.selectDistinctCustomerNames();
    }

    @Override
    public List<CrmIssue> selectAnomalyList(CrmIssue query)
    {
        return issueMapper.selectAnomalyList(query);
    }

    @Override
    public int order()
    {
        return 40;
    }

    @Override
    public String moduleName()
    {
        return "问题信息";
    }

    @Override
    @Transactional
    public void refreshFriday(LocalDate friday)
    {
        issueMapper.refreshRetentionFields(friday);
    }

    /** 周五导入使用与定时任务相同口径。 */
    private void refreshRetention(CrmIssue issue, LocalDate today)
    {
        if (issue == null) return;
        if (issue.getSubmitTime() == null)
        {
            issue.setRetainDays(null);
            issue.setRetainNature(null);
            return;
        }
        LocalDate submitDate = issue.getSubmitTime().toInstant().atZone(CrmFridayRefreshPolicy.CRM_ZONE).toLocalDate();
        long days = ChronoUnit.DAYS.between(submitDate, today);
        issue.setRetainDays(days);
        issue.setRetainNature(days > 7 ? "历史问题" : "新增问题");
    }

    @Scheduled(cron = "0 0 9 * * MON", zone = "Asia/Shanghai")
    public void generateAnomaliesWeekly()
    {
        LoggerFactory.getLogger(CrmIssueServiceImpl.class).info("周一问题异常生成完成，新增待提交 {} 条", generateAnomalies());
    }

    @Override
    public int generateAnomalies()
    {
        return issueMapper.generateAnomalies(null, null);
    }

    @Override
    public int markAnomaly(Long id, String anomalySituation)
    {
        CrmIssue upd = new CrmIssue();
        upd.setId(id);
        upd.setAnomalySituation(anomalySituation);
        upd.setSubmitStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return issueMapper.updateIssue(upd);
    }

    // ========== 异常工作流（复用新签异常模式） ==========

    private String nowStr() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
    }

    private String appendHistory(String existing, String newEntry) {
        if (existing != null && !existing.isEmpty()) {
            return newEntry + "\n" + existing;
        }
        return newEntry;
    }

    /**
     * 下属提交进度：追加到目前进度历史，状态→已提交
     */
    @Override
    public int submitProgress(CrmIssue issue)
    {
        CrmIssue existing = issueMapper.selectIssueById(issue.getId());
        if (existing == null) throw new ServiceException("问题记录不存在");
        keepImportedStatus(issue, existing);
        CrmIssue upd = new CrmIssue();
        upd.setId(issue.getId());
        // 问题异常的「目前进度」= 问题清单同一字段：生成异常后已预填，提交即覆盖保存
        // （可直接提交或编辑后提交，不再追加时间戳历史，避免重复叠加）
        upd.setCurrentProgress(issue.getCurrentProgress() != null ? issue.getCurrentProgress().trim() : null);
        upd.setAnomalySituation(issue.getAnomalySituation());
        upd.setIssueCategory(issue.getIssueCategory());
        upd.setFollowResponsibility(issue.getFollowResponsibility());
        upd.setSubmitStatus("已提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return issueMapper.updateIssue(upd);
    }

    /**
     * 领导提交批注：追加到领导批注历史，状态→已批注
     */
    @Override
    public int submitNote(CrmIssue issue)
    {
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + issue.getLeaderNote().trim();
        CrmIssue existing = issueMapper.selectIssueById(issue.getId());

        CrmIssue upd = new CrmIssue();
        upd.setId(issue.getId());
        upd.setLeaderNote(appendHistory(existing != null ? existing.getLeaderNote() : null, entry));
        upd.setSubmitStatus("已批注");
        upd.setUpdateTime(DateUtils.getNowDate());
        return issueMapper.updateIssue(upd);
    }

    /**
     * 下发：追加批注，状态→待提交
     */
    @Override
    public int dispatch(Long id, String leaderNote)
    {
        CrmIssue existing = issueMapper.selectIssueById(id);
        if (existing == null) return 0;

        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + leaderNote.trim();

        CrmIssue upd = new CrmIssue();
        upd.setId(id);
        upd.setLeaderNote(appendHistory(existing.getLeaderNote(), entry));
        upd.setSubmitStatus("待提交");
        upd.setUpdateTime(DateUtils.getNowDate());
        return issueMapper.updateIssue(upd);
    }

    private void prepareImportedStatus(CrmIssue issue, CrmIssue existing, boolean canImportStatus)
    {
        if (existing != null && !canImportStatus) { issue.setIssueStatus(existing.getIssueStatus()); return; }
        String status = issue.getIssueStatus();
        if (status == null || status.isBlank()) return;
        status = status.trim();
        if (!java.util.Set.of("待分配", "待解决", "待审核", "待验证", "审核打回到分配人", "验证打回到分配人", "关闭").contains(status))
            throw new ServiceException("问题 " + issue.getIssueNo() + " 的问题状态只能填写：待分配、待解决、待审核、待验证、审核打回到分配人、验证打回到分配人、关闭");
        issue.setIssueStatus(status);
    }

    private void keepImportedStatus(CrmIssue issue, CrmIssue existing)
    {
        if (issue.isFieldCleared("issueStatus") || issue.getIssueStatus() != null
                && !java.util.Objects.equals(issue.getIssueStatus(), existing.getIssueStatus()))
            throw new ServiceException("问题状态仅支持admin导入，不支持手工修改");
        // 即使旧客户端携带原状态，也不将它写回，以免覆盖同时发生的admin导入。
        issue.setIssueStatus(null);
    }

    private void fillUserIds(CrmIssue issue)
    {
        if (issue == null)
        {
            return;
        }
        if (issue.getPrimaryResponsibleUserId() == null)
        {
            Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(issue.getPrimaryResponsible());
            if (userId != null) issue.setPrimaryResponsibleUserId(userId);
        }
        if (issue.getRegistrantUserId() == null)
        {
            Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(issue.getRegistrant());
            if (userId != null) issue.setRegistrantUserId(userId);
        }
    }
}
