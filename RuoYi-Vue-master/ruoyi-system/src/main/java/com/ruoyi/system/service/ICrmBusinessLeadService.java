package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmBusinessLead;

public interface ICrmBusinessLeadService
{
    List<CrmBusinessLead> selectList(CrmBusinessLead query);
    CrmBusinessLead selectById(Long id);
    List<CrmBusinessLead> selectByIds(Long[] ids);
    CrmBusinessLead selectByLeadNumber(String leadNumber);
    int updateEditable(CrmBusinessLead row);
    int insert(CrmBusinessLead row);
    int importUpsert(CrmBusinessLead row);
    void markLeaderSummaryRead(Long id, String version);
    int deleteByIds(Long[] ids);
}
