package com.ruoyi.system.mapper;

import org.apache.ibatis.annotations.Param;

public interface SysUserMenuMapper
{
    /**
     * 删除用户的所有菜单权限
     */
    public int deleteUserMenuByUserId(Long userId);

    /**
     * 批量插入用户菜单权限
     */
    public int batchInsertUserMenu(@Param("userId") Long userId, @Param("menuIds") Long[] menuIds);
}
