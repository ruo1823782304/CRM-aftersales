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

    /** 按客户名称+产品模块+维护开始时间查找，用于导入时 upsert 判断。 */
    public CrmContract selectByBusinessKey(
            @Param("customerName") String customerName,
            @Param("productMode") String productMode,
            @Param("maintainStart") java.util.Date maintainStart);

    /** 查询关注标识刷新所需的全量数据，不套用列表页默认隐藏条件。 */
    public List<CrmContract> selectAllForFocusRefresh();

    /** 查询满足异常条件的合同（focus='已超期' 或 diff_amount<0，且未办结） */
    public List<CrmContract> selectAnomalyContracts();

    /** 标准维护完成同步：按客户名称、产品模块、维护开始时间匹配，回填维护金额、合同编号及完成标识。 */
    public int markCompletedByMaintenanceKey(@Param("customerName") String customerName,
                                            @Param("productMode") String productMode,
                                            @Param("maintainStart") java.util.Date maintainStart,
                                            @Param("actualAmount") java.math.BigDecimal actualAmount,
                                            @Param("contractNo") String contractNo,
                                            @Param("responsibleUserIdScope") List<Long> responsibleUserIdScope);

    /**
     * 制度包、工单及商务已完成同步：按 (客户名称, 产品模块, 合同编号) 复合键定位合同行，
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

    /** 抢占周四预计签署时间清理任务；同一周仅一个实例可执行成功。 */
    public int insertExpectedSignRolloverLog(@Param("weekKey") String weekKey);

    /** 清空仍需跟进合同的预计签署时间，保留已完成和未激活合同。 */
    public int clearExpectedSignDatesForRollover();

    /** 查询即将被清空预计签署时间的合同，用于回退对应责任人的周报提交状态。 */
    public List<CrmContract> selectExpectedSignDatesForRollover();

    /** 回写报告周清理任务结果。 */
    public int finishExpectedSignRolloverLog(@Param("weekKey") String weekKey,
                                              @Param("affectedCount") Integer affectedCount,
                                              @Param("result") String result,
                                              @Param("message") String message);
}
