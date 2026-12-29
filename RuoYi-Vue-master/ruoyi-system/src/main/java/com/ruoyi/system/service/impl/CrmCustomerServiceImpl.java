package com.ruoyi.system.service.impl;

import com.ruoyi.system.utils.CrmNamedDataExemption;
import com.ruoyi.system.utils.CrmRoleLevelUtils;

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
        CrmCustomer query = new CrmCustomer();
        com.ruoyi.system.utils.CrmDataScopeUtils.setResponsibleScope(query);
        query.setStatus("0");
        return crmCustomerMapper.selectCrmCustomerList(query).stream()
            .map(CrmCustomer::getCustomerName).distinct().sorted().toList();
    }

    @Override
    public int insertCrmCustomer(CrmCustomer crmCustomer)
    {
        checkNamedCustomerWrite(crmCustomer);
        crmCustomer.setCreateTime(DateUtils.getNowDate());
        return crmCustomerMapper.insertCrmCustomer(crmCustomer);
    }

    @Override
    public int batchInsertCrmCustomer(List<CrmCustomer> list)
    {
        if (list == null || list.isEmpty()) return 0;
        java.util.Date now = DateUtils.getNowDate();
        for (CrmCustomer c : list) {
            checkNamedCustomerWrite(c);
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
            checkNamedCustomerWrite(c);
            c.setCreateTime(now);
        }
        return crmCustomerMapper.batchUpsertCrmCustomer(list);
    }

    @Override
    public int updateCrmCustomer(CrmCustomer crmCustomer)
    {
        checkNamedCustomerWrite(crmCustomer);
        crmCustomer.setUpdateTime(DateUtils.getNowDate());
        return crmCustomerMapper.updateCrmCustomer(crmCustomer);
    }

    @Override
    public int deleteCrmCustomerByIds(Long[] ids)
    {
        for (CrmCustomer row : crmCustomerMapper.selectCrmCustomerByIds(ids))
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, row.getCustomerManager()));
        return crmCustomerMapper.deleteCrmCustomerByIds(ids);
    }

    @Override
    public int deleteCrmCustomerById(Long id)
    {
        return deleteCrmCustomerByIds(new Long[]{id});
    }
    private void checkNamedCustomerWrite(CrmCustomer incoming)
    {
        if (incoming.getCustomerShortName() != null)
        {
            incoming.setCustomerShortName(incoming.getCustomerShortName().trim());
            if (incoming.getCustomerShortName().length() > 200)
                throw new com.ruoyi.common.exception.ServiceException("客户简称不能超过200个字符");
        }
        if (com.ruoyi.common.utils.SecurityUtils.getAuthentication() == null) return;
        if (incoming.getId() != null)
        {
            CrmCustomer old = crmCustomerMapper.selectCrmCustomerById(incoming.getId());
            if (old == null) throw new com.ruoyi.common.exception.ServiceException("客户记录不存在");
            CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, old.getCustomerManager()));
            if (incoming.getCustomerManager() == null) incoming.setCustomerManager(old.getCustomerManager());
        }
        CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, incoming.getCustomerManager()));
        CrmCustomer query = new CrmCustomer(); query.setCustomerName(incoming.getCustomerName());
        query.setProductModule(incoming.getProductModule());
        for (CrmCustomer old : crmCustomerMapper.selectCrmCustomerList(query))
            if (java.util.Objects.equals(old.getCustomerName(), incoming.getCustomerName())
                    && java.util.Objects.equals(old.getProductModule(), incoming.getProductModule()))
                CrmNamedDataExemption.checkWrite(CrmNamedDataExemption.ownerId(null, old.getCustomerManager()));
    }

}
