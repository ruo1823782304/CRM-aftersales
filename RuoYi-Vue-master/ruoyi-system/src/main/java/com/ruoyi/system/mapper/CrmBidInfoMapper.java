package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.ruoyi.system.domain.CrmBidInfo;

public interface CrmBidInfoMapper
{
    List<CrmBidInfo> selectList(CrmBidInfo query);
    CrmBidInfo selectById(Long id);
    List<CrmBidInfo> selectByIds(Long[] ids);
    List<CrmBidInfo> selectByIdsForUpdate(Long[] ids);
    CrmBidInfo selectByLeadNumber(@Param("leadNumber") String leadNumber);
    CrmBidInfo selectByLeadNumberForUpdate(@Param("leadNumber") String leadNumber);
    int updateLeadContract(com.ruoyi.system.domain.CrmBusinessLead row);
    int insert(CrmBidInfo row);
    int update(CrmBidInfo row);
    int deleteByIds(Long[] ids);
    int countTotal();
    int countCreatedBetween(@Param("start") String start, @Param("end") String end);
    int countChangedBetween(@Param("start") String start, @Param("end") String end);
}
