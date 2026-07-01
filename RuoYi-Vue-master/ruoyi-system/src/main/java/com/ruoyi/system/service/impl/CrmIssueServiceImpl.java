package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.system.domain.CrmIssue;
import com.ruoyi.system.mapper.CrmIssueMapper;
import com.ruoyi.system.service.ICrmIssueService;
import com.ruoyi.system.service.ICrmWeeklyReportService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;
import com.ruoyi.common.core.domain.entity.SysUser;

/**
 * 售后问题Service业务层处理
 */
@Service
public class CrmIssueServiceImpl implements ICrmIssueService
{
    @Autowired
    private CrmIssueMapper issueMapper;

    @Autowired
    private ICrmWeeklyReportService weeklyReportService;

    @Override
    public CrmIssue selectIssueById(Long id)
    {
        CrmIssue issue = issueMapper.selectIssueById(id);
        fillRetainNature(issue);
        return issue;
    }

    @Override
    public List<CrmIssue> selectIssueList(CrmIssue query)
    {
        List<CrmIssue> list = issueMapper.selectIssueList(query);
        if (list != null) { for (CrmIssue i : list) fillRetainNature(i); }
        return list;
    }

    @Override
    public List<CrmIssue> selectIssueByIds(Long[] ids)
    {
        List<CrmIssue> list = issueMapper.selectIssueByIds(ids);
        if (list != null) { for (CrmIssue i : list) fillRetainNature(i); }
        return list;
    }

    @Override
    public int updateIssue(CrmIssue issue)
    {
        fillResponsibleUserId(issue);
        // 跟进责任一律以问题状态为准：状态有值时按映射重算并覆盖（状态为空则保持原值不动）
        if (issue.getIssueStatus() != null) {
            issue.setFollowResponsibility(deriveFollowResponsibility(issue.getIssueStatus()));
        }
        issue.setUpdateTime(DateUtils.getNowDate());
        int rows = issueMapper.updateIssue(issue);
        try { weeklyReportService.recordUpdate(SecurityUtils.getUserId(), SecurityUtils.getLoginUser().getUser().getNickName(), "issue", rows); } catch (Exception ignored) {}
        return rows;
    }

    @Override
    public int deleteByIds(Long[] ids)
    {
        return issueMapper.deleteByIds(ids);
    }

    /**
     * 导入：
     * - admin：先清空全部问题，再批量插入（全量覆盖）。
     * - 非 admin：按问题编号 upsert（存在则更新、不存在则新增），不清空、不影响文件外的历史数据。
     * 返回 {inserted: 实际处理条数, skipped: 空列表（保留字段供前端兼容）}。
     */
    @Override
    @Transactional
    public Map<String, Object> importIssues(List<CrmIssue> list)
    {
        SysUser currentUser = SecurityUtils.getLoginUser().getUser();
        boolean admin = currentUser != null && currentUser.isAdmin();
        int processed = 0;

        if (admin)
        {
            // admin：不设范围，清空全部问题后批量插入
            issueMapper.deleteIssuesInScope(new CrmIssue());
            List<CrmIssue> toInsert = new ArrayList<>();
            if (list != null && !list.isEmpty())
            {
                for (CrmIssue issue : list)
                {
                    fillResponsibleUserId(issue);
                    issue.setFollowResponsibility(deriveFollowResponsibility(issue.getIssueStatus()));
                    toInsert.add(issue);
                }
                if (!toInsert.isEmpty())
                {
                    issueMapper.batchInsert(toInsert);
                }
            }
            processed = toInsert.size();
        }
        else if (list != null && !list.isEmpty())
        {
            // 非 admin：按问题编号 upsert，不清空历史
            for (CrmIssue issue : list)
            {
                fillResponsibleUserId(issue);
                issue.setFollowResponsibility(deriveFollowResponsibility(issue.getIssueStatus()));
                CrmIssue existing = issue.getIssueNo() != null ? issueMapper.selectByIssueNo(issue.getIssueNo()) : null;
                if (existing != null)
                {
                    issue.setId(existing.getId());
                    issue.setUpdateTime(DateUtils.getNowDate());
                    issueMapper.updateIssue(issue);
                }
                else
                {
                    issueMapper.insertIssue(issue);
                }
                processed++;
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("inserted", processed);
        result.put("skipped", new ArrayList<String>());
        return result;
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
        List<CrmIssue> list = issueMapper.selectAnomalyList(query);
        if (list != null) { for (CrmIssue i : list) fillRetainNature(i); }
        return list;
    }

    /** 根据留存时间自动计算问题留存性质：>7天=历史问题，<=7天=新增问题 */
    private void fillRetainNature(CrmIssue issue)
    {
        if (issue == null) return;
        Long days = issue.getRetainDays();
        issue.setRetainDays(days);
        if (days == null) { issue.setRetainNature(null); return; }
        issue.setRetainNature(days > 7 ? "历史问题" : "新增问题");
    }

    @Override
    public int generateAnomalies()
    {
        return issueMapper.generateAnomalies();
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
        CrmIssue upd = new CrmIssue();
        upd.setId(issue.getId());
        // 问题异常的「目前进度」= 问题清单同一字段：生成异常后已预填，提交即覆盖保存
        // （可直接提交或编辑后提交，不再追加时间戳历史，避免重复叠加）
        upd.setCurrentProgress(issue.getCurrentProgress() != null ? issue.getCurrentProgress().trim() : null);
        upd.setAnomalySituation(issue.getAnomalySituation());
        upd.setIssueCategory(issue.getIssueCategory());
        upd.setIssueStatus(issue.getIssueStatus());
        // 跟进责任一律按 issueStatus 派生（此处直连 mapper，需显式派生）
        upd.setFollowResponsibility(deriveFollowResponsibility(issue.getIssueStatus()));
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

    /**
     * 按问题状态派生跟进责任（映射唯一实现，一律以状态为准）。
     * 状态为空或不在已知枚举内 → 返回 null（不臆造）。
     */
    private String deriveFollowResponsibility(String issueStatus)
    {
        if (issueStatus == null) return null;
        switch (issueStatus.trim()) {
            case "已解决":
            case "技术支持处理中":
                return "技术支持";
            case "研发处理中":
                return "产品";
            case "客户验证中":
            case "客服沟通中":
            case "挂起":
                return "客服";
            default:
                return null;
        }
    }

    private void fillResponsibleUserId(CrmIssue issue)
    {
        if (issue == null || issue.getPrimaryResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(issue.getPrimaryResponsible());
        if (userId != null)
        {
            issue.setPrimaryResponsibleUserId(userId);
        }
    }
}
