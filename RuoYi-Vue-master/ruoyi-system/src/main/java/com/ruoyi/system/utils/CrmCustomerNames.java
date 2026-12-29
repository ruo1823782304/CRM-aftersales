package com.ruoyi.system.utils;

import java.util.LinkedHashSet;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.CrmCustomerMapper;

/** 新增和导入统一按客户主数据精确匹配，简称只用于输入，业务记录保存全称。 */
public final class CrmCustomerNames
{
    private CrmCustomerNames() {}

    public static String require(String value)
    {
        if (value == null || value.isBlank()) throw new ServiceException("请填写客户名称或客户简称");
        String name = value.trim();
        // ponytail: 逐条查询适用于当前内部导入量；大批量时按批次加载全称/简称映射。
        var matches = new LinkedHashSet<>(SpringUtils.getBean(CrmCustomerMapper.class).selectNamesByNameOrShortName(name));
        if (matches.isEmpty()) throw new ServiceException("客户名称或简称未在客户管理中登记：" + name);
        if (matches.size() != 1) throw new ServiceException("客户名称或简称匹配到多个客户，请在客户管理中修正：" + name);
        return matches.iterator().next();
    }
}
