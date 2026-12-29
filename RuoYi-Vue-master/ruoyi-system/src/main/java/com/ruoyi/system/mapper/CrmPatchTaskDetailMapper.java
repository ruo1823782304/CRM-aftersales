package com.ruoyi.system.mapper;

import java.util.List;
import com.ruoyi.system.domain.CrmPatchTaskDetail;
import org.apache.ibatis.annotations.Param;

/**
 * 补丁推送任务明细Mapper接口
 */
public interface CrmPatchTaskDetailMapper
{
    public CrmPatchTaskDetail selectCrmPatchTaskDetailById(Long id);

    public List<CrmPatchTaskDetail> selectDetailsByTaskId(Long taskId);

    public List<CrmPatchTaskDetail> selectDetailsByServiceManager(CrmPatchTaskDetail query);

    public int batchInsertDetails(@Param("list") List<CrmPatchTaskDetail> list);

    public int updateCrmPatchTaskDetail(CrmPatchTaskDetail detail);

    public int deleteByTaskId(Long taskId);

    public int deleteCrmPatchTaskDetailByIds(Long[] ids);

    public int countByTaskIdAndStatus(@Param("taskId") Long taskId, @Param("status") String status);

    public int countByTaskId(Long taskId);

    /** 是否存在下发时已经指定建议更新时间的对应明细。 */
    public int countDispatchedWithSuggestion(@Param("customerName") String customerName,
                                             @Param("patchVersion") String patchVersion);
}
