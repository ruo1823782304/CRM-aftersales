package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmInvoiceAnomaly;

/**
 * 开票异常Service接口
 */
public interface ICrmInvoiceAnomalyService
{
    public List<CrmInvoiceAnomaly> selectAnomalyList(CrmInvoiceAnomaly query);

    public CrmInvoiceAnomaly selectAnomalyById(Long id);

    /** 保存异常分类和明细，不触发提交状态流转。 */
    public int saveDraft(CrmInvoiceAnomaly anomaly);

    public int submitProgress(CrmInvoiceAnomaly anomaly);

    public int submitNote(CrmInvoiceAnomaly anomaly);

    /** 领导下发（状态回到待提交，用户继续处理） */
    public int dispatch(Long id, String leaderNote);

    public void generateAnomalies();
}
