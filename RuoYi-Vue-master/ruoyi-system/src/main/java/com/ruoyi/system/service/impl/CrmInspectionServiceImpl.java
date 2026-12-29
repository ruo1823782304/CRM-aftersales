package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmInspectionMapper;
import com.ruoyi.system.domain.CrmInspection;
import com.ruoyi.system.service.ICrmInspectionService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 走访巡检Service业务层处理
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
@Service
public class CrmInspectionServiceImpl implements ICrmInspectionService 
{
    @Autowired
    private CrmInspectionMapper crmInspectionMapper;

    /**
     * 查询走访巡检
     * 
     * @param id 走访巡检主键
     * @return 走访巡检
     */
    @Override
    public CrmInspection selectCrmInspectionById(Long id)
    {
        return crmInspectionMapper.selectCrmInspectionById(id);
    }

    /**
     * 查询走访巡检列表
     * 
     * @param crmInspection 走访巡检
     * @return 走访巡检
     */
    @Override
    public List<CrmInspection> selectCrmInspectionList(CrmInspection crmInspection)
    {
        return crmInspectionMapper.selectCrmInspectionList(crmInspection);
    }

    /**
     * 新增走访巡检
     * 
     * @param crmInspection 走访巡检
     * @return 结果
     */
    @Override
    public int insertCrmInspection(CrmInspection crmInspection)
    {
        crmInspection.setCustomerName(CrmCustomerNames.require(crmInspection.getCustomerName()));
        fillResponsibleUserId(crmInspection);
        crmInspection.setCreateTime(DateUtils.getNowDate());
        return crmInspectionMapper.insertCrmInspection(crmInspection);
    }

    /**
     * 修改走访巡检
     * 
     * @param crmInspection 走访巡检
     * @return 结果
     */
    @Override
    public int updateCrmInspection(CrmInspection crmInspection)
    {
        fillResponsibleUserId(crmInspection);
        crmInspection.setUpdateTime(DateUtils.getNowDate());
        return crmInspectionMapper.updateCrmInspection(crmInspection);
    }

    /**
     * 批量删除走访巡检
     * 
     * @param ids 需要删除的走访巡检主键
     * @return 结果
     */
    @Override
    public int deleteCrmInspectionByIds(Long[] ids)
    {
        return crmInspectionMapper.deleteCrmInspectionByIds(ids);
    }

    /**
     * 删除走访巡检信息
     * 
     * @param id 走访巡检主键
     * @return 结果
     */
    @Override
    public int deleteCrmInspectionById(Long id)
    {
        return crmInspectionMapper.deleteCrmInspectionById(id);
    }

    private void fillResponsibleUserId(CrmInspection crmInspection)
    {
        if (crmInspection == null || crmInspection.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmInspection.getResponsible());
        if (userId != null)
        {
            crmInspection.setResponsibleUserId(userId);
        }
    }
}
