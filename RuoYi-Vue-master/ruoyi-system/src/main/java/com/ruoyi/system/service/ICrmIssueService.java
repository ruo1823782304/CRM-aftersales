package com.ruoyi.system.service;

import java.time.LocalDate;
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

    public int insertIssue(CrmIssue issue);

    public int updateIssue(CrmIssue issue);

    public int updateStar(Long id, Integer starred);

    public int deleteByIds(Long[] ids);

    /** admin 替换全系统，data_entry 部门管理员替换本部门，其他账号增量导入。 */
    public boolean isFullImportUser();

    /** 导入问题；importDate 为开始读取 Excel 时的上海日期。 */
    public Map<String, Object> importIssues(List<CrmIssue> list, LocalDate importDate);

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
