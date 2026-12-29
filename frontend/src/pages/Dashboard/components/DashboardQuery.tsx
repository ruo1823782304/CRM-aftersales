import React, { createContext, useContext, useEffect, useRef, useState } from 'react';
import { SearchOutlined } from '@ant-design/icons';
import { Button, Input, Select } from '@douyinfe/semi-ui';
import { SemiFilterGrid, SemiFilterItem } from '../../../components/SemiDataPage';
import { usePermission } from '../../../contexts/PermissionContext';
import request from '../../../utils/request';
import { DashboardTimeProvider } from './DashboardLabel';

type Query = Record<string, string>;
type Snapshot = { filters: Query; labels: Query; unreadable?: boolean };
export function readDashboardQuery(key: string | null): Snapshot {
  if (!key) return { filters: {}, labels: {} };
  const saved = JSON.parse(localStorage.getItem(key) || '{}');
  if (saved.filters?.dashboardYear && (!/^\d{4}$/.test(saved.filters.dashboardYear) || Number(saved.filters.dashboardYear) < 2000 || Number(saved.filters.dashboardYear) > 2100)) throw new Error('保存的年度无效');
  const strings = (source: any, keys: string[]) => Object.fromEntries(keys.filter(key => typeof source?.[key] === 'string' && source[key]).map(key => [key, source[key]]));
  return { filters: strings(saved.filters, ['dashboardDeptId', 'dashboardUserId', 'dashboardKeyword', 'dashboardYear']), labels: strings(saved.labels, ['department', 'person']) };
}

const QueryContext = createContext({ filters: {} as Query, scope: '', ready: false });
const SearchContext = createContext<React.ReactNode>(null);
export const useDashboardQuery = () => useContext(QueryContext);
export const DashboardSearch = () => <>{useContext(SearchContext)}</>;

export function DashboardQueryProvider({ moduleType, children }: { moduleType: string; children: React.ReactNode }) {
  const { currentUserId } = usePermission();
  const queryKey = currentUserId == null ? null : `crm_dashboard_query:${currentUserId}`;
  const [notice, setNotice] = useState('');
  const [snapshot, setSnapshot] = useState<Snapshot>(() => {
    try { return readDashboardQuery(queryKey); } catch { return { filters: {}, labels: {}, unreadable: true }; }
  });
  const [draft, setDraft] = useState<Query>(snapshot.filters);
  const [options, setOptions] = useState<any>({ moduleType: '', people: [], departments: [] });
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  const popup = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!queryKey) return;
    let active = true;
    setFailed(false);
    request.get(moduleType === 'contract' ? '/crm/dashboard/contractOptions' : '/crm/dashboard/queryOptions', { params: { moduleType } })
      .then((res: any) => { if (active) { if (!Array.isArray(res.data?.people) || !Array.isArray(res.data?.departments)) throw new Error('查询选项格式有误'); setOptions({ ...res.data, moduleType }); } })
      .catch(() => { if (active) setFailed(true); });
    return () => { active = false; };
  }, [moduleType, queryKey, retry]);
  const { filters, labels } = snapshot;
  const currentYear = options.currentYear || Number(new Intl.DateTimeFormat('en', { timeZone: 'Asia/Shanghai', year: 'numeric' }).format(new Date()));
  const selectedYear = Number(filters.dashboardYear) || currentYear;
  const yearOptions = Array.from({ length: 101 }, (_, i) => {
    const year = 2100 - i;
    return { label: `${year}年${year === currentYear ? '（当年）' : ''}`, value: String(year) };
  });
  const current = options.moduleType === moduleType ? options : { people: [], departments: [] };
  const departmentOptions = current.departments.map((row: any) => ({ ...row, value: String(row.value), userIds: Array.isArray(row.userIds) ? row.userIds : [] }));
  const department = departmentOptions.find((row: any) => row.value === draft.dashboardDeptId);
  const person = current.people.find((row: any) => String(row.userId) === draft.dashboardUserId);
  const scope = `${selectedYear}年；${filters.dashboardDeptId ? labels.department || `部门 #${filters.dashboardDeptId}` : '授权部门'} / ${filters.dashboardUserId ? labels.person || `人员 #${filters.dashboardUserId}` : '全部授权人员'}${filters.dashboardKeyword ? `；关键词：${filters.dashboardKeyword}` : ''}`;
  const apply = (next: Snapshot) => {
    if (next.filters.dashboardYear === String(currentYear)) delete next.filters.dashboardYear;
    setSnapshot(next);
    try { if (queryKey) localStorage.setItem(queryKey, JSON.stringify(next)); setNotice('查询已保存，首页各模块共用'); }
    catch { setNotice('查询已应用，当前浏览器无法保存。'); }
  };
  const save = () => apply({ filters: { ...draft }, labels: {
    department: draft.dashboardDeptId ? department?.label || labels.department || `部门 #${draft.dashboardDeptId}` : '',
    person: draft.dashboardUserId ? person?.nickName || labels.person || `人员 #${draft.dashboardUserId}` : '',
  } });
  const peopleOptions = current.people.filter((row: any) => !department || department.userIds.some((id: number) => String(id) === String(row.userId)))
    .map((row: any) => ({ value: String(row.userId), label: row.nickName }));
  if (draft.dashboardDeptId && !departmentOptions.some((row: any) => row.value === draft.dashboardDeptId))
    departmentOptions.push({ value: draft.dashboardDeptId, label: labels.department || `部门 #${draft.dashboardDeptId}`, disabled: true });
  if (draft.dashboardUserId && !peopleOptions.some((row: any) => row.value === draft.dashboardUserId))
    peopleOptions.push({ value: draft.dashboardUserId, label: labels.person || `人员 #${draft.dashboardUserId}`, disabled: true });
  const search = <div className="dashboard-global-query">
    <span className="contract-active-query">{scope}；待办 / 预测 / 异常：实时</span>
    <div className="contract-search">
      <button type="button" className="contract-search-toggle" aria-label="搜索首页看板"><SearchOutlined /></button>
      <div className="contract-search-popover" ref={popup} role="search" aria-label="首页统一查询条件">
        <p>首页各模块共用；年度默认跟随当年，年度完成及计划按所选年查询。待办、预测和异常保持实时，权限范围不变。</p>
        {snapshot.unreadable && <p role="alert">保存的查询无法读取，请重新查询或重置。</p>}
        {failed && <p role="alert">查询选项读取失败，已应用条件仍保留。<Button onClick={() => setRetry(value => value + 1)}>重试</Button></p>}
        <SemiFilterGrid style={{ gridTemplateColumns: 'minmax(0, 1fr)' }}>
          <SemiFilterItem label="年度"><Select getPopupContainer={() => popup.current || document.body} filter
            value={draft.dashboardYear || String(currentYear)} optionList={yearOptions}
            onChange={value => setDraft({ ...draft, dashboardYear: String(value || '') })} /></SemiFilterItem>
          <SemiFilterItem label="部门"><Select getPopupContainer={() => popup.current || document.body} showClear filter value={draft.dashboardDeptId}
            placeholder="全部授权部门" optionList={departmentOptions} onChange={value => {
              const members = departmentOptions.find((row: any) => row.value === String(value))?.userIds;
              setDraft({ ...draft, dashboardDeptId: String(value || ''), dashboardUserId: !members || members.some((id: number) => String(id) === draft.dashboardUserId) ? draft.dashboardUserId : '' });
            }} /></SemiFilterItem>
          <SemiFilterItem label="人员"><Select getPopupContainer={() => popup.current || document.body} showClear filter value={draft.dashboardUserId}
            placeholder="全部授权人员" optionList={peopleOptions} onChange={value => setDraft({ ...draft, dashboardUserId: String(value || '') })} /></SemiFilterItem>
          <SemiFilterItem label={moduleType === 'contract' ? '客户 / 合同 / 产品' : '客户名称'}><Input showClear value={draft.dashboardKeyword}
            placeholder="多个关键词用英文逗号分隔" onChange={value => setDraft({ ...draft, dashboardKeyword: value })} onEnterPress={save} /></SemiFilterItem>
        </SemiFilterGrid>
        <div className="contract-query-actions"><Button theme="solid" onClick={save}>保存查询</Button><Button onClick={() => {
          setDraft({}); apply({ filters: {}, labels: {} }); setNotice('首页查询已重置');
        }}>重置</Button></div><span role="status" className="contract-query-notice">{notice}</span>
      </div>
    </div>
  </div>;
  return <QueryContext.Provider value={{ filters, scope, ready: queryKey != null && !snapshot.unreadable }}><SearchContext.Provider value={search}>
    <DashboardTimeProvider value={{ moduleType, selectedYear }}>{children}</DashboardTimeProvider>
  </SearchContext.Provider></QueryContext.Provider>;
}
