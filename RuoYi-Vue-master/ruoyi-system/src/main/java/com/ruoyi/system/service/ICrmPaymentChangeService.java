package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmPaymentChange;

public interface ICrmPaymentChangeService
{
    public List<CrmPaymentChange> selectChangeList(CrmPaymentChange query);
    public CrmPaymentChange selectChangeById(Long id);
    public int saveDraft(CrmPaymentChange change);
    public int submitChange(CrmPaymentChange change);
    public int approveAndDispatch(Long id, String approvalConclusion, String approvalResult);

    /** 按回款笔次幂等生成：允许多条已完结历史，但同时只保留一条待提交/待审批记录。 */
    public int triggerChange(Long paymentId);

    /** 源数据改为不生成或被删除时，仅清理该笔待提交草稿。 */
    public int cleanupAbandoned(Long paymentId);

    /** 按 id 批量删除变更记录（admin/sysadmin 可删任意状态）。 */
    public int deleteChanges(Long[] ids);

    /** 导入历史变更铺底：逐条回填 payment_id + upsert(uk_change)，返回成功条数。 */
    public int importChanges(List<CrmPaymentChange> rows);

    /** 手动"生成变更"按钮：对所有需要变更的回款逐笔触发（去重由 triggerChange 保证）。 */
    public int generateChanges();
}
