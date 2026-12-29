package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmPaymentAnomaly;

/**
 * 回款异常Service接口
 */
public interface ICrmPaymentAnomalyService
{
    public List<CrmPaymentAnomaly> selectAnomalyList(CrmPaymentAnomaly query);

    public CrmPaymentAnomaly selectAnomalyById(Long id);

    /** 保存异常分类和明细，不触发提交状态流转。 */
    public int saveDraft(CrmPaymentAnomaly anomaly);

    public int submitProgress(CrmPaymentAnomaly anomaly);

    public int submitNote(CrmPaymentAnomaly anomaly);

    /** 领导下发（状态回到待提交，用户继续处理） */
    public int dispatch(Long id, String leaderNote);

    public void generateAnomalies();
}
