import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, Tooltip } from 'antd';
import { SearchOutlined, CheckOutlined, EditOutlined, StopOutlined, SendOutlined } from '@ant-design/icons';
import { Resizable } from 'react-resizable';
import 'react-resizable/css/styles.css';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import {
  listIssueAnomalies, updateIssue, submitIssueProgress, submitIssueNote,
  concludeIssueAnomaly, dispatchIssueAnomaly, getProductSolutions,
} from '../../api/issue';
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
  anomalySituation: 130, situationDesc: 140, issueCategory: 100, followResponsibility: 100,
  retainNature: 120, issueStatus: 140, currentProgress: 280, leaderNote: 220,
  submitStatus: 90, primaryResponsible: 110, issueNo: 120, title: 160,
  submitTime: 140, description: 220, assigner: 90, customerName: 160,
  productSolution: 160, contractName: 200, issueType: 120, currentStatus: 100,
  submitter: 90, assignerSolution: 160, registerTime: 140, closeTime: 140,
  resolveTime: 140, estimatedHours: 100,
};

const { TextArea } = Input;

const anomalySituations = ['大批量问题', '补丁引发问题', '售后解决的需求', '承诺补丁未提供', '客诉问题', '迟报漏报错报', '无', '其他'];
const issueCategories = ['问题', '产品优化', '需求工单'];
const followResponsibilities = ['技术支持', '客服', '产品'];
const retainNatures = ['新增问题', '历史问题'];
const issueStatuses = ['已解决', '技术支持处理中', '研发处理中', '客户验证中', '客服沟通中', '挂起'];

const anomalyColorMap: Record<string, string> = {
  '大批量问题': 'red', '补丁引发问题': 'volcano', '售后解决的需求': 'orange',
  '承诺补丁未提供': 'gold', '客诉问题': 'magenta', '迟报漏报错报': 'purple',
  '无': 'green', '其他': 'default',
};

const statusColorMap: Record<string, string> = {
  '已解决': 'green', '技术支持处理中': 'orange', '研发处理中': 'purple',
  '客户验证中': 'blue', '客服沟通中': 'cyan', '挂起': 'default',
};

const submitStatusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '已提交': { color: 'processing', text: '已提交' },
  '已批注': { color: 'success', text: '已批注' },
};

export default function IssueAnomaly() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const { isLeader } = usePermission();
  const isStaff = true;
  const [productOptions, setProductOptions] = useState<string[]>([]);

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_issue_anomaly_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  // 修改弹窗
  const [editModalOpen, setEditModalOpen] = useState(false);
  const [editRecord, setEditRecord] = useState<any>(null);

  // 领导处理弹窗
  const [noteModalVisible, setNoteModalVisible] = useState(false);
  const [noteModalRecord, setNoteModalRecord] = useState<any>(null);
  const [noteText, setNoteText] = useState('');

  // 行内进度编辑
  const [editingProgress, setEditingProgress] = useState<Record<number, string>>({});

  useEffect(() => { getProductSolutions().then(res => setProductOptions(res.data || [])).catch(() => {}); }, []);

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
        localStorage.setItem('crm_issue_anomaly_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = useCallback(async (page?: number, size?: number) => {
    setLoading(true);
    try {
      const values = form.getFieldsValue();
      const params: any = {
        customerName: values.customerName || undefined,
        productSolution: values.productSolution || undefined,
        anomalySituation: values.anomalySituation || undefined,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      const res = await listIssueAnomalies(params);
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
      const cp: Record<number, string> = {};
      (res.rows || []).forEach((r: any) => { cp[r.id] = ''; });
      setEditingProgress(cp);
    } finally {
      setLoading(false);
    }
  }, [form, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [pageNum, pageSize]);

  const handleSearch = () => { setPageNum(1); fetchData(1, pageSize); };

  const calcRetainDays = (submitTime: string) => {
    if (!submitTime) return '-';
    return `${dayjs().diff(dayjs(submitTime), 'day')}天`;
  };

  // 下属提交进度
  const handleSubmitProgress = async (record: any) => {
    const progress = editingProgress[record.id];
    if (!progress || !progress.trim()) { message.warning('请先填写目前进度'); return; }
    await submitIssueProgress({
      id: record.id,
      currentProgress: progress.trim(),
      anomalySituation: record.anomalySituation,
      situationDesc: record.situationDesc,
      issueCategory: record.issueCategory,
      followResponsibility: record.followResponsibility,
      retainNature: record.retainNature,
      issueStatus: record.issueStatus,
    });
    message.success('进度提交成功');
    fetchData();
  };

  // 领导处理弹窗
  const handleOpenNote = (record: any) => {
    setNoteModalRecord(record);
    setNoteText('');
    setNoteModalVisible(true);
  };

  const handleNoteAndConclude = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await submitIssueNote({ id: noteModalRecord.id, leaderNote: noteText.trim() });
    await concludeIssueAnomaly(noteModalRecord.id);
    message.success('已批注并办结');
    setNoteModalVisible(false);
    fetchData();
  };

  const handleNoteAndDispatch = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await dispatchIssueAnomaly(noteModalRecord.id, noteText.trim());
    message.success('已批注并下发');
    setNoteModalVisible(false);
    fetchData();
  };

  // 修改弹窗
  const openEditModal = (record: any) => {
    setEditRecord(record);
    modalForm.setFieldsValue({
      anomalySituation: record.anomalySituation,
      situationDesc: record.situationDesc,
      issueCategory: record.issueCategory,
      followResponsibility: record.followResponsibility,
      retainNature: record.retainNature,
      issueStatus: record.issueStatus,
      currentProgress: record.currentProgress,
    });
    setEditModalOpen(true);
  };

  const closeEditModal = () => { setEditModalOpen(false); setEditRecord(null); modalForm.resetFields(); };

  const handleEditSave = () => {
    const values = modalForm.getFieldsValue();
    updateIssue({ id: editRecord.id, ...values }).then(() => {
      message.success('保存成功');
      closeEditModal();
      fetchData();
    });
  };

  const baseCols: ColumnsType<any> = [
    {
      title: '异常情况', dataIndex: 'anomalySituation', width: colWidths.anomalySituation,
      render: (v: string) => <Tag color={anomalyColorMap[v] || 'default'}>{v || '无'}</Tag>,
    },
    { title: '情况说明', dataIndex: 'situationDesc', width: colWidths.situationDesc, ellipsis: true },
    { title: '问题类型', dataIndex: 'issueCategory', width: colWidths.issueCategory },
    { title: '跟进责任', dataIndex: 'followResponsibility', width: colWidths.followResponsibility },
    { title: '问题留存时间', width: 120, render: (_: any, r: any) => calcRetainDays(r.submitTime) },
    { title: '问题留存性质', dataIndex: 'retainNature', width: colWidths.retainNature },
    {
      title: '问题状态', dataIndex: 'issueStatus', width: colWidths.issueStatus,
      render: (v: string) => <Tag color={statusColorMap[v] || 'default'}>{v || '-'}</Tag>,
    },
    {
      title: '目前进度', dataIndex: 'currentProgress', width: colWidths.currentProgress,
      render: (_: any, record: any) => {
        const historyBlock = record.currentProgress ? (
          <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 4, borderRadius: 4, maxHeight: 80, overflow: 'auto', fontSize: 12, marginBottom: record.submitStatus === '待提交' && isStaff ? 4 : 0 }}>
            {record.currentProgress}
          </div>
        ) : null;
        if (record.submitStatus !== '待提交' || !isStaff) {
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
      render: (v: string) => v ? (
        <div style={{ whiteSpace: 'pre-wrap', maxHeight: 80, overflow: 'auto', fontSize: 12 }}>{v}</div>
      ) : '-',
    },
    {
      title: '提交状态', dataIndex: 'submitStatus', width: colWidths.submitStatus,
      render: (v: string) => {
        const tag = submitStatusTagMap[v] || { color: 'default', text: v };
        return <Tag color={tag.color}>{tag.text}</Tag>;
      },
    },
    { title: '首要责任人', dataIndex: 'primaryResponsible', width: colWidths.primaryResponsible },
    { title: '问题编号', dataIndex: 'issueNo', width: colWidths.issueNo },
    { title: '标题', dataIndex: 'title', width: colWidths.title, ellipsis: true },
    { title: '提出时间', dataIndex: 'submitTime', width: colWidths.submitTime, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm') : '-' },
    { title: '问题描述', dataIndex: 'description', width: colWidths.description, ellipsis: true },
    { title: '分配人', dataIndex: 'assigner', width: colWidths.assigner },
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName, ellipsis: true },
    { title: '产品解决方案', dataIndex: 'productSolution', width: colWidths.productSolution, ellipsis: true },
    { title: '合同名称', dataIndex: 'contractName', width: colWidths.contractName, ellipsis: true },
    { title: '问题类别', dataIndex: 'issueType', width: colWidths.issueType },
    { title: '当前状态', dataIndex: 'currentStatus', width: colWidths.currentStatus },
    { title: '提出人', dataIndex: 'submitter', width: colWidths.submitter },
    { title: '分配人解决方案', dataIndex: 'assignerSolution', width: colWidths.assignerSolution, ellipsis: true },
    { title: '登记时间', dataIndex: 'registerTime', width: colWidths.registerTime, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm') : '-' },
    { title: '关闭时间', dataIndex: 'closeTime', width: colWidths.closeTime, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm') : '-' },
    { title: '解决时间', dataIndex: 'resolveTime', width: colWidths.resolveTime, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm') : '-' },
    { title: '预估工时', dataIndex: 'estimatedHours', width: colWidths.estimatedHours, align: 'right' },
    {
      title: '操作', width: 160, fixed: 'right',
      render: (_: any, record: any) => (
        <Space size="small">
          <Button type="link" size="small" icon={<EditOutlined />} onClick={() => openEditModal(record)}>修改</Button>
          {isStaff && record.submitStatus === '待提交' && (
            <Button type="link" size="small" icon={<CheckOutlined />} onClick={() => handleSubmitProgress(record)}>提交</Button>
          )}
          {isLeader && record.submitStatus === '已提交' && (
            <Button type="link" size="small" icon={<EditOutlined />} onClick={() => handleOpenNote(record)}>处理</Button>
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
  } = useColumnFreeze<any>('crm_issue_anomaly_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 280;

  return (
    <div style={{ width: '100%' }}>
      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20, background: '#f5f7fa' }}>
        <Card style={{ borderBottomLeftRadius: 0, borderBottomRightRadius: 0 }}>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customerName" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="productSolution" label="产品解决方案">
              <Select placeholder="全部" allowClear showSearch style={{ width: 200 }}
                filterOption={(input, option) => (option?.children as unknown as string)?.toLowerCase().includes(input.toLowerCase())}>
                {productOptions.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="anomalySituation" label="异常情况">
              <Select placeholder="全部" allowClear style={{ width: 160 }}>
                {anomalySituations.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item>
              <Space wrap>
                <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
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

      {/* 修改弹窗 */}
      <Modal title="修改问题信息" open={editModalOpen} onCancel={closeEditModal} width={760} destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleEditSave}>保存</Button><Button onClick={closeEditModal}>取消</Button></Space>}>
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="anomalySituation" label="异常情况" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {anomalySituations.concat(['无']).map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="situationDesc" label="情况说明" style={{ marginBottom: 0, width: 320 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="issueCategory" label="问题类型" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {issueCategories.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="followResponsibility" label="跟进责任" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {followResponsibilities.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item label="问题留存时间" style={{ marginBottom: 0, width: 320 }}>
                <Input readOnly value={editRecord ? calcRetainDays(editRecord.submitTime) : '-'} />
              </Form.Item>
              <Form.Item name="retainNature" label="问题留存性质" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {retainNatures.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="issueStatus" label="问题状态" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {issueStatuses.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Form.Item name="currentProgress" label="目前进度" style={{ marginBottom: 0 }}>
              <TextArea rows={3} maxLength={2000} showCount placeholder="请输入目前进度" />
            </Form.Item>
          </Space>
        </Form>
      </Modal>

      {/* 领导处理弹窗 */}
      <Modal title="领导处理" open={noteModalVisible} onCancel={() => setNoteModalVisible(false)}
        footer={[
          <Button key="cancel" onClick={() => setNoteModalVisible(false)}>取消</Button>,
          <Button key="dispatch" icon={<SendOutlined />} onClick={handleNoteAndDispatch}>批注并下发</Button>,
          <Button key="conclude" type="primary" danger icon={<StopOutlined />} onClick={handleNoteAndConclude}>批注并办结</Button>,
        ]}
        destroyOnHidden width={640}>
        <div style={{ marginBottom: 8 }}>
          <strong>客户：</strong>{noteModalRecord?.customerName}
          <span style={{ marginLeft: 16 }}><strong>产品：</strong>{noteModalRecord?.productSolution}</span>
          <span style={{ marginLeft: 16 }}><strong>问题编号：</strong>{noteModalRecord?.issueNo}</span>
        </div>
        <div style={{ marginBottom: 8 }}>
          <strong>目前进度历史：</strong>
          <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 8, borderRadius: 4, maxHeight: 150, overflow: 'auto', fontSize: 12 }}>
            {noteModalRecord?.currentProgress || '暂无'}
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
