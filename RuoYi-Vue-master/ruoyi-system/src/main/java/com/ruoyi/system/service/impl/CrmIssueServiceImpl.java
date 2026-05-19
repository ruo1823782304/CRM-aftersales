package com.ruoyi.system.service.impl;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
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
     * 导入：先删除所有非异常问题，再批量插入新数据
     */
    @Override
    @Transactional
    public int importIssues(List<CrmIssue> list)
    {
        issueMapper.deleteNonAnomalyIssues();
        if (list != null && !list.isEmpty()) {
            for (CrmIssue issue : list)
            {
                fillResponsibleUserId(issue);
            }
            issueMapper.batchInsert(list);
        }
        return list != null ? list.size() : 0;
    }

    @Override
    public List<String> selectDistinctProductSolutions()
    {
        return issueMapper.selectDistinctProductSolutions();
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
        String username = SecurityUtils.getUsername();
        String entry = nowStr() + " " + username + "：" + issue.getCurrentProgress().trim();
        CrmIssue existing = issueMapper.selectIssueById(issue.getId());

        CrmIssue upd = new CrmIssue();
        upd.setId(issue.getId());
        upd.setCurrentProgress(appendHistory(existing != null ? existing.getCurrentProgress() : null, entry));
        upd.setAnomalySituation(issue.getAnomalySituation());
        upd.setIssueCategory(issue.getIssueCategory());
        upd.setFollowResponsibility(issue.getFollowResponsibility());
        upd.setIssueStatus(issue.getIssueStatus());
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
     * 办结
     */
    @Override
    public int conclude(Long id)
    {
        CrmIssue upd = new CrmIssue();
        upd.setId(id);
        upd.setSubmitStatus("已办结");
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
