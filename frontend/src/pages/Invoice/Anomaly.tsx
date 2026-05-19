import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Select as AntSelect, Button as AntButton, Tag, Modal, Tooltip } from '../../components/SemiAntCompat';
import { IconSearch, IconStop, IconSend, IconExport } from '@douyinfe/semi-icons';
import { Button, Input, Select } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import { listInvoiceAnomalies, submitInvoiceProgress, submitInvoiceNote, concludeInvoiceAnomaly, dispatchInvoiceAnomaly, generateInvoiceAnomalies, exportInvoiceAnomalies } from '../../api/invoiceAnomaly';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission } from '../../contexts/PermissionContext';
import { useHighlightRow } from '../../hooks/useHighlightRow';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import ImeSafeTextarea from '../../components/ImeSafeTextarea';
import {
  normalizeSemiValue,
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';

const defaultWidths: Record<string, number> = {
  paymentType: 100, focus: 90, anomalyCategory: 110, anomalyDetail: 220,
  invoiceDueDate: 120, customerName: 130, contractNo: 140, contractName: 140,
  contractAmount: 120, paymentRound: 130, paymentCondition: 130,
  amount: 120, responsible: 100, progress: 260, leaderNote: 220, status: 80,
};

type InvoiceAnomalyFilterState = {
  customerName: string;
  manager?: string;
  anomalyCategory?: string;
};

const initialFilters: InvoiceAnomalyFilterState = {
  customerName: '',
  manager: undefined,
  anomalyCategory: undefined,
};

const ANOMALY_DETAIL_MAP: Record<string, string[]> = {
  '一类': ['已超期且未开出发票', '变更次数≥3次', '变更累计天数≥180天'],
  '二类': ['到期前一周且需要变更开票', '已超期但实际是系统问题导致'],
};

const levelColorMap: Record<string, string> = { '一类': 'red', '二类': 'orange' };
const focusColorMap: Record<string, string> = { '已超期': 'red', '2周': 'volcano', '4周': 'orange', '6周': 'gold', '6周以上': 'green' };
const statusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '已提交': { color: 'processing', text: '已提交' },
};

export default function InvoiceAnomaly() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [filters, setFilters] = useState<InvoiceAnomalyFilterState>(initialFilters);
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const { isLeader } = usePermission();

  useEffect(() => {
    getVisibleManagers().then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);

  const [editingProgress, setEditingProgress] = useState<Record<number, string>>({});
  const [editingCategory, setEditingCategory] = useState<Record<number, string>>({});
  const [editingDetail, setEditingDetail] = useState<Record<number, string>>({});

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_invoice_anomaly_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  const [noteModalVisible, setNoteModalVisible] = useState(false);
  const [noteModalRecord, setNoteModalRecord] = useState<any>(null);
  const [noteText, setNoteText] = useState('');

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
      const tableBody = (tableWrap.querySelector('.ant-table-body') || tableWrap.querySelector('.ant-table-content')) as HTMLElement | null;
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
        localStorage.setItem('crm_invoice_anomaly_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const canProgress = true;
  const canNote = isLeader;

  const fetchData = useCallback(async (page?: number, size?: number) => {
    setLoading(true);
    try {
      const params: Record<string, any> = {
        customerName: filters.customerName.trim() || undefined,
        anomalyCategory: filters.anomalyCategory,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      if (filters.manager) params['params[dataScope]'] = `user:${filters.manager}`;
      const res = await listInvoiceAnomalies(params);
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
    } finally { setLoading(false); }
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
    await submitInvoiceProgress({ id: record.id, anomalyCategory: category, anomalyDetail: detail, progress: progress.trim() });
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
      customerName: filters.customerName.trim() || undefined,
      anomalyCategory: filters.anomalyCategory,
    };
    if (filters.manager) params['params[dataScope]'] = `user:${filters.manager}`;
    const blob = await exportInvoiceAnomalies(params);
    triggerDownload(blob as unknown as Blob, '开票异常数据.xlsx');
  };

  const handleGenerate = async () => {
    setLoading(true);
    try { await generateInvoiceAnomalies(); message.success('开票异常记录生成完成'); fetchData(); }
    finally { setLoading(false); }
  };

  const handleOpenNote = (record: any) => {
    setNoteModalRecord(record);
    setNoteText('');
    setNoteModalVisible(true);
  };

  const handleNoteAndConclude = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await submitInvoiceNote({ id: noteModalRecord.id, leaderNote: noteText.trim() });
    await concludeInvoiceAnomaly(noteModalRecord.id);
    message.success('已批注并办结');
    setNoteModalVisible(false);
    fetchData();
  };

  const handleNoteAndDispatch = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await dispatchInvoiceAnomaly(noteModalRecord.id, noteText.trim());
    message.success('已批注并下发');
    setNoteModalVisible(false);
    fetchData();
  };

  const handleCategoryChange = (recordId: number, value: string) => {
    setEditingCategory(prev => ({ ...prev, [recordId]: value }));
    setEditingDetail(prev => ({ ...prev, [recordId]: '' }));
  };

  const baseCols: ColumnsType<any> = [
    { title: '款项类型', dataIndex: 'paymentType', width: colWidths.paymentType, fixed: 'left' },
    {
      title: '关注标识', dataIndex: 'focus', width: colWidths.focus,
      render: (v: string) => <Tag color={focusColorMap[v] || 'default'}>{v || '-'}</Tag>,
    },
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
            {['一类', '二类'].map(c => <AntSelect.Option key={c} value={c}>{c}</AntSelect.Option>)}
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
          <AntSelect size="small" style={{ width: 200 }} value={editingDetail[record.id] || undefined}
            placeholder={category ? '选择明细' : '请先选类别'} disabled={!category}
            onChange={(v) => setEditingDetail(prev => ({ ...prev, [record.id]: v }))}>
            {options.map(o => <AntSelect.Option key={o} value={o}>{o}</AntSelect.Option>)}
          </AntSelect>
        );
      },
    },
    {
      title: '应开票时间', dataIndex: 'invoiceDueDate', width: colWidths.invoiceDueDate,
      sorter: (a, b) => (a.invoiceDueDate || '').localeCompare(b.invoiceDueDate || ''),
    },
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName, ellipsis: true },
    { title: '合同编号', dataIndex: 'contractNo', width: colWidths.contractNo },
    { title: '合同名称', dataIndex: 'contractName', width: colWidths.contractName, ellipsis: true },
    {
      title: '合同金额', dataIndex: 'contractAmount', width: colWidths.contractAmount, align: 'right',
      render: (v: number) => v != null ? Number(v).toLocaleString() : '-',
    },
    { title: '回款笔次', dataIndex: 'paymentRound', width: colWidths.paymentRound },
    { title: '支付条件', dataIndex: 'paymentCondition', width: colWidths.paymentCondition, ellipsis: true },
    {
      title: '应付金额', dataIndex: 'amount', width: colWidths.amount, align: 'right',
      render: (v: number) => v != null ? Number(v).toLocaleString() : '-',
    },
    { title: '开票责任人', dataIndex: 'responsible', width: colWidths.responsible },
    {
      title: '目前进度', dataIndex: 'progress', width: colWidths.progress,
      render: (_: any, record: any) => {
        const historyBlock = record.progress ? (
          <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 4, borderRadius: 4, maxHeight: 80, overflow: 'auto', fontSize: 12, marginBottom: record.status === '待提交' && canProgress ? 4 : 0 }}>
            {record.progress}
          </div>
        ) : null;
        if (record.status !== '待提交' || !canProgress) return historyBlock || '-';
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
          <div style={{ whiteSpace: 'pre-wrap', maxHeight: 80, overflow: 'auto', fontSize: 12 }}>{record.leaderNote}</div>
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
            <Button theme="borderless" size="small" type="primary" onClick={() => handleSubmitProgress(record)}>提交</Button>
          )}
          {canNote && record.status === '已提交' && (
            <Button theme="borderless" size="small" type="primary" onClick={() => handleOpenNote(record)}>处理</Button>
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
  } = useColumnFreeze<any>('crm_invoice_anomaly_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 120;

  return (
    <SemiDataPage>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="客户名称">
            <Input
              placeholder="请输入客户名称"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <Select
              placeholder="全部"
              showClear
              filter
              value={filters.manager}
              onChange={(value) => setFilters((prev) => ({ ...prev, manager: normalizeSemiValue(value) }))}
              optionList={managers.map((m) => ({ value: String(m.userId), label: m.nickName }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="异常类别">
            <Select
              placeholder="全部"
              showClear
              value={filters.anomalyCategory}
              onChange={(value) => setFilters((prev) => ({ ...prev, anomalyCategory: normalizeSemiValue(value) }))}
              optionList={['一类', '二类'].map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>

        <SemiToolbar
          actions={
            <>
              <Button theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</Button>
              <Button theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</Button>
              <Button theme="light" type="secondary" loading={loading} onClick={handleGenerate}>生成异常</Button>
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
          <AntButton key="dispatch" icon={<IconSend />} onClick={handleNoteAndDispatch}>批注并下发</AntButton>,
          <AntButton key="conclude" type="primary" danger icon={<IconStop />} onClick={handleNoteAndConclude}>批注并办结</AntButton>,
        ]}
        destroyOnClose width={640}
      >
        <div style={{ marginBottom: 8 }}>
          <strong>客户：</strong>{noteModalRecord?.customerName}
          <span style={{ marginLeft: 16 }}><strong>合同编号：</strong>{noteModalRecord?.contractNo}</span>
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
    </SemiDataPage>
  );
}
