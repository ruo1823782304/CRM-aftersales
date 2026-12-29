import ManagerFilter from '../../components/ManagerFilter';
import { showImportError } from '../../utils/importError';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Input as AntInput, Button as AntButton, DatePicker as AntDatePicker, Tag, Modal, Tooltip } from '../../components/SemiAntCompat';
import { IconSearch, IconSend, IconExport, IconImport, IconDownload, IconDelete } from '@douyinfe/semi-icons';
import { Button, Input, Select } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import ChangeReasonEditor from '../../components/ChangeReasonEditor';
import { listSigningChanges, saveSigningChange, submitSigningChange, dispatchSigningChange, generateSigningChanges, exportSigningChanges, importSigningChanges, downloadSigningChangeTemplate, deleteSigningChanges } from '../../api/signingChange';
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

const defaultWidths: Record<string, number> = {
  responsible: 100, customerName: 130, leadName: 140,
  leadNumber: 120, changeType: 115, changeAmount: 120, changeCount: 100,
  firstSigningTime: 130, currentTime: 130,
  changedTime: 140, cumulativeChangeTime: 130, changeReason: 300,
  approvalTime: 160, approverName: 100, approvalMethod: 120,
  approvalResult: 220, approvalConclusion: 100, status: 80,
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

type SigningChangeFilterState = {
  customerName: string;
  responsible: string;
  status?: string;
};

const initialFilters: SigningChangeFilterState = {
  customerName: '',
  responsible: '',
  status: undefined,
};

export default function SigningChange() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [filters, setFilters] = useState<SigningChangeFilterState>(initialFilters);
  const { roleLevel, loaded } = usePermission();
  const status = filters.status ?? '';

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
  const [approvalConclusion, setApprovalConclusion] = useState<'' | '通过' | '不通过'>('');
  const [noteText, setNoteText] = useState('');
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_signing_change_col_widths');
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
        localStorage.setItem('crm_signing_change_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const isAdmin = ['admin', 'sysadmin', 'data_entry'].includes(roleLevel);

  const fetchData = useCallback(async (page?: number, size?: number) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    try {
      const params = { ...sorting.query,
        customerName: filters.customerName.trim() || undefined,
        'params[dataScope]': filters.responsible ? `user:${filters.responsible}` : undefined,
        status: status || undefined,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      const res = await listSigningChanges(params);
      if (!isCurrent()) return;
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
    } catch { /* Request errors are reported by the shared client. */ } finally { if (isCurrent()) setLoading(false); }
  }, [sorting.query, sorting.beginRequest, filters, status, pageNum, pageSize]);

  useEffect(() => { if (loaded) fetchData(); }, [loaded, pageNum, pageSize, sorting.query]);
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
    await submitSigningChange({
      id: record.id,
      changedTime: dayjs(changedTime).format('YYYY-MM-DD'),
      cumulativeChangeTime: calcCumulative(changedTime, record.firstSigningTime),
      changeReason: reason.trim(),
    });
    message.success('提交成功');
    fetchData();
  };

  const handleSave = async (record: any) => {
    const changedTime = editingChangedTime[record.id];
    const reason = reasonRef.current[record.id] || '';
    await saveSigningChange({
      id: record.id,
      changedTime: changedTime ? dayjs(changedTime).format('YYYY-MM-DD') : '',
      cumulativeChangeTime: changedTime ? calcCumulative(changedTime, record.firstSigningTime) : (record.cumulativeChangeTime || ''),
      changeReason: reason.trim(),
    });
    message.success('保存成功');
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
        return deleteSigningChanges(ids).then(() => {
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
      ids: selectedRowKeys.length ? selectedRowKeys.join(',') : undefined,
      customerName: filters.customerName.trim() || undefined,
      'params[dataScope]': filters.responsible ? `user:${filters.responsible}` : undefined,
      status: status || undefined,
    };
    const blob = await exportSigningChanges(params);
    triggerDownload(blob as unknown as Blob, '线索变更数据.xlsx');
  };

  const handleGenerate = async () => {
    setLoading(true);
    try { const res = await generateSigningChanges(); message.success(res.msg); fetchData(); }
    finally { setLoading(false); }
  };

  const handleTemplateExport = async () => {
    const blob = await downloadSigningChangeTemplate();
    triggerDownload(blob as unknown as Blob, '线索变更导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const formData = new FormData();
    formData.append('file', file);
    e.target.value = '';
    try {
      const res = await importSigningChanges(formData);
      const cnt = res?.data?.successCount ?? 0;
      message.success(`导入完成，成功 ${cnt} 条`);
      fetchData();
    } catch (err: any) {
      showImportError(err, message.error);
    }
  };

  const handleOpenNote = (record: any) => {
    setNoteModalRecord(record);
    setApprovalConclusion('');
    setNoteText('');
    setNoteModalVisible(true);
  };


  const handleNoteAndDispatch = async () => {
    if (!approvalConclusion) { message.warning('请选择审批结论'); return; }
    if (!noteText || !noteText.trim()) { message.warning('请填写审批结果'); return; }
    await dispatchSigningChange(noteModalRecord.id, approvalConclusion, noteText.trim());
    message.success('已审批并下发');
    setNoteModalVisible(false);
    fetchData();
  };

  const baseCols: ColumnsType<any> = [
    { title: '客户经理', dataIndex: 'responsible', width: colWidths.responsible, fixed: 'left' },
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName, ellipsis: true },
    { title: '线索名称', dataIndex: 'leadName', width: colWidths.leadName, ellipsis: true },
    { title: '线索编号', dataIndex: 'leadNumber', width: colWidths.leadNumber },
    { title: '变更类型', dataIndex: 'changeType', width: colWidths.changeType },
    {
      title: '变更金额（万元）', dataIndex: 'changeAmount', width: colWidths.changeAmount, align: 'right',
      render: (v: number) => v != null ? Number(v).toLocaleString() : '-',
    },
    {
      title: '变更次数', dataIndex: 'changeCount', width: colWidths.changeCount, align: 'center',
      render: (v: number | null, record: any) => record.approvalConclusion === '不通过' ? '不计次' : (v ?? '-'),
    },
    { title: '首次截止时间', dataIndex: 'firstSigningTime', width: colWidths.firstSigningTime },
    { title: '当前截止时间', dataIndex: 'currentTime', width: colWidths.currentTime },
    {
      title: '变更后时间', dataIndex: 'changedTime', width: colWidths.changedTime,
      render: (_: any, record: any) => {
        if (!record.canEdit) return record.changedTime || '-';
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
        if (!record.canEdit) return record.cumulativeChangeTime || '-';
        const ct = editingChangedTime[record.id];
        return ct ? calcCumulative(ct, record.firstSigningTime) : (record.cumulativeChangeTime || '-');
      },
    },
    {
      title: '变更原因', dataIndex: 'changeReason', width: colWidths.changeReason,
      render: (_: any, record: any) => {
        if (!record.canEdit) {
          return record.changeReason ? <Tooltip title={record.changeReason}><span>{record.changeReason}</span></Tooltip> : '-';
        }
        return (
          <ChangeReasonEditor key={`${record.id}:${reloadKey}`} recordId={record.id}
            defaultValue={reasonRef.current[record.id] ?? ''} reasonRef={reasonRef} />
        );
      },
    },
    { title: '审批时间', dataIndex: 'approvalTime', width: colWidths.approvalTime },
    { title: '审批人', dataIndex: 'approverName', width: colWidths.approverName },
    { title: '审批方式', dataIndex: 'approvalMethod', width: colWidths.approvalMethod },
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
    { title: '审批结论', dataIndex: 'approvalConclusion', width: colWidths.approvalConclusion },
    {
      title: '操作', width: 160, fixed: 'right',
      render: (_: any, record: any) => (
        <div className="semi-contract-row-actions" style={{ justifyContent: 'center' }}>
          {record.canEdit && (
            <Button theme="borderless" size="small" onClick={() => handleSave(record)}>保存</Button>
          )}
          {record.canSubmit && (
            <Button theme="borderless" size="small" type="primary" onClick={() => handleSubmit(record)}>提交</Button>
          )}
          {record.canApprove && (
            <Button theme="borderless" size="small" type="primary" onClick={() => handleOpenNote(record)}>
              {record.canSelfApprove ? '自审办结' : '处理'}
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
  } = useColumnFreeze<any>('crm_signing_change_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 120;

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
            <ManagerFilter module="business_lead" value={filters.responsible} onChange={(value) => setFilters((prev) => ({ ...prev, responsible: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="审批状态" name="status">
            <Select
              style={{ width: '100%' }}
              optionList={statusOptions}
              value={status}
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
              {isAdmin && <Button theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>导入</Button>}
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
        <FreezableTable<any> recordSort={sorting}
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

      <Modal title={noteModalRecord?.canSelfApprove ? '最高层级自审办结' : '领导审批'} open={noteModalVisible} onCancel={() => setNoteModalVisible(false)}
        footer={[
          <AntButton key="cancel" onClick={() => setNoteModalVisible(false)}>取消</AntButton>,
          <AntButton key="dispatch" type="primary" icon={<IconSend />} onClick={handleNoteAndDispatch}>
            {noteModalRecord?.canSelfApprove ? '自审办结' : '审批并下发'}
          </AntButton>,
        ]}
        destroyOnClose width={640}
      >
        <div style={{ marginBottom: 8 }}>
          <strong>客户：</strong>{noteModalRecord?.customerName}
          <span style={{ marginLeft: 16 }}><strong>线索名称：</strong>{noteModalRecord?.leadName}</span>
        </div>
        <div style={{ marginBottom: 8 }}>
          <strong>线索编号：</strong>{noteModalRecord?.leadNumber}
          <span style={{ marginLeft: 16 }}><strong>变更金额（万元）：</strong>{noteModalRecord?.changeAmount != null ? Number(noteModalRecord.changeAmount).toLocaleString() : '-'}</span>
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
        <div style={{ marginBottom: 12 }}>
          <strong>审批结论：</strong>
          <Select
            style={{ width: 180, marginLeft: 8 }}
            placeholder="请选择"
            optionList={[{ label: '通过', value: '通过' }, { label: '不通过', value: '不通过' }]}
            value={approvalConclusion || undefined}
            onChange={(value) => setApprovalConclusion(value as '通过' | '不通过')}
          />
        </div>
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
