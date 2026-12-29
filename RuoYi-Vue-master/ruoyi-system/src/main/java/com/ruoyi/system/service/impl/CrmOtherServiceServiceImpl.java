package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmCustomerNames;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmOtherServiceMapper;
import com.ruoyi.system.domain.CrmOtherService;
import com.ruoyi.system.service.ICrmOtherServiceService;
import com.ruoyi.system.utils.CrmResponsibleUserUtils;

/**
 * 其他服务Service业务层处理
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
@Service
public class CrmOtherServiceServiceImpl implements ICrmOtherServiceService 
{
    @Autowired
    private CrmOtherServiceMapper crmOtherServiceMapper;

    /**
     * 查询其他服务
     * 
     * @param id 其他服务主键
     * @return 其他服务
     */
    @Override
    public CrmOtherService selectCrmOtherServiceById(Long id)
    {
        return crmOtherServiceMapper.selectCrmOtherServiceById(id);
    }

    /**
     * 查询其他服务列表
     * 
     * @param crmOtherService 其他服务
     * @return 其他服务
     */
    @Override
    public List<CrmOtherService> selectCrmOtherServiceList(CrmOtherService crmOtherService)
    {
        return crmOtherServiceMapper.selectCrmOtherServiceList(crmOtherService);
    }

    /**
     * 新增其他服务
     * 
     * @param crmOtherService 其他服务
     * @return 结果
     */
    @Override
    public int insertCrmOtherService(CrmOtherService crmOtherService)
    {
        crmOtherService.setCustomerName(CrmCustomerNames.require(crmOtherService.getCustomerName()));
        fillResponsibleUserId(crmOtherService);
        crmOtherService.setCreateTime(DateUtils.getNowDate());
        return crmOtherServiceMapper.insertCrmOtherService(crmOtherService);
    }

    /**
     * 修改其他服务
     * 
     * @param crmOtherService 其他服务
     * @return 结果
     */
    @Override
    public int updateCrmOtherService(CrmOtherService crmOtherService)
    {
        fillResponsibleUserId(crmOtherService);
        crmOtherService.setUpdateTime(DateUtils.getNowDate());
        return crmOtherServiceMapper.updateCrmOtherService(crmOtherService);
    }

    /**
     * 批量删除其他服务
     * 
     * @param ids 需要删除的其他服务主键
     * @return 结果
     */
    @Override
    public int deleteCrmOtherServiceByIds(Long[] ids)
    {
        return crmOtherServiceMapper.deleteCrmOtherServiceByIds(ids);
    }

    /**
     * 删除其他服务信息
     * 
     * @param id 其他服务主键
     * @return 结果
     */
    @Override
    public int deleteCrmOtherServiceById(Long id)
    {
        return crmOtherServiceMapper.deleteCrmOtherServiceById(id);
    }

    private void fillResponsibleUserId(CrmOtherService crmOtherService)
    {
        if (crmOtherService == null || crmOtherService.getResponsibleUserId() != null)
        {
            return;
        }
        Long userId = CrmResponsibleUserUtils.resolveUserIdByNickName(crmOtherService.getResponsible());
        if (userId != null)
        {
            crmOtherService.setResponsibleUserId(userId);
        }
    }
}
