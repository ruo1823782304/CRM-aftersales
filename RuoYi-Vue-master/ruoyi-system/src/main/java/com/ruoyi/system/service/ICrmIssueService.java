package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmIssue;

/**
 * 售后问题Service接口
 */
public interface ICrmIssueService
{
    public CrmIssue selectIssueById(Long id);

    public List<CrmIssue> selectIssueList(CrmIssue query);

    public List<CrmIssue> selectIssueByIds(Long[] ids);

    public int updateIssue(CrmIssue issue);

    public int deleteByIds(Long[] ids);

    /** 导入：先删除非异常问题，再批量插入 */
    public int importIssues(List<CrmIssue> list);

    public List<String> selectDistinctProductSolutions();

    /** 异常列表 */
    public List<CrmIssue> selectAnomalyList(CrmIssue query);

    /** 标记异常 */
    public int markAnomaly(Long id, String anomalySituation);

    /** 下属提交进度 */
    public int submitProgress(CrmIssue issue);

    /** 领导提交批注 */
    public int submitNote(CrmIssue issue);

    /** 办结 */
    public int conclude(Long id);

    /** 下发 */
    public int dispatch(Long id, String leaderNote);
}
