import { useEffect, useRef, useState } from 'react';
import { App } from 'antd';
import { Checkbox, Dropdown, Spin, TextArea, Tooltip } from '@douyinfe/semi-ui';
import { IconPlus, IconSave, IconRefresh, IconSearch, IconHelpCircle, IconExport } from '@douyinfe/semi-icons';
import { Button, DatePicker, Select, Tag } from '../../components/SemiAntCompat';
import { SemiDataPage, SemiFilterGrid, SemiFilterItem, SemiStickyFilter, SemiTableCard } from '../../components/SemiDataPage';
import TableGuide from '../../components/TableGuide';
import { getShortGoalOptions, getShortGoalWeek, getShortGoalHistory, saveShortGoalWeek, exportShortGoalWeek, type ShortGoal, type ShortGoalBoard, type ShortGoalOptions, type ShortGoalHistoryWeek } from '../../api/shortGoal';
import { submitWeek } from '../../api/weeklyReport';
import { showValidationFailure } from '../../utils/dataValidationNotice';
import dayjs from 'dayjs';
import './style.css';

type DraftGoal = ShortGoal & { key: string };
type Side = 'current' | 'next';
const yearOf = (start: string) => dayjs(start).add(3, 'day').year();
const range = (start: string, end: string) => `${start} — ${end}`;

export function goalType(goal: ShortGoal) {
  if (!goal.startDate || !goal.endDate) return null;
  const days = dayjs(goal.endDate).diff(dayjs(goal.startDate), 'day');
  return days >= 0 && days <= 7 ? '周目标' : days > 7 && days <= 28 ? '短目标' : null;
}

export function carryError(goal: ShortGoal, weekStart: string) {
  const type = goalType(goal);
  if (!type) return '请先填写有效的开始和结束日期，目标跨度须在28天以内';
  if (goal.continued && type !== '短目标') return '周目标请选择“未完成延期到下周”';
  if (goal.delayed && type === '短目标' && goal.endDate! >= dayjs(weekStart).add(11, 'day').format('YYYY-MM-DD'))
    return '无需延期，请选择 短目标下周继续完成';
  return null;
}

export function changeGoalDraft(draft: Record<Side, DraftGoal[]>, side: Side, index: number, patch: Partial<ShortGoal> | null, delayKey = '') {
  const previous = draft[side][index];
  const goal = patch && { ...previous, ...patch,
    ...(patch.delayed ? { continued: false } : {}), ...(patch.continued ? { delayed: false } : {}),
    ...(patch.completed ? { delayed: false, continued: false } : {}) };
  const changed = { ...draft, [side]: goal ? draft[side].map((g, i) => i === index ? goal : g) : draft[side].filter((_, i) => i !== index) };
  if (side === 'current') {
    if ((goal?.delayed || goal?.continued) && !goal.completed) {
      goal.delayKey ||= delayKey;
      const dates = { startDate: goal.delayed && goal.startDate ? dayjs(goal.startDate).add(7, 'day').format('YYYY-MM-DD') : goal.startDate,
        endDate: goal.delayed && goal.endDate ? dayjs(goal.endDate).add(7, 'day').format('YYYY-MM-DD') : goal.endDate };
      if (!draft.next.some(g => g.delayKey === goal.delayKey))
        changed.next = [...draft.next, { ...goal, ...dates, key: `delay-${goal.delayKey}`, completed: false, delayed: false, continued: false, submittable: false }];
      else if (!!goal.delayed !== !!previous.delayed || !!goal.continued !== !!previous.continued
        || goal.startDate !== previous.startDate || goal.endDate !== previous.endDate)
        changed.next = draft.next.map(g => g.delayKey === goal.delayKey ? { ...g, ...dates } : g);
    } else if (previous.delayKey) {
      changed.next = goal ? draft.next.filter(g => g.delayKey !== previous.delayKey)
        : draft.next.map(g => g.delayKey === previous.delayKey ? { ...g, delayKey: undefined } : g);
      if (goal) goal.delayKey = undefined;
    }
  } else if (!goal && previous.delayKey) {
    changed.current = draft.current.map(g => g.delayKey === previous.delayKey ? { ...g, delayed: false, continued: false, delayKey: undefined } : g);
  }
  return changed;
}

export default function ShortGoalPage() {
  const { modal, message } = App.useApp();
  const [options, setOptions] = useState<ShortGoalOptions>();
  const [year, setYear] = useState<number>();
  const [selectedWeek, setSelectedWeek] = useState('');
  const [owner, setOwner] = useState<number>();
  const [history, setHistory] = useState(false);
  const [board, setBoard] = useState<ShortGoalBoard>();
  const [historyWeeks, setHistoryWeeks] = useState<ShortGoalHistoryWeek[]>([]);
  const [draft, setDraft] = useState<Record<Side, DraftGoal[]>>({ current: [], next: [] });
  const [dirty, setDirty] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [historyYear, setHistoryYear] = useState<number>();
  const [historyWeek, setHistoryWeek] = useState<string>();
  const [autoSaveFailed, setAutoSaveFailed] = useState(false);
  const [exporting, setExporting] = useState(false);
  const draftRef = useRef(draft);
  draftRef.current = draft;
  const savePending = useRef(false);
  const autoSaveTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const sequence = useRef(0);
  const optionSequence = useRef(0);
  const newKey = useRef(0);

  const accept = (value: ShortGoalBoard) => {
    setBoard(value);
    setDraft({ current: value.current.map((g, i) => ({ ...g, key: `current-${i}` })),
      next: value.next.map((g, i) => ({ ...g, key: `next-${i}` })) });
    setDirty(false);
    setAutoSaveFailed(false);
  };
  const load = async (week: string, userId: number, historical = history) => {
    const id = ++sequence.current;
    setLoading(true);
    setBoard(undefined);
    setHistoryWeeks([]);
    try {
      if (historical) {
        const result = await getShortGoalHistory(userId);
        if (id === sequence.current) setHistoryWeeks(result.data);
      } else {
        const result = await getShortGoalWeek(week, userId);
        if (id === sequence.current) accept(result.data);
      }
    } catch { /* 请求拦截器显示错误。 */ }
    finally { if (id === sequence.current) setLoading(false); }
  };
  useEffect(() => {
    let active = true;
    getShortGoalOptions().then(({ data }) => {
      if (!active) return;
      setOptions(data); setYear(yearOf(data.currentWeekStart));
      setSelectedWeek(data.currentWeekStart); setOwner(data.currentUserId);
      void load(data.currentWeekStart, data.currentUserId);
    }).catch(() => { if (active) setLoading(false); });
    return () => { active = false; sequence.current++; optionSequence.current++; };
  }, []);
  useEffect(() => {
    if (!dirty) return;
    const preventClose = (event: BeforeUnloadEvent) => { event.preventDefault(); event.returnValue = ''; };
    window.addEventListener('beforeunload', preventClose);
    return () => window.removeEventListener('beforeunload', preventClose);
  }, [dirty]);

  const confirmDiscard = async (action: () => void, saveFirst = true) => {
    if (!dirty) { action(); return; }
    if (savePending.current) return;
    clearTimeout(autoSaveTimer.current);
    if (saveFirst && await save(true)) { action(); return; }
    modal.confirm({ title: '有尚未保存的目标', content: '继续会丢弃本次修改，是否继续？',
      okText: '丢弃修改并继续', cancelText: '继续编辑', onOk: () => { if (board) accept(board); action(); },
      onCancel: () => { autoSaveTimer.current = setTimeout(() => void save(true), 30000); } });
  };
  const changeYear = async (value: number) => {
    const id = ++optionSequence.current;
    setLoading(true);
    try {
      const { data } = await getShortGoalOptions(value);
      if (id !== optionSequence.current) return;
      setOptions(data); setYear(value);
      const available = data.weeks.filter(w => w.start <= data.currentWeekStart);
      const target = available.find(w => w.start === data.currentWeekStart) ?? available[available.length - 1];
      setSelectedWeek(target?.start ?? '');
      if (target && owner != null) await load(target.start, owner);
      else { setBoard(undefined); setLoading(false); }
    } catch { if (id === optionSequence.current) setLoading(false); }
  };
  const goCurrent = () => confirmDiscard(() => {
    setLoading(true);
    getShortGoalOptions().then(({ data }) => {
      setOptions(data); setYear(yearOf(data.currentWeekStart)); setHistory(false);
      setSelectedWeek(data.currentWeekStart);
      void load(data.currentWeekStart, owner ?? data.currentUserId, false);
    }).catch(() => setLoading(false));
  });
  const switchTab = (historical: boolean) => {
    if (!historical) { goCurrent(); return; }
    confirmDiscard(() => {
      if (!options) return;
      setHistory(true);
      if (owner != null) void load(selectedWeek, owner, true);
    });
  };
  const update = (side: Side, index: number, patch: Partial<ShortGoal>) => {
    const goal = { ...draft[side][index], ...patch,
      ...(patch.delayed ? { continued: false } : {}), ...(patch.continued ? { delayed: false } : {}) };
    if (side === 'current' && !goal.completed && (goal.delayed || goal.continued)) {
      const error = carryError(goal, board!.week.start);
      if (error) { message.warning(error); return; }
    }
    const delayKey = side === 'current' ? crypto.getRandomValues(new Uint32Array(4)).join('-') : '';
    setDraft(prev => changeGoalDraft(prev, side, index, patch, delayKey));
    setDirty(true);
    setAutoSaveFailed(false);
  };
  const add = (side: Side) => {
    setDraft(prev => ({ ...prev, [side]: [...prev[side], { key: `new-${++newKey.current}`, content: '',
      startDate: null, endDate: null, completed: false, delayed: false, submittable: false }] }));
    setDirty(true);
    setAutoSaveFailed(false);
  };
  const remove = (side: Side, index: number) => {
    setDraft(prev => changeGoalDraft(prev, side, index, null)); setDirty(true); setAutoSaveFailed(false);
  };
  const save = async (automatic = false) => {
    if (!board?.editable || savePending.current) return false;
    for (const side of ['current', 'next'] as const) {
      const invalid = draft[side].findIndex(g => !g.content.trim() || (g.startDate && g.endDate && g.endDate < g.startDate));
      if (invalid >= 0) {
        if (!automatic) message.warning(`${side === 'current' ? '本周' : '下周'}目标第${invalid + 1}项：请填写内容，且结束日期不能早于开始日期`);
        return false;
      }
    }
    savePending.current = true;
    setAutoSaveFailed(false);
    setSaving(true);
    try {
      const clean = (side: Side) => draft[side].map(({ key, ...goal }) => goal);
      const { data } = await saveShortGoalWeek({ weekStart: board.week.start, revision: board.revision,
        current: clean('current'), next: clean('next') });
      setBoard(data);
      if (draftRef.current === draft) setDirty(false);
      if (!automatic) message.success('目标已保存');
      return draftRef.current === draft;
    } catch {
      setAutoSaveFailed(true);
      return false; // 保留全部草稿，拦截器显示失败原因；下次编辑或手动保存可重试。
    }
    finally { savePending.current = false; setSaving(false); }
  };

  useEffect(() => {
    if (!dirty || !board?.editable || history || loading || saving || submitting || autoSaveFailed) return;
    autoSaveTimer.current = setTimeout(() => void save(true), 30000);
    return () => clearTimeout(autoSaveTimer.current);
  }, [draft, dirty, board, history, loading, saving, submitting, autoSaveFailed]);

  const handleExport = async () => {
    if (!board || dirty || savePending.current || exporting) return;
    setExporting(true);
    try {
      const blob = await exportShortGoalWeek(board.week.start, board.ownerId);
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `短目标_${options?.owners.find(u => u.userId === board.ownerId)?.nickName ?? board.ownerId}_${board.week.start}.xlsx`;
      link.click();
      URL.revokeObjectURL(url);
    } catch { /* 请求拦截器显示导出失败原因。 */ }
    finally { setExporting(false); }
  };

  const submit = async () => {
    if (!board?.editable || dirty) { showValidationFailure('/crm/weekly/submit', '请先保存目标后再提交'); return; }
    if (!board.current.length && !board.next.length) { showValidationFailure('/crm/weekly/submit', '本周目标或下周目标至少填写并保存一条后才可提交'); return; }
    setSubmitting(true);
    try {
      const { data } = await submitWeek('short_goal', undefined, { weekStart: board.week.start, revision: board.revision });
      if (data.submitted) setBoard(prev => prev ? { ...prev, submitted: true } : prev);
    } catch { /* 请求拦截器显示跨周、版本冲突或校验失败原因。 */ }
    finally { setSubmitting(false); }
  };

  const busy = loading || saving || submitting;
  const editable = !!board?.editable && !loading && !submitting;
  const weekOptions = options?.weeks.filter(w => w.start <= options.currentWeekStart) ?? [];
  const historyWeekOptions = historyWeeks.filter(({ week }) => historyYear == null || yearOf(week.start) === historyYear);
  const filteredHistoryWeeks = historyWeekOptions.filter(({ week }) => !historyWeek || week.start === historyWeek);
  const guide = board && <div className="crm-goal-guide">
    <p>每周一自动结转，下周目标全部转入本周；已完成目标无需延期。</p>
    <p>日期左侧“快捷选周”固定从当前目标周期的本周五开始：一周到下周五，两周到下两周五，依次至四周；选好后仍可手动调整日期。</p>
    <p>起止日期跨度不超过7天为周目标，超过7天且不超过28天为短目标，卡片自动显示类型。</p>
    <p>未完成时可选择“未完成延期到下周”或“短目标下周继续完成”。延期后，下周目标的开始、结束日期都后移7天；继续完成则保留原起止日期。</p>
    <p>短目标原结束日期仍涵盖下周五时无需延期，请选择继续完成。下周区立即生成一条关联目标，自动保存后生效，取消选择或标记已完成会撤销该关联项。</p>
    <p>仅本人可以编辑当前周；历史快照和他人目标仅供查看。</p>
    <p>当前查看：{options?.owners.find(u => u.userId === board.ownerId)?.nickName ?? '所选人员'}；{board.week.label}。</p>
    <p>新增或修改后，填写有效内容并停止输入30秒会在后台自动保存，保存期间可继续输入；空白项、日期错误或保存失败时保留草稿，也可点击保存立即重试。保存后可导出或提交本周数据。</p>
  </div>;
  return <SemiDataPage>
    <div className="crm-short-goal">
      <SemiStickyFilter>
        <div className="crm-goal-heading">
          <div className="crm-goal-tabs" role="tablist" aria-label="目标视图">
            <button role="tab" aria-selected={!history} disabled={busy} className={!history ? 'active' : ''} onClick={() => switchTab(false)}>短目标</button>
            <button role="tab" aria-selected={history} disabled={busy} className={history ? 'active' : ''} onClick={() => switchTab(true)}>历史目标</button>
          </div>
        </div>
        <SemiFilterGrid>
          {!history && <><SemiFilterItem label="年份"><Select value={year} disabled={busy} showSearch
            options={Array.from({ length: Math.max(1, (options ? yearOf(options.currentWeekStart) : new Date().getFullYear()) - 1899) }, (_, i) => ({ value: 1900 + i, label: `${1900 + i}年` })).reverse()}
            onChange={(value: number) => confirmDiscard(() => void changeYear(value))} /></SemiFilterItem>
          <SemiFilterItem label="目标周期"><Select value={selectedWeek || undefined} disabled={busy} showSearch placeholder="请选择周次"
            options={weekOptions.map(w => ({ value: w.start, label: w.label.replace(/^\d+年/, '') }))}
            onChange={(value: string) => confirmDiscard(() => { setSelectedWeek(value); if (owner != null) void load(value, owner); })} /></SemiFilterItem></>}
          {history && <><SemiFilterItem label="年份"><Select value={historyYear} disabled={busy} showSearch allowClear placeholder="全部年份"
            options={[...new Set(historyWeeks.map(({ week }) => yearOf(week.start)))].sort((a, b) => b - a).map(value => ({ value, label: `${value}年` }))}
            onChange={(value?: number) => { setHistoryYear(value); setHistoryWeek(undefined); }} /></SemiFilterItem>
          <SemiFilterItem label="目标周期"><Select value={historyWeek} disabled={busy} showSearch allowClear placeholder="全部历史周期"
            options={historyWeekOptions.map(({ week }) => ({ value: week.start, label: week.label }))}
            onChange={(value?: string) => setHistoryWeek(value)} /></SemiFilterItem></>}
          <SemiFilterItem label="人员（本人/下属）"><Select value={owner} disabled={busy} showSearch placeholder="选择本人或权限内下属"
            options={options?.owners.map(u => ({ value: u.userId, label: u.userId === options.currentUserId ? `${u.nickName}（本人）` : u.nickName })) ?? []}
            onChange={(value: number) => confirmDiscard(() => { setOwner(value); if (history || selectedWeek) void load(selectedWeek, value); })} /></SemiFilterItem>
        </SemiFilterGrid>
        <div className="crm-goal-query-row">
          <span className="crm-goal-muted">{history ? historyWeek ? range(historyWeek, dayjs(historyWeek).add(6, 'day').format('YYYY-MM-DD')) : `${historyYear == null ? '全部' : `${historyYear}年`}历史目标，按归档周由近及远排列` : selectedWeek ? range(selectedWeek, dayjs(selectedWeek).add(6, 'day').format('YYYY-MM-DD')) : '该年份暂无可选周次'}</span>
          <Button type="primary" icon={<IconSearch />} disabled={busy || !history && !selectedWeek || owner == null} onClick={() => confirmDiscard(() => { if (owner != null) void load(selectedWeek, owner); })}>查询</Button>
          {!history && <Button icon={<IconExport />} loading={exporting} disabled={busy || dirty || !board} onClick={() => void handleExport()}>导出</Button>}
          <Button disabled={busy} onClick={goCurrent}>本周</Button>
          {!history && <div className="crm-goal-actions">
            <Button icon={<IconRefresh />} disabled={!board || busy || !dirty} onClick={() => confirmDiscard(() => { if (board) accept(board); }, false)}>重置</Button>
            <Button type="primary" icon={<IconSave />} loading={saving} disabled={busy || !editable || !dirty} onClick={() => void save()}>保存</Button>
            {board?.editable && <Button type="warning" theme="solid" className={`crm-goal-submit ${board.submitted && !dirty ? 'is-submitted' : ''}`}
              loading={submitting} disabled={busy || dirty || board.submitted || !board.current.length && !board.next.length}
              onClick={submit}>提交本周数据</Button>}
            <span className="crm-goal-muted" role="status">{saving ? '正在保存…' : autoSaveFailed ? '保存失败，草稿已保留，请点击保存重试' : dirty ? '有未保存修改，填写完整后自动保存' : board ? '已保存' : ''}</span>
          </div>}
          <TableGuide guideKey="shortGoal" />
          {!history && <div className="crm-goal-legend"><Tag color="grey">本周</Tag><Tag color="orange">下周</Tag><Tag color="green">已完成</Tag>
            <Tooltip content={guide ?? '选择周次与人员后查询目标；仅本人可编辑当前周。'} position="bottomRight">
              <button type="button" className="crm-goal-help" aria-label="短目标操作指南"><IconHelpCircle /></button>
            </Tooltip>
          </div>}
        </div>
      </SemiStickyFilter>
      <SemiTableCard>
        <div className="crm-goal-content" aria-busy={loading || submitting}>
          {loading && <div className="crm-goal-loading"><Spin size="large" /></div>}
          {history ? <section className="crm-goal-history" aria-label="历史目标">
            {filteredHistoryWeeks.map(({ week, goals }) => <section className="crm-goal-panel" key={week.start} aria-label={week.label}>
              <div className="crm-goal-panel-heading"><h2>{week.label}（{range(week.start, week.end)}）<span className="crm-goal-count">{goals.length}</span></h2></div>
              {goals.map((goal, index) => <article key={index} className={`crm-goal-item ${goal.completed ? 'is-complete' : 'is-current'}`}>
                <div className="crm-goal-item-heading"><strong>目标 {String(index + 1).padStart(2, '0')}</strong>
                  <Tag color={goal.completed ? 'green' : 'grey'}>{goal.completed ? '已完成' : '未完成'}</Tag>
                  {goalType(goal) && <Tag color="blue">{goalType(goal)}</Tag>}
                  {goal.delayed && !goal.completed && <Tag color="orange">已延期</Tag>}
                  {goal.continued && !goal.completed && <Tag color="blue">短目标下周继续完成</Tag>}
                  {goal.submittable && <Tag color="blue">可提交</Tag>}
                </div>
                <div className="crm-goal-full-text">{goal.content}</div>
                <div className="crm-goal-fields">
                  {(['startDate', 'endDate'] as const).map(field => <div className="crm-goal-field" key={field}>
                    <span>{field === 'startDate' ? '开始日期' : '结束日期'}</span><div className="crm-goal-read-value">{goal[field] || '—'}</div>
                  </div>)}
                </div>
              </article>)}
            </section>)}
            {!loading && !filteredHistoryWeeks.length && <div className="crm-goal-empty">暂无历史目标。</div>}
          </section> : board ? <>
            <div className="crm-goal-columns">
              {(['current', 'next'] as const).map(side => {
                const next = side === 'next', period = next ? board.nextWeek : board.week;
                const title = next ? '下周目标' : '短目标';
                return <section className="crm-goal-panel" key={side} aria-label={title}>
                  <div className="crm-goal-panel-heading"><h2>{title}（{next ? '下周' : '本周'}:{range(period.start, period.end)}） <span className="crm-goal-count">{draft[side].length}</span></h2>
                    {editable && <Button icon={<IconPlus />} onClick={() => add(side)}>新增</Button>}</div>
                  {draft[side].map((goal, index) => <article key={goal.key} className={`crm-goal-item ${goal.completed ? 'is-complete' : next ? 'is-next' : 'is-current'}`}>
                    <div className="crm-goal-item-heading"><strong>目标 {String(index + 1).padStart(2, '0')}</strong>
                      <Tag color={goal.completed ? 'green' : next ? 'orange' : 'grey'}>{goal.completed ? '已完成' : next ? '下周目标' : '未完成'}</Tag>
                      {goalType(goal) && <Tag color="blue">{goalType(goal)}</Tag>}
                      {goal.delayed && !goal.completed && <Tag color="orange">未完成延期到下周</Tag>}
                      {goal.continued && !goal.completed && <Tag color="blue">短目标下周继续完成</Tag>}
                      {editable && <Button type="link" danger onClick={() => {
                        if (!goal.content.trim()) remove(side, index);
                        else modal.confirm({ title: '删除这项目标？', content: '确认后将自动保存删除结果。', onOk: () => remove(side, index) });
                      }}>删除</Button>}</div>
                    {board.editable ? <TextArea aria-label={`${title}第${index + 1}项目标内容`} value={goal.content} autosize disabled={!editable}
                      placeholder="请输入目标内容，支持多行完整展示" onChange={value => update(side, index, { content: value })} />
                      : <div className="crm-goal-full-text">{goal.content}</div>}
                    <div className={`crm-goal-fields ${next ? 'has-three' : ''}`}>
                      <div className="crm-goal-dates">
                        {board.editable && <Dropdown trigger="click" position="topLeft"
                          menu={['一周', '两周', '三周', '四周'].map((name, offset) => ({
                            node: 'item', name, disabled: !editable, onClick: () => {
                              const start = dayjs(board.week.start).add(4, 'day');
                              update(side, index, { startDate: start.format('YYYY-MM-DD'), endDate: start.add(offset + 1, 'week').format('YYYY-MM-DD') });
                            },
                          }))}>
                          <span className="crm-goal-week-trigger" tabIndex={-1}>
                            <Button size="small" disabled={!editable} aria-label={`${title}第${index + 1}项快捷选周`}>快捷选周 ▾</Button>
                          </span>
                        </Dropdown>}
                        {(['startDate', 'endDate'] as const).map(field => <div className="crm-goal-field" key={field}>
                          <span>{field === 'startDate' ? '开始日期' : '结束日期'}</span>
                          {board.editable ? <DatePicker aria-label={`${title}第${index + 1}项${field === 'startDate' ? '开始日期' : '结束日期'}`} value={goal[field] ? dayjs(goal[field]) : undefined} format="YYYY-MM-DD" disabled={!editable}
                            onChange={(value: dayjs.Dayjs | null) => update(side, index, { [field]: value?.format('YYYY-MM-DD') ?? null })} />
                            : <div className="crm-goal-read-value">{goal[field] || '—'}</div>}
                        </div>)}
                      </div>
                      {next ? <div className="crm-goal-field"><span>是否可提交</span><div className="crm-goal-check"><Checkbox checked={goal.submittable} disabled={!editable}
                        onChange={e => update(side, index, { submittable: !!e.target.checked })}>{goal.submittable ? '是' : '否'}</Checkbox></div></div>
                        : <>
                          <div className="crm-goal-field"><span>是否已完成</span><div className="crm-goal-check"><Checkbox checked={goal.completed} disabled={!editable}
                            onChange={e => update(side, index, { completed: !!e.target.checked })}>{goal.completed ? '已完成' : '未完成'}</Checkbox></div></div>
                          <div className="crm-goal-field"><span>延期情况</span>{goal.completed ? <div className="crm-goal-read-value">无需延期</div> : <Select
                            aria-label={`${title}第${index + 1}项延期情况`} value={goal.delayed ? 'delayed' : goal.continued ? 'continued' : undefined}
                            allowClear placeholder="请选择" disabled={!editable}
                            options={[{ value: 'delayed', label: '未完成延期到下周' }, { value: 'continued', label: '短目标下周继续完成' }]}
                            onChange={(value?: string) => update(side, index, { delayed: value === 'delayed', continued: value === 'continued' })} />}</div>
                        </>}
                    </div>
                  </article>)}
                  {!draft[side].length && <div className="crm-goal-empty">暂无{title}</div>}
                  {editable && <Button block icon={<IconPlus />} onClick={() => add(side)}>添加{title}</Button>}
                </section>;
              })}
            </div>
          </> : !loading && <div className="crm-goal-empty">暂无目标数据，请选择周次后查询。</div>}
        </div>
      </SemiTableCard>
    </div>
  </SemiDataPage>;
}
