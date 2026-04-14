package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.vo.CrmTodoVo;
import com.ruoyi.system.domain.vo.CrmTodoQuery;

/**
 * 我的待办Mapper接口
 */
public interface CrmTodoMapper
{
    /**
     * 查询待办列表（聚合所有异常和变更）
     */
    List<CrmTodoVo> selectTodoList(CrmTodoQuery query);
}
