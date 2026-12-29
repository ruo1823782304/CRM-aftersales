package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmSigningChange;

public interface CrmSigningChangeMapper
{
    List<CrmSigningChange> selectChangeList(CrmSigningChange query);
    CrmSigningChange selectChangeById(Long id);
    CrmSigningChange selectOpenByLeadNumber(String leadNumber);
    Integer selectMaxCompletedChangeCount(String leadNumber);
    java.util.Date selectFirstSigningTime(String leadNumber);
    Long selectRejectedHistoryId(CrmSigningChange change);
    int insertChange(CrmSigningChange change);
    int updateChange(CrmSigningChange change);
    int deleteAbandoned(Long leadId);
    int deleteByIds(Long[] ids);
    int applyApprovedDeadline(@Param("leadId") Long leadId, @Param("deadline") java.util.Date deadline);
}
