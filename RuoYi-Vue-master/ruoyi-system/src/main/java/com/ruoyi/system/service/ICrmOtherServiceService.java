package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmOtherService;

/**
 * 其他服务Service接口
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public interface ICrmOtherServiceService 
{
    /**
     * 查询其他服务
     * 
     * @param id 其他服务主键
     * @return 其他服务
     */
    public CrmOtherService selectCrmOtherServiceById(Long id);

    /**
     * 查询其他服务列表
     * 
     * @param crmOtherService 其他服务
     * @return 其他服务集合
     */
    public List<CrmOtherService> selectCrmOtherServiceList(CrmOtherService crmOtherService);

    /**
     * 新增其他服务
     * 
     * @param crmOtherService 其他服务
     * @return 结果
     */
    public int insertCrmOtherService(CrmOtherService crmOtherService);

    /**
     * 修改其他服务
     * 
     * @param crmOtherService 其他服务
     * @return 结果
     */
    public int updateCrmOtherService(CrmOtherService crmOtherService);

    /**
     * 批量删除其他服务
     * 
     * @param ids 需要删除的其他服务主键集合
     * @return 结果
     */
    public int deleteCrmOtherServiceByIds(Long[] ids);

    /**
     * 删除其他服务信息
     * 
     * @param id 其他服务主键
     * @return 结果
     */
    public int deleteCrmOtherServiceById(Long id);
}
