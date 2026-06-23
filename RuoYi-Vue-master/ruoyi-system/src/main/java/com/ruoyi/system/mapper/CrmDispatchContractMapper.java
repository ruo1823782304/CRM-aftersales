package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmDispatchContract;

/**
 * 新签任务源Mapper接口
 */
public interface CrmDispatchContractMapper
{
    List<CrmDispatchContract> selectList(CrmDispatchContract query);

    CrmDispatchContract selectByUk(@Param("taskName") String taskName,
                                   @Param("productMode") String productMode,
                                   @Param("contractNo") String contractNo);

    int insert(CrmDispatchContract contract);

    int update(CrmDispatchContract contract);

    /** 按年度查所有去重任务名称（用于按分组生成节点） */
    List<String> selectDistinctTaskNames(@Param("year") Integer year);

    /** 取某任务名称分组下的全部模块行 */
    List<CrmDispatchContract> selectByTaskName(@Param("taskName") String taskName,
                                               @Param("year") Integer year);

    /** 回灌：更新新签任务源该分组所有模块行的某节点完成标识 */
    int updateGroupTaskFlag(@Param("taskName") String taskName,
                            @Param("node") String node,
                            @Param("flag") String flag);

    /** 回灌：按 客户+产品+合同编号 更新 crm_contract 对应行某节点完成标识 */
    int updateContractTaskFlagByKey(@Param("customerName") String customerName,
                                    @Param("productMode") String productMode,
                                    @Param("contractNo") String contractNo,
                                    @Param("node") String node,
                                    @Param("flag") String flag);
}
