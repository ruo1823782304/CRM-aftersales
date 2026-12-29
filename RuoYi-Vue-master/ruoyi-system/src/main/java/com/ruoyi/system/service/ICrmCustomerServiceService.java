package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmCustomerService;

/**
 * 客户服务要求Service接口
 */
public interface ICrmCustomerServiceService
{
    List<CrmCustomerService> selectList(CrmCustomerService query);

    CrmCustomerService selectById(Long id);

    List<CrmCustomerService> selectByIds(Long[] ids);

    int insert(CrmCustomerService service);

    int update(CrmCustomerService service);

    int deleteByIds(Long[] ids);

    int upsert(CrmCustomerService service);

    Map<String, Object> previewAnnualTasks(int year);

    Map<String, Object> generateAnnualTasks(int year);
}
