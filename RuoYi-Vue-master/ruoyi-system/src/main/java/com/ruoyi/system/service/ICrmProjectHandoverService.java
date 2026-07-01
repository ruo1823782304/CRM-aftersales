package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmProjectHandover;

/**
 * 结项转售后Service接口
 */
public interface ICrmProjectHandoverService
{
    List<CrmProjectHandover> selectList(CrmProjectHandover query);

    CrmProjectHandover selectById(Long id);

    List<CrmProjectHandover> selectByIds(Long[] ids);

    int insert(CrmProjectHandover handover);

    int update(CrmProjectHandover handover);

    int deleteByIds(Long[] ids);

    /** 导入 upsert：按 客户名称+项目名称 去重 */
    int upsert(CrmProjectHandover handover);
}
