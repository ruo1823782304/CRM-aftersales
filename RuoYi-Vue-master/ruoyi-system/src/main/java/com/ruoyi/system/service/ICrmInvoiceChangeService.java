package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmInvoiceChange;

public interface ICrmInvoiceChangeService
{
    public List<CrmInvoiceChange> selectChangeList(CrmInvoiceChange query);
    public CrmInvoiceChange selectChangeById(Long id);
    public int submitChange(CrmInvoiceChange change);
    public int approveAndDispatch(Long id, String approvalResult);

    /** 触发生成一条变更：该笔无未完结记录时新建(待提交, 次数=max+1, 原因继承上次)；已有未完结返回0。 */
    public int triggerChange(Long invoiceId);

    /** 清理该笔"待提交且未触动"的空变更（源单据改为不需要变更时调用）。 */
    public int cleanupAbandoned(Long invoiceId);

    /** 按 id 批量删除变更记录（仅删除待提交状态记录）。 */
    public int deleteChanges(Long[] ids);

    /** 导入历史变更铺底：逐条回填 invoice_id + upsert(uk_change)，返回成功条数。 */
    public int importChanges(List<CrmInvoiceChange> rows);

    /** 手动"生成变更"按钮：对所有需要变更的开票逐笔触发（去重由 triggerChange 保证）。 */
    public void generateChanges();
}
