package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmContract;

/**
 * 合同管理Service接口
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public interface ICrmContractService 
{
    /**
     * 查询合同管理
     * 
     * @param id 合同管理主键
     * @return 合同管理
     */
    public CrmContract selectCrmContractById(Long id);

    /**
     * 查询合同管理列表
     * 
     * @param crmContract 合同管理
     * @return 合同管理集合
     */
    public List<CrmContract> selectCrmContractList(CrmContract crmContract);

    /**
     * 新增合同管理
     * 
     * @param crmContract 合同管理
     * @return 结果
     */
    public int insertCrmContract(CrmContract crmContract);

    /**
     * 修改合同管理
     * 
     * @param crmContract 合同管理
     * @return 结果
     */
    public int updateCrmContract(CrmContract crmContract);

    /**
     * 批量删除合同管理
     * 
     * @param ids 需要删除的合同管理主键集合
     * @return 结果
     */
    public int deleteCrmContractByIds(Long[] ids);

    /**
     * 删除合同管理信息
     *
     * @param id 合同管理主键
     * @return 结果
     */
    public int deleteCrmContractById(Long id);

    /**
     * 按 ID 集合查询，用于导出选中行
     */
    public List<CrmContract> selectCrmContractByIds(Long[] ids);

    /**
     * 导入时的 upsert：客户名称+产品模块相同则覆盖，否则新增
     *
     * @param crmContract 合同数据
     */
    public void upsertCrmContract(CrmContract crmContract);

    /** 刷新所有合同的关注标识 */
    public void refreshFocusAll();

    /** 查询所有不重复的产品模块 */
    public List<String> selectDistinctProductModes();
}
