package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmBusinessLead;

public interface CrmBusinessLeadMapper
{
    List<CrmBusinessLead> selectList(CrmBusinessLead query);
    CrmBusinessLead selectById(Long id);
    List<CrmBusinessLead> selectByIds(Long[] ids);
    CrmBusinessLead selectByLeadNumber(@Param("leadNumber") String leadNumber);
    List<CrmBusinessLead> selectCalculationRows();
    int insert(CrmBusinessLead row);
    int updateAll(CrmBusinessLead row);
    int updateEditable(CrmBusinessLead row);
    int updateCalculatedFields(CrmBusinessLead row);
    int deleteByIds(Long[] ids);
    int countTotal();
    int countCreatedBetween(@Param("start") String start, @Param("end") String end);
    int countChangedBetween(@Param("start") String start, @Param("end") String end);
}
