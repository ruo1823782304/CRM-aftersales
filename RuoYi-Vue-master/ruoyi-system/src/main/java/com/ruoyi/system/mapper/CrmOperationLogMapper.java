package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.vo.CrmOperationLogQuery;
import com.ruoyi.system.domain.vo.CrmOperationLogVo;

/**
 * CRM 操作日志查询数据层
 */
public interface CrmOperationLogMapper
{
    /**
     * 查询 CRM 操作日志列表
     *
     * @param query 查询条件
     * @return 操作日志列表
     */
    public List<CrmOperationLogVo> selectOperationLogList(CrmOperationLogQuery query);
}
