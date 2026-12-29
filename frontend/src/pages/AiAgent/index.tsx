import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { App } from 'antd';
import { AIChatDialogue, AIChatInput, Button, Input, MarkdownRender, Modal, Popover, Select, Spin, Switch, Tabs, TabPane, Tag, TextArea, Toast, Typography } from '@douyinfe/semi-ui';
import { IconAIFilledLevel1, IconArchive, IconArrowUp, IconArticle, IconClose, IconCommentStroked, IconDeleteStroked, IconDownload, IconEditStroked, IconExternalOpen, IconFile, IconPaperclip, IconPlus, IconRefresh, IconSetting, IconShield } from '@douyinfe/semi-icons';
import { SemiDataPage, SemiToolbar } from '../../components/SemiDataPage';
import { usePermission } from '../../contexts/PermissionContext';
import EvidenceDetails from './EvidenceDetails';
import DataCheck from './DataCheck';
import { formatBusinessDate, isBusinessDateField } from '../../utils/businessDates';
import {
  aiAgent, type AgentModel, type AgentTemplate, type CheckTemplate, type Conversation, type Evidence,
  type Run, type Schedule, type Session, type Skill,
} from '../../api/aiAgent';
import './agent.css';

const { Text, Title } = Typography;
const statuses: Record<Run['status'], string> = {
  queued: '排队中', running: '核查中', succeeded: '已完成', partial: '部分完成', failed: '失败', cancelled: '已取消',
};
const stages: Record<NonNullable<Run['stage']>, string> = {
  planning: '正在理解指令并确定查询范围',
  querying: '正在查询和比对数据',
  analyzing: '正在分析已查询的数据',
  reporting: '正在生成核查报告',
};
const statusColors = { queued: 'blue', running: 'blue', succeeded: 'green', partial: 'orange', failed: 'red', cancelled: 'grey' } as const;
const roles = { user: { name: '你' }, assistant: { name: '核查助手' } };
const reportComponents = {
  a: ({ children }: { children?: React.ReactNode }) => <span>{children}</span>,
  img: () => null,
  table: ({ children }: { children?: React.ReactNode }) => <table className="ai-agent-report-table">{children}</table>,
};
const pending = (run: Run) => run.status === 'queued' || run.status === 'running';
const choose = (items: { id: number; name: string }[]) => items.map(item => ({ label: item.name, value: item.id }));
const week = ['周一', '周二', '周三', '周四', '周五', '周六', '周日'];
const freshSchedule: Schedule = {
  name: '', day_of_week: 1, run_at: '09:00', prompt: '', enabled: true,
};
const samples = [
  { title: '上周已完成数据', prompt: '上周已完成数据多少？' },
  { title: '年度已完成与预测比对', prompt: '核查今年全年已完成与预测快照，比对新签、存量开票和回款，列出数据覆盖、字段差异和待核实项。' },
  { title: '新签、开票与回款对账', prompt: '核查上个完整自然周的合同新签、开票和回款数据。按客户和合同对齐口径，标出金额差异和待核实项。' },
  { title: '已完成快照核查', prompt: '检查已完成快照与业务台账的合同编号、日期和金额差异，列出证据和需要补查的记录。' },
];

function getEvidence(run: Run): Evidence[] {
  try { return run.evidence ? JSON.parse(run.evidence) : []; }
  catch { return []; }
}

interface AnnualData {
  year: number;
  completedTotal: number;
  forecastTotal: number;
  commonMonths: string[];
  basis?: string;
  unknownDates: number;
  unknownInvoiceGroup: number;
  differences: number;
  examplesTruncated: boolean;
  coverage: { group: string; month: string; completed: number; forecast: number; comparable: boolean; matched: number;
    completedOnly: number; forecastOnly: number; ambiguous: number; missingKey: number }[];
  fields: { group: string; field: string; equal: number; different: number; missing: number }[];
  examples: { group: string; month: string; field: string; completedId: number; forecastId: number; completed: string; forecast: string }[];
}

function AnnualAuditData({ raw }: { raw: string }) {
  let data: AnnualData;
  try { data = JSON.parse(raw); }
  catch { return null; }
  return <>
    <p><strong>{data.year} 年核查数据</strong> · 已完成 {data.completedTotal} 条 · 预测 {data.forecastTotal} 条
      · 共同覆盖 {data.commonMonths.length} 个月 · 已核实字段差异 {data.differences} 处</p>
    {data.basis && <Text type="tertiary">{data.basis}</Text>}
    {data.commonMonths.length === 0 && <Text type="warning">两侧缺少可对齐的月份，字段差异待核实。</Text>}
    {(data.unknownDates > 0 || data.unknownInvoiceGroup > 0) &&
      <Text type="warning">另有 {data.unknownDates} 条日期无法判定，{data.unknownInvoiceGroup} 条无法判定是否为存量开票。</Text>}
    <details className="ai-agent-evidence">
      <summary>各月覆盖与匹配</summary>
      <div className="ai-agent-audit-table"><table className="ai-agent-report-table">
        <thead><tr><th>业务</th><th>月份</th><th>已完成</th><th>预测</th><th>匹配</th><th>仅完成</th><th>仅预测</th><th>重复键</th><th>缺键</th></tr></thead>
        <tbody>{data.coverage.map(row => <tr key={row.group + row.month}>
          <td>{row.group}</td><td>{row.month}</td><td>{row.completed}</td><td>{row.forecast}</td>
          {row.comparable ? <><td>{row.matched}</td><td>{row.completedOnly}</td><td>{row.forecastOnly}</td>
            <td>{row.ambiguous}</td><td>{row.missingKey}</td></> : <td colSpan={5}>待核实</td>}
        </tr>)}</tbody>
      </table></div>
    </details>
    <details className="ai-agent-evidence">
      <summary>字段比对与差异明细</summary>
      <div className="ai-agent-audit-table"><table className="ai-agent-report-table">
        <thead><tr><th>业务</th><th>字段</th><th>一致</th><th>差异</th><th>缺值</th></tr></thead>
        <tbody>{data.fields.map(row => <tr key={row.group + row.field}>
          <td>{row.group}</td><td>{row.field}</td>
          {row.equal + row.different + row.missing > 0 ? <><td>{row.equal}</td><td>{row.different}</td><td>{row.missing}</td></>
            : <td colSpan={3}>待核实</td>}
        </tr>)}</tbody>
      </table></div>
      {data.examples.length > 0 && <div className="ai-agent-audit-table"><table className="ai-agent-report-table">
        <thead><tr><th>业务与月份</th><th>字段</th><th>已完成值</th><th>预测值</th><th>来源记录 ID</th></tr></thead>
        <tbody>{data.examples.map(row => <tr key={`${row.group}-${row.completedId}-${row.forecastId}-${row.field}`}>
          <td>{row.group} · {row.month}</td><td>{row.field}</td>
          <td>{isBusinessDateField(row.field) ? formatBusinessDate(row.completed) : row.completed}</td>
          <td>{isBusinessDateField(row.field) ? formatBusinessDate(row.forecast) : row.forecast}</td>
          <td>{row.completedId} / {row.forecastId}</td>
        </tr>)}</tbody>
      </table></div>}
      {data.examplesTruncated && <Text type="tertiary">此处展示前 {data.examples.length} 处差异，完整差异保存在同一份业务数据证据中，汇总包含全部已核实差异。</Text>}
    </details>
  </>;
}

export default function AiAgent() {
  const { modal } = App.useApp();
  const permission = usePermission();
  const navigate = useNavigate();
  const { sessionId } = useParams();
  const [searchParams] = useSearchParams();
  const archived = searchParams.get('archived') === '1';
  const archiveView = useRef(archived);
  archiveView.current = archived;
  const sessionRequest = useRef(0);
  const id = Number(sessionId) || undefined;
  const activeId = useRef(id);
  activeId.current = id;
  const detailRequest = useRef(0);
  const evidenceRequest = useRef(0);
  const [sessionList, setSessionList] = useState<{ archived: boolean; items: Session[]; more: boolean }>();
  const visibleList = sessionList?.archived === archived ? sessionList : undefined;
  const sessions = visibleList?.items ?? [];
  const [detail, setDetail] = useState<Conversation>();
  const [evidenceView, setEvidenceView] = useState<{ item: Evidence; status: 'loading' | 'ready' | 'error' }>();
  const openEvidence = evidenceView?.item;
  const [models, setModels] = useState<AgentModel[]>([]);
  const [templates, setTemplates] = useState<AgentTemplate[]>([]);
  const [skills, setSkills] = useState<Skill[]>([]);
  const [model, setModel] = useState<number>();
  const [template, setTemplate] = useState<number>();
  const [selectedSkills, setSelectedSkills] = useState<number[]>([]);
  const [selectedFiles, setSelectedFiles] = useState<number[]>([]);
  const [prompt, setPrompt] = useState('');
  const [revision, setRevision] = useState<Run>();
  const [title, setTitle] = useState<string>();
  const [sending, setSending] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [creating, setCreating] = useState(false);
  const [older, setOlder] = useState<Run[]>([]);
  const [earlier, setEarlier] = useState(true);
  const [tab, setTab] = useState('chat');
  const [error, setError] = useState(false);
  const [showOptions, setShowOptions] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  const composer = useRef<AIChatInput>(null);

  async function reloadSessions(before?: number) {
    const view = archiveView.current;
    const version = ++sessionRequest.current;
    const items = await aiAgent.sessions(view, before);
    if (version === sessionRequest.current && archiveView.current === view) {
      setSessionList(current => ({
        archived: view,
        items: before && current?.archived === view ? [...current.items, ...items] : items,
        more: items.length >= 100,
      }));
    }
  }
  const reloadTemplates = () => aiAgent.templates().then(setTemplates);
  useEffect(() => {
    void reloadSessions().catch(() => {});
  }, [archived]);

  useEffect(() => {
    void reloadTemplates().catch(() => {});
    void aiAgent.models().then(rows => {
      const enabled = rows.filter(item => item.enabled);
      setModels(enabled);
      setModel(current => current ?? enabled[0]?.id);
    }).catch(() => {});
    void aiAgent.skills().then(rows => setSkills(rows.filter(item => item.enabled))).catch(() => {});
  }, []);

  useEffect(() => {
    setDetail(undefined);
    closeEvidence();
    setOlder([]);
    setEarlier(true);
    setError(false);
    setTitle(undefined);
    setPrompt('');
    setRevision(undefined);
    setSelectedFiles([]);
    setTemplate(undefined);
    setShowOptions(false);
    setTab('chat');
    if (!id) return;
    let disposed = false;
    const load = async () => {
      try {
        await refresh(id);
      } catch { if (!disposed) setError(true); }
    };
    void load();
    return () => { disposed = true; };
  }, [id]);

  function refresh(id: number) {
    const version = activeId.current === id ? ++detailRequest.current : undefined;
    return aiAgent.conversation(id).then(value => {
      if (activeId.current === id && version === detailRequest.current) {
        setDetail(value);
        setError(false);
      }
      return value;
    });
  }

  function closeEvidence() {
    evidenceRequest.current++;
    setEvidenceView(undefined);
  }

  function viewEvidence(runId: number, item: Evidence) {
    if (!id) return;
    const version = ++evidenceRequest.current;
    setEvidenceView({ item, status: 'loading' });
    void aiAgent.evidence(id, runId, item.ref).then(detail => {
      if (version === evidenceRequest.current && activeId.current === id) setEvidenceView({ item: detail, status: 'ready' });
    }).catch(() => {
      if (version === evidenceRequest.current && activeId.current === id) setEvidenceView({ item, status: 'error' });
    });
  }
  const active = detail?.session.id === id ? detail : undefined;
  const readOnly = Boolean(active && active.session.owner_id !== permission.currentUserId);
  const promptAuthor = readOnly ? active?.session.owner_name ?? `#${active?.session.owner_id}` : '你';
  const hasPending = active?.runs.some(pending);
  useEffect(() => {
    if (!id || !hasPending) return;
    let disposed = false;
    let timer: number | undefined;
    const load = async () => {
      try {
        const result = await refresh(id);
        if (disposed) return;
        if (!result.runs.some(pending)) {
          void reloadSessions().catch(() => {});
          return;
        }
      } catch { if (!disposed) setError(true); }
      if (!disposed) timer = window.setTimeout(load, 2500);
    };
    timer = window.setTimeout(load, 2500);
    return () => { disposed = true; window.clearTimeout(timer); };
  }, [id, hasPending]);

  async function create() {
    setCreating(true);
    try {
      const session = await aiAgent.createSession();
      navigate(`/task-summary/ai-audit/${session}`);
      await reloadSessions();
    } catch { /* 请求层提示错误 */ }
    finally { setCreating(false); }
  }

  function removeFromList(sessionId: number) {
    setSessionList(current => current && { ...current, items: current.items.filter(item => item.id !== sessionId) });
    if (activeId.current === sessionId) {
      navigate(archiveView.current ? '/task-summary/ai-audit?archived=1' : '/task-summary/ai-audit', { replace: true });
    }
    void reloadSessions().catch(() => {});
  }

  async function archiveSession(sessionId: number) {
    try {
      await aiAgent.archiveSession(sessionId);
      if (!archiveView.current) removeFromList(sessionId);
      else void reloadSessions().catch(() => {});
      Toast.success('会话已归档');
    } catch { /* 请求层提示错误 */ }
  }

  function deleteSession(item: Session) {
    modal.confirm({
      title: '永久删除会话',
      content: `删除「${item.title}」及其中的记录、报告、证据和附件。删除后无法恢复。`,
      okText: '永久删除',
      cancelText: '取消',
      okButtonProps: { danger: true },
      async onOk() {
        const result = await aiAgent.deleteSession(item.id);
        removeFromList(item.id);
        if (result.attachments_purged) Toast.success('会话及附件已删除');
        else Toast.warning('会话已删除，系统将重试清理暂时无法移除的附件文件');
      },
    });
  }

  const readPrompt = () => composer.current?.getEditor()?.getText({ blockSeparator: '\n' }) ?? '';
  function fillPrompt(value: string) {
    setPrompt(value);
    const editor = composer.current;
    if (!editor?.getEditor()) return;
    editor.setContent({ type: 'doc', content: value.split('\n').map(line => ({
      type: 'paragraph', content: line ? [{ type: 'text', text: line }] : [],
    })) });
    editor.focusEditor('end');
  }

  async function send(value: string) {
    if (!id || readOnly || !model || !value.trim() || sending || uploading || value.length > 8000) return;
    setSending(true);
    try {
      await aiAgent.run(id, { model_id: model, prompt: value, template_id: template, previous_run_id: revision?.id,
        attachment_ids: selectedModel?.data_policy === 'business'
          ? selectedFiles.filter(file => active?.attachments.some(item => item.id === file && !item.expired)) : [],
        skill_ids: selectedSkills });
      if (activeId.current === id) {
        if (readPrompt() === value) {
          composer.current?.getEditor()?.commands.clearContent();
          setPrompt('');
        }
        setRevision(undefined);
      }
      await refresh(id);
      await reloadSessions();
    } catch { /* 请求层提示错误 */ }
    finally { setSending(false); }
  }

  async function runCheck(item: CheckTemplate) {
    if (!model || sending) return;
    setSending(true);
    try {
      const session = (!readOnly ? id : undefined) ?? await aiAgent.createSession();
      await aiAgent.run(session, { model_id: model, prompt: `执行核查模板「${item.name}」`,
        audit_template_id: item.id, template_id: template, attachment_ids: [], skill_ids: [] });
      if (id === session) {
        setTab('chat');
        await refresh(session);
      } else {
        navigate(`/task-summary/ai-audit/${session}`);
      }
      await reloadSessions();
    } catch { /* 请求层提示错误 */ }
    finally { setSending(false); }
  }

  async function attach(file: File) {
    if (!id) return;
    setUploading(true);
    try {
      const fileId = await aiAgent.upload(id, file);
      if (activeId.current === id) setSelectedFiles(current => [...current, fileId].slice(-6));
      await refresh(id);
    } catch { /* 请求层提示错误 */ }
    finally { setUploading(false); }
  }

  const runs = useMemo(() => new Map([...older, ...(active?.runs ?? [])].map(run => [run.id, run])), [older, active?.runs]);
  const chats = useMemo(() => [...runs.values()].sort((a, b) => a.id - b.id).flatMap(run => [
    { id: `prompt-${run.id}`, role: 'user', runId: run.id },
    { id: `report-${run.id}`, role: 'assistant', runId: run.id },
  ]), [runs]);
  const oldest = chats[0]?.runId;
  const selectedModel = models.find(item => item.id === model);
  const availableFiles = active?.attachments.filter(file => !file.expired) ?? [];
  const attached = selectedModel?.data_policy === 'business' ? availableFiles.filter(file => selectedFiles.includes(file.id)) : [];
  const canSend = Boolean(model && prompt.trim() && prompt.length <= 8000 && !sending && !uploading);
  return (
    <SemiDataPage>
      <div className="ai-agent-page">
        <header className="ai-agent-page-heading">
          <div className="ai-agent-heading-main">
            <span className="ai-agent-page-icon"><IconAIFilledLevel1 /></span>
            <div><h1>AI 数据核查</h1><p>按业务规则核对 CRM，可选附件和 Skill；先看差异概况，再查看完整业务证据。</p></div>
          </div>
          <div className="ai-agent-heading-actions">
            <Tag color="blue" size="large" prefixIcon={<IconShield />}>只读访问</Tag>
            {permission.canAiAgentManage && <Link className="ai-agent-header-link" to="/settings/ai-agent"><IconSetting /> 模型与技能</Link>}
          </div>
        </header>
        <Tabs className="ai-agent-tabs" type="line" activeKey={tab} onChange={setTab}>
          <TabPane tab="核查对话" itemKey="chat">
            <div className="ai-agent-workspace">
              <aside className="ai-agent-sessions" aria-label="会话列表">
                <div className="ai-agent-top"><strong>{archived ? '已归档' : permission.canAiAgentManage ? '全部会话' : '会话记录'}</strong>
                  <Button size="small" theme="borderless" type="tertiary" icon={<IconArchive />}
                    onClick={() => navigate(archived ? '/task-summary/ai-audit' : '/task-summary/ai-audit?archived=1')}>
                    {archived ? '返回会话记录' : '已归档对话'}
                  </Button>
                </div>
                <Button theme="solid" type="primary" icon={<IconPlus />} loading={creating} onClick={() => void create()}>新建会话</Button>
                <div className="ai-agent-session-list">
                  {sessions.map(item => (
                    <div className="ai-agent-session-row" key={item.id}>
                      <Link aria-current={id === item.id ? 'page' : undefined} title={item.title}
                        to={`/task-summary/ai-audit/${item.id}${archived ? '?archived=1' : ''}`}>
                        <IconCommentStroked /><span>{item.title}</span>
                        {permission.canAiAgentManage && <small title={item.owner_name ?? undefined}>{item.owner_name ?? `#${item.owner_id}`}</small>}
                      </Link>
                      {item.owner_id === permission.currentUserId && <div className="ai-agent-session-actions">
                        {!archived && <Button size="small" theme="borderless" type="tertiary" icon={<IconArchive />}
                          aria-label={`归档 ${item.title}`} title="归档" onClick={() => void archiveSession(item.id)} />}
                        <Button size="small" theme="borderless" type="danger" icon={<IconDeleteStroked />}
                          aria-label={`删除 ${item.title}`} title="删除" onClick={() => deleteSession(item)} />
                      </div>}
                    </div>
                  ))}
                  {visibleList && !sessions.length && <p className="ai-agent-muted">{archived ? '暂无已归档对话。' : '新建会话后，核查记录会保存在这里。'}</p>}
                </div>
                {visibleList?.more && sessions.length > 0 && <Button size="small" theme="borderless"
                  onClick={() => void reloadSessions(sessions[sessions.length - 1].id).catch(() => {})}>更多会话</Button>}
              </aside>

              <section className="ai-agent-conversation" aria-label="核查对话">
                {error && <div className="ai-agent-notice" role="alert">无法读取会话，请检查访问权限或刷新页面。</div>}
                {!id && <div className="ai-agent-welcome">
                  <span className="ai-agent-welcome-icon"><IconAIFilledLevel1 size="extra-large" /></span>
                  <h2>从一次核查开始</h2>
                  <p>新建会话，或打开历史记录继续核查。</p>
                  <Button icon={<IconPlus />} theme="solid" type="primary" loading={creating} onClick={() => void create()}>新建会话</Button>
                </div>}
                {id && !active && !error && <div className="ai-agent-welcome"><Spin size="large" /></div>}
                {active && id && <>
                  <header className="ai-agent-thread-heading">
                    <div className="ai-agent-thread-name">
                      <h2 title={active.session.title}>{active.session.title}</h2>
                      <Tag color="blue">全库业务只读</Tag>
                      {readOnly && <Tag>只读会话 · {active.session.owner_name ?? `#${active.session.owner_id}`}</Tag>}
                    </div>
                    <div className="ai-agent-actions">
                      {active.attachments.length > 0 && <Popover trigger="click" position="bottomRight" content={
                        <div className="ai-agent-popover ai-agent-file-popover">
                          <strong>会话附件</strong><Text type="tertiary" size="small">上传后保留 72 小时</Text>
                          {active.attachments.map(file => <div key={file.id} className="ai-agent-popover-row">
                            <span title={file.name}>{file.name}</span>
                            {file.expired ? <Tag>已过期</Tag> : <Button size="small" icon={<IconDownload />} aria-label={`下载 ${file.name}`}
                              onClick={() => void aiAgent.attachment(id, file).catch(() => {})} />}
                          </div>)}
                        </div>
                      }><Button size="small" theme="borderless" type="tertiary" icon={<IconPaperclip />}>附件 {active.attachments.length}</Button></Popover>}
                      {!readOnly && <Button size="small" theme="borderless" type="tertiary" icon={<IconEditStroked />} aria-label="重命名" title="重命名"
                        onClick={() => setTitle(active.session.title)} />}
                      <Button size="small" theme="borderless" type="tertiary" icon={<IconExternalOpen />} aria-label="新窗口打开" title="新窗口打开"
                        onClick={() => window.open(window.location.href, '_blank', 'noopener,noreferrer')} />
                    </div>
                  </header>
                  {title !== undefined && <div className="ai-agent-rename"><Input aria-label="会话名称" value={title} onChange={setTitle} maxLength={160} />
                    <Button type="primary" theme="solid" disabled={!title.trim()} onClick={() => void aiAgent.rename(id, title).then(() => {
                      setTitle(undefined);
                      return Promise.all([refresh(id), reloadSessions()]);
                    }).catch(() => {})}>保存名称</Button><Button onClick={() => setTitle(undefined)}>取消</Button>
                  </div>}

                  <div className="ai-agent-history" aria-label="历史消息">
                    {earlier && active.runs.length >= 50 && oldest && <Button className="ai-agent-history-more" size="small" theme="borderless"
                      onClick={() => void aiAgent.conversation(id, oldest).then(result => {
                        if (activeId.current !== id) return;
                        setOlder(items => [...items, ...result.runs]);
                        setEarlier(result.runs.length === 50);
                      }).catch(() => {})}>加载更早消息</Button>}
                    {!chats.length ? readOnly ? <div className="ai-agent-welcome">暂无历史消息</div> : <div className="ai-agent-welcome">
                      <span className="ai-agent-welcome-icon"><IconAIFilledLevel1 size="extra-large" /></span>
                      <h2>今天要核查什么？</h2>
                      <p>指定核查范围、时间和口径，或从常用指令开始。</p>
                      <div className="ai-agent-samples">{samples.map(sample => (
                        <button type="button" key={sample.title} onClick={() => fillPrompt(sample.prompt)}>
                          <IconArticle /><span><strong>{sample.title}</strong><small>{sample.prompt}</small></span>
                        </button>
                      ))}</div>
                    </div> : <AIChatDialogue className="ai-agent-dialogue" chats={chats} roleConfig={roles} align="leftRight" mode="userBubble"
                      dialogueRenderConfig={{
                        renderDialogueAvatar: ({ message }) => message?.role === 'assistant'
                          ? <span className="ai-agent-assistant-avatar"><IconAIFilledLevel1 /></span> : null,
                        renderDialogueTitle: ({ message }) => {
                          const run = runs.get(message?.runId);
                          if (!run) return null;
                          return <div className="ai-agent-message-heading">
                            <strong>{message?.role === 'user' ? promptAuthor : '核查助手'}
                              {message?.role === 'user' && run.previous_run_id ? ` · 修订 #${run.previous_run_id}` : ''}
                            </strong>
                            {message?.role === 'assistant' && <Tag color={statusColors[run.status]} size="small">{statuses[run.status]}</Tag>}
                            {message?.role === 'assistant' && run.answer && <span className="ai-agent-muted">报告 #{run.id}</span>}
                          </div>;
                        },
                        renderDialogueContent: ({ message }) => {
                          const run = runs.get(message?.runId);
                          if (!run) return null;
                          if (message?.role === 'user') return <p className="ai-agent-message-prompt">{run.prompt}</p>;
                          const evidence = getEvidence(run);
                          const references = new Map(evidence.map(item => [item.ref, item]));
                          const report = run.answer?.replace(/\[\[(E\d+)]]/g, (reference, ref: string) =>
                            references.has(ref) ? `[${ref}](#crm-evidence-${ref})` : reference);
                          return <div className="ai-agent-report">
                            {run.audit_data && <AnnualAuditData raw={run.audit_data} />}
                            {report && <MarkdownRender raw={report} format="md" components={{
                              ...reportComponents,
                              a: ({ children, href }: { children?: React.ReactNode; href?: string }) => {
                                const item = href?.startsWith('#crm-evidence-') ? references.get(href.slice('#crm-evidence-'.length)) : undefined;
                                return item ? <button type="button" className="ai-agent-reference"
                                  aria-label={`查看证据 ${item.ref}`} onClick={() => viewEvidence(run.id, item)}>{item.ref}</button> : <span>{children}</span>;
                              },
                            }} />}
                            {run.error && <Text type="danger">{run.error}</Text>}
                            {pending(run) && <div className="ai-agent-progress" role="status"><Spin size="small" />
                              {run.status === 'queued' ? '等待执行' : run.stage ? stages[run.stage] : '正在核查'}
                              {(run.elapsed_seconds ?? 0) >= 60 && <span> · 已用时超过 1 分钟，{run.status === 'queued' ? '仍在排队' : '仍在执行'}</span>}
                            </div>}
                            {evidence.length > 0 && <details className="ai-agent-evidence">
                              <summary><IconArticle /> 业务数据证据 <Tag size="small">{evidence.length}</Tag></summary>
                              <ul>{evidence.map(item => <li key={item.ref}><button type="button" className="ai-agent-reference"
                                aria-label={`查看证据 ${item.ref}`} onClick={() => viewEvidence(run.id, item)}>{item.ref}</button>
                                <span>{item.source} · {item.coverage}</span></li>)}</ul>
                            </details>}
                            {!readOnly && <div className="ai-agent-actions">
                              {pending(run) && <Button size="small" theme="borderless" type="danger" onClick={() =>
                                void aiAgent.cancel(id, run.id).then(() => refresh(id)).catch(() => {})}>取消任务</Button>}
                              {run.answer && <><Button size="small" icon={<IconDownload />} onClick={() => void aiAgent.report(id, run.id).catch(() => {})}>下载 DOCX</Button>
                                <Button size="small" icon={<IconEditStroked />} disabled={!models.some(item => item.id === run.model_id)} onClick={() => {
                                  setRevision(run); setModel(run.model_id); setTemplate(run.template_id ?? undefined);
                                  composer.current?.focusEditor('end');
                                }}>基于此版修订</Button></>}
                              {run.status === 'failed' && <Button size="small" icon={<IconRefresh />} onClick={() => fillPrompt(run.prompt)}>用此指令重试</Button>}
                            </div>}
                          </div>;
                        },
                        renderDialogueAction: () => null,
                      }} />}
                  </div>

                  {!readOnly && <div className="ai-agent-composer" role="group" aria-label="核查指令">
                    {showOptions && <div className="ai-agent-inline-config" id="agent-turn-options">
                      <label>报告模板<Select aria-label="报告模板" value={template} onChange={value => setTemplate(value as number | undefined)}
                        showClear optionList={choose(templates)} placeholder="默认报告版式" /></label>
                      <label>附加 Skill<Select aria-label="附加 Skill" value={selectedSkills} onChange={value => setSelectedSkills((value as number[]).slice(0, 3))}
                        multiple maxTagCount={2} optionList={choose(skills)} placeholder="默认使用内置 Skill" /></label>
                      <label>本轮分析的附件<Select aria-label="本轮分析的附件" multiple maxTagCount={2} showClear
                        disabled={selectedModel?.data_policy !== 'business'} value={attached.map(file => file.id)}
                        onChange={value => setSelectedFiles((value as number[]).slice(0, 6))}
                        placeholder="选择已上传的附件" optionList={choose(availableFiles)} /></label>
                    </div>}
                    <input ref={input} type="file" hidden accept=".pdf,.docx,.xlsx,.pptx,.csv,.txt,.md" onChange={event => {
                      const file = event.currentTarget.files?.[0];
                      event.currentTarget.value = '';
                      if (file) void attach(file);
                    }} />
                    <AIChatInput key={id} ref={composer} round keepSkillAfterSend={false} showUploadButton={false}
                      showTemplateButton={false} canSend={canSend} onContentChange={() => setPrompt(readPrompt())}
                      onMessageSend={() => void send(readPrompt())}
                      placeholder={revision ? '说明要如何修改这版报告' : '说明核查年度、客户经理或合同及关注事项，可选附件和 Skill…'}
                      renderTopSlot={() => revision || attached.length > 0 ? <div className="ai-agent-compose-chips">
                        {revision && <div className="ai-agent-revision"><IconEditStroked /> 正在修订报告 #{revision.id}
                          <Button size="small" theme="borderless" icon={<IconClose />} aria-label="退出修订" onClick={() => setRevision(undefined)} />
                        </div>}
                        {attached.map(file => <div key={file.id} className="ai-agent-chip"><IconFile /><span title={file.name}>{file.name}</span>
                          <Button size="small" theme="borderless" icon={<IconClose />} aria-label={`移出本轮 ${file.name}`}
                            onClick={() => setSelectedFiles(current => current.filter(item => item !== file.id))} />
                        </div>)}
                      </div> : null}
                      renderConfigureArea={className => <div className={`${className ?? ''} ai-agent-compose-config`}>
                        <Select aria-label="模型" size="small" value={model} onChange={value => {
                          setModel(Number(value)); setSelectedFiles([]); setRevision(undefined);
                        }} optionList={choose(models)} placeholder="选择模型" />
                        <Button size="small" theme="borderless" type={showOptions ? 'primary' : 'tertiary'} icon={<IconSetting />}
                          aria-expanded={showOptions} aria-controls="agent-turn-options" onClick={() => setShowOptions(!showOptions)}>
                          本轮设置{template || selectedSkills.length ? ' · 已配置' : ''}
                        </Button>
                      </div>}
                      renderActionArea={({ className }) => <div className={className}>
                        <Button icon={<IconPaperclip />} theme="borderless" type="tertiary" aria-label="上传附件" title="上传附件"
                          loading={uploading} onClick={() => input.current?.click()} />
                        <Button className="ai-agent-send" icon={<IconArrowUp />} theme="solid" type="primary" aria-label="开始核查"
                          title="开始核查" disabled={!canSend} loading={sending} onClick={() => void send(readPrompt())} />
                      </div>}
                    />
                    <div className="ai-agent-composer-note">
                      <span>{selectedModel?.data_policy === 'none' ? '当前模型仅支持对话。查数请选择获准接收业务数据的模型。'
                        : !model ? '选择已启用的模型后即可发送。' : '附件保留 72 小时。'}</span>
                      <span className={prompt.length > 8000 ? 'ai-agent-over-limit' : undefined}>
                        {prompt.length > 8000 ? `指令超过 8000 字（${prompt.length}）` : 'Enter 发送 · Shift + Enter 换行'}
                      </span>
                    </div>
                  </div>}
                </>}
              </section>
            </div>
          </TabPane>
          <TabPane tab="核查模板" itemKey="checks">
            <CheckTemplates run={runCheck} model={selectedModel} running={sending} />
          </TabPane>
          <TabPane tab="报告模板" itemKey="templates"><Templates templates={templates} reload={reloadTemplates} /></TabPane>
          {permission.canAiAgentSchedule && <TabPane tab="周度计划" itemKey="schedules">
            <Schedules models={models} templates={templates} />
          </TabPane>}
          <TabPane tab="数据校验" itemKey="data-check"><DataCheck visible={tab === 'data-check'} /></TabPane>
        </Tabs>
      </div>
      <Modal title={openEvidence ? `${openEvidence.ref} · ${openEvidence.source}` : '查询证据'}
        visible={Boolean(openEvidence)} onCancel={closeEvidence} footer={null} width="min(880px, calc(100vw - 32px))">
        {openEvidence && <div className="ai-agent-evidence-body">
          <EvidenceDetails evidence={openEvidence} />
          {evidenceView?.status === 'loading' && <Spin size="small" tip="正在读取证据" />}
          {evidenceView?.status === 'error' && <Text type="danger">暂时无法读取该证据。</Text>}
          {evidenceView?.status === 'ready' && !openEvidence.query && <Text type="tertiary">这条历史证据仅保存了来源和覆盖说明。</Text>}
          {openEvidence.route?.startsWith('/') && !openEvidence.route.startsWith('//') &&
            <Link to={openEvidence.route} onClick={closeEvidence}>查看业务页面的当前数据</Link>}
        </div>}
      </Modal>
    </SemiDataPage>
  );
}

function CheckTemplates({ run, model, running }: {
  run: (item: CheckTemplate) => Promise<void>; model?: AgentModel; running: boolean;
}) {
  const { modal } = App.useApp();
  const { canAiAgentManage } = usePermission();
  const [items, setItems] = useState<CheckTemplate[]>([]);
  const [loading, setLoading] = useState(true);
  const [editing, setEditing] = useState<CheckTemplate | null>();
  const [name, setName] = useState('');
  const [instructions, setInstructions] = useState('');
  const [saving, setSaving] = useState(false);
  useEffect(() => {
    let active = true;
    void aiAgent.checkTemplates().then(result => { if (active) setItems(result); })
      .catch(() => {}).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, []);

  function openEditor(item: CheckTemplate | null) {
    setName(item?.name ?? '');
    setInstructions(item?.instructions ?? '');
    setEditing(item);
  }

  async function save() {
    if (editing === undefined || saving) return;
    const values = { name: name.trim(), instructions: instructions.trim() };
    setSaving(true);
    try {
      if (editing) {
        await aiAgent.updateCheckTemplate(editing.id, values.name, values.instructions);
        setItems(current => current.map(item => item.id === editing.id ? { ...item, ...values } : item));
      } else {
        const id = await aiAgent.createCheckTemplate(values.name, values.instructions);
        setItems(current => [...current, { ...values, id, built_in: false }]);
      }
      setEditing(undefined);
      Toast.success('核查模板已保存');
    } catch { /* 请求层提示错误 */ }
    finally { setSaving(false); }
  }

  function remove(item: CheckTemplate) {
    modal.confirm({
      title: '删除核查模板',
      content: item.built_in
        ? `删除共享预置模板「${item.name}」后，所有用户的核查模板列表都会移除这一项。`
        : `确定删除「${item.name}」？`,
      okText: '删除',
      cancelText: '取消',
      okButtonProps: { danger: true },
      async onOk() {
        await aiAgent.deleteCheckTemplate(item.id);
        setItems(current => current.filter(template => template.id !== item.id));
        Toast.success('核查模板已删除');
      },
    });
  }

  return <div className="ai-agent-section ai-agent-check-templates">
    <div className="ai-agent-top">
      <div><Title heading={5}>业务核查模板</Title>
        <Text type="tertiary">预置模板按截至当天的业务台账执行。预警结果可点击 E1 查看口径和来源记录。</Text></div>
      <Button icon={<IconPlus />} theme="solid" type="primary" disabled={loading}
        onClick={() => openEditor(null)}>新增自定义模板</Button>
    </div>
    {items.map(item => <div className="ai-agent-row" key={item.id}>
      <div><strong>{item.name}</strong> <Tag size="small">{item.built_in ? '预置规则' : '我的模板'}</Tag>
        <div><Text type="tertiary">{item.instructions}</Text></div></div>
      <div className="ai-agent-actions">
        <Button size="small" disabled={!model || running || (!item.built_in && model.data_policy === 'none')}
          onClick={() => void run(item)}>运行核查</Button>
        {(!item.built_in || canAiAgentManage) && <>
          <Button size="small" theme="borderless" icon={<IconEditStroked />} onClick={() => openEditor(item)}>修改</Button>
          <Button size="small" theme="borderless" type="danger" icon={<IconDeleteStroked />} onClick={() => remove(item)}>删除</Button>
        </>}
      </div>
    </div>)}
    <Modal title={editing ? '修改核查模板' : '新增自定义核查模板'} visible={editing !== undefined}
      onCancel={() => { if (!saving) setEditing(undefined); }}
      onOk={() => void save()} confirmLoading={saving} okButtonProps={{ disabled: !name.trim() || !instructions.trim() }}>
      <div className="ai-agent-section">
        <label>模板名称<Input value={name} onChange={setName} maxLength={160} disabled={saving}
          placeholder="例如 核对合同实开和回款日期" /></label>
        <label>{editing?.built_in ? '模板说明' : '核查口径'}<TextArea value={instructions} onChange={setInstructions} rows={6} maxLength={8000}
          disabled={saving}
          placeholder={editing?.built_in ? '填写模板在列表中的说明'
            : '写明来源、关联键、统计期间、预警条件和例外。系统按文字规则使用授权的只读工具核查。'} /></label>
        {!!editing?.built_in && <Text type="tertiary">预置模板的核查条件由系统规则决定，此处修改的是列表说明。</Text>}
      </div>
    </Modal>
  </div>;
}

function Templates({ templates, reload }: { templates: AgentTemplate[]; reload: () => Promise<void> }) {
  const [uploading, setUploading] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  async function upload(file: File) {
    setUploading(true);
    try {
      await aiAgent.uploadTemplate(file);
      await reload();
      Toast.success('长期报告模板已保存');
    } catch { /* 请求层提示错误 */ }
    finally { setUploading(false); }
  }
  return (
    <div className="ai-agent-section">
      <div className="ai-agent-top"><div><Title heading={5}>报告模板</Title>
        <Text type="tertiary">上传 DOCX 模板，统一核查报告版式。每次上传都保存为独立版本。</Text></div>
        <Button icon={<IconPlus />} theme="solid" type="primary" loading={uploading} onClick={() => input.current?.click()}>上传报告模板</Button>
      </div>
      <div className="ai-agent-template-help"><IconArticle /><span>正文使用 <code>{'{{body}}'}</code>，可选 <code>{'{{title}}'}</code>、<code>{'{{date}}'}</code> 和 <code>{'{{evidence}}'}</code>。建议将每个占位符单独成段。</span></div>
      <input ref={input} type="file" hidden accept=".docx" onChange={event => {
        const file = event.currentTarget.files?.[0];
        event.currentTarget.value = '';
        if (file) void upload(file);
      }} />
      {templates.map(item => <div className="ai-agent-row" key={item.id}><span><IconFile /> {item.name}</span><Tag>版本 #{item.id}</Tag></div>)}
      {!templates.length && <Text type="tertiary">还没有上传模板，核查时可使用默认报告版式。</Text>}
    </div>
  );
}

function Schedules({ models, templates }: {
  models: AgentModel[]; templates: AgentTemplate[];
}) {
  const [items, setItems] = useState<Schedule[]>([]);
  const [form, setForm] = useState<Schedule>(freshSchedule);
  const [saving, setSaving] = useState(false);
  const reload = () => aiAgent.schedules().then(setItems);
  useEffect(() => { void reload().catch(() => {}); }, []);
  const patch = (change: Partial<Schedule>) => setForm(current => ({ ...current, ...change }));
  async function save() {
    setSaving(true);
    try {
      await aiAgent.saveSchedule(form);
      setForm(freshSchedule);
      await reload();
      Toast.success('周度核查计划已保存');
    } catch { /* 请求层提示错误 */ }
    finally { setSaving(false); }
  }
  return (
    <div className="ai-agent-section">
      <div><Title heading={5}>{form.id ? '编辑周度计划' : '创建周度计划'}</Title>
        <Text type="tertiary">按中国时间运行，默认核查上个完整自然周。报告保存在发起人的独立会话。</Text></div>
      <div className="ai-agent-form">
        <label>计划名称<Input value={form.name} maxLength={160} onChange={value => patch({ name: value })} /></label>
        <label>模型<Select value={form.model_id} optionList={choose(models.filter(item => item.data_policy !== 'none'))}
          onChange={value => patch({ model_id: Number(value) })} /></label>
        <label>报告模板<Select value={form.template_id} optionList={choose(templates)}
          onChange={value => patch({ template_id: Number(value) })} /></label>
        <label>每周日期<Select value={form.day_of_week} optionList={week.map((label, index) => ({ label, value: index + 1 }))}
          onChange={value => patch({ day_of_week: Number(value) })} /></label>
        <label>运行时间<input type="time" value={form.run_at} onChange={event => patch({ run_at: event.currentTarget.value })} /></label>
        <label>启用计划 <Switch checked={Boolean(form.enabled)} onChange={value => patch({ enabled: value })} /></label>
      </div>
      <TextArea aria-label="周度核查指令" rows={4} value={form.prompt} onChange={value => patch({ prompt: value })}
        placeholder="例如核对上周新签、开票、回款金额并按负责人列出异常" maxLength={8000} />
      <SemiToolbar actions={<>
        <Button theme="solid" type="primary" loading={saving} disabled={!form.name.trim() || !form.prompt.trim() || !form.model_id || !form.template_id}
          onClick={() => void save()}>{form.id ? '保存修改' : '创建周度计划'}</Button>
        {form.id && <Button onClick={() => setForm(freshSchedule)}>新建计划</Button>}
      </>} />
      {items.map(item => <div className="ai-agent-row" key={item.id}>
        <span>{item.name} · {week[item.day_of_week - 1]} {item.run_at}</span>
        <div className="ai-agent-actions">
          <Tag color={item.enabled ? 'green' : 'grey'}>{item.enabled ? '已启用' : '已停用'}</Tag>
          <Button size="small" onClick={() => setForm(item)}>编辑</Button>
          <Button size="small" onClick={() => item.id && void aiAgent.enableSchedule(item.id, !item.enabled).then(reload).catch(() => {})}>
            {item.enabled ? '停用' : '启用'}
          </Button>
        </div>
      </div>)}
    </div>
  );
}

