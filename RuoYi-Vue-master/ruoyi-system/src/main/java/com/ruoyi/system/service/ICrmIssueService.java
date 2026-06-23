package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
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

    /** 导入：先删除非异常问题，再批量插入；命中已保留异常行 issue_no 的行跳过不插。
     *  返回 {inserted: 实际插入条数, skipped: 被跳过的 issue_no 列表} */
    public Map<String, Object> importIssues(List<CrmIssue> list);

    public List<String> selectDistinctProductSolutions();

    public List<String> selectDistinctCustomerNames();

    /** 异常列表 */
    public List<CrmIssue> selectAnomalyList(CrmIssue query);

    /** 生成异常：异常情况非'无'且未进入流程的问题置为待提交，返回生成条数 */
    public int generateAnomalies();

    /** 标记异常 */
    public int markAnomaly(Long id, String anomalySituation);

    /** 下属提交进度 */
    public int submitProgress(CrmIssue issue);

    /** 领导提交批注 */
    public int submitNote(CrmIssue issue);

    /** 下发 */
    public int dispatch(Long id, String leaderNote);
}
