package com.ruoyi.system.mapper;

import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.common.core.domain.entity.SysUser;

/**
 * 用户表 数据层
 * 
 * @author ruoyi
 */
public interface SysUserMapper
{
    /**
     * 根据条件分页查询用户列表
     * 
     * @param sysUser 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectUserList(SysUser sysUser);

    /**
     * 根据条件分页查询已配用户角色列表
     * 
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectAllocatedList(SysUser user);

    /**
     * 根据条件分页查询未分配用户角色列表
     * 
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectUnallocatedList(SysUser user);

    /**
     * 通过用户名查询用户
     * 
     * @param userName 用户名
     * @return 用户对象信息
     */
    public SysUser selectUserByUserName(String userName);

    /**
     * 通过用户ID查询用户
     * 
     * @param userId 用户ID
     * @return 用户对象信息
     */
    public SysUser selectUserById(Long userId);

    /**
     * 新增用户信息
     * 
     * @param user 用户信息
     * @return 结果
     */
    public int insertUser(SysUser user);

    /**
     * 修改用户信息
     * 
     * @param user 用户信息
     * @return 结果
     */
    public int updateUser(SysUser user);

    /**
     * 修改用户头像
     * 
     * @param userId 用户ID
     * @param avatar 头像地址
     * @return 结果
     */
    public int updateUserAvatar(@Param("userId") Long userId, @Param("avatar") String avatar);

    /**
     * 修改用户状态
     * 
     * @param userId 用户ID
     * @param status 状态
     * @return 结果
     */
    public int updateUserStatus(@Param("userId") Long userId, @Param("status") String status);

    /**
     * 更新用户登录信息（IP和登录时间）
     * 
     * @param userId 用户ID
     * @param loginIp 登录IP地址
     * @param loginDate 登录时间
     * @return 结果
     */
    public int updateLoginInfo(@Param("userId") Long userId, @Param("loginIp") String loginIp, @Param("loginDate") Date loginDate);

    /**
     * 重置用户密码
     * 
     * @param userId 用户ID
     * @param password 密码
     * @return 结果
     */
    public int resetUserPwd(@Param("userId") Long userId, @Param("password") String password);

    /**
     * 通过用户ID删除用户
     * 
     * @param userId 用户ID
     * @return 结果
     */
    public int deleteUserById(Long userId);

    /**
     * 批量删除用户信息
     * 
     * @param userIds 需要删除的用户ID
     * @return 结果
     */
    public int deleteUserByIds(Long[] userIds);

    /**
     * 校验用户名称是否唯一
     * 
     * @param userName 用户名称
     * @return 结果
     */
    public SysUser checkUserNameUnique(String userName);

    /**
     * 校验手机号码是否唯一
     *
     * @param phonenumber 手机号码
     * @return 结果
     */
    public SysUser checkPhoneUnique(String phonenumber);

    /**
     * 校验email是否唯一
     *
     * @param email 用户邮箱
     * @return 结果
     */
    public SysUser checkEmailUnique(String email);

    /**
     * 查询指定部门下所有未删除用户的姓名（含停用账号，供历史数据权限使用）
     */
    public List<String> selectNickNamesByDeptId(Long deptId);

    /**
     * 查询指定部门及其所有子部门下未删除用户的姓名（含停用账号）
     */
    public List<String> selectNickNamesByDeptIdAndChildren(Long deptId);

    /**
     * 查询指定部门下所有未删除用户的 user_id（含停用账号）
     */
    public List<Long> selectUserIdsByDeptId(Long deptId);

    /**
     * 查询指定部门及其所有子部门下未删除用户的 user_id（含停用账号）
     */
    public List<Long> selectUserIdsByDeptIdAndChildren(Long deptId);

    /**
     * 查询多个部门下所有未删除用户的 user_id（含停用账号）
     */
    public List<Long> selectUserIdsByDeptIds(@Param("deptIds") List<Long> deptIds);

    /**
     * 根据用户ID列表查询未删除用户姓名（含停用账号）
     */
    public List<String> selectNickNamesByUserIds(@Param("userIds") List<Long> userIds);

    /**
     * 根据昵称查找用户（用于导入时反查 user_id）
     */
    public SysUser selectUserByNickName(String nickName);

    /**
     * 根据昵称查找未删除用户（含停用账号，供业务数据归属与导入使用）
     */
    public SysUser selectRetainedUserByNickName(String nickName);

    /**
     * 查询所有有效用户的 [userId, nickName] 列表
     */
    public List<java.util.Map<String, Object>> selectAllActiveUserBriefs();

    /** 客户经理筛选：仅有效经理、组长、员工，按角色排序；null 表示全部候选人。 */
    public List<java.util.Map<String, Object>> selectManagerFilterOptions(@Param("userIds") List<Long> userIds);

    /**
     * 查询所有未删除用户的 [userId, nickName] 列表（含停用账号）
     */
    public List<java.util.Map<String, Object>> selectAllRetainedUserBriefs();

    /**
     * 根据用户ID列表查询未删除用户的 [userId, nickName] 列表（含停用账号）
     */
    public List<java.util.Map<String, Object>> selectUserBriefsByUserIds(@Param("userIds") List<Long> userIds);

    /**
     * 查询拥有指定角色 role_key 的全部在职用户 user_id（用于角色分层写入门禁）
     */
    public List<Long> selectActiveUserIdsByRoleKeys(@Param("roleKeys") List<String> roleKeys);

    /**
     * 查询拥有指定角色 role_key 的全部未删除用户 user_id（含停用账号）
     */
    public List<Long> selectRetainedUserIdsByRoleKeys(@Param("roleKeys") List<String> roleKeys);
}
