package com.ruoyi.system.service;

import java.util.List;
import com.ruoyi.system.domain.CrmSigningChange;

public interface ICrmSigningChangeService
{
    public List<CrmSigningChange> selectChangeList(CrmSigningChange query);
    public CrmSigningChange selectChangeById(Long id);
    public int saveDraft(CrmSigningChange change);
    public int submitChange(CrmSigningChange change);
    public int approveAndDispatch(Long id, String approvalConclusion, String approvalResult);

    /** 按线索编号幂等生成，同时只保留一条待提交/待审批记录。 */
    public int triggerChange(Long leadId);

    /** 源数据改为不生成或被删除时，仅清理该笔待提交草稿。 */
    public int cleanupAbandoned(Long leadId);

    /** 按 id 批量删除变更记录（admin/sysadmin 可删任意状态）。 */
    public int deleteChanges(Long[] ids);

    /** 管理员导入历史变更，按线索编号和变更次数覆盖同一历史记录。 */
    public int importChanges(List<CrmSigningChange> rows);

    /** 手动生成当前可操作范围内的签合变更。 */
    public int generateChanges();
}
