package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmVisitMapper;
import com.ruoyi.system.domain.CrmVisit;
import com.ruoyi.system.service.ICrmVisitService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 回访管理Service业务层处理
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
@Service
public class CrmVisitServiceImpl implements ICrmVisitService 
{
    @Autowired
    private CrmVisitMapper crmVisitMapper;

    /**
     * 查询回访管理
     * 
     * @param id 回访管理主键
     * @return 回访管理
     */
    @Override
    public CrmVisit selectCrmVisitById(Long id)
    {
        return crmVisitMapper.selectCrmVisitById(id);
    }

    /**
     * 查询回访管理列表
     * 
     * @param crmVisit 回访管理
     * @return 回访管理
     */
    @Override
    public List<CrmVisit> selectCrmVisitList(CrmVisit crmVisit)
    {
        return crmVisitMapper.selectCrmVisitList(crmVisit);
    }

    /**
     * 新增回访管理
     * 
     * @param crmVisit 回访管理
     * @return 结果
     */
    @Override
    public int insertCrmVisit(CrmVisit crmVisit)
    {
        crmVisit.setCustomerName(CrmCustomerNames.require(crmVisit.getCustomerName()));
        fillResponsibleUserId(crmVisit);
        crmVisit.setCreateTime(DateUtils.getNowDate());
        return crmVisitMapper.insertCrmVisit(crmVisit);
    }

    /**
     * 修改回访管理
     * 
     * @param crmVisit 回访管理
     * @return 结果
     */
    @Override
    public int updateCrmVisit(CrmVisit crmVisit)
    {
        fillResponsibleUserId(crmVisit);
        crmVisit.setUpdateTime(DateUtils.getNowDate());
        return crmVisitMapper.updateCrmVisit(crmVisit);
    }

    /**
     * 批量删除回访管理
     * 
     * @param ids 需要删除的回访管理主键
     * @return 结果
     */
    @Override
    public int deleteCrmVisitByIds(Long[] ids)
    {
        return crmVisitMapper.deleteCrmVisitByIds(ids);
    }

    /**
     * 删除回访管理信息
     * 
     * @param id 回访管理主键
     * @return 结果
     */
    @Override
    public int deleteCrmVisitById(Long id)
    {
        return crmVisitMapper.deleteCrmVisitById(id);
    }

    private void fillResponsibleUserId(CrmVisit crmVisit)
    {
        if (crmVisit == null || crmVisit.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmVisit.getResponsible());
        if (userId != null)
        {
            crmVisit.setResponsibleUserId(userId);
        }
    }
}
