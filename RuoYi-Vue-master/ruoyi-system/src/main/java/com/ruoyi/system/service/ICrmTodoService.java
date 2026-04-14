package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.vo.CrmTodoVo;
import com.ruoyi.system.domain.vo.CrmTodoQuery;

/**
 * 我的待办Service接口
 */
public interface ICrmTodoService
{
    /** 查询待办列表 */
    List<CrmTodoVo> selectTodoList(CrmTodoQuery query);
}
