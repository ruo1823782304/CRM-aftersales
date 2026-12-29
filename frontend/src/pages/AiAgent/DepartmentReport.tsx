/// <reference types="vite/client" />
import { useEffect, useMemo, useRef, useState } from 'react';
import { Button, Input, Modal, Select, Spin, Toast } from '@douyinfe/semi-ui';
import { IconDownload, IconRefresh } from '@douyinfe/semi-icons';
import { getInfo } from '../../api/auth';
import { archiveReport, downloadReportArchive, downloadReportHtml, reportContent, reportDepartments, reportHistory, reportReader, startReport, type ReportArchive, type ReportDepartment } from '../../api/departmentReport';
import { collectReportDetails, loadDepartmentReport, reportError, type ReportDetail, type ReportGeneration } from './departmentReportData';
import { applyReportDrilldownWidth, buildReportHtml } from './departmentReportHtml';
import template from './departmentReport.html?raw';
import './agent.css';

type LoadedReport = Awaited<ReturnType<typeof loadDepartmentReport>>;
type CurrentReport = { loaded: LoadedReport; generation: ReportGeneration; details: Record<string, ReportDetail> };
let retainedReport: { token: string | null; permissions: string; current: CurrentReport } | undefined;
const columnWidthsKey = 'crm_department_report_col_widths';
function saved<T,>(key: string, fallback: T): T {
  try { return JSON.parse(localStorage.getItem(key) || 'null') ?? fallback; } catch { return fallback; }
}
function savedMindMap(deptId: number) {
  const fallback = '工作进展\n待协调事项\n下期计划';
  try { return saved(`crm_department_report_mind_map_${deptId}`, deptId === 201 ? localStorage.getItem('crm_department_report_mind_map') ?? fallback : fallback); }
  catch { return fallback; }
}

export default function DepartmentReport() {
  const [departments, setDepartments] = useState<ReportDepartment[]>([]);
  const [permissions, setPermissions] = useState<string[]>([]);
  const [deptId, setDeptId] = useState<number>();
  const [mode, setMode] = useState('today');
  const [history, setHistory] = useState<ReportArchive[]>([]);
  const [date, setDate] = useState<string>();
  const [version, setVersion] = useState(0);
  const [current, setCurrent] = useState<CurrentReport>();
  const [historicalHtml, setHistoricalHtml] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [saving, setSaving] = useState(false);
  const [progress, setProgress] = useState('');
  const [objective, setObjective] = useState('');
  const [confirmArchive, setConfirmArchive] = useState(false);
  const frame = useRef<HTMLIFrameElement>(null);
  const mindMap = useRef('');
  const columnWidths = useRef<NonNullable<LoadedReport['report']['columnWidths']>>(saved(columnWidthsKey, {}));
  const allowed = (permission: string) => permissions.includes('*:*:*') || permissions.includes(permission);
  const canView = allowed('system:departmentReport:view');
  const canExport = allowed('system:departmentReport:export');
  const department = departments.find(item => item.id === deptId);
  const token = localStorage.getItem('token');
  const permissionKey = [...permissions].sort().join(',');

  useEffect(() => {
    let active = true;
    Promise.all([reportDepartments(), getInfo()]).then(([{ data }, info]) => {
      if (!active) return;
      if (retainedReport && (retainedReport.token !== token || retainedReport.permissions !== [...(info.permissions || [])].sort().join(',')
        || !data.some(item => item.id === retainedReport?.current.generation.deptId))) retainedReport = undefined;
      setDepartments(data);
      setPermissions(info.permissions || []);
      setDeptId(retainedReport?.current.generation.deptId ?? data[0]?.id);
      if (!data.length) setError('当前账号没有可访问的业务部门。');
    }).catch(error => { if (active) setError(reportError(error)); });
    return () => { active = false; };
  }, []);

  useEffect(() => {
    if (!deptId) return;
    let active = true;
    const run = new AbortController();
    setHistoricalHtml('');
    setError('');
    if (mode === 'today' && version === 0) {
      const restored = retainedReport?.token === token && retainedReport.permissions === permissionKey
        && retainedReport.current.generation.deptId === deptId ? retainedReport.current : undefined;
      setCurrent(restored);
      mindMap.current = savedMindMap(deptId);
      setObjective(saved(`crm_department_report_objective_${deptId}`, ''));
      setBusy(false);
      setProgress('');
      return;
    }
    setBusy(true);
    setProgress('正在读取汇总…');
    const load = async () => {
      if (mode === 'history') {
        setCurrent(undefined);
        if (!canView) throw new Error('无权查看部门共享历史，请申请查看权限。');
        const { data } = await reportHistory(deptId);
        if (active) { setHistory(data); setDate(data[0]?.archiveDate); }
        return;
      }
      const { data: generation } = await startReport(deptId);
      const source = reportReader(generation.id);
      const loaded = await loadDepartmentReport(generation, (url, params) => {
        if (run.signal.aborted) throw new Error('已取消生成');
        return source(url, params);
      });
      const details = await collectReportDetails(loaded.drills, run.signal, (done, total) => {
        if (active) setProgress(`正在收齐明细 ${done} / ${total}`);
      });
      if (active) {
        mindMap.current = savedMindMap(deptId);
        setObjective(saved(`crm_department_report_objective_${deptId}`, ''));
        const result = { loaded, generation, details };
        retainedReport = { token, permissions: permissionKey, current: result };
        setCurrent(result);
      }
    };
    void load().catch(error => { if (active) setError(error instanceof Error ? error.message : reportError(error)); })
      .finally(() => { if (active) { setBusy(false); setProgress(''); } });
    return () => { active = false; run.abort(); };
  }, [deptId, mode, version, canView, token, permissionKey]);

  useEffect(() => {
    if (mode !== 'history' || !deptId || !date) return;
    let active = true;
    setHistoricalHtml('');
    setError('');
    setBusy(true);
    reportContent(deptId, date).then(({ data }) => { if (active) setHistoricalHtml(data.html); })
      .catch(error => { if (active) setError(reportError(error)); })
      .finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [deptId, mode, date]);

  useEffect(() => {
    if (mode !== 'today' || !current) return;
    function handleEdit(event: MessageEvent) {
      const target = frame.current?.contentWindow;
      if (!target || event.source !== target) return;
      const { type, tableKey, columnKey, width, text } = event.data || {};
      if (type === 'crm-report-column-width' && typeof tableKey === 'string' && typeof columnKey === 'string' && Number.isFinite(width) && width >= 60) {
        columnWidths.current = { ...columnWidths.current, [tableKey]: { ...columnWidths.current[tableKey], [columnKey]: width } };
        try { localStorage.setItem(columnWidthsKey, JSON.stringify(columnWidths.current)); } catch { /* 成品仍包含本次列宽。 */ }
      }
      if (type === 'crm-report-mind-map' && typeof text === 'string' && text.length <= 2000000) {
        mindMap.current = text;
        try {
          localStorage.setItem(`crm_department_report_mind_map_${deptId}`, JSON.stringify(text));
          target.postMessage({ type: 'crm-report-mind-map-saved', saved: true }, '*');
        } catch { target.postMessage({ type: 'crm-report-mind-map-saved', saved: false }, '*'); }
      }
    }
    window.addEventListener('message', handleEdit);
    return () => window.removeEventListener('message', handleEdit);
  }, [current, mode, deptId]);

  function currentHtml(readOnly = false) {
    return current ? buildReportHtml(template, { ...current.loaded.report, objective, mindMap: mindMap.current, columnWidths: columnWidths.current, readOnly }, current.details) : '';
  }
  const html = useMemo(() => mode === 'history' ? applyReportDrilldownWidth(historicalHtml) : currentHtml(), [current, mode, historicalHtml, objective]);

  async function download() {
    if (!deptId || !canExport) return;
    setSaving(true);
    try {
      const content = mode === 'history' && date ? applyReportDrilldownWidth(await (await downloadReportArchive(deptId, date)).text()) : currentHtml();
      if (content) downloadReportHtml(content, `${department?.name}_部门汇报_${mode === 'history' ? date : current?.generation.date}.html`);
    } catch (error) { setError(reportError(error)); }
    finally { setSaving(false); }
  }

  async function saveArchive() {
    if (!current || mode !== 'today') return;
    setSaving(true);
    setConfirmArchive(false);
    try {
      await archiveReport(current.generation.id, currentHtml(true));
      Toast.success('部门汇报已留档，同部门同日保留最新成功版本');
    } catch (error) { setError(error instanceof Error ? error.message : reportError(error)); }
    finally { setSaving(false); }
  }

  const selectedArchive = history.find(item => item.archiveDate === date);
  return <div className="ai-agent-department-report">
    <div className="ai-agent-department-toolbar">
      <Select aria-label="汇报业务部门" value={deptId} disabled={busy || saving} optionList={departments.map(item => ({ label: item.name, value: item.id }))} onChange={value => { setVersion(0); setDate(undefined); setHistory([]); setDeptId(Number(value)); }} />
      <Select aria-label="汇报数据模式" value={mode} disabled={busy || saving} optionList={[{ label: '当天数据', value: 'today' }, { label: '历史数据', value: 'history', disabled: !canView }]} onChange={value => { setVersion(0); setDate(undefined); setHistory([]); setMode(String(value)); }} />
      {mode === 'today' ? <>
        <Button icon={<IconRefresh />} disabled={!deptId || busy || saving} onClick={() => setVersion(value => value + 1)}>{current ? '重新生成' : '生成'}</Button>
        <Button disabled={busy || saving || !current || !department?.canArchive} onClick={() => setConfirmArchive(true)}>留档当天材料</Button>
      </> : <Select aria-label="已有留档日期" value={date} placeholder="暂无留档" disabled={busy || saving || !history.length} optionList={history.map(item => ({ label: item.archiveDate, value: item.archiveDate }))} onChange={value => setDate(String(value))} />}
      <Button icon={<IconDownload />} theme="solid" loading={saving} disabled={busy || !html || !canExport} onClick={() => void download()}>下载 HTML</Button>
      {mode === 'today' && current && <span>生成时间：<time dateTime={current.generation.generatedAt}>{new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai', dateStyle: 'short', timeStyle: 'medium', hour12: false }).format(new Date(current.generation.generatedAt))}</time>（数据为此刻系统日期）</span>}
      {busy && <span role="status"><Spin size="small" /> {progress || '正在读取留档…'}</span>}
    </div>
    {mode === 'today' && current && <Input aria-label="汇报目标文字" placeholder="填写本次汇报目标" value={objective} disabled={saving} onChange={value => { setObjective(value); try { localStorage.setItem(`crm_department_report_objective_${deptId}`, JSON.stringify(value)); } catch { /* 本次成品仍保存目标。 */ } }} />}
    {selectedArchive && mode === 'history' && <p>生成：{selectedArchive.generatedAt}　留档：{selectedArchive.archivedAt}　操作人：{selectedArchive.operatorName}</p>}
    {error && <p className="ai-agent-department-status" role="alert">{error}</p>}
    {mode === 'today' && !busy && !current && !error && <p className="ai-agent-department-status">点击生成，开始生成</p>}
    {mode === 'history' && !busy && !error && !history.length && <p className="ai-agent-department-status">暂无留档</p>}
    {html && <iframe ref={frame} title={`${department?.name || '部门'}工作汇报`} srcDoc={html} sandbox="allow-scripts" allowFullScreen />}
    <Modal title="留档当天部门汇报" visible={confirmArchive} okText="留档" onOk={() => void saveArchive()} onCancel={() => setConfirmArchive(false)}>
      <p>将保存{department?.name}的目标文字、脑图、统计表及全部明细。同部门同日已有材料将被本次成功成品覆盖。</p>
    </Modal>
  </div>;
}
