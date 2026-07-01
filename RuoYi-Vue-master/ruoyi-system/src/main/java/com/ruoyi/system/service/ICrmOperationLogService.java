package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.vo.CrmOperationLogQuery;
import com.ruoyi.system.domain.vo.CrmOperationLogVo;

/**
 * CRM 操作日志服务
 */
public interface ICrmOperationLogService
{
    /**
     * 查询 CRM 操作日志列表
     *
     * @param query 查询条件
     * @return 操作日志列表
     */
    public List<CrmOperationLogVo> selectOperationLogList(CrmOperationLogQuery query);
}
