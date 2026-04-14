package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmInspection;

/**
 * 走访巡检Mapper接口
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public interface CrmInspectionMapper 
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
     * 删除走访巡检
     * 
     * @param id 走访巡检主键
     * @return 结果
     */
    public int deleteCrmInspectionById(Long id);

    /**
     * 批量删除走访巡检
     * 
     * @param ids 需要删除的数据主键集合
     * @return 结果
     */
    public int deleteCrmInspectionByIds(Long[] ids);
}
