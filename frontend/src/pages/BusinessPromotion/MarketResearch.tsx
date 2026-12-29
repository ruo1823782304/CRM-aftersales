import { useCallback, useEffect, useRef, useState } from 'react';
import { Button, Input, Select } from '@douyinfe/semi-ui';
import { IconDelete, IconDownload, IconExport, IconImport, IconPlus, IconSearch } from '@douyinfe/semi-icons';
import { App, Modal, type ColumnsType } from '../../components/SemiAntCompat';
import { SemiDataPage, SemiFilterGrid, SemiFilterItem, SemiStickyFilter, SemiTableCard, SemiToolbar, normalizeSemiValue } from '../../components/SemiDataPage';
import FreezableTable from '../../components/FreezableTable';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import ColumnVisibilityControl, { useHiddenColumns } from '../../components/ColumnVisibilityControl';
import TableGuide from '../../components/TableGuide';
import ManagerFilter from '../../components/ManagerFilter';
import { usePermission } from '../../contexts/PermissionContext';
import useRecordSort from '../../hooks/useRecordSort';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { submitWeek } from '../../api/weeklyReport';
import { researchDeletionPreview, deleteResearch, researchConfirm, researchExport, researchImport, researchPreview, researchRows, researchTasks, saveResearch,
  type ResearchField, type ResearchPreview, type ResearchRecord, type ResearchTask } from '../../api/marketResearch';
import { clearValidationNotice, showValidationNotice } from '../../utils/dataValidationNotice';
import { formatBusinessDate } from '../../utils/businessDates';
import ResearchRulesEditor from './ResearchRulesEditor';
import { saveResearchRules, confirmResearchCompletion } from '../../api/marketResearch';

const primaryKeys = ['taskName', 'serviceManager', 'institutionName'];
const cell = (row: ResearchRecord, field: ResearchField) => primaryKeys.includes(field.id) ? String(row[field.id as keyof ResearchRecord] ?? '') : row.values[field.id] || '';
function download(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob), link = document.createElement('a');
  link.href = url; link.download = name; link.click(); URL.revokeObjectURL(url);
}

export default function MarketResearch({ management = false }: { management?: boolean }) {
  const permission = usePermission();
  const { message, modal } = App.useApp();
  const [tasks, setTasks] = useState<ResearchTask[]>([]);
  const [taskId, setTaskId] = useState<number>();
  const [loading, setLoading] = useState(false);
  const [version, setVersion] = useState(0);
  const sequence = useRef(0);
  const loadTasks = useCallback(() => {
    const current = ++sequence.current;
    return researchTasks(management).then(({ data }) => {
      if (current !== sequence.current) return;
      setTasks(data); setTaskId(old => data.some(task => task.id === old && task.status === '进行中') ? old : data.find(task => task.status === '进行中')?.id);
      setVersion(v => v + 1);
    });
  }, [management]);
  useEffect(() => { void loadTasks(); return () => { sequence.current++; clearValidationNotice(); }; }, [loadTasks]);
  const ongoing = tasks.filter(item => item.status === '进行中');
  const task = ongoing.find(item => item.id === taskId);
  return <ResearchWorkspace key={`${management}:${taskId ?? 'none'}`} management={management} task={task} tasks={ongoing}
    completedTasks={management ? tasks.filter(item => item.status === '已结束') : []}
    changeTask={id => { clearValidationNotice(); setLoading(false); setTaskId(id); }} refreshTasks={loadTasks} version={version} loadingTasks={loading}
    setLoadingTasks={setLoading} canManage={['admin', 'data_entry'].includes(permission.roleLevel)} />;
}

function ResearchWorkspace({ management, task, tasks, changeTask, refreshTasks, version, loadingTasks, setLoadingTasks, canManage, completedTasks = [], completedView = false }: {
  management: boolean; task?: ResearchTask; tasks: ResearchTask[]; changeTask: (id: number) => void;
  refreshTasks: () => Promise<void>; version: number; loadingTasks: boolean; setLoadingTasks: (value: boolean) => void; canManage: boolean;
  completedTasks?: ResearchTask[]; completedView?: boolean;
}) {
  const { message, modal } = App.useApp();
  const permission = usePermission();
  const { submitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('market_research');
  const [records, setRecords] = useState<ResearchRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState({ pageNum: 1, pageSize: 20 });
  const [filter, setFilter] = useState({ institutionName: '', manager: '' });
  const [query, setQuery] = useState<Record<string, unknown>>({});
  const [selected, setSelected] = useState<React.Key[]>([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState<ResearchRecord>();
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [preview, setPreview] = useState<ResearchPreview>();
  const [previewPage, setPreviewPage] = useState(1);
  const [showRules, setShowRules] = useState(false);
  const [rulesDraft, setRulesDraft] = useState<{ version: string; fields: ResearchField[] }>();
  const [completionIds, setCompletionIds] = useState<React.Key[]>([]);
  const [completionStatus, setCompletionStatus] = useState<'completed' | 'incomplete'>('completed');
  const [completionMissing, setCompletionMissing] = useState<string[]>([]);
  const completionSequence = useRef(0);
  const [showCompleted, setShowCompleted] = useState(false);
  const [completedTaskId, setCompletedTaskId] = useState<number>();
  const completedTask = completedTasks.find(item => item.id === completedTaskId) || completedTasks[0];
  const file = useRef<HTMLInputElement>(null);
  const append = useRef<number | undefined>(undefined);
  const alive = useRef(true);
  const sorting = useRecordSort(() => setPage(old => ({ ...old, pageNum: 1 })));
  const storage = `crm_market_research:${task?.id ?? 'empty'}`;
  const [widths, setWidths] = useState<Record<string, number>>(() => { try { return JSON.parse(localStorage.getItem(`${storage}:widths`) || '{}'); } catch { return {}; } });
  const active = task?.status === '进行中';
  const writable = (id?: number) => canManage ? permission.writableAll || id != null && permission.writableUserIds.includes(id)
    : id === permission.currentUserId || (permission.moduleWritableUserIds.market_research || []).includes(id ?? -1);
  const canAdd = active && managers.some(manager => writable(manager.userId));
  const fetchRows = useCallback(() => {
    if (!task) return;
    const current = sorting.beginRequest(); setLoading(true);
    researchRows({ taskId: task.id, ...sorting.query, ...query, ...page }).then(result => {
      if (current() && alive.current) { setRecords(result.rows); setTotal(result.total); }
    }).catch(() => {}).finally(() => { if (current() && alive.current) { setLoading(false); refreshSubmitStatus(); } });
  }, [task, sorting.query, sorting.beginRequest, query, page, refreshSubmitStatus]);
  useEffect(() => { alive.current = true; return () => { alive.current = false; }; }, []);
  useEffect(() => { fetchRows(); refreshSubmitStatus(); }, [fetchRows, refreshSubmitStatus, version]);
  useEffect(() => { getVisibleManagers('business_promotion').then((result: any) => { if (alive.current) setManagers(result.data || []); }).catch(() => {}); }, []);
  const refresh = () => { setSelected([]); fetchRows(); };
  const columns: ColumnsType<any> = (task?.fields || []).map(field => ({
    title: field.label, key: field.id, dataIndex: field.id, width: widths[field.id] || 180, ellipsis: true,
    render: (_: unknown, row: ResearchRecord) => field.type === 'date' ? formatBusinessDate(cell(row, field)) : cell(row, field),
    onHeaderCell: () => ({ onResize: (_: unknown, data: { size: { width: number } }) => setWidths(old => {
      const next = { ...old, [field.id]: data.size.width }; localStorage.setItem(`${storage}:widths`, JSON.stringify(next)); return next;
    }) }),
  }));
  columns.push({ title: '操作', key: 'action', width: 90, fixed: 'right', render: (_: unknown, row: ResearchRecord) =>
    active && row.completionStatus !== '已完成' && writable(row.responsibleUserId) ? <Button theme="borderless" size="small" onClick={() => setEditing({ ...row, values: { ...row.values } })}>修改</Button> : '只读' });
  columns.splice(columns.length - 1, 0, {
    title: '调研完成状态', key: 'completionStatus', dataIndex: 'completionStatus', width: 140, ellipsis: true,
    render: (_: unknown, row: ResearchRecord) => row.completionStatus || '未完成', sortable: false,
  });
  const freeze = useColumnFreeze<any>(`${storage}:freeze`, columns);
  const visibility = useHiddenColumns(`${storage}:visibility`, columns);
  const visibleColumns = columns.filter(column => !visibility.hiddenColumnKeys.includes(String(column.key)));
  const data = records.map(row => ({ ...row.values, ...row }));
  const selectionWritable = !!selected.length && selected.every(id => {
    const row = records.find(record => record.id === id);
    return row && writable(row.responsibleUserId);
  });
  const updateCompletion = async (force = false) => {
    const current = completionSequence.current;
    setSaving(true);
    try {
      const { data: result } = await confirmResearchCompletion(completionIds, completionStatus, force);
      if (!alive.current) return;
      if (current !== completionSequence.current) { if (result.updated) await refreshTasks(); return; }
      if (!result.updated) { setCompletionMissing(result.missing); return; }
      setCompletionIds([]); setCompletionMissing([]); setSelected([]); message.success('调研状态已更新');
      await refreshTasks(); refreshSubmitStatus();
    } finally { if (alive.current && current === completionSequence.current) setSaving(false); }
  };
  const remove = async () => {
    const ids = [...selected]; setSaving(true);
    try {
      const { data: scope } = await researchDeletionPreview(ids);
      if (!alive.current) return;
      modal.confirm({
        title: scope.wholeTask ? '是否删除整个任务？' : '确认删除',
        content: scope.wholeTask ? `已选中该任务全部${scope.count}条记录，是否删除整个任务及其名单、反馈？`
          : `是否删除选中的${scope.count}条调研记录及反馈？其他记录保留。`,
        okButtonProps: { danger: true },
        onOk: async () => { await deleteResearch(ids, scope.wholeTask); if (alive.current) { message.success('删除成功'); setSelected([]); await refreshTasks(); refreshSubmitStatus(); } },
      });
    } finally { if (alive.current) setSaving(false); }
  };
  const performUpload = async (selectedFile: File) => {
    setLoadingTasks(true);
    try {
      if (management) {
        const result = await researchPreview(selectedFile, append.current);
        if (!alive.current) return;
        setPreviewPage(1);
        setPreview(result.data);
        if (result.data.errors.length) showValidationNotice({ title: '任务解析未通过，尚未下发', rows: result.data.errors.map(error => ({ label: 'Excel校验', issues: [error] })) });
      } else if (task) {
        await researchImport(task.id, selectedFile);
        if (alive.current) { message.success('导入完成'); refresh(); }
      }
    } finally { if (alive.current) setLoadingTasks(false); if (file.current) file.current.value = ''; }
  };
  const change = (field: ResearchField, value: string) => setEditing(old => old ? primaryKeys.includes(field.id)
    ? { ...old, [field.id]: value, ...(field.id === 'serviceManager' ? { responsibleUserId: managers.find(manager => manager.nickName === value)?.userId } : {}) }
    : { ...old, values: { ...old.values, [field.id]: value } } : old);
  const save = async () => {
    if (!editing) return; setSaving(true);
    try { await saveResearch(editing); if (alive.current) { setEditing(undefined); message.success('保存成功'); refresh(); } }
    finally { if (alive.current) setSaving(false); }
  };
  const submit = () => submitWeek('market_research').then(({ data: result }) => {
    if (alive.current && result.submitted) markSubmitted();
  }).catch(() => { /* 统一拦截器显示周提交校验错误。 */ });
  return <SemiDataPage>
    <input type="file" accept=".xlsx,.xls" hidden ref={file} onChange={event => { const uploaded = event.target.files?.[0]; if (uploaded) void performUpload(uploaded); }} />
    <SemiStickyFilter>
      <SemiFilterGrid>
        <SemiFilterItem label="任务名称"><Select filter placeholder={completedView ? '暂无已完成任务' : '暂无进行中任务'} value={task?.id} optionList={tasks.map(item => ({ value: item.id, label: item.displayName || item.name }))} onChange={value => changeTask(Number(value))} /></SemiFilterItem>
        <SemiFilterItem label="机构名称"><Input showClear value={filter.institutionName} onChange={value => setFilter(old => ({ ...old, institutionName: value }))} /></SemiFilterItem>
        <SemiFilterItem label="客户经理"><ManagerFilter module="business_promotion" value={filter.manager} onChange={value => setFilter(old => ({ ...old, manager: value || '' }))} /></SemiFilterItem>
        {management && canManage && !completedView && <SemiFilterItem label="任务记录"><Button block onClick={() => setShowCompleted(true)}>已完成任务</Button></SemiFilterItem>}
      </SemiFilterGrid>
      {task && <div role="status">当前可见范围：已完成 {task.completedCount ?? '—'}／总数 {task.recordCount ?? '—'}</div>}
      <SemiToolbar showGuide={!management} actions={<>
        <Button theme="solid" icon={<IconSearch />} onClick={() => { setPage(old => ({ ...old, pageNum: 1 })); setSelected([]); setQuery({ institutionName: filter.institutionName, 'params[dataScope]': filter.manager ? `user:${filter.manager}` : undefined }); }}>查询</Button>
        {management && canManage ? <>
          {!completedView && <>
            <Button icon={<IconImport />} loading={loadingTasks} title="上传Excel建立新任务，解析预览后确认下发" onClick={() => { append.current = undefined; file.current?.click(); }}>上传Excel解析</Button>
            <Button disabled={!active} icon={<IconPlus />} title="向当前任务导入新增名单，沿用原表样，按主键跳过已有记录，只新增名单，不覆盖已有反馈" onClick={() => { append.current = task?.id; file.current?.click(); }}>追加名单</Button>
          </>}
        </> : !management && <>
          <Button icon={<IconPlus />} disabled={!canAdd} onClick={() => task && setEditing({ taskId: task.id, rulesVersion: task.rulesVersion, taskName: task.name, serviceManager: managers.find(manager => manager.userId === permission.currentUserId)?.nickName || '', responsibleUserId: permission.currentUserId ?? undefined, institutionName: '', values: {} })}>新增</Button>
          <Button icon={<IconImport />} disabled={!canAdd} onClick={() => file.current?.click()}>数据导入</Button>
          <Button theme="solid" type={submitted ? 'primary' : 'warning'} style={submitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined} onClick={() => void submit()}>提交本周数据</Button>
        </>}
        <Button icon={<IconExport />} disabled={!task} onClick={async () => download(await researchExport({ taskId: task?.id, ...sorting.query, ...query, ids: selected.length ? selected.join(',') : undefined }) as unknown as Blob, '市场调研推广.xlsx')}>导出</Button>
        <Button icon={<IconDownload />} disabled={!task} onClick={async () => download(await researchExport({ taskId: task?.id }, true) as unknown as Blob, '市场调研推广模板.xlsx')}>模板导出</Button>
        {management && canManage && !completedView ? <Button disabled={!active || !task?.canConfigureAnalysis} title="进行中任务可维护；共享任务需可管理全部名单"
          onClick={() => task && setRulesDraft({ version: task.rulesVersion, fields: structuredClone(task.fields) })}>维护表样</Button>
          : <Button disabled={!task} onClick={() => setShowRules(true)}>查看表样</Button>}
        <Button disabled={!task || !selectionWritable || saving} onClick={() => { completionSequence.current++; setCompletionIds([...selected]); setCompletionStatus('completed'); setCompletionMissing([]); }}>修改调研状态</Button>
        {permission.canDelete && (!management || canManage) && <Button type="danger" icon={<IconDelete />} loading={saving} disabled={!task || !selectionWritable || saving} onClick={() => void remove()}>删除</Button>}
        {management && <TableGuide guideKey="marketResearch" />}
      </>} freeze={<>
        <ColumnVisibilityControl options={visibility.visibilityOptions} value={visibility.hiddenColumnKeys} onChange={visibility.setHiddenColumnKeys} />
        <ColumnFreezeControl options={freeze.freezeOptions} value={freeze.draftFrozenColumnKeys} appliedCount={freeze.frozenColumnKeys.length} onChange={freeze.setDraftFrozenColumnKeys} onConfirm={freeze.confirmFrozenColumns} />
      </>} />
    </SemiStickyFilter>
    <SemiTableCard><FreezableTable recordSort={sorting} rowKey="id" tableLayout="fixed" columns={visibleColumns} dataSource={data} loading={loading}
      freezeOptions={freeze.freezeOptions} frozenColumnKeys={freeze.frozenColumnKeys} scrollX={visibleColumns.reduce((sum, column) => sum + Number(column.width), 0)} topOffset={0} fillViewport compactBottomArea
      rowSelection={{ selectedRowKeys: selected, onChange: setSelected }} pagination={{ current: page.pageNum, pageSize: page.pageSize, total, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'], onChange: (pageNum, pageSize) => { setSelected([]); setPage({ pageNum, pageSize }); } }} /></SemiTableCard>
    {management && canManage && !completedView && <Modal open={showCompleted} title="已完成任务" width="80%" footer={null} destroyOnHidden onCancel={() => setShowCompleted(false)}>
      {showCompleted && <div className="crm-record-workspace" style={{ height: '70vh' }}>
        <ResearchWorkspace key={`completed:${completedTask?.id ?? 'none'}`} management completedView task={completedTask} tasks={completedTasks}
          changeTask={setCompletedTaskId} refreshTasks={refreshTasks} version={version} loadingTasks={loadingTasks} setLoadingTasks={setLoadingTasks} canManage={canManage} />
      </div>}
    </Modal>}
    <Modal open={!!editing} title={editing?.id ? '修改市场调研推广' : '新增市场调研推广'} width={860} confirmLoading={saving} onCancel={() => setEditing(undefined)} onOk={save} destroyOnHidden>
      <div className="crm-service-edit-grid">{editing && task?.fields.map(field => {
        const value = cell(editing, field), readOnly = field.id === 'taskName' || !!editing.id && primaryKeys.includes(field.id);
        return <div key={field.id} className="semi-compat-form-item" data-required={field.required ? 'true' : undefined} data-empty={!value.trim() ? 'true' : undefined} data-readonly={readOnly ? 'true' : undefined}>
          <label className="semi-compat-form-label" htmlFor={`research-${field.id}`}>{field.required && <span className="crm-form-required" aria-hidden>* </span>}{field.label}</label>
          {field.id === 'serviceManager' && !readOnly ? <Select id={`research-${field.id}`} aria-required={field.required} value={value} filter optionList={managers.filter(manager => writable(manager.userId)).map(manager => ({ label: manager.nickName, value: manager.nickName }))} onChange={next => change(field, normalizeSemiValue(next) || '')} />
            : field.options.length ? <Select id={`research-${field.id}`} aria-required={field.required} value={value || undefined} disabled={readOnly} showClear optionList={field.options.map(option => ({ label: option, value: option }))} onChange={next => change(field, normalizeSemiValue(next) || '')} />
              : <Input id={`research-${field.id}`} aria-required={field.required} value={value} disabled={readOnly} maxLength={primaryKeys.includes(field.id) ? 200 : 32767} onChange={next => change(field, next)} />}
        </div>;
      })}</div>
      <p>业务字段允许暂存；提交本周数据时检查本人所有进行中任务的必填项及枚举。</p>
    </Modal>
    <Modal open={!!rulesDraft} title="维护表样" width="80%" okText="保存表样" confirmLoading={saving} destroyOnHidden onCancel={() => setRulesDraft(undefined)} onOk={async () => {
      if (!task || !rulesDraft) return; setSaving(true);
      try {
        await saveResearchRules(task.id, rulesDraft.version, rulesDraft.fields.map(field => ({ ...field, label: field.label.trim(), options: field.options.filter(option => option.length > 0) })));
        if (alive.current) { setRulesDraft(undefined); setEditing(undefined); setPreview(undefined); setQuery({}); setSelected([]); setPage(old => ({ ...old, pageNum: 1 })); sorting.reset(); message.success('表样已保存，请使用最新模板导入'); await refreshTasks(); refreshSubmitStatus(); }
      } finally { if (alive.current) setSaving(false); }
    }}>
      {rulesDraft && <div style={{ maxHeight: '65vh', overflowY: 'auto' }}><ResearchRulesEditor value={rulesDraft.fields}
        onChange={fields => setRulesDraft(old => old ? { ...old, fields } : old)} /></div>}
    </Modal>
    <Modal open={!!completionIds.length} title="修改调研状态" width={480} confirmLoading={saving} destroyOnHidden onCancel={() => { completionSequence.current++; setCompletionIds([]); setCompletionMissing([]); setSaving(false); }} onOk={() => updateCompletion()}>
      <p>修改选中的{completionIds.length}条调研记录。已完成前检查必填项及填写规则；改回未完成后保留原反馈并恢复维护。</p>
      <label htmlFor="research-completion-status">调研状态</label>
      <Select id="research-completion-status" value={completionStatus} optionList={[{ value: 'completed', label: '已完成' }, { value: 'incomplete', label: '未完成' }]}
        disabled={saving} onChange={value => { setCompletionStatus(value as 'completed' | 'incomplete'); setCompletionMissing([]); }} />
      {!!completionMissing.length && <div role="alert">
        <p>以下必填项未填写，本次尚未更新状态。可补齐后重试，或确认后强制更新。</p>
        <ul style={{ maxHeight: '35vh', overflowY: 'auto' }}>{completionMissing.map((issue, index) => <li key={index}>{issue}</li>)}</ul>
        <Button type="danger" disabled={saving} onClick={() => {
          const current = completionSequence.current;
          modal.confirm({ title: '确认强制更新为已完成？',
            content: `选中的${completionIds.length}条记录仍有${completionMissing.length}项必填缺失。强制更新不会补齐这些内容；记录将变为只读，全部完成后任务会转入已完成并退出后续周提交检查。是否继续？`,
            okText: '强制更新', okButtonProps: { danger: true },
            onOk: () => { if (alive.current && current === completionSequence.current) return updateCompletion(true); },
          });
        }}>强制更新</Button>
      </div>}
      <p>任务全部记录完成后自动进入已完成任务；任一记录改回未完成后，任务自动恢复进行中。</p>
    </Modal>
    <Modal open={showRules || !!preview} title={preview ? '解析结果 · 确认下发' : '任务固定表样'} width="80%" onCancel={() => { setShowRules(false); setPreview(undefined); }}
      okText={preview ? '确认下发' : '关闭'} confirmLoading={saving} okButtonProps={{ disabled: !!preview && (!preview.token || !!preview.errors.length) }} onOk={async () => {
        if (!preview) { setShowRules(false); return; }
        if (!preview.token || preview.errors.length) return;
        setSaving(true);
        try { await researchConfirm(preview.token); if (alive.current) { setPreview(undefined); message.success('下发成功'); await refreshTasks(); refreshSubmitStatus(); } }
        finally { if (alive.current) setSaving(false); }
      }}>
      {preview && <p>任务：{preview.taskName}；{new Set(preview.rows.map(row => row.responsibleUserId)).size} 位客户经理，{preview.rows.length} 条记录。{preview.errors.length ? '解析未通过，不能下发。' : '预览尚未写入业务数据。'}</p>}
      {(preview?.fields || task?.fields || []).map(field => <p key={field.id}><strong>{field.label}</strong>：{primaryKeys.includes(field.id) ? '主键' : '非主键'} / {field.required ? '提交必填' : '选填'}{field.options.length ? ` / 枚举：${field.options.join('、')}` : ' / 普通填写'}</p>)}
      {preview?.errors.map((error, index) => <p key={index} role="alert">{error}</p>)}
      {preview && <FreezableTable rowKey="previewKey" tableLayout="fixed" columns={preview.fields.map(field => ({ key: field.id, title: field.label, width: 180, ellipsis: true, render: (_: unknown, row: ResearchRecord) => cell(row, field) }))}
        dataSource={preview.rows.slice((previewPage - 1) * 20, previewPage * 20).map((row, index) => ({ ...row, previewKey: index }))}
        freezeOptions={[]} frozenColumnKeys={[]} scrollX={preview.fields.length * 180} topOffset={0} fillViewport={false} bodyHeight={320}
        pagination={{ current: previewPage, pageSize: 20, total: preview.rows.length, onChange: setPreviewPage }} />}
    </Modal>
  </SemiDataPage>;
}
