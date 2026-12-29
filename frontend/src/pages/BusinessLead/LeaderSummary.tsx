import { useState } from 'react';
import { Popover } from '@douyinfe/semi-ui';
import { IconComment, IconCommentStroked } from '@douyinfe/semi-icons';
import { markLeaderSummaryRead, type BusinessLeadRecord } from '../../api/businessLead';
import { usePermission } from '../../contexts/PermissionContext';

const roles: Record<string, string> = { director: '总监', manager: '经理', team_lead: '组长', staff: '员工', sysadmin: '系统管理员', data_entry: '部门管理员' };

export default function LeaderSummary({ recordId, summaries, read, version }: {
  recordId: number; summaries: BusinessLeadRecord['leaderSummaries']; read?: boolean; version?: string;
}) {
  const { currentUserId } = usePermission();
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const [readReceipt, setReadReceipt] = useState('');
  const entries = Object.entries(summaries || {}).sort(([, a], [, b]) => b.modifiedAt.localeCompare(a.modifiedAt) || (b.revision ?? 0) - (a.revision ?? 0));
  if (!entries.length) return null;
  const receiptKey = `${currentUserId}:${recordId}:${version}`;
  const isRead = Boolean(read || (version && readReceipt === receiptKey));
  const markRead = async () => {
    if (isRead || !version || currentUserId == null) return;
    try {
      await markLeaderSummaryRead(recordId, version);
      setReadReceipt(receiptKey);
    } catch { /* 请求拦截器显示错误，保留未读以便重试。 */ }
  };
  return <span style={{ display: 'inline-flex', verticalAlign: 'middle' }} onFocus={() => setFocused(true)} onBlur={() => setFocused(false)}>
    <Popover trigger="hover" visible={hovered || focused} onVisibleChange={setHovered} position="rightTop" content={
    <div style={{ padding: 12, maxWidth: 560, maxHeight: 420, overflow: 'auto', whiteSpace: 'normal', overflowWrap: 'anywhere' }}>
      <div style={{ marginBottom: 12 }}>近10天修改记录（含修改当天）</div>
      {entries.map(([key, summary]) => {
        return <section key={key} style={{ marginBottom: 12 }}>
          <strong>{summary.userName}的修改</strong>
          <div>{roles[summary.roleLevel] || summary.roleLevel} · {summary.modifiedAt}</div>
          {summary.changes.map(change => <div key={change.field} style={{ marginTop: 6 }}>
            <strong>{change.label}：</strong>{change.before ?? '（空）'} → {change.after ?? '（空）'}
          </div>)}
        </section>;
      })}
    </div>
  }>
    <button type="button" aria-label={`查看线索修改记录（${isRead ? '已读' : '未读'}）`}
      className="semi-button semi-button-borderless semi-button-size-small"
      style={{ width: 20, minWidth: 20, height: 24, padding: 0, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', color: isRead ? '#000' : '#d92d20' }}
      onClick={markRead}>
      {isRead ? <IconCommentStroked /> : <IconComment />}
    </button>
  </Popover></span>;
}
