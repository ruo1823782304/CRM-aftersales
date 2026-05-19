import React, { useState, useEffect, useCallback, useRef, useMemo } from 'react';
import { App, Select as AntSelect, Button as AntButton, Tag, Modal, Tooltip } from '../../components/SemiAntCompat';
import { IconSearch, IconStop, IconSend, IconExport } from '@douyinfe/semi-icons';
import { Button, Card, Input, Select } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import { listAnomalies, submitProgress, submitNote, concludeAnomaly, dispatchAnomaly, generateAnomalies, exportContractAnomalies } from '../../api/contractAnomaly';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission } from '../../contexts/PermissionContext';
import { useHighlightRow } from '../../hooks/useHighlightRow';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import ImeSafeTextarea from '../../components/ImeSafeTextarea';

const defaultWidths: Record<string, number> = {
  focus: 90, responsible: 90, customerName: 130, productMode: 110,
  anomalyCategory: 110, anomalyDetail: 200, signDate: 120,
  estimatedAmount: 120, actualAmount: 120, diffAmount: 110,
  maintainStart: 120, maintainEnd: 120, progress: 260, leaderNote: 220, status: 80,
};

type ContractAnomalyFilterState = {
  customerName: string;
  manager?: string;
  anomalyCategory?: string;
  focus?: string;
};

const initialFilters: ContractAnomalyFilterState = {
  customerName: '',
  manager: undefined,
  anomalyCategory: undefined,
  focus: undefined,
};

const LAYOUT_HEADER_HEIGHT = 64;
const LAYOUT_CONTENT_VERTICAL_PADDING = 40;
const CONTRACT_TABLE_TOP_SCROLL_HEIGHT = 12;
const CONTRACT_TABLE_HEADER_HEIGHT = 44;
const CONTRACT_TABLE_PAGINATION_HEIGHT = 40;
const CONTRACT_CONTENT_BOTTOM_GAP = 0;
const CONTRACT_TABLE_MIN_BODY_HEIGHT = 320;
const CONTRACT_TABLE_STATIC_HEIGHT =
  LAYOUT_HEADER_HEIGHT +
  LAYOUT_CONTENT_VERTICAL_PADDING +
  CONTRACT_TABLE_TOP_SCROLL_HEIGHT +
  CONTRACT_TABLE_HEADER_HEIGHT +
  CONTRACT_TABLE_PAGINATION_HEIGHT +
  CONTRACT_CONTENT_BOTTOM_GAP;

const focusOptions = ['已超期', '2周', '4周', '6周', '60天内', '90天内', '大于90天', '已完成'];

const normalizeStringValue = (value: unknown) => {
  if (value == null || value === '') return undefined;
  return String(value);
};

const ANOMALY_DETAIL_MAP: Record<string, string[]> = {
  '一类': ['不能应签尽签', '超期2个月未签署', '实际签署金额低于预测金额', '预售已到期'],
  '二类': ['已超期但未超过2个月', '实际签署金额低于预测金额但存在理由', '没有按照90/60/30/0期限跟进且提醒后第二周仍未完成'],
  '三类': ['没有按照90/60/30/0的期限跟进新签任务', '已超期但客户流程较长已签署预售'],
};

const levelColorMap: Record<string, string> = { '一类': 'red', '二类': 'orange', '三类': 'gold' };
const focusColorMap: Record<string, string> = { '已超期': 'red', '2周': 'volcano', '4周': 'orange', '6周': 'gold' };
const statusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '已提交': { color: 'processing', text: '已提交' },
};

export default function ContractAnomaly() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [filters, setFilters] = useState<ContractAnomalyFilterState>(initialFilters);
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const { isLeader } = usePermission();

  useEffect(() => {
    getVisibleManagers().then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);

  // 行内编辑状态
  const [editingProgress, setEditingProgress] = useState<Record<number, string>>({});
  const [editingCategory, setEditingCategory] = useState<Record<number, string>>({});
  const [editingDetail, setEditingDetail] = useState<Record<number, string>>({});

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_contract_anomaly_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  const handleResize = useCallback(
    (key: string) => (_: any, { size }: { size: { width: number } }) => {
      setColWidths((prev) => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_contract_anomaly_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  // 领导操作弹窗
  const [noteModalVisible, setNoteModalVisible] = useState(false);
  const [noteModalRecord, setNoteModalRecord] = useState<any>(null);
  const [noteText, setNoteText] = useState('');

  const canProgress = true;
  const canNote = isLeader;

  const fetchData = useCallback(async (page?: number, size?: number) => {
    setLoading(true);
    try {
      const params: Record<string, any> = {
        customerName: filters.customerName || undefined,
        anomalyCategory: filters.anomalyCategory || undefined,
        focus: filters.focus || undefined,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      if (filters.manager) params['params[dataScope]'] = `user:${filters.manager}`;
      const res = await listAnomalies(params);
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
    } finally {
      setLoading(false);
    }
  }, [filters, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [pageNum, pageSize]);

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

  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
    URL.revokeObjectURL(url);
  };

  const handleExport = async () => {
    const params: Record<string, any> = {
      customerName: filters.customerName || undefined,
      anomalyCategory: filters.anomalyCategory || undefined,
      focus: filters.focus || undefined,
    };
    if (filters.manager) params['params[dataScope]'] = `user:${filters.manager}`;
    const blob = await exportContractAnomalies(params);
    triggerDownload(blob as unknown as Blob, '新签异常数据.xlsx');
  };

  const handleGenerate = async () => {
    setLoading(true);
    try { await generateAnomalies(); message.success('异常记录生成完成'); fetchData(); }
    finally { setLoading(false); }
  };

  const handleOpenNote = (record: any) => {
    setNoteModalRecord(record);
    setNoteText('');
    setNoteModalVisible(true);
  };

  const handleNoteAndConclude = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await submitNote({ id: noteModalRecord.id, leaderNote: noteText.trim() });
    await concludeAnomaly(noteModalRecord.id);
    message.success('已批注并办结');
    setNoteModalVisible(false);
    fetchData();
  };

  const handleNoteAndDispatch = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await dispatchAnomaly(noteModalRecord.id, noteText.trim());
    message.success('已批注并下发');
    setNoteModalVisible(false);
    fetchData();
  };

  const handleCategoryChange = (recordId: number, value: string) => {
    setEditingCategory(prev => ({ ...prev, [recordId]: value }));
    setEditingDetail(prev => ({ ...prev, [recordId]: '' }));
  };

  const baseCols: ColumnsType<any> = [
    {
      title: '关注标识', dataIndex: 'focus', width: colWidths.focus, fixed: 'left',
      render: (v: string) => <Tag color={focusColorMap[v] || 'default'}>{v || '-'}</Tag>,
    },
    { title: '客户经理', dataIndex: 'responsible', width: colWidths.responsible },
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName, ellipsis: true },
    { title: '产品模块', dataIndex: 'productMode', width: colWidths.productMode },
    {
      title: '异常类别', dataIndex: 'anomalyCategory', width: colWidths.anomalyCategory,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canProgress) {
          const v = record.anomalyCategory;
          return v ? <Tag color={levelColorMap[v] || 'default'}>{v}</Tag> : '-';
        }
        return (
          <AntSelect size="small" style={{ width: 90 }} value={editingCategory[record.id] || undefined}
            placeholder="选择" onChange={(v) => handleCategoryChange(record.id, v)}>
            {['一类', '二类', '三类'].map(c => <AntSelect.Option key={c} value={c}>{c}</AntSelect.Option>)}
          </AntSelect>
        );
      },
    },
    {
      title: '异常明细', dataIndex: 'anomalyDetail', width: colWidths.anomalyDetail,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canProgress) {
          return <Tooltip title={record.anomalyDetail}><span>{record.anomalyDetail || '-'}</span></Tooltip>;
        }
        const category = editingCategory[record.id];
        const options = category ? (ANOMALY_DETAIL_MAP[category] || []) : [];
        return (
          <AntSelect size="small" style={{ width: 180 }} value={editingDetail[record.id] || undefined}
            placeholder={category ? '选择明细' : '请先选类别'} disabled={!category}
            onChange={(v) => setEditingDetail(prev => ({ ...prev, [record.id]: v }))}>
            {options.map(o => <AntSelect.Option key={o} value={o}>{o}</AntSelect.Option>)}
          </AntSelect>
        );
      },
    },
    {
      title: '预计签署时间', dataIndex: 'signDate', width: colWidths.signDate,
      sorter: (a, b) => (a.signDate || '').localeCompare(b.signDate || ''),
    },
    {
      title: '预计维护金额', dataIndex: 'estimatedAmount', width: colWidths.estimatedAmount, align: 'right',
      render: (v: number) => v != null ? Number(v).toLocaleString() : '-',
    },
    {
      title: '实际签署金额', dataIndex: 'actualAmount', width: colWidths.actualAmount, align: 'right',
      render: (v: number) => v != null ? Number(v).toLocaleString() : '-',
    },
    {
      title: '差异金额', dataIndex: 'diffAmount', width: colWidths.diffAmount, align: 'right',
      render: (v: number) => v != null ? (
        <span style={{ color: v < 0 ? '#FF4D4F' : '#52C41A' }}>{Number(v).toLocaleString()}</span>
      ) : '-',
    },
    { title: '维护开始时间', dataIndex: 'maintainStart', width: colWidths.maintainStart },
    { title: '维护结束时间', dataIndex: 'maintainEnd', width: colWidths.maintainEnd },
    {
      title: '目前进度', dataIndex: 'progress', width: colWidths.progress,
      render: (_: any, record: any) => {
        const historyBlock = record.progress ? (
          <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 4, borderRadius: 4, maxHeight: 80, overflow: 'auto', fontSize: 12, marginBottom: record.status === '待提交' && canProgress ? 4 : 0 }}>
            {record.progress}
          </div>
        ) : null;
        if (record.status !== '待提交' || !canProgress) {
          return historyBlock || '-';
        }
        return (
          <>
            {historyBlock}
            <ImeSafeTextarea rows={2} maxLength={2000}
              value={editingProgress[record.id] ?? ''}
              onChange={(value) => setEditingProgress(prev => ({ ...prev, [record.id]: value }))}
              placeholder="请输入本次进度说明" style={{ fontSize: 12 }} />
          </>
        );
      },
    },
    {
      title: '领导批注', dataIndex: 'leaderNote', width: colWidths.leaderNote,
      render: (_: any, record: any) => (
        record.leaderNote ? (
          <div style={{ whiteSpace: 'pre-wrap', maxHeight: 80, overflow: 'auto', fontSize: 12 }}>
            {record.leaderNote}
          </div>
        ) : '-'
      ),
    },
    {
      title: '状态', dataIndex: 'status', width: colWidths.status,
      render: (v: string) => {
        const tag = statusTagMap[v] || { color: 'default', text: v };
        return <Tag color={tag.color}>{tag.text}</Tag>;
      },
    },
    {
      title: '操作', width: 120, fixed: 'right',
      render: (_: any, record: any) => (
        <div className="semi-contract-row-actions">
          {canProgress && record.status === '待提交' && (
            <Button theme="borderless" size="small" type="primary" onClick={() => handleSubmitProgress(record)}>
              提交
            </Button>
          )}
          {canNote && record.status === '已提交' && (
            <Button theme="borderless" size="small" type="primary" onClick={() => handleOpenNote(record)}>
              处理
            </Button>
          )}
        </div>
      ),
    },
  ];

  const columns = baseCols.map((col: any) => {
    const key = col.dataIndex as string;
    if (!key || !colWidths[key]) return col;
    return { ...col, onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }) };
  });

  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_contract_anomaly_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 120;
  const tableBodyHeight = useMemo(
    () => `max(${CONTRACT_TABLE_MIN_BODY_HEIGHT}px, calc(100vh - ${searchBarH + CONTRACT_TABLE_STATIC_HEIGHT}px))`,
    [searchBarH]
  );

  return (
    <div className="semi-contract-page">
      <div ref={searchCardRef} className="semi-contract-sticky-search">
        <Card className="semi-contract-filter-card" shadows="hover">
          <div className="semi-contract-filter-grid">
            <label className="semi-contract-filter-item">
              <span>客户名称</span>
              <Input
                placeholder="请输入客户名称"
                showClear
                value={filters.customerName}
                onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
              />
            </label>
            <label className="semi-contract-filter-item">
              <span>客户经理</span>
              <Select
                placeholder="全部"
                showClear
                filter
                value={filters.manager}
                onChange={(value) => setFilters((prev) => ({ ...prev, manager: normalizeStringValue(value) }))}
                optionList={managers.map((m) => ({ value: String(m.userId), label: m.nickName }))}
              />
            </label>
            <label className="semi-contract-filter-item">
              <span>关注标识</span>
              <Select
                placeholder="全部"
                showClear
                value={filters.focus}
                onChange={(value) => setFilters((prev) => ({ ...prev, focus: normalizeStringValue(value) }))}
                optionList={focusOptions.map((value) => ({ label: value, value }))}
              />
            </label>
            <label className="semi-contract-filter-item">
              <span>异常类别</span>
              <Select
                placeholder="全部"
                showClear
                value={filters.anomalyCategory}
                onChange={(value) => setFilters((prev) => ({ ...prev, anomalyCategory: normalizeStringValue(value) }))}
                optionList={['一类', '二类', '三类'].map((value) => ({ label: value, value }))}
              />
            </label>
          </div>

          <div className="semi-contract-toolbar">
            <div className="semi-contract-action-group">
              <Button theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</Button>
              <Button theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</Button>
              <Button theme="light" type="secondary" loading={loading} onClick={handleGenerate}>生成异常</Button>
            </div>
            <div className="semi-contract-freeze-control">
              <ColumnFreezeControl
                options={freezeOptions}
                value={draftFrozenColumnKeys}
                appliedCount={frozenColumnKeys.length}
                onChange={setDraftFrozenColumnKeys}
                onConfirm={confirmFrozenColumns}
              />
            </div>
          </div>
        </Card>
      </div>

      <Card className="semi-contract-table-card" shadows="hover">
        <FreezableTable<any>
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          rowClassName={highlightRowClassName}
          scrollX={totalWidth}
          topOffset={searchBarH}
          bodyHeight={tableBodyHeight}
          compactBottomArea
          className="contract-list-table"
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (p, s) => { setPageNum(p); setPageSize(s); },
          }}
        />
      </Card>

      {/* 领导处理弹窗：批注 + 办结/下发 */}
      <Modal
        title="领导处理"
        open={noteModalVisible}
        onCancel={() => setNoteModalVisible(false)}
        footer={[
          <AntButton key="cancel" onClick={() => setNoteModalVisible(false)}>取消</AntButton>,
          <AntButton key="dispatch" icon={<IconSend />} onClick={handleNoteAndDispatch}>批注并下发</AntButton>,
          <AntButton key="conclude" type="primary" danger icon={<IconStop />} onClick={handleNoteAndConclude}>批注并办结</AntButton>,
        ]}
        destroyOnClose width={640}
      >
        <div style={{ marginBottom: 8 }}>
          <strong>客户：</strong>{noteModalRecord?.customerName}
          <span style={{ marginLeft: 16 }}><strong>产品：</strong>{noteModalRecord?.productMode}</span>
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
          <ImeSafeTextarea rows={4} maxLength={2000} value={noteText}
            onChange={(value) => setNoteText(value)}
            placeholder="请输入批注内容（最多2000字）" />
        </div>
      </Modal>
    </div>
  );
}
