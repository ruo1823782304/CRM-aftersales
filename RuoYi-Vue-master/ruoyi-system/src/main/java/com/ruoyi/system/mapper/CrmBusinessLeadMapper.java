package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmBusinessLead;

public interface CrmBusinessLeadMapper
{
    List<CrmBusinessLead> selectList(CrmBusinessLead query);
    List<CrmBusinessLead> selectForReconciliation(CrmBusinessLead query);
    CrmBusinessLead selectById(Long id);
    List<CrmBusinessLead> selectByIds(Long[] ids);
    CrmBusinessLead selectByLeadNumber(@Param("leadNumber") String leadNumber);
    CrmBusinessLead selectByIdForUpdate(Long id);
    CrmBusinessLead selectByLeadNumberForUpdate(@Param("leadNumber") String leadNumber);
    List<CrmBusinessLead> selectSignedForBid(@Param("leadNumbers") List<String> leadNumbers);
    int claimSignRollover(@Param("weekKey") String weekKey);
    int clearUnsignedFill();
    List<CrmBusinessLead> selectExpectedSignDatesForRollover();
    int clearExpectedSignDates();
    List<CrmBusinessLead> selectCalculationRows();
    int insert(CrmBusinessLead row);
    int updateAll(CrmBusinessLead row);
    int updateEditable(CrmBusinessLead row);
    @org.apache.ibatis.annotations.Insert("INSERT INTO crm_business_lead_activity (lead_id, actor, changes_json, occurred_at) VALUES (#{id}, #{actor}, #{changes}, UTC_TIMESTAMP() + INTERVAL 8 HOUR)")
    int insertActivity(@Param("id") Long id, @Param("actor") String actor, @Param("changes") String changes);
    int updateLeaderSummary(@Param("id") Long id, @Param("summary") String summary);
    List<java.util.Map<String, Object>> selectLeaderSummaryReads(@Param("userId") Long userId, @Param("ids") List<Long> ids);
    int markLeaderSummaryRead(@Param("id") Long id, @Param("userId") Long userId, @Param("version") String version);
    int deleteLeaderSummaryReads(Long[] ids);
    int batchUpdateCalculatedFields(@Param("rows") List<CrmBusinessLead> rows);
    int deleteByIds(Long[] ids);
    int countTotal();
    int countCreatedBetween(@Param("start") String start, @Param("end") String end);
    int countChangedBetween(@Param("start") String start, @Param("end") String end);
}
