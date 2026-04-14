import React, { useState, useEffect, useCallback } from 'react';
import { App, Card, Form, Input, Select, Button, Tag, Space, Modal, Tooltip } from 'antd';
import { SearchOutlined, CheckOutlined, EditOutlined, StopOutlined, SendOutlined, ExportOutlined } from '@ant-design/icons';
import type { ColumnsType } from 'antd/es/table';
import {
  listServiceAnomalies, submitProgress, submitNote,
  concludeAnomaly, dispatchAnomaly, generateAnomalies, exportServiceAnomalies,
} from '../../api/customerServiceAnomaly';
import { usePermission } from '../../contexts/PermissionContext';
import { useHighlightRow } from '../../hooks/useHighlightRow';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';

const { TextArea } = Input;

const SERVICE_TYPES = ['回访', '巡检', '问题追踪记录表', '服务报告'];

const ANOMALY_CATEGORIES = ['一类', '二类'];

const SERVICE_ANOMALY_DETAIL_MAP: Record<string, Record<string, string[]>> = {
  '回访': {
    '一类': ['超期未回访', '回访后未邮件反馈'],
    '二类': ['回访到期前一周还未回访'],
  },
  '巡检': {
    '一类': ['超期未巡检'],
    '二类': ['巡检到期前一周还未巡检'],
  },
  '问题追踪记录表': {
    '一类': ['超期未完成'],
    '二类': ['到期前一周还未完成'],
  },
  '服务报告': {
    '一类': ['超期未完成'],
    '二类': ['到期前一周还未完成'],
  },
};

const levelColorMap: Record<string, string> = { '一类': 'red', '二类': 'orange' };
const statusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '已提交': { color: 'processing', text: '已提交' },
};

export default function ServiceAnomaly() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const { isLeader } = usePermission();

  const [editingProgress, setEditingProgress] = useState<Record<number, string>>({});
  const [editingCategory, setEditingCategory] = useState<Record<number, string>>({});
  const [editingDetail, setEditingDetail] = useState<Record<number, string>>({});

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
        serviceType: values.serviceType || undefined,
        anomalyCategory: values.anomalyCategory || undefined,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      const res = await listServiceAnomalies(params);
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
      responsible: values.responsible || undefined,
      serviceType: values.serviceType || undefined,
      anomalyCategory: values.anomalyCategory || undefined,
    };
    const blob = await exportServiceAnomalies(params);
    triggerDownload(blob as unknown as Blob, '客户服务异常数据.xlsx');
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

  const getDetailOptions = (serviceType: string, category: string) => {
    return SERVICE_ANOMALY_DETAIL_MAP[serviceType]?.[category] || [];
  };

  const columns: ColumnsType<any> = [
    { title: '服务类型', dataIndex: 'serviceType', width: 130, fixed: 'left' },
    {
      title: '异常类别', dataIndex: 'anomalyCategory', width: 110,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canProgress) {
          const v = record.anomalyCategory;
          return v ? <Tag color={levelColorMap[v] || 'default'}>{v}</Tag> : '-';
        }
        return (
          <Select size="small" style={{ width: 90 }} value={editingCategory[record.id] || undefined}
            placeholder="选择" onChange={v => handleCategoryChange(record.id, v)}>
            {ANOMALY_CATEGORIES.map(c => <Select.Option key={c} value={c}>{c}</Select.Option>)}
          </Select>
        );
      },
    },
    {
      title: '异常明细', dataIndex: 'anomalyDetail', width: 220,
      render: (_: any, record: any) => {
        if (record.status !== '待提交' || !canProgress) {
          return <Tooltip title={record.anomalyDetail}><span>{record.anomalyDetail || '-'}</span></Tooltip>;
        }
        const category = editingCategory[record.id];
        const options = category ? getDetailOptions(record.serviceType, category) : [];
        return (
          <Select size="small" style={{ width: 200 }} value={editingDetail[record.id] || undefined}
            placeholder={category ? '选择明细' : '请先选类别'} disabled={!category}
            onChange={v => setEditingDetail(prev => ({ ...prev, [record.id]: v }))}>
            {options.map(o => <Select.Option key={o} value={o}>{o}</Select.Option>)}
          </Select>
        );
      },
    },
    { title: '客户经理', dataIndex: 'responsible', width: 90 },
    { title: '客户名称', dataIndex: 'customerName', width: 150, ellipsis: true },
    { title: '客户分级', dataIndex: 'customerGrade', width: 90 },
    { title: '频率', dataIndex: 'frequency', width: 70, align: 'center' },
    { title: '已完成次数', dataIndex: 'doneCount', width: 100, align: 'center',
      render: (v: number, r: any) => {
        if (r.frequency == null) return '-';
        return <Tag color={v >= r.frequency ? 'green' : 'red'}>{v ?? 0}</Tag>;
      },
    },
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
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_customer_care_anomaly_freeze_columns', columns);

  return (
    <Space direction="vertical" size="middle" style={{ width: '100%' }}>
      <Card>
        <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
          <Form.Item name="customerName" label="客户名称">
            <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
          </Form.Item>
          <Form.Item name="serviceType" label="服务类型">
            <Select placeholder="全部" allowClear style={{ width: 150 }}>
              {SERVICE_TYPES.map(t => <Select.Option key={t} value={t}>{t}</Select.Option>)}
            </Select>
          </Form.Item>
          <Form.Item name="anomalyCategory" label="异常类别">
            <Select placeholder="全部" allowClear style={{ width: 100 }}>
              {ANOMALY_CATEGORIES.map(c => <Select.Option key={c} value={c}>{c}</Select.Option>)}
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
      <Card>
        <FreezableTable<any>
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          rowClassName={highlightRowClassName}
          scrollX={1800}
          topOffset={0}
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: t => `共 ${t} 条`,
            onChange: (p, s) => { setPageNum(p); setPageSize(s); },
          }}
        />
      </Card>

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
          <span style={{ marginLeft: 16 }}><strong>服务类型：</strong>{noteModalRecord?.serviceType}</span>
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
    </Space>
  );
}
