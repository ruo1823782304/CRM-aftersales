import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useSearchParams } from 'react-router-dom';
import { App, Input as AntInput, Button as AntButton, Tag, Modal } from '../../components/SemiAntCompat';
import { IconSearch, IconSend, IconExport } from '@douyinfe/semi-icons';
import { Button, Input, Select } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import {
  listHandoverAnomalies, submitHandoverProgress,
  dispatchHandoverAnomaly, generateHandoverAnomalies, exportHandoverAnomalies,
} from '../../api/projectHandover';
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

export const HANDOVER_SITUATIONS = ['超期未处理'];
const situationColor: Record<string, string> = { '超期未处理': 'orange' };
const flowStatusColor: Record<string, string> = { '已办结': 'green', '已打回': 'red', '待处理': 'orange' };
const statusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '已提交': { color: 'processing', text: '已提交' },
  '已批注': { color: 'warning', text: '已批注' },
};

type HandoverAnomalyFilterState = {
  projectNo: string;
  customerName: string;
  anomalySituation?: string;
  serviceManager: string;
};

const initialFilters: HandoverAnomalyFilterState = {
  projectNo: '',
  customerName: '',
  anomalySituation: undefined,
  serviceManager: '',
};

export default function ProjectHandoverAnomaly() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { message } = App.useApp();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [searchParams] = useSearchParams();
  const [filters, setFilters] = useState<HandoverAnomalyFilterState>(() => ({
    ...initialFilters,
    anomalySituation: searchParams.get('anomalySituation') || undefined,
  }));
  const { isLeader, roleLevel, delegatedOwnerNames } = usePermission();

  const [editingProgress, setEditingProgress] = useState<Record<number, string>>({});
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);

  const [noteModalVisible, setNoteModalVisible] = useState(false);
  const [noteModalRecord, setNoteModalRecord] = useState<any>(null);
  const [noteText, setNoteText] = useState('');

  const canNote = isLeader;

  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [currentNick, setCurrentNick] = useState('');
  useEffect(() => { getInfo().then((res: any) => setCurrentNick(res?.user?.nickName || res?.user?.userName || '')).catch(() => {}); }, []);
  // 仅“客户经理是本人”的待提交数据可由本人填写并提交（含领导自己名下的数据）；领导对下属数据只读
  // admin/系统管理员/总监：拥有全部数据的全部操作权限
  const isSuper = ['admin', 'sysadmin', 'director', 'data_entry'].includes(roleLevel);
  const isDelegatedRow = (record: any) => delegatedOwnerNames.includes(record.serviceManager);
  const canEditRow = (record: any) => isDelegatedRow(record) || isSuper || (!!currentNick && record.serviceManager === currentNick);

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  const fetchData = useCallback(async (page?: number, size?: number) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    try {
      const params: Record<string, any> = { ...sorting.query,
        projectNo: filters.projectNo.trim() || undefined,
        customerName: filters.customerName.trim() || undefined,
        anomalySituation: filters.anomalySituation,
        'params[dataScope]': filters.serviceManager ? `user:${filters.serviceManager}` : undefined,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      const res = await listHandoverAnomalies(params);
      if (!isCurrent()) return;
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
      const cp: Record<number, string> = {};
      (res.rows || []).forEach((r: any) => { cp[r.id] = ''; });
      setEditingProgress(cp);
    } catch { /* Request errors are reported by the shared client. */ } finally {
      if (isCurrent()) setLoading(false);
    }
  }, [sorting.query, sorting.beginRequest, filters, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [pageNum, pageSize, sorting.query]);

  const handleSearch = () => { setPageNum(1); fetchData(1, pageSize); };

  const handleSubmitProgress = async (record: any) => {
    const progress = editingProgress[record.id];
    if (!progress || !progress.trim()) { message.warning('请先填写目前进度'); return; }
    await submitHandoverProgress({ id: record.id, progress: progress.trim() });
    message.success('进度提交成功');
    fetchData();
  };

  const handleBatchSubmit = async () => {
    const rows = dataSource.filter((r) => selectedRowKeys.includes(r.id) && r.status === '待提交' && canEditRow(r));
    if (!rows.length) { message.warning('请先选择要提交的数据'); return; }
    const incomplete = rows.filter((r) => !(editingProgress[r.id] || '').trim());
    if (incomplete.length) {
      message.warning(`请完善数据信息后再提交（${incomplete.map((r) => r.customerName).join('、')}）`);
      return;
    }
    await Promise.all(rows.map((r) => submitHandoverProgress({
      id: r.id,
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
      projectNo: filters.projectNo.trim() || undefined,
      customerName: filters.customerName.trim() || undefined,
      anomalySituation: filters.anomalySituation,
      'params[dataScope]': filters.serviceManager ? `user:${filters.serviceManager}` : undefined,
    };
    const blob = await exportHandoverAnomalies(params);
    triggerDownload(blob as unknown as Blob, '结项转售后异常数据.xlsx');
  };

  const handleGenerate = async () => {
    setLoading(true);
    try { await generateHandoverAnomalies(); message.success('异常记录生成完成'); fetchData(); }
    finally { setLoading(false); }
  };

  const handleOpenNote = (record: any) => {
    setNoteModalRecord(record);
    setNoteText('');
    setNoteModalVisible(true);
  };

  const handleNoteAndDispatch = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await dispatchHandoverAnomaly(noteModalRecord.id, noteText.trim());
    message.success('已批注并下发');
    setNoteModalVisible(false);
    fetchData();
  };

  const columns: ColumnsType<any> = [
    { title: '客户经理', dataIndex: 'serviceManager', width: 100, fixed: 'left' },
    { title: '客户名称', dataIndex: 'customerName', width: 180, ellipsis: true },
    { title: '项目编号', dataIndex: 'projectNo', width: 150 },
    { title: '项目名称', dataIndex: 'projectName', width: 200, ellipsis: true },
    { title: '项目经理', dataIndex: 'projectManager', width: 100 },
    { title: '流程到达时间', dataIndex: 'flowArriveTime', width: 170 },
    { title: '流程处理时间', dataIndex: 'flowHandleTime', width: 170 },
    {
      title: '流程状态', dataIndex: 'flowStatus', width: 100,
      render: (v: string) => (v ? <Tag color={flowStatusColor[v] || 'default'}>{v}</Tag> : '-'),
    },
    {
      title: '异常说明', dataIndex: 'anomalySituation', width: 120,
      render: (v: string) => (v ? <Tag color={situationColor[v] || 'default'}>{v}</Tag> : '-'),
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
              onChange={e => setEditingProgress(prev => ({ ...prev, [record.id]: e.target.value }))}
              placeholder="请输入本次进度说明" style={{ fontSize: 12 }} />
          </>
        );
      },
    },
    {
      title: '领导批注', dataIndex: 'leaderNote', width: 220,
      render: (_: any, record: any) => (
        record.leaderNote ? (
          <div style={{ whiteSpace: 'pre-wrap', maxHeight: 80, overflow: 'auto', fontSize: 12 }}>
            {record.leaderNote}
          </div>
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
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_project_handover_anomaly_freeze_columns', columns);

  return (
    <SemiDataPage>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="项目编号" name="projectNo">
            <Input
              placeholder="请输入项目编号"
              showClear
              value={filters.projectNo}
              onChange={(value) => setFilters((prev) => ({ ...prev, projectNo: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称" name="customerName">
            <Input
              placeholder="请输入客户名称"
              showClear
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="异常情况" name="anomalySituation">
            <Select
              placeholder="全部"
              showClear
              value={filters.anomalySituation}
              onChange={(value) => setFilters((prev) => ({ ...prev, anomalySituation: normalizeSemiValue(value) }))}
              optionList={HANDOVER_SITUATIONS.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter value={filters.serviceManager} onChange={(value) => setFilters((prev) => ({ ...prev, serviceManager: value }))} />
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
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={columns}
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
          scrollX={1900}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: t => `共 ${t} 条`,
            onChange: (p, s) => { setPageNum(p); setPageSize(s); },
          }}
        />
      </SemiTableCard>

      <Modal
        title="领导处理"
        open={noteModalVisible}
        onCancel={() => setNoteModalVisible(false)}
        footer={[
          <AntButton key="cancel" onClick={() => setNoteModalVisible(false)}>取消</AntButton>,
          <AntButton key="dispatch" type="primary" icon={<IconSend />} onClick={handleNoteAndDispatch}>批注并下发</AntButton>,
        ]}
        destroyOnClose width={640}
      >
        <div style={{ marginBottom: 8 }}>
          <strong>客户：</strong>{noteModalRecord?.customerName}
          <span style={{ marginLeft: 16 }}><strong>项目编号：</strong>{noteModalRecord?.projectNo}</span>
          <span style={{ marginLeft: 16 }}><strong>异常说明：</strong>{noteModalRecord?.anomalySituation}</span>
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
            onChange={e => setNoteText(e.target.value)}
            placeholder="请输入批注内容（最多2000字）" />
        </div>
      </Modal>
    </SemiDataPage>
  );
}
