package com.ruoyi.system.mapper;

import java.util.List;
import java.util.Map;
import com.ruoyi.system.domain.CrmInvoiceChange;

public interface CrmInvoiceChangeMapper
{
    public List<CrmInvoiceChange> selectChangeList(CrmInvoiceChange query);
    public CrmInvoiceChange selectChangeById(Long id);
    public CrmInvoiceChange selectActiveByInvoiceId(Long invoiceId);
    public int insertChange(CrmInvoiceChange change);
    public int updateChange(CrmInvoiceChange change);
    public int batchInsert(List<CrmInvoiceChange> list);
    public int deleteOrphaned();

    /** 按状态分组计数（含已办结，用于首页变更统计卡片） */
    public List<Map<String, Object>> selectChangeStatusCount(CrmInvoiceChange query);

    /** 按月分组计数，近 6 个月（用于首页变更趋势折线图） */
    public List<Map<String, Object>> selectChangeMonthlyCount(CrmInvoiceChange query);
}
