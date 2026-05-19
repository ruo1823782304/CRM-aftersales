package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmPaymentChange;

public interface CrmPaymentChangeMapper
{
    public List<CrmPaymentChange> selectChangeList(CrmPaymentChange query);
    public CrmPaymentChange selectChangeById(Long id);
    public CrmPaymentChange selectActiveByPaymentId(Long paymentId);
    public int insertChange(CrmPaymentChange change);
    public int updateChange(CrmPaymentChange change);
    public int batchInsert(List<CrmPaymentChange> list);
    public int deleteOrphaned();

    /** 按状态分组计数（含已办结，用于首页变更统计卡片） */
    public List<Map<String, Object>> selectChangeStatusCount(CrmPaymentChange query);

    /** 按月分组计数，近 6 个月（用于首页变更趋势折线图） */
    public List<Map<String, Object>> selectChangeMonthlyCount(CrmPaymentChange query);
}
