package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Date;
import com.ruoyi.system.domain.CrmCustomerServiceDone;
import org.apache.ibatis.annotations.Param;

/**
 * 客户服务已完成Mapper接口
 */
public interface CrmCustomerServiceDoneMapper
{
    int clearExpiredExpectedCompletionTimes(@org.apache.ibatis.annotations.Param("today") java.util.Date today);
    List<CrmCustomerServiceDone> selectList(CrmCustomerServiceDone query);

    CrmCustomerServiceDone selectById(Long id);

    List<CrmCustomerServiceDone> selectByIds(Long[] ids);

    CrmCustomerServiceDone selectByBusinessKey(CrmCustomerServiceDone done);

    int insertDone(CrmCustomerServiceDone done);

    int updateDone(CrmCustomerServiceDone done);

    /**
     * 按完成时间所在自然周持久化刷新关注标识。
     * completionYear 为空时处理全部年份；preserveHistorical=true 时保留“历史完成”终态。
     */
    default int refreshCompletionFocus(Date weekStart, Date today, Integer completionYear, boolean preserveHistorical) {
        return refreshCompletionFocus(weekStart, today, completionYear, preserveHistorical, null);
    }
    int refreshCompletionFocus(@Param("weekStart") Date weekStart,
                               @Param("today") Date today,
                               @Param("completionYear") Integer completionYear,
                               @Param("preserveHistorical") boolean preserveHistorical,
                               @Param("userIds") List<Long> userIds);

    int deleteByIds(Long[] ids);

    int countByCustomerAndTypeAndYear(@Param("customerName") String customerName,
            @Param("serviceType") String serviceType, @Param("year") int year);

    int countCompletedByRequirementAndTypeAndYear(@Param("requirementId") Long requirementId,
            @Param("serviceType") String serviceType, @Param("year") int year);

    /** 按时间顺序读取尚未关联计划任务的完成时间。 */
    List<Date> selectCompletionTimesByCustomerAndTypeAndYear(@Param("customerName") String customerName,
            @Param("serviceType") String serviceType, @Param("year") int year);

    List<CrmCustomerServiceDone> selectAllPlannedForYear(@Param("year") int year);

    /**
     * 查询年度内已录入的业务记录（含预计类）。任务生成时排除已经正确占用当前计划的记录，
     * 其余记录（包括只有 requirement_id、但尚无计划唯一键的存量数据）均可参与回填。
     */
    List<CrmCustomerServiceDone> selectCompletedForYear(@Param("year") int year);

    CrmCustomerServiceDone selectBySystemTaskKey(@Param("systemTaskKey") String systemTaskKey);

    List<CrmCustomerServiceDone> selectTasksForStatusRefresh();

    int updateTaskStatus(@Param("id") Long id, @Param("taskStatus") String taskStatus);

    int insertFrequencyLog(@Param("requirementId") Long requirementId,
                           @Param("serviceType") String serviceType,
                           @Param("oldFrequency") Integer oldFrequency,
                           @Param("newFrequency") Integer newFrequency,
                           @Param("operatorUserId") Long operatorUserId,
                           @Param("operatorName") String operatorName);
}
