package com.ruoyi.system.service;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmBidInfo;

public interface ICrmBidInfoService
{
    List<CrmBidInfo> selectList(CrmBidInfo query);
    List<Map<String, Object>> reconcileLeads(CrmBidInfo query);
    List<Map<String, Object>> reconcileSignedContracts();
    CrmBidInfo selectById(Long id);
    List<CrmBidInfo> selectByIds(Long[] ids);
    int insert(CrmBidInfo row);
    int update(CrmBidInfo row);
    int importCurrent(CrmBidInfo row, int year);
    int importHistorical(CrmBidInfo row, int year);
    int deleteByIds(Long[] ids);
}
