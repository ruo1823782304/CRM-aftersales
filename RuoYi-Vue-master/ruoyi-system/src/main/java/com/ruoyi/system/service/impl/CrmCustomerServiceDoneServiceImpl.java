package com.ruoyi.system.service.impl;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import com.ruoyi.system.mapper.CrmCustomerServiceDoneMapper;
import com.ruoyi.system.service.ICrmCustomerServiceDoneService;

/**
 * 客户服务已完成Service业务层处理
 */
@Service
public class CrmCustomerServiceDoneServiceImpl implements ICrmCustomerServiceDoneService
{
    @Autowired
    private CrmCustomerServiceDoneMapper doneMapper;

    @Override
    public List<CrmCustomerServiceDone> selectList(CrmCustomerServiceDone query)
    {
        return doneMapper.selectList(query);
    }

    @Override
    public CrmCustomerServiceDone selectById(Long id)
    {
        return doneMapper.selectById(id);
    }

    @Override
    public List<CrmCustomerServiceDone> selectByIds(Long[] ids)
    {
        return doneMapper.selectByIds(ids);
    }

    @Override
    public int insert(CrmCustomerServiceDone done)
    {
        done.setCreateTime(DateUtils.getNowDate());
        return doneMapper.insertDone(done);
    }

    @Override
    public int deleteByIds(Long[] ids)
    {
        return doneMapper.deleteByIds(ids);
    }
}
