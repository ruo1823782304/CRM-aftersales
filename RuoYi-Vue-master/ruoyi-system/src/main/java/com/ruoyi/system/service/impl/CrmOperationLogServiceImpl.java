package com.ruoyi.system.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.vo.CrmOperationLogQuery;
import com.ruoyi.system.domain.vo.CrmOperationLogVo;
import com.ruoyi.system.mapper.CrmOperationLogMapper;
import com.ruoyi.system.service.ICrmOperationLogService;

/**
 * CRM 操作日志服务实现
 */
@Service
public class CrmOperationLogServiceImpl implements ICrmOperationLogService
{
    @Autowired
    private CrmOperationLogMapper operationLogMapper;

    @Override
    public List<CrmOperationLogVo> selectOperationLogList(CrmOperationLogQuery query)
    {
        if (com.ruoyi.system.utils.CrmRoleLevelUtils.isDataEntry(
            com.ruoyi.system.utils.CrmRoleLevelUtils.getCurrentResolvedUser()))
            com.ruoyi.system.utils.CrmDataScopeUtils.setResponsibleScope(query);
        return operationLogMapper.selectOperationLogList(query);
    }
}
