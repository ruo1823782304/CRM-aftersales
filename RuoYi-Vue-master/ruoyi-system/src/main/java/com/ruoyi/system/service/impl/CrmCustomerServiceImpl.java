package com.ruoyi.system.service.impl;

import java.util.List;
import com.ruoyi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.mapper.CrmCustomerMapper;
import com.ruoyi.system.domain.CrmCustomer;
import com.ruoyi.system.service.ICrmCustomerService;

@Service
public class CrmCustomerServiceImpl implements ICrmCustomerService
{
    @Autowired
    private CrmCustomerMapper crmCustomerMapper;

    @Override
    public CrmCustomer selectCrmCustomerById(Long id)
    {
        return crmCustomerMapper.selectCrmCustomerById(id);
    }

    @Override
    public List<CrmCustomer> selectCrmCustomerList(CrmCustomer crmCustomer)
    {
        return crmCustomerMapper.selectCrmCustomerList(crmCustomer);
    }

    @Override
    public List<CrmCustomer> selectCrmCustomerByIds(Long[] ids)
    {
        return crmCustomerMapper.selectCrmCustomerByIds(ids);
    }

    @Override
    public List<String> selectAllCustomerNames()
    {
        return crmCustomerMapper.selectAllCustomerNames();
    }

    @Override
    public int insertCrmCustomer(CrmCustomer crmCustomer)
    {
        crmCustomer.setCreateTime(DateUtils.getNowDate());
        return crmCustomerMapper.insertCrmCustomer(crmCustomer);
    }

    @Override
    public int batchInsertCrmCustomer(List<CrmCustomer> list)
    {
        if (list == null || list.isEmpty()) return 0;
        java.util.Date now = DateUtils.getNowDate();
        for (CrmCustomer c : list) {
            c.setCreateTime(now);
        }
        return crmCustomerMapper.batchInsertCrmCustomer(list);
    }

    @Override
    public int batchUpsertCrmCustomer(List<CrmCustomer> list)
    {
        if (list == null || list.isEmpty()) return 0;
        java.util.Date now = DateUtils.getNowDate();
        for (CrmCustomer c : list) {
            c.setCreateTime(now);
        }
        return crmCustomerMapper.batchUpsertCrmCustomer(list);
    }

    @Override
    public int updateCrmCustomer(CrmCustomer crmCustomer)
    {
        crmCustomer.setUpdateTime(DateUtils.getNowDate());
        return crmCustomerMapper.updateCrmCustomer(crmCustomer);
    }

    @Override
    public int deleteCrmCustomerByIds(Long[] ids)
    {
        return crmCustomerMapper.deleteCrmCustomerByIds(ids);
    }

    @Override
    public int deleteCrmCustomerById(Long id)
    {
        return crmCustomerMapper.deleteCrmCustomerById(id);
    }
}
