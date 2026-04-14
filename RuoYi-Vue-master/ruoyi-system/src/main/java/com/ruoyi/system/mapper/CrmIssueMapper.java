package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmIssue;

/**
 * 售后问题Mapper接口
 */
public interface CrmIssueMapper
{
    public CrmIssue selectIssueById(Long id);

    public List<CrmIssue> selectIssueList(CrmIssue query);

    public List<CrmIssue> selectIssueByIds(Long[] ids);

    public int insertIssue(CrmIssue issue);

    public int batchInsert(List<CrmIssue> list);

    public int updateIssue(CrmIssue issue);

    public int deleteByIds(Long[] ids);

    /** 删除所有非异常问题（anomaly_situation='无' 或 NULL 或 空） */
    public int deleteNonAnomalyIssues();

    /** 查询异常列表（anomaly_situation 不为 '无'/NULL/空） */
    public List<CrmIssue> selectAnomalyList(CrmIssue query);

    /** 查询所有不重复的产品解决方案 */
    public List<String> selectDistinctProductSolutions();
}
