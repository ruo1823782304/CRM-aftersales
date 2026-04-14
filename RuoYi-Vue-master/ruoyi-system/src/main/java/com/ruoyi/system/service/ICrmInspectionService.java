package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmInspection;

/**
 * 走访巡检Service接口
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public interface ICrmInspectionService 
{
    /**
     * 查询走访巡检
     * 
     * @param id 走访巡检主键
     * @return 走访巡检
     */
    public CrmInspection selectCrmInspectionById(Long id);

    /**
     * 查询走访巡检列表
     * 
     * @param crmInspection 走访巡检
     * @return 走访巡检集合
     */
    public List<CrmInspection> selectCrmInspectionList(CrmInspection crmInspection);

    /**
     * 新增走访巡检
     * 
     * @param crmInspection 走访巡检
     * @return 结果
     */
    public int insertCrmInspection(CrmInspection crmInspection);

    /**
     * 修改走访巡检
     * 
     * @param crmInspection 走访巡检
     * @return 结果
     */
    public int updateCrmInspection(CrmInspection crmInspection);

    /**
     * 批量删除走访巡检
     * 
     * @param ids 需要删除的走访巡检主键集合
     * @return 结果
     */
    public int deleteCrmInspectionByIds(Long[] ids);

    /**
     * 删除走访巡检信息
     * 
     * @param id 走访巡检主键
     * @return 结果
     */
    public int deleteCrmInspectionById(Long id);
}
