package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmCustomerServiceDone;

/**
 * 客户服务已完成Service接口
 */
public interface ICrmCustomerServiceDoneService
{
    List<CrmCustomerServiceDone> selectList(CrmCustomerServiceDone query);

    CrmCustomerServiceDone selectById(Long id);

    List<CrmCustomerServiceDone> selectByIds(Long[] ids);

    int insert(CrmCustomerServiceDone done);

    /** Excel 导入专用：仅周五 01:00 后重算周归属字段。 */
    int importRow(CrmCustomerServiceDone done);

    int update(CrmCustomerServiceDone done);

    int deleteByIds(Long[] ids);
}
