import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, Tooltip } from 'antd';
import { SearchOutlined, CheckOutlined, EditOutlined, StopOutlined, SendOutlined, ExportOutlined } from '@ant-design/icons';
import { Resizable } from 'react-resizable';
import 'react-resizable/css/styles.css';
import type { ColumnsType } from 'antd/es/table';
import { listAnomalies, submitProgress, submitNote, concludeAnomaly, dispatchAnomaly, generateAnomalies, exportContractAnomalies } from '../../api/contractAnomaly';
import { usePermission } from '../../contexts/PermissionContext';
import { useHighlightRow } from '../../hooks/useHighlightRow';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';

const ResizableTitle = (props: any) => {
  const { onResize, width, ...restProps } = props;
  if (!width) return <th {...restProps} />;
  return (
    <Resizable width={width} height={0}
      handle={<span className="react-resizable-handle" onClick={(e) => e.stopPropagation()}
        style={{ position: 'absolute', right: -4, bottom: 0, zIndex: 1, width: 8, height: '100%', cursor: 'col-resize' }} />}
      onResize={onResize} draggableOpts={{ enableUserSelectHack: false }}>
      <th {...restProps} style={{ position: 'relative', ...restProps.style }} />
    </Resizable>
  );
};

const defaultWidths: Record<string, number> = {
  focus: 90, responsible: 90, customerName: 130, productMode: 110,
  anomalyCategory: 110, anomalyDetail: 200, signDate: 120,
  estimatedAmount: 120, actualAmount: 120, diffAmount: 110,
  maintainStart: 120, maintainEnd: 120, progress: 260, leaderNote: 220, status: 80,
};

const { TextArea } = Input;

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
  const [form] = Form.useForm();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const { isLeader } = usePermission();

  // 行内编辑状态
  const [editingProgress, setEditingProgress] = useState<Record<number, string>>({});
  const [editingCategory, setEditingCategory] = useState<Record<number, string>>({});
  const [editingDetail, setEditingDetail] = useState<Record<number, string>>({});

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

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
  });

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
      const values = form.getFieldsValue();
      const params = {
        customerName: values.customerName || undefined,
        productMode: values.productMode || undefined,
        anomalyCategory: values.anomalyCategory || undefined,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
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
      productMode: values.productMode || undefined,
      anomalyCategory: values.anomalyCategory || undefined,
      responsible: values.responsible || undefined,
    };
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
          <Select size="small" style={{ width: 90 }} value={editingCategory[record.id] || undefined}
            placeholder="选择" onChange={(v) => handleCategoryChange(record.id, v)}>
            {['一类', '二类', '三类'].map(c => <Select.Option key={c} value={c}>{c}</Select.Option>)}
          </Select>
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
          <Select size="small" style={{ width: 180 }} value={editingDetail[record.id] || undefined}
            placeholder={category ? '选择明细' : '请先选类别'} disabled={!category}
            onChange={(v) => setEditingDetail(prev => ({ ...prev, [record.id]: v }))}>
            {options.map(o => <Select.Option key={o} value={o}>{o}</Select.Option>)}
          </Select>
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
            <TextArea size="small" rows={2} maxLength={2000}
              value={editingProgress[record.id] ?? ''}
              onChange={(e) => setEditingProgress(prev => ({ ...prev, [record.id]: e.target.value }))}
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
        <Space size="small">
          {canProgress && record.status === '待提交' && (
            <Button type="link" size="small" icon={<CheckOutlined />} onClick={() => handleSubmitProgress(record)}>
              提交
            </Button>
          )}
          {canNote && record.status === '已提交' && (
            <Button type="link" size="small" icon={<EditOutlined />} onClick={() => handleOpenNote(record)}>
              处理
            </Button>
          )}
        </Space>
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

  return (
    <div style={{ width: '100%' }}>
      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20, background: '#f5f7fa' }}>
        <Card style={{ borderBottomLeftRadius: 0, borderBottomRightRadius: 0 }}>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customerName" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="productMode" label="产品模块">
              <Input placeholder="请输入产品模块" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="anomalyCategory" label="异常类别">
              <Select placeholder="全部" allowClear style={{ width: 120 }}>
                <Select.Option value="一类">一类</Select.Option>
                <Select.Option value="二类">二类</Select.Option>
                <Select.Option value="三类">三类</Select.Option>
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
          columns={columns}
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

      {/* 领导处理弹窗：批注 + 办结/下发 */}
      <Modal
        title="领导处理"
        open={noteModalVisible}
        onCancel={() => setNoteModalVisible(false)}
        footer={[
          <Button key="cancel" onClick={() => setNoteModalVisible(false)}>取消</Button>,
          <Button key="dispatch" icon={<SendOutlined />} onClick={handleNoteAndDispatch}>批注并下发</Button>,
          <Button key="conclude" type="primary" danger icon={<StopOutlined />} onClick={handleNoteAndConclude}>批注并办结</Button>,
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
          <TextArea rows={4} maxLength={2000} value={noteText}
            onChange={(e) => setNoteText(e.target.value)}
            placeholder="请输入批注内容（最多2000字）" />
        </div>
      </Modal>
    </div>
  );
}
