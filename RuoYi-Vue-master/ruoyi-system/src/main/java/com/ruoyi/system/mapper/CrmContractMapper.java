package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmContract;

/**
 * 合同管理Mapper接口
 * 
 * @author ruoyi
 * @date 2026-03-27
 */
public interface CrmContractMapper 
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
     * 删除合同管理
     * 
     * @param id 合同管理主键
     * @return 结果
     */
    public int deleteCrmContractById(Long id);

    /**
     * 批量删除合同管理
     *
     * @param ids 需要删除的数据主键集合
     * @return 结果
     */
    public int deleteCrmContractByIds(Long[] ids);

    /** 按 ID 集合查询，用于导出选中行 */
    public List<CrmContract> selectCrmContractByIds(Long[] ids);

    /** 按客户名称+产品模块+合同编号查找，用于导入时 upsert 判断 */
    public CrmContract selectByCustomerAndProduct(
            @Param("customerName") String customerName,
            @Param("productMode") String productMode,
            @Param("contractNo") String contractNo);

    /** 查询满足异常条件的合同（focus='已超期' 或 diff_amount<0，且未办结） */
    public List<CrmContract> selectAnomalyContracts();

    /**
     * 已完成同步：按 (客户名称, 产品模块, 合同编号) 复合键定位合同行，
     * 全量回写完成态：actual_amount, sign_date, focus='已完成'。
     * @return 实际更新的行数
     */
    public int markCompletedByContractKey(@Param("customerName") String customerName,
                                          @Param("productMode") String productMode,
                                          @Param("contractNo") String contractNo,
                                          @Param("actualAmount") java.math.BigDecimal actualAmount,
                                          @Param("signDate") java.util.Date signDate,
                                          @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    /** 查询所有不重复的产品模块 */
    public List<String> selectDistinctProductModes();

    /** 批量更新关注标识：把 ids 对应的行 focus 统一改为指定值（每周五关注标识修正用，避免逐行 UPDATE） */
    public int updateFocusBatch(@Param("ids") List<Long> ids, @Param("focus") String focus);
}
