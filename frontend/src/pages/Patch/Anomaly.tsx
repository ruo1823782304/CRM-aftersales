import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, Tooltip } from 'antd';
import { SearchOutlined, CheckOutlined, EditOutlined, StopOutlined, SendOutlined, ExportOutlined } from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import { Resizable } from 'react-resizable';
import 'react-resizable/css/styles.css';
import { listPatchAnomalies, submitProgress, submitNote, concludeAnomaly, dispatchPatchAnomaly, generatePatchAnomalies, exportPatchAnomalies } from '../../api/patchAnomaly';
import { getProductModes } from '../../api/contract';
import { usePermission } from '../../contexts/PermissionContext';
import { useHighlightRow } from '../../hooks/useHighlightRow';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';

const { TextArea } = Input;

const ANOMALY_DETAIL_MAP: Record<string, string[]> = {
  '一类': ['通知补丁推送且在补丁更新截止日前未推送'],
  '二类': ['通知补丁推送当周未推送', '补丁推送但未跟客户二次确认'],
};

const levelColorMap: Record<string, string> = { '一类': 'red', '二类': 'orange' };
const yesNoColor: Record<string, string> = { '是': 'green', '否': 'red' };
const statusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '已提交': { color: 'processing', text: '已提交' },
};

const ResizableTitle = (props: any) => {
  const { onResize, width, ...restProps } = props;
  if (!width) return <th {...restProps} />;
  return (
    <Resizable
      width={width}
      height={0}
      handle={
        <span
          className="react-resizable-handle"
          onClick={(e) => e.stopPropagation()}
          style={{ position: 'absolute', right: -4, bottom: 0, zIndex: 1, width: 8, height: '100%', cursor: 'col-resize' }}
        />
      }
      onResize={onResize}
      draggableOpts={{ enableUserSelectHack: false }}
    >
      <th {...restProps} style={{ ...restProps.style, position: 'relative' }} />
    </Resizable>
  );
};

const defaultWidths: Record<string, number> = {
  serviceManager: 100,
  customerName: 130,
  anomalyCategory: 110,
  anomalyDetail: 260,
  productModule: 110,
  version: 90,
  patchVersion: 130,
  opsPatchVersion: 140,
  patchPushTime: 160,
  receiver: 80,
  receiverConfirmed: 130,
  customerUpdateTime: 120,
  progress: 260,
  leaderNote: 220,
  status: 80,
};

export default function PatchAnomaly() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const { isLeader } = usePermission();
  const [productModes, setProductModes] = useState<string[]>([]);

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

  useEffect(() => {
    getProductModes().then((res) => setProductModes(res.data || [])).catch(() => {});
  }, []);

  const canProgress = true;
  const canNote = isLeader;

  const fetchData = useCallback(async (page?: number, size?: number) => {
    setLoading(true);
    try {
      const values = form.getFieldsValue();
      const params = {
        customerName: values.customerName || undefined,
        productModule: values.productModule || undefined,
        anomalyCategory: values.anomalyCategory || undefined,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      const res = await listPatchAnomalies(params);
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
  }, [form, pageNum, pageSize]);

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
    const values = form.getFieldsValue();
    const params = {
      customerName: values.customerName || undefined,
      productModule: values.productModule || undefined,
      anomalyCategory: values.anomalyCategory || undefined,
      serviceManager: values.serviceManager || undefined,
    };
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
        if (record.status !== '待提交' || !canProgress) {
          const v = record.anomalyCategory;
          return v ? <Tag color={levelColorMap[v] || 'default'}>{v}</Tag> : '-';
        }
        return (
          <Select size="small" style={{ width: 90 }} value={editingCategory[record.id] || undefined}
            placeholder="选择" onChange={(v) => handleCategoryChange(record.id, v)}>
            {['一类', '二类'].map(c => <Select.Option key={c} value={c}>{c}</Select.Option>)}
          </Select>
        );
      },
    },
    {
      title: '异常明细', dataIndex: 'anomalyDetail', width: 260,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canProgress) {
          return <Tooltip title={record.anomalyDetail}><span>{record.anomalyDetail || '-'}</span></Tooltip>;
        }
        const category = editingCategory[record.id];
        const options = category ? (ANOMALY_DETAIL_MAP[category] || []) : [];
        return (
          <Select size="small" style={{ width: 240 }} value={editingDetail[record.id] || undefined}
            placeholder={category ? '选择明细' : '请先选类别'} disabled={!category}
            onChange={(v) => setEditingDetail(prev => ({ ...prev, [record.id]: v }))}>
            {options.map(o => <Select.Option key={o} value={o}>{o}</Select.Option>)}
          </Select>
        );
      },
    },
    { title: '产品模块', dataIndex: 'productModule', width: 110 },
    { title: '版本', dataIndex: 'version', width: 90 },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 130 },
    { title: '运维补丁版本号', dataIndex: 'opsPatchVersion', width: 140 },
    { title: '补丁推送时间', dataIndex: 'patchPushTime', width: 160 },
    { title: '接收人', dataIndex: 'receiver', width: 80 },
    {
      title: '接收人是否确认', dataIndex: 'receiverConfirmed', width: 130,
      render: (v: string) => <Tag color={yesNoColor[v] || 'default'}>{v || '-'}</Tag>,
    },
    { title: '客户更新时间', dataIndex: 'customerUpdateTime', width: 120 },
    {
      title: '目前进度', dataIndex: 'progress', width: 260,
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
        <Space size="small">
          {canProgress && record.status === '待提交' && (
            <Button type="link" size="small" icon={<CheckOutlined />} onClick={() => handleSubmitProgress(record)}>提交</Button>
          )}
          {canNote && record.status === '已提交' && (
            <Button type="link" size="small" icon={<EditOutlined />} onClick={() => handleOpenNote(record)}>处理</Button>
          )}
        </Space>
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
    <div style={{ width: '100%' }}>
      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20, background: '#f5f7fa' }}>
        <Card style={{ borderBottomLeftRadius: 0, borderBottomRightRadius: 0 }}>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customerName" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="productModule" label="产品模块">
              <Select placeholder="全部" allowClear showSearch
                filterOption={(input, option) => (option?.children as unknown as string)?.toLowerCase().includes(input.toLowerCase())}
                style={{ width: 240 }}>
                {productModes.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="anomalyCategory" label="异常类别">
              <Select placeholder="全部" allowClear style={{ width: 120 }}>
                <Select.Option value="一类">一类</Select.Option>
                <Select.Option value="二类">二类</Select.Option>
              </Select>
            </Form.Item>
            <Form.Item>
              <Space wrap>
                <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
                <Button icon={<ExportOutlined />} onClick={handleExport}>导出</Button>
                <Button onClick={handleGenerate} loading={loading}>生成异常</Button>
                <ColumnFreezeControl
                  options={freezeOptions}
                  value={draftFrozenColumnKeys}
                  appliedCount={frozenColumnKeys.length}
                  onChange={setDraftFrozenColumnKeys}
                  onConfirm={confirmFrozenColumns}
                />
              </Space>
            </Form.Item>
          </Form>
        </Card>
      </div>
      <Card style={{ borderTop: 'none', borderTopLeftRadius: 0, borderTopRightRadius: 0 }}>
        <FreezableTable<any>
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          components={{ header: { cell: ResizableTitle } }}
          columns={resizableCols}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          rowClassName={highlightRowClassName}
          scrollX={totalWidth}
          topOffset={searchBarH}
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (p, s) => { setPageNum(p); setPageSize(s); },
          }}
        />
      </Card>

      <Modal title="领导处理" open={noteModalVisible} onCancel={() => setNoteModalVisible(false)}
        footer={[
          <Button key="cancel" onClick={() => setNoteModalVisible(false)}>取消</Button>,
          <Button key="dispatch" icon={<SendOutlined />} onClick={handleNoteAndDispatch}>批注并下发</Button>,
          <Button key="conclude" type="primary" danger icon={<StopOutlined />} onClick={handleNoteAndConclude}>批注并办结</Button>,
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
    </div>
  );
}
