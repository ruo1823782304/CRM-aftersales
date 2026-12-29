package com.ruoyi.system.mapper;

import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmDispatchTask;

/**
 * 通用任务实例Mapper接口
 */
public interface CrmDispatchTaskMapper
{
    /** 列表（下发计划/全量），含数据范围过滤 */
    List<CrmDispatchTask> selectList(CrmDispatchTask query);

    /** 我的任务/台账，含数据范围过滤 */
    List<CrmDispatchTask> selectMyTasks(CrmDispatchTask query);

    /** 统一我的任务/台账：新签+客户服务 UNION 补丁明细，含数据范围过滤 */
    List<CrmDispatchTask> selectUnifiedMyTasks(CrmDispatchTask query);

    CrmDispatchTask selectById(Long id);

    /** 处理任务时锁定当前行，防止重复提交生成重复完成记录。 */
    CrmDispatchTask selectByIdForUpdate(Long id);

    CrmDispatchTask selectByUk(@Param("source") String source,
                               @Param("refKey") String refKey,
                               @Param("node") String node);

    List<CrmDispatchTask> selectServiceTasksForReconcile(@Param("customerName") String customerName,
                                                         @Param("taskName") String taskName,
                                                         @Param("taskYear") Integer taskYear);

    int insert(CrmDispatchTask task);

    int update(CrmDispatchTask task);

    int deleteByIds(@Param("ids") Long[] ids);

    /** 客户服务重导时原子删除指定来源行的未处理任务，避免并发处理完成的任务被误删。 */
    int deleteUnprocessedServiceTasksByRefIds(@Param("refIds") Long[] refIds);

    /** 到达下发时间、仍处于待下发的任务 -> 待处理 */
    int markDispatched(@Param("today") Date today, @Param("userIds") List<Long> userIds);

    /** 待下发且到达下发时间的任务（用于一键/定时下发统计） */
    List<CrmDispatchTask> selectToDispatch(@Param("today") Date today);

    /** 越过完成窗口仍未处理的新签节点（用于回灌“否”+触发异常） */
    List<CrmDispatchTask> selectOverdueContractTasks(@Param("today") Date today);

    /** 当前用户已到期未完成的任务（登录弹窗用） */
    List<CrmDispatchTask> selectOverdueByUser(@Param("userId") Long userId,
                                              @Param("today") Date today);

    /** 任务库中已有的全部年度（降序），供前端年份下拉 */
    List<Integer> selectDistinctYears();
}
