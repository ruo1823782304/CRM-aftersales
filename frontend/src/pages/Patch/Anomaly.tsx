import { filterValues } from '../../utils/listFilters';
import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useSearchParams } from 'react-router-dom';
import { App, Input as AntInput, Select as AntSelect, Button as AntButton, Tag, Modal, Tooltip } from '../../components/SemiAntCompat';
import { IconSearch, IconSend, IconExport } from '@douyinfe/semi-icons';
import { Button, Input, Select } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import { listPatchAnomalies, submitProgress, dispatchPatchAnomaly, generatePatchAnomalies, exportPatchAnomalies } from '../../api/patchAnomaly';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission } from '../../contexts/PermissionContext';
import { getInfo } from '../../api/auth';
import { useHighlightRow } from '../../hooks/useHighlightRow';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue,
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';

const { TextArea } = AntInput;

const ANOMALY_DETAIL_MAP: Record<string, string[]> = {
  '一类': ['建议更新日期截止前仍未推送补丁'],
  '二类': ['通知补丁推送当周未推送', '补丁推送但未跟客户二次确认'],
};

const levelColorMap: Record<string, string> = { '一类': 'red', '二类': 'orange' };
const yesNoColor: Record<string, string> = { '是': 'green', '否': 'red' };
const statusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '已提交': { color: 'processing', text: '已提交' },
};

const defaultWidths: Record<string, number> = {
  serviceManager: 100,
  customerName: 130,
  anomalyCategory: 110,
  anomalyDetail: 260,
  productModule: 110,
  version: 90,
  patchVersion: 130,
  patchNotifyTime: 160,
  patchPushTime: 160,
  receiver: 80,
  receiverConfirmed: 130,
  customerUpdateTime: 120,
  remark: 220,
  progress: 260,
  leaderNote: 220,
  status: 80,
};

type PatchAnomalyFilterState = {
  customerName: string;
  manager?: string;
  anomalyCategory?: string;
  anomalyDetail?: string;
};

const initialFilters: PatchAnomalyFilterState = {
  customerName: '',
  manager: undefined,
  anomalyCategory: undefined,
  anomalyDetail: undefined,
};

export default function PatchAnomaly() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const { isLeader, roleLevel, delegatedOwnerNames } = usePermission();
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [searchParams] = useSearchParams();
  const [filters, setFilters] = useState<PatchAnomalyFilterState>(() => ({
    ...initialFilters,
    anomalyCategory: searchParams.get('anomalyCategory') || undefined,
    anomalyDetail: searchParams.get('anomalyDetail') || undefined,
    manager: searchParams.get('manager') || undefined,
  }));

  useEffect(() => {
    getVisibleManagers().then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);

  const [editingProgress, setEditingProgress] = useState<Record<number, string>>({});
  const [editingCategory, setEditingCategory] = useState<Record<number, string>>({});
  const [editingDetail, setEditingDetail] = useState<Record<number, string>>({});

  const [noteModalVisible, setNoteModalVisible] = useState(false);
  const [noteModalRecord, setNoteModalRecord] = useState<any>(null);
  const [noteText, setNoteText] = useState('');

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_patch_anomaly_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch {
      return defaultWidths;
    }
  });

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  useEffect(() => {
    const topScroll = topScrollRef.current;
    if (!topScroll) return;
    let cleanup: (() => void) | null = null;
    const timer = setTimeout(() => {
      const tableWrap = tableWrapRef.current;
      if (!tableWrap) return;
      const tableBody = (
        tableWrap.querySelector('.ant-table-body') ||
        tableWrap.querySelector('.ant-table-content')
      ) as HTMLElement | null;
      if (!tableBody) return;
      let syncing = false;
      const onTop = () => { if (syncing) return; syncing = true; tableBody.scrollLeft = topScroll.scrollLeft; syncing = false; };
      const onTable = () => { if (syncing) return; syncing = true; topScroll.scrollLeft = tableBody.scrollLeft; syncing = false; };
      topScroll.addEventListener('scroll', onTop);
      tableBody.addEventListener('scroll', onTable);
      cleanup = () => { topScroll.removeEventListener('scroll', onTop); tableBody.removeEventListener('scroll', onTable); };
    }, 100);
    return () => { clearTimeout(timer); cleanup?.(); };
  }, [dataSource, colWidths]);

  const handleResize = useCallback(
    (key: string) => (_: any, { size }: { size: { width: number } }) => {
      setColWidths((prev) => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_patch_anomaly_col_widths', JSON.stringify(next));
        return next;
      });
    },
    []
  );

  const canNote = isLeader;

  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [currentNick, setCurrentNick] = useState('');
  useEffect(() => { getInfo().then((res: any) => setCurrentNick(res?.user?.nickName || res?.user?.userName || '')).catch(() => {}); }, []);
  // 仅"客服经理是本人"的待提交数据可由本人填写并提交（含领导自己名下的数据）；领导对下属数据只读
  // admin/系统管理员/总监：拥有全部数据的全部操作权限
  const isSuper = ['admin', 'sysadmin', 'director', 'data_entry'].includes(roleLevel);
  const isDelegatedRow = (record: any) => delegatedOwnerNames.includes(record.serviceManager);
  const canEditRow = (record: any) => isDelegatedRow(record) || isSuper || (!!currentNick && record.serviceManager === currentNick);

  const fetchData = useCallback(async (page?: number, size?: number) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    try {
      const params: Record<string, any> = { ...sorting.query,
        customerName: filters.customerName.trim() || undefined,
        anomalyCategory: filters.anomalyCategory,
        anomalyDetail: filters.anomalyDetail,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      params['params[dataScope]'] = filters.manager ? `user:${filters.manager}` : undefined;
      const res = await listPatchAnomalies(params);
      if (!isCurrent()) return;
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
      const cp: Record<number, string> = {};
      const cc: Record<number, string> = {};
      const cd: Record<number, string> = {};
      (res.rows || []).forEach((r: any) => {
        cp[r.id] = '';
        cc[r.id] = r.anomalyCategory || '';
        cd[r.id] = r.anomalyDetail || '';
      });
      setEditingProgress(cp);
      setEditingCategory(cc);
      setEditingDetail(cd);
    } catch { /* Request errors are reported by the shared client. */ } finally { if (isCurrent()) setLoading(false); }
  }, [sorting.query, sorting.beginRequest, filters, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [pageNum, pageSize, sorting.query]);
  const handleSearch = () => { setPageNum(1); fetchData(1, pageSize); };

  const handleSubmitProgress = async (record: any) => {
    const category = editingCategory[record.id];
    const detail = editingDetail[record.id];
    const progress = editingProgress[record.id];
    if (!category) { message.warning('请先选择异常类别'); return; }
    if (!detail) { message.warning('请先选择异常明细'); return; }
    if (!progress || !progress.trim()) { message.warning('请先填写目前进度'); return; }
    await submitProgress({ id: record.id, anomalyCategory: category, anomalyDetail: detail, progress: progress.trim() });
    message.success('进度提交成功');
    fetchData();
  };

  const handleBatchSubmit = async () => {
    const rows = dataSource.filter((r) => selectedRowKeys.includes(r.id) && r.status === '待提交' && canEditRow(r));
    if (!rows.length) { message.warning('请先选择要提交的数据'); return; }
    const incomplete = rows.filter((r) =>
      !editingCategory[r.id] || !editingDetail[r.id] || !(editingProgress[r.id] || '').trim());
    if (incomplete.length) {
      message.warning(`请完善数据信息后再提交（${incomplete.map((r) => r.customerName).join('、')}）`);
      return;
    }
    await Promise.all(rows.map((r) => submitProgress({
      id: r.id,
      anomalyCategory: editingCategory[r.id],
      anomalyDetail: editingDetail[r.id],
      progress: editingProgress[r.id].trim(),
    })));
    message.success(`已提交 ${rows.length} 条`);
    setSelectedRowKeys([]);
    fetchData();
  };

  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
    URL.revokeObjectURL(url);
  };

  const handleExport = async () => {
    const params: Record<string, any> = {
      customerName: filters.customerName.trim() || undefined,
      anomalyCategory: filters.anomalyCategory,
      anomalyDetail: filters.anomalyDetail,
    };
    params['params[dataScope]'] = filters.manager ? `user:${filters.manager}` : undefined;
    const blob = await exportPatchAnomalies(params);
    triggerDownload(blob as unknown as Blob, '补丁异常数据.xlsx');
  };

  const handleGenerate = async () => {
    setLoading(true);
    try { await generatePatchAnomalies(); message.success('异常记录生成完成'); fetchData(); }
    finally { setLoading(false); }
  };

  const handleOpenNote = (record: any) => {
    setNoteModalRecord(record);
    setNoteText('');
    setNoteModalVisible(true);
  };

  const handleNoteAndDispatch = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await dispatchPatchAnomaly(noteModalRecord.id, noteText.trim());
    message.success('已批注并下发');
    setNoteModalVisible(false);
    fetchData();
  };

  const handleCategoryChange = (recordId: number, value: string) => {
    setEditingCategory(prev => ({ ...prev, [recordId]: value }));
    setEditingDetail(prev => ({ ...prev, [recordId]: '' }));
  };

  const columns: ColumnsType<any> = [
    { title: '客服经理', dataIndex: 'serviceManager', width: 100 },
    { title: '客户名称', dataIndex: 'customerName', width: 130, ellipsis: true },
    {
      title: '异常类别', dataIndex: 'anomalyCategory', width: 110,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canEditRow(record)) {
          const v = record.anomalyCategory;
          return v ? <Tag color={levelColorMap[v] || 'default'}>{v}</Tag> : '-';
        }
        return (
          <AntSelect size="small" style={{ width: 90 }} value={editingCategory[record.id] || undefined}
            placeholder="选择" onChange={(v) => handleCategoryChange(record.id, v)}>
            {['一类', '二类'].map(c => <AntSelect.Option key={c} value={c}>{c}</AntSelect.Option>)}
          </AntSelect>
        );
      },
    },
    {
      title: '异常明细', dataIndex: 'anomalyDetail', width: 260,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canEditRow(record)) {
          return <Tooltip title={record.anomalyDetail}><span>{record.anomalyDetail || '-'}</span></Tooltip>;
        }
        const category = editingCategory[record.id];
        const options = category ? (ANOMALY_DETAIL_MAP[category] || []) : [];
        return (
          <AntSelect size="small" style={{ width: 240 }} value={editingDetail[record.id] || undefined}
            placeholder={category ? '选择明细' : '请先选类别'} disabled={!category}
            onChange={(v) => setEditingDetail(prev => ({ ...prev, [record.id]: v }))}>
            {options.map(o => <AntSelect.Option key={o} value={o}>{o}</AntSelect.Option>)}
          </AntSelect>
        );
      },
    },
    { title: '产品模块', dataIndex: 'productModule', width: 110 },
    { title: '版本', dataIndex: 'version', width: 90 },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 130 },
    { title: '补丁通知时间', dataIndex: 'patchNotifyTime', width: 160 },
    { title: '补丁推送时间', dataIndex: 'patchPushTime', width: 160 },
    { title: '接收人', dataIndex: 'receiver', width: 80 },
    {
      title: '接收人是否确认', dataIndex: 'receiverConfirmed', width: 130,
      render: (v: string) => <Tag color={yesNoColor[v] || 'default'}>{v || '-'}</Tag>,
    },
    { title: '客户更新时间', dataIndex: 'customerUpdateTime', width: 120 },
    {
      title: '备注', dataIndex: 'remark', width: 220, ellipsis: true,
      render: (v: string) => v || '-',
    },
    {
      title: '目前进度', dataIndex: 'progress', width: 260,
      render: (_: any, record: any) => {
        const historyBlock = record.progress ? (
          <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 4, borderRadius: 4, maxHeight: 80, overflow: 'auto', fontSize: 12, marginBottom: record.status === '待提交' && canEditRow(record) ? 4 : 0 }}>
            {record.progress}
          </div>
        ) : null;
        if (record.status !== '待提交' || !canEditRow(record)) return historyBlock || '-';
        return (
          <>
            {historyBlock}
            <TextArea size="small" rows={2} maxLength={2000}
              value={editingProgress[record.id] ?? ''}
              onChange={(e) => setEditingProgress(prev => ({ ...prev, [record.id]: e.target.value }))}
              placeholder="请输入本次进度说明" style={{ fontSize: 12 }} />
          </>
        );
      },
    },
    {
      title: '领导批注', dataIndex: 'leaderNote', width: 220,
      render: (_: any, record: any) => (
        record.leaderNote ? (
          <div style={{ whiteSpace: 'pre-wrap', maxHeight: 80, overflow: 'auto', fontSize: 12 }}>{record.leaderNote}</div>
        ) : '-'
      ),
    },
    {
      title: '状态', dataIndex: 'status', width: 80,
      render: (v: string) => {
        const tag = statusTagMap[v] || { color: 'default', text: v };
        return <Tag color={tag.color}>{tag.text}</Tag>;
      },
    },
    {
      title: '操作', width: 120, fixed: 'right',
      render: (_: any, record: any) => (
        <div className="semi-contract-row-actions">
          {canEditRow(record) && record.status === '待提交' && (
            <Button theme="borderless" size="small" type="primary" onClick={() => handleSubmitProgress(record)}>提交</Button>
          )}
          {canNote && !isDelegatedRow(record) && record.status === '已提交' && (
            <Button theme="borderless" size="small" type="primary" onClick={() => handleOpenNote(record)}>处理</Button>
          )}
        </div>
      ),
    },
  ];

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 140;

  const resizableCols = columns.map((col: any) => {
    const key = col.dataIndex || col.key;
    if (!key || !colWidths[key]) return col;
    return {
      ...col,
      width: colWidths[key],
      onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }),
    };
  });
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_patch_anomaly_freeze_columns', resizableCols);

  return (
    <SemiDataPage>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="客户名称" name="customerName">
            <Input
              placeholder="请输入客户名称"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter value={filters.manager} options={managers} onChange={(value) => setFilters((prev) => ({ ...prev, manager: value || undefined }))} />
          </SemiFilterItem>
          <SemiFilterItem label="异常类别" name="anomalyCategory">
            <Select
              placeholder="全部"
              showClear
              value={filters.anomalyCategory}
              onChange={(value) => setFilters((prev) => ({ ...prev, anomalyCategory: normalizeSemiValue(value), anomalyDetail: undefined }))}
              optionList={['一类', '二类'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="具体分类" name="anomalyDetail">
            <Select
              placeholder="全部"
              showClear
              value={filters.anomalyDetail}
              onChange={(value) => setFilters((prev) => ({ ...prev, anomalyDetail: normalizeSemiValue(value) }))}
              optionList={[
                ...(filters.anomalyCategory
                  ? filterValues(filters.anomalyCategory).flatMap(category => ANOMALY_DETAIL_MAP[category] || [])
                  : Object.values(ANOMALY_DETAIL_MAP).flat()),
                '未分类',
              ].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <Button theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</Button>
              <Button theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</Button>
              <Button theme="light" type="secondary" loading={loading} onClick={handleGenerate}>生成异常</Button>
              <Button theme="solid" type="primary" disabled={!selectedRowKeys.length} onClick={handleBatchSubmit}>批量处理</Button>
            </>
          }
          freeze={
            <ColumnFreezeControl
              options={freezeOptions}
              value={draftFrozenColumnKeys}
              appliedCount={frozenColumnKeys.length}
              onChange={setDraftFrozenColumnKeys}
              onConfirm={confirmFrozenColumns}
            />
          }
        />
      </SemiStickyFilter>

      <SemiTableCard>
        <FreezableTable<any> recordSort={sorting}
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={resizableCols}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          rowClassName={highlightRowClassName}
          rowSelection={{
            selectedRowKeys,
            onChange: (keys: React.Key[]) => setSelectedRowKeys(keys || []),
            getCheckboxProps: (record: any) => ({ disabled: !(record.status === '待提交' && canEditRow(record)) }),
          }}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (p, s) => { setPageNum(p); setPageSize(s); },
          }}
        />
      </SemiTableCard>

      <Modal title="领导处理" open={noteModalVisible} onCancel={() => setNoteModalVisible(false)}
        footer={[
          <AntButton key="cancel" onClick={() => setNoteModalVisible(false)}>取消</AntButton>,
          <AntButton key="dispatch" type="primary" icon={<IconSend />} onClick={handleNoteAndDispatch}>批注并下发</AntButton>,
        ]}
        destroyOnClose width={640}
      >
        <div style={{ marginBottom: 8 }}>
          <strong>客户：</strong>{noteModalRecord?.customerName}
          <span style={{ marginLeft: 16 }}><strong>产品：</strong>{noteModalRecord?.productModule}</span>
          <span style={{ marginLeft: 16 }}><strong>补丁版本：</strong>{noteModalRecord?.patchVersion}</span>
        </div>
        <div style={{ marginBottom: 8 }}>
          <strong>目前进度历史：</strong>
          <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 8, borderRadius: 4, maxHeight: 150, overflow: 'auto', fontSize: 12 }}>
            {noteModalRecord?.progress || '暂无'}
          </div>
        </div>
        {noteModalRecord?.leaderNote && (
          <div style={{ marginBottom: 8 }}>
            <strong>批注历史：</strong>
            <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 8, borderRadius: 4, maxHeight: 150, overflow: 'auto', fontSize: 12 }}>
              {noteModalRecord.leaderNote}
            </div>
          </div>
        )}
        <div>
          <strong>本次批注：</strong>
          <TextArea rows={4} maxLength={2000} value={noteText}
            onChange={(e) => setNoteText(e.target.value)}
            placeholder="请输入批注内容（最多2000字）" />
        </div>
      </Modal>
    </SemiDataPage>
  );
}
