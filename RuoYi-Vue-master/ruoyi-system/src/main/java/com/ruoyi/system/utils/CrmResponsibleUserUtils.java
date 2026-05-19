package com.ruoyi.system.utils;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.mapper.SysUserMapper;

/**
 * CRM 负责人与用户映射工具。
 */
public class CrmResponsibleUserUtils
{
    private CrmResponsibleUserUtils()
    {
    }

    public static Long resolveUserIdByNickName(String nickName)
    {
        if (StringUtils.isEmpty(nickName))
        {
            return null;
        }
        SysUserMapper userMapper = SpringUtils.getBean(SysUserMapper.class);
        SysUser user = userMapper.selectUserByNickName(nickName.trim());
        if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag()))
        {
            return null;
        }
        return user.getUserId();
    }
}
