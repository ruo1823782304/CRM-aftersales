package com.ruoyi.system.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmIssue;

/**
 * 售后问题Mapper接口
 */
public interface CrmIssueMapper
{
    public CrmIssue selectIssueById(Long id);

    public List<CrmIssue> selectIssueList(CrmIssue query);

    public List<CrmIssue> selectIssueByIds(Long[] ids);

    /** 按问题编号查询（普通账号导入 upsert 用） */
    public CrmIssue selectByIssueNo(String issueNo);

    public int insertIssue(CrmIssue issue);

    public int batchInsert(List<CrmIssue> list);

    public int updateIssue(CrmIssue issue);

    public int updateStar(CrmIssue issue);

    /** 导入覆盖时原样保存留存字段及其计算基准“提出时间”（包括空值）。 */
    public int updateImportRetentionById(CrmIssue issue);

    /** 每周五按当天与提出时间重算全部问题的留存字段。 */
    public int refreshRetentionFields(@Param("today") LocalDate today);

    public int deleteByIds(Long[] ids);

    /** 按导入范围清空全部问题（不区分是否异常，导入刷新用）；
     *  query.params.issueImportDeptId 指定部门及其下属组，包含历史归属；
     *  query.params 含 responsibleUserIdScope/responsibleScope 时按范围过滤，
     *  缺失时（管理员/全部权限）删除全部问题 */
    public int deleteIssuesInScope(CrmIssue query);

    /** 查询异常列表（anomaly_situation 不为 '无'/NULL/空） */
    public List<CrmIssue> selectAnomalyList(CrmIssue query);

    /** 生成异常：将异常情况非'无'且未进入流程的问题置为待提交 */
    public int generateAnomalies(@Param("issueId") Long issueId, @Param("params") java.util.Map<String, Object> params);

    /** 查询所有不重复的产品解决方案 */
    public List<String> selectDistinctProductSolutions();

    /** 查询所有不重复的客户名称 */
    public List<String> selectDistinctCustomerNames();
}
