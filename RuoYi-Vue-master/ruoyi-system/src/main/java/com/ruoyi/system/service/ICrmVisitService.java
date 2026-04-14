package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmVisit;

/**
 * 回访管理Service接口
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public interface ICrmVisitService 
{
    /**
     * 查询回访管理
     * 
     * @param id 回访管理主键
     * @return 回访管理
     */
    public CrmVisit selectCrmVisitById(Long id);

    /**
     * 查询回访管理列表
     * 
     * @param crmVisit 回访管理
     * @return 回访管理集合
     */
    public List<CrmVisit> selectCrmVisitList(CrmVisit crmVisit);

    /**
     * 新增回访管理
     * 
     * @param crmVisit 回访管理
     * @return 结果
     */
    public int insertCrmVisit(CrmVisit crmVisit);

    /**
     * 修改回访管理
     * 
     * @param crmVisit 回访管理
     * @return 结果
     */
    public int updateCrmVisit(CrmVisit crmVisit);

    /**
     * 批量删除回访管理
     * 
     * @param ids 需要删除的回访管理主键集合
     * @return 结果
     */
    public int deleteCrmVisitByIds(Long[] ids);

    /**
     * 删除回访管理信息
     * 
     * @param id 回访管理主键
     * @return 结果
     */
    public int deleteCrmVisitById(Long id);
}
