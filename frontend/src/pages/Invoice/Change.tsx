import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Input as AntInput, Button as AntButton, DatePicker as AntDatePicker, Tag, Modal, Tooltip } from '../../components/SemiAntCompat';
import { IconSearch, IconSend, IconExport, IconImport, IconDownload, IconDelete } from '@douyinfe/semi-icons';
import { Button, Input, Select } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import { listInvoiceChanges, submitInvoiceChange, dispatchInvoiceChange, generateInvoiceChanges, exportInvoiceChanges, importInvoiceChanges, downloadInvoiceChangeTemplate, deleteInvoiceChanges } from '../../api/invoiceChange';
import { usePermission } from '../../contexts/PermissionContext';
import { useHighlightRow } from '../../hooks/useHighlightRow';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';

const { TextArea } = AntInput;

/**
 * 变更原因输入单元格。
 * 非受控（defaultValue）+ ref 收集，避免每次按键触发整表重渲染打断中文输入法合成。
 */
function ReasonCell({ recordId, defaultValue, reasonRef }: {
  recordId: number;
  defaultValue: string;
  reasonRef: React.MutableRefObject<Record<number, string>>;
}) {
  return (
    <TextArea size="small" rows={2} maxLength={2000}
      defaultValue={defaultValue}
      onChange={(e: any) => { reasonRef.current[recordId] = e.target.value; }}
      placeholder="请输入变更原因" style={{ fontSize: 12 }} />
  );
}

const defaultWidths: Record<string, number> = {
  responsible: 100, customerName: 130, contractName: 140,
  changeRound: 120, changeAmount: 120, changeCount: 100,
  firstInvoiceTime: 130, currentTime: 130,
  changedTime: 140, cumulativeChangeTime: 130, changeReason: 200,
  approvalTime: 160, approvalResult: 220, status: 80,
};

const statusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '待审批': { color: 'processing', text: '待审批' },
  '已完结': { color: 'success', text: '已完结' },
  '已提交': { color: 'processing', text: '已提交' },
};

const statusOptions = [
  { label: '全部', value: '' },
  { label: '待提交', value: '待提交' },
  { label: '待审批', value: '待审批' },
  { label: '已完结', value: '已完结' },
];

type InvoiceChangeFilterState = {
  customerName: string;
  responsible: string;
  status: string;
};

const initialFilters: InvoiceChangeFilterState = {
  customerName: '',
  responsible: '',
  status: '',
};

export default function InvoiceChange() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [filters, setFilters] = useState<InvoiceChangeFilterState>(initialFilters);
  const { isLeader, roleLevel, loaded } = usePermission();

  const [editingChangedTime, setEditingChangedTime] = useState<Record<number, any>>({});
  // 变更原因用 ref 收集，避免按键触发整表重渲染（会打断中文输入法合成）
  const reasonRef = useRef<Record<number, string>>({});
  const [reloadKey, setReloadKey] = useState(0);

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const [noteModalVisible, setNoteModalVisible] = useState(false);
  const [noteModalRecord, setNoteModalRecord] = useState<any>(null);
  const [noteText, setNoteText] = useState('');
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_invoice_change_col_widths');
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
        localStorage.setItem('crm_invoice_change_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  // admin/sysadmin 拥有全部操作权限：既能提交又能审批
  const isAdmin = roleLevel === 'admin' || roleLevel === 'sysadmin';
  const canSubmit = !isLeader || isAdmin;
  const canApprove = isLeader;

  const fetchData = useCallback(async (page?: number, size?: number, statusOverride?: string) => {
    setLoading(true);
    try {
      const params = {
        customerName: filters.customerName.trim() || undefined,
        responsible: filters.responsible.trim() || undefined,
        status: (statusOverride !== undefined ? statusOverride : filters.status) || undefined,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      const res = await listInvoiceChanges(params);
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
      const ct: Record<number, any> = {};
      const cr: Record<number, string> = {};
      (res.rows || []).forEach((r: any) => {
        ct[r.id] = r.changedTime ? dayjs(r.changedTime) : null;
        cr[r.id] = r.changeReason || '';
      });
      setEditingChangedTime(ct);
      reasonRef.current = cr;
      setReloadKey(k => k + 1);
    } finally { setLoading(false); }
  }, [filters, pageNum, pageSize]);

  // 首屏按角色默认筛选：员工→待提交，组长→待审批，其余(含管理层)→全部
  const bootedRef = useRef(false);
  useEffect(() => {
    if (!loaded) return;
    if (!bootedRef.current) {
      bootedRef.current = true;
      const def = roleLevel === 'staff' ? '待提交' : roleLevel === 'team_lead' ? '待审批' : '';
      if (def) {
        setFilters((prev) => ({ ...prev, status: def }));
        fetchData(1, pageSize, def);
        return;
      }
    }
    fetchData();
  }, [loaded, pageNum, pageSize]);
  const handleSearch = () => { setPageNum(1); fetchData(1, pageSize); };

  const calcCumulative = (changedTime: any, firstTime: string | null) => {
    if (!changedTime || !firstTime) return '';
    const days = dayjs(changedTime).diff(dayjs(firstTime), 'day');
    return days + '天';
  };

  const handleSubmit = async (record: any) => {
    const changedTime = editingChangedTime[record.id];
    const reason = reasonRef.current[record.id];
    if (!changedTime) { message.warning('请先选择变更后时间'); return; }
    if (!reason || !reason.trim()) { message.warning('请先填写变更原因'); return; }
    await submitInvoiceChange({
      id: record.id,
      changedTime: dayjs(changedTime).format('YYYY-MM-DD'),
      cumulativeChangeTime: calcCumulative(changedTime, record.firstInvoiceTime),
      changeReason: reason.trim(),
    });
    message.success('提交成功');
    fetchData();
  };

  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？此操作不可恢复。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deleteInvoiceChanges(ids).then(() => {
          message.success('删除完成');
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
    URL.revokeObjectURL(url);
  };

  const handleExport = async () => {
    const params = {
      customerName: filters.customerName.trim() || undefined,
      responsible: filters.responsible.trim() || undefined,
      status: filters.status || undefined,
    };
    const blob = await exportInvoiceChanges(params);
    triggerDownload(blob as unknown as Blob, '开票变更数据.xlsx');
  };

  const handleGenerate = async () => {
    setLoading(true);
    try { await generateInvoiceChanges(); message.success('开票变更记录生成完成'); fetchData(); }
    finally { setLoading(false); }
  };

  const handleTemplateExport = async () => {
    const blob = await downloadInvoiceChangeTemplate();
    triggerDownload(blob as unknown as Blob, '开票变更导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const formData = new FormData();
    formData.append('file', file);
    e.target.value = '';
    try {
      const res = await importInvoiceChanges(formData);
      const cnt = res?.data?.successCount ?? 0;
      message.success(`导入完成，成功 ${cnt} 条`);
      fetchData();
    } catch (err: any) {
      message.error(err?.response?.data?.msg || '导入失败，请检查文件格式后重试');
    }
  };

  const handleOpenNote = (record: any) => {
    setNoteModalRecord(record);
    setNoteText('');
    setNoteModalVisible(true);
  };

  const handleNoteAndDispatch = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写审批结果'); return; }
    await dispatchInvoiceChange(noteModalRecord.id, noteText.trim());
    message.success('已审批并下发');
    setNoteModalVisible(false);
    fetchData();
  };

  const baseCols: ColumnsType<any> = [
    { title: '客户经理', dataIndex: 'responsible', width: colWidths.responsible, fixed: 'left' },
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName, ellipsis: true },
    { title: '合同名称', dataIndex: 'contractName', width: colWidths.contractName, ellipsis: true },
    { title: '变更笔次', dataIndex: 'changeRound', width: colWidths.changeRound },
    {
      title: '变更金额', dataIndex: 'changeAmount', width: colWidths.changeAmount, align: 'right',
      render: (v: number) => v != null ? Number(v).toLocaleString() : '-',
    },
    { title: '变更次数', dataIndex: 'changeCount', width: colWidths.changeCount, align: 'center' },
    { title: '第一次应开票时间', dataIndex: 'firstInvoiceTime', width: colWidths.firstInvoiceTime },
    { title: '当前系统时间', dataIndex: 'currentTime', width: colWidths.currentTime },
    {
      title: '变更后时间', dataIndex: 'changedTime', width: colWidths.changedTime,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canSubmit) return record.changedTime || '-';
        return (
          <AntDatePicker size="small" style={{ width: 130 }}
            value={editingChangedTime[record.id] || null}
            onChange={(v: any) => setEditingChangedTime(prev => ({ ...prev, [record.id]: v }))} />
        );
      },
    },
    {
      title: '累计变更时间', dataIndex: 'cumulativeChangeTime', width: colWidths.cumulativeChangeTime,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canSubmit) return record.cumulativeChangeTime || '-';
        const ct = editingChangedTime[record.id];
        return ct ? calcCumulative(ct, record.firstInvoiceTime) : (record.cumulativeChangeTime || '-');
      },
    },
    {
      title: '变更原因', dataIndex: 'changeReason', width: colWidths.changeReason,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canSubmit) {
          return record.changeReason ? <Tooltip title={record.changeReason}><span>{record.changeReason}</span></Tooltip> : '-';
        }
        return (
          <ReasonCell key={`${record.id}:${reloadKey}`} recordId={record.id}
            defaultValue={reasonRef.current[record.id] ?? ''} reasonRef={reasonRef} />
        );
      },
    },
    { title: '审批时间', dataIndex: 'approvalTime', width: colWidths.approvalTime },
    {
      title: '审批结果', dataIndex: 'approvalResult', width: colWidths.approvalResult,
      render: (_: any, record: any) => (
        record.approvalResult ? (
          <div style={{ whiteSpace: 'pre-wrap', maxHeight: 80, overflow: 'auto', fontSize: 12 }}>{record.approvalResult}</div>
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
          {canSubmit && record.status === '待提交' && (
            <Button theme="borderless" size="small" type="primary" onClick={() => handleSubmit(record)}>提交</Button>
          )}
          {canApprove && record.status === '待审批' && (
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
  } = useColumnFreeze<any>('crm_invoice_change_freeze_columns', columns);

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
            <Input
              placeholder="请输入客户经理"
              showClear
              value={filters.responsible}
              onChange={(value) => setFilters((prev) => ({ ...prev, responsible: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="审批状态">
            <Select
              style={{ width: '100%' }}
              optionList={statusOptions}
              value={filters.status}
              onChange={(value) => setFilters((prev) => ({ ...prev, status: (value as string) ?? '' }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <Button theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</Button>
              <Button theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</Button>
              <Button theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板下载</Button>
              <Button theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>导入</Button>
              <Button theme="light" type="secondary" loading={loading} onClick={handleGenerate}>生成变更</Button>
              {isAdmin && <Button theme="light" type="danger" icon={<IconDelete />} onClick={handleDelete} disabled={!selectedRowKeys.length}>删除</Button>}
              <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />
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
          {...(isAdmin ? { rowSelection: {
            selectedRowKeys,
            onChange: setSelectedRowKeys,
          } } : {})}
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

      <Modal title="领导审批" open={noteModalVisible} onCancel={() => setNoteModalVisible(false)}
        footer={[
          <AntButton key="cancel" onClick={() => setNoteModalVisible(false)}>取消</AntButton>,
          <AntButton key="dispatch" type="primary" icon={<IconSend />} onClick={handleNoteAndDispatch}>审批并下发</AntButton>,
        ]}
        destroyOnClose width={640}
      >
        <div style={{ marginBottom: 8 }}>
          <strong>客户：</strong>{noteModalRecord?.customerName}
          <span style={{ marginLeft: 16 }}><strong>合同名称：</strong>{noteModalRecord?.contractName}</span>
        </div>
        <div style={{ marginBottom: 8 }}>
          <strong>变更笔次：</strong>{noteModalRecord?.changeRound}
          <span style={{ marginLeft: 16 }}><strong>变更金额：</strong>{noteModalRecord?.changeAmount != null ? Number(noteModalRecord.changeAmount).toLocaleString() : '-'}</span>
        </div>
        <div style={{ marginBottom: 8 }}>
          <strong>变更后时间：</strong>{noteModalRecord?.changedTime || '-'}
          <span style={{ marginLeft: 16 }}><strong>累计变更时间：</strong>{noteModalRecord?.cumulativeChangeTime || '-'}</span>
        </div>
        <div style={{ marginBottom: 8 }}>
          <strong>变更原因：</strong>
          <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 8, borderRadius: 4, maxHeight: 100, overflow: 'auto', fontSize: 12 }}>
            {noteModalRecord?.changeReason || '暂无'}
          </div>
        </div>
        {noteModalRecord?.approvalResult && (
          <div style={{ marginBottom: 8 }}>
            <strong>审批历史：</strong>
            <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 8, borderRadius: 4, maxHeight: 150, overflow: 'auto', fontSize: 12 }}>
              {noteModalRecord.approvalResult}
            </div>
          </div>
        )}
        <div>
          <strong>本次审批结果：</strong>
          <TextArea rows={4} maxLength={2000} value={noteText}
            onChange={(e) => setNoteText(e.target.value)}
            placeholder="请输入审批结果（最多2000字）" />
        </div>
      </Modal>
    </SemiDataPage>
  );
}
