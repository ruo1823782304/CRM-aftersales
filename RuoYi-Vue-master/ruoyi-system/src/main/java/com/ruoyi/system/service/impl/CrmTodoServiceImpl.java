package com.ruoyi.system.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.system.domain.vo.CrmTodoVo;
import com.ruoyi.system.domain.vo.CrmTodoQuery;
import com.ruoyi.system.mapper.CrmTodoMapper;
import com.ruoyi.system.service.ICrmTodoService;

/**
 * 我的待办Service业务层处理
 */
@Service
public class CrmTodoServiceImpl implements ICrmTodoService
{
    @Autowired
    private CrmTodoMapper todoMapper;

    @Override
    public List<CrmTodoVo> selectTodoList(CrmTodoQuery query)
    {
        return todoMapper.selectTodoList(query);
    }
}
