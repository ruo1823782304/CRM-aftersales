import { useState, useEffect, useCallback, type ReactNode } from 'react';
import {
  Tabs, Card, Button, Space, Input, Select, Table, Tag, Modal, Form,
  DatePicker, Upload, Statistic, Row, Col, App, Typography, Segmented,
} from 'antd';
import {
  InboxOutlined, ReloadOutlined, ThunderboltOutlined, CopyOutlined,
} from '@ant-design/icons';
import dayjs from 'dayjs';
import type { ColumnsType } from 'antd/es/table';
import { usePermission } from '../../contexts/PermissionContext';
import {
  importContractTasks, importServiceTasks,
  downloadDispatchTemplate, getDispatchAnalysis, generateDispatchNodes,
  getDispatchPlan, dispatchNow, getMyDispatchTasks, getDispatchLedger,
  processDispatchTask,
} from '../../api/taskDispatch';
import { confirmPatchTaskDetails } from '../../api/patchTask';
import PatchTask from '../Patch/PatchTask';

const { Text } = Typography;
const YEAR = dayjs().year();

function statusTag(status: string, windowEnd?: string) {
  if (status === '已处理') return <Tag color="green">已处理</Tag>;
  // 未完成：距窗口截止 <=7 天 标红醒目
  if (windowEnd) {
    const days = dayjs(windowEnd).diff(dayjs(), 'day');
    if (days < 0) return <Tag color="red">已超期</Tag>;
    if (days <= 7) return <Tag color="red">即将到期</Tag>;
  }
  if (status === '待下发') return <Tag>待下发</Tag>;
  return <Tag color="orange">待处理</Tag>;
}

function downloadBlob(blob: Blob, name: string) {
  const url = window.URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  a.click();
  window.URL.revokeObjectURL(url);
}

/** 固定高度折叠容器：内容超出 collapsedHeight 时收起并显示「展开全部」，点击展开/收起。 */
function Collapsible({ children, collapsedHeight = 260 }: { children: ReactNode; collapsedHeight?: number }) {
  const [open, setOpen] = useState(false);
  return (
    <div>
      <div style={{ maxHeight: open ? 'none' : collapsedHeight, overflow: 'hidden', position: 'relative' }}>
        {children}
        {!open && (
          <div style={{
            position: 'absolute', bottom: 0, left: 0, right: 0, height: 36,
            background: 'linear-gradient(rgba(255,255,255,0), #fff)', pointerEvents: 'none',
          }} />
        )}
      </div>
      <div style={{ textAlign: 'center', marginTop: 4 }}>
        <Button type="link" size="small" onClick={() => setOpen((o) => !o)}>
          {open ? '收起' : '展开全部'}
        </Button>
      </div>
    </div>
  );
}

export default function TaskDispatch() {
  const { message } = App.useApp();
  const permission = usePermission();
  const isAdmin = permission.isLeader || permission.roleLevel === 'admin';
  const [activeTab, setActiveTab] = useState(isAdmin ? 'import' : 'mine');

  return (
    <Card styles={{ body: { padding: 12 } }}>
      <Tabs
        activeKey={activeTab}
        onChange={setActiveTab}
        items={[
          ...(isAdmin
            ? [
                { key: 'import', label: '导入分析', children: <ImportTab onConfirmed={() => setActiveTab('plan')} /> },
                { key: 'plan', label: '下发计划', children: <PlanTab active={activeTab === 'plan'} /> },
                { key: 'patch', label: '补丁下发', children: <PatchTask /> },
              ]
            : []),
          { key: 'mine', label: '我的任务', children: <MineTab active={activeTab === 'mine'} message={message} /> },
          { key: 'ledger', label: '任务台账', children: <LedgerTab active={activeTab === 'ledger'} message={message} /> },
        ]}
      />
    </Card>
  );
}

/* ============================ 导入分析 ============================ */
function ImportTab({ onConfirmed }: { onConfirmed: () => void }) {
  const { message } = App.useApp();
  const [analysis, setAnalysis] = useState<any>(null);
  const [loading, setLoading] = useState(false);
  const [subTab, setSubTab] = useState<'contract' | 'service'>('contract');

  const refreshAnalysis = useCallback(() => {
    getDispatchAnalysis(YEAR).then((res: any) => setAnalysis(res.data || res)).catch(() => {});
  }, []);

  useEffect(() => { refreshAnalysis(); }, [refreshAnalysis]);

  const doImport = async (file: File, kind: 'contract' | 'service') => {
    const fd = new FormData();
    fd.append('file', file);
    setLoading(true);
    try {
      const res: any = kind === 'contract' ? await importContractTasks(fd) : await importServiceTasks(fd);
      const data = res.data || {};
      message.success(`导入完成：成功 ${data.successCount ?? 0} 条${data.skipCount ? `，跳过越权 ${data.skipCount} 条` : ''}`);
      if (data.analysis) setAnalysis(data.analysis);
      else refreshAnalysis();
    } catch { /* 拦截器已提示 */ } finally { setLoading(false); }
    return false;
  };

  const downloadTpl = async (type: 'contract' | 'service') => {
    const blob: any = await downloadDispatchTemplate(type);
    downloadBlob(blob, type === 'contract' ? '新签任务导入模板.xlsx' : '客户服务任务导入模板.xlsx');
  };

  const confirmToPlan = async () => {
    setLoading(true);
    try {
      const res: any = await generateDispatchNodes(YEAR);
      message.success(res.msg || '已生成下发计划');
      onConfirmed();
    } catch (e: any) {
      // 不再吞错：明确暴露生成失败，避免用户以为"点了没反应"
      message.error(e?.message || '生成下发计划失败，请重试或联系管理员');
    } finally { setLoading(false); }
  };

  return (
    <div>
      <Segmented
        value={subTab}
        onChange={(v) => setSubTab(v as 'contract' | 'service')}
        options={[
          { label: '本年度新签任务表', value: 'contract' },
          { label: '客户服务任务', value: 'service' },
        ]}
        style={{ marginBottom: 12 }}
      />

      {subTab === 'contract' ? (
        <Card size="small" title="本年度新签任务表"
          extra={<Button type="link" size="small" onClick={() => downloadTpl('contract')}>下载模板</Button>}>
          <Upload.Dragger accept=".xlsx,.xls" showUploadList={false}
            beforeUpload={(f) => doImport(f, 'contract')}>
            <p className="ant-upload-drag-icon"><InboxOutlined /></p>
            <p className="ant-upload-text">点击或拖拽「新签任务导入模版」到此导入</p>
            <p className="ant-upload-hint" style={{ fontSize: 12 }}>
              字段：任务名称、客户经理、客户名称、产品模块、维护开始/结束时间、90D/60D/30D/0D 完成状态、合同编号等
            </p>
          </Upload.Dragger>
        </Card>
      ) : (
        <Card size="small" title="客户服务任务"
          extra={<Button type="link" size="small" onClick={() => downloadTpl('service')}>下载模板</Button>}>
          <Upload.Dragger accept=".xlsx,.xls" showUploadList={false}
            beforeUpload={(f) => doImport(f, 'service')}>
            <p className="ant-upload-drag-icon"><InboxOutlined /></p>
            <p className="ant-upload-text">点击或拖拽「客户服务任务导入模版」到此导入</p>
            <p className="ant-upload-hint" style={{ fontSize: 12 }}>
              字段：客户经理、客户名称、客户分级、回访频率、巡检频率、问题追踪记录表、服务报告(年)
            </p>
          </Upload.Dragger>
        </Card>
      )}

      <Space style={{ margin: '12px 0' }}>
        <Button icon={<ReloadOutlined />} onClick={refreshAnalysis} loading={loading}>重新分析</Button>
        <Button type="primary" onClick={confirmToPlan} loading={loading} disabled={!analysis}>
          确认并进入下发计划
        </Button>
        <Tag color="blue">年度：{YEAR}</Tag>
      </Space>

      {/* 新签任务：指标卡 + 按客户名称分析 / 责任人总览 / 任务对应模块与金额汇总 */}
      {analysis && subTab === 'contract' && (
        <>
          <Card size="small" title="分析完成" style={{ marginBottom: 12 }}>
            <Row gutter={12}>
              <Col span={6}><Statistic title="新签任务数据" value={analysis.contractTaskCount} /></Col>
              <Col span={6}><Statistic title="新签客户数" value={analysis.customerCount} /></Col>
              <Col span={6}><Statistic title="产品模块数" value={analysis.moduleCount} /></Col>
              <Col span={6}><Statistic title="待生成下发节点" value={analysis.pendingNodeCount} /></Col>
            </Row>
            <Row gutter={12} style={{ marginTop: 12 }}>
              <Col span={6}><Statistic title="预计维护总金额" value={Number(analysis.estimatedTotal || 0)} precision={2} /></Col>
              <Col span={6}><Statistic title="实际签署总金额" value={Number(analysis.actualTotal || 0)} precision={2} /></Col>
            </Row>
          </Card>

          <Card size="small" title="按客户名称分析" style={{ marginBottom: 12 }}>
            <Collapsible>
              <Table size="small" rowKey="customerName" pagination={false} dataSource={analysis.customerSummary || []}
                columns={[
                  { title: '客户名称', dataIndex: 'customerName' },
                  { title: '产品数', dataIndex: 'productCount', width: 90 },
                  { title: '预计签署月份', dataIndex: 'signMonths', width: 200, render: (v) => v || '-' },
                  { title: '预计维护金额', dataIndex: 'estimated', width: 140, render: (v) => Number(v || 0).toFixed(2) },
                ]} />
            </Collapsible>
          </Card>

          <Card size="small" title="责任人金额、模块、任务总览" style={{ marginBottom: 12 }}>
            <Collapsible>
              <Table size="small" rowKey="owner" pagination={false} dataSource={analysis.ownerSummary || []}
                columns={[
                  { title: '责任人', dataIndex: 'owner', width: 100 },
                  { title: '客户数', dataIndex: 'customerCount', width: 80 },
                  { title: '模块数', dataIndex: 'moduleCount', width: 80 },
                  { title: '新签任务数', dataIndex: 'contractTaskCount', width: 100 },
                  { title: '预计维护金额', dataIndex: 'estimated', width: 130, render: (v) => Number(v || 0).toFixed(2) },
                  { title: '实际签署金额', dataIndex: 'actual', width: 130, render: (v) => Number(v || 0).toFixed(2) },
                  { title: '服务客户数', dataIndex: 'serviceCustomerCount', width: 100 },
                  { title: '服务任务数', dataIndex: 'serviceTaskCount', width: 100 },
                ]} />
            </Collapsible>
          </Card>

          <Card size="small" title="任务对应模块与金额汇总" style={{ marginBottom: 12 }}>
            <Collapsible>
              <Table size="small" rowKey="module" pagination={false} dataSource={analysis.moduleSummary || []}
                columns={[
                  { title: '产品模块', dataIndex: 'module' },
                  { title: '任务数', dataIndex: 'taskCount', width: 90 },
                  { title: '客户数', dataIndex: 'customerCount', width: 90 },
                  { title: '预计维护金额', dataIndex: 'estimated', width: 130, render: (v) => Number(v || 0).toFixed(2) },
                  { title: '实际签署金额', dataIndex: 'actual', width: 130, render: (v) => Number(v || 0).toFixed(2) },
                  { title: '差异金额', dataIndex: 'diff', width: 130, render: (v) => Number(v || 0).toFixed(2) },
                ]} />
            </Collapsible>
          </Card>
        </>
      )}

      {/* 客户服务任务：仅指标卡 + 客户服务任务频率汇总 */}
      {analysis && subTab === 'service' && (
        <>
          <Card size="small" title="分析完成" style={{ marginBottom: 12 }}>
            <Row gutter={12}>
              <Col span={6}><Statistic title="客户服务客户数" value={analysis.serviceCustomerCount} /></Col>
              <Col span={6}><Statistic title="客户服务任务数" value={analysis.serviceTaskCount} /></Col>
            </Row>
          </Card>

          <Card size="small" title="客户服务任务频率汇总">
            <Collapsible>
              <Table size="small" rowKey="type" pagination={false} dataSource={analysis.serviceSummary || []}
                columns={[
                  { title: '任务类型', dataIndex: 'type', width: 120 },
                  { title: '年度任务数', dataIndex: 'yearlyTaskCount', width: 120 },
                  { title: '生成规则', dataIndex: 'rule' },
                ]} />
            </Collapsible>
          </Card>
        </>
      )}
    </div>
  );
}

/* ============================ 下发计划 ============================ */
function PlanTab({ active }: { active: boolean }) {
  const { message } = App.useApp();
  const [rows, setRows] = useState<any[]>([]);
  const [source, setSource] = useState<string>();
  const [status, setStatus] = useState<string>();
  const [loading, setLoading] = useState(false);

  const fetchData = useCallback(() => {
    setLoading(true);
    getDispatchPlan({ year: YEAR, source, status })
      .then((res: any) => setRows(res.data || res || []))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [source, status]);

  useEffect(() => { if (active) fetchData(); }, [active, fetchData]);

  const onDispatch = async () => {
    try {
      const res: any = await dispatchNow();
      message.success(res.msg || '已下发');
      fetchData();
    } catch { /* */ }
  };

  const onRegenerate = async () => {
    setLoading(true);
    try {
      const res: any = await generateDispatchNodes(YEAR);
      message.success(res.msg || '已生成/刷新下发计划');
      fetchData();
    } catch (e: any) {
      message.error(e?.message || '生成下发计划失败，请重试或联系管理员');
    } finally { setLoading(false); }
  };

  const columns: ColumnsType<any> = [
    { title: '任务来源', dataIndex: 'source', width: 110 },
    { title: '任务节点/服务项', dataIndex: 'node', width: 180 },
    { title: '任务数', dataIndex: 'taskCount', width: 100 },
    { title: '客户数', dataIndex: 'customerCount', width: 100 },
    { title: '涉及责任人', dataIndex: 'ownerCount', width: 120, render: (v) => `${v} 人` },
    { title: '状态', dataIndex: 'status', width: 110, render: (v) => statusTag(v) },
  ];

  return (
    <div>
      <Space style={{ marginBottom: 12 }} wrap>
        <Select placeholder="全部来源" allowClear style={{ width: 140 }} value={source} onChange={setSource}
          options={[{ value: '新签', label: '新签' }, { value: '客户服务', label: '客户服务' }, { value: '补丁', label: '补丁' }]} />
        <Select placeholder="全部状态" allowClear style={{ width: 140 }} value={status} onChange={setStatus}
          options={[{ value: '待下发', label: '待下发' }, { value: '部分下发', label: '部分下发' }, { value: '已下发', label: '已下发' }]} />
        <Button onClick={fetchData}>查询</Button>
        <Button icon={<ReloadOutlined />} onClick={onRegenerate} loading={loading}>生成/刷新计划</Button>
        <Button type="primary" icon={<ThunderboltOutlined />} onClick={onDispatch}>一键下发</Button>
      </Space>
      <Table size="small" rowKey={(r) => `${r.source}-${r.node}`} loading={loading} dataSource={rows} columns={columns} pagination={false} />
    </div>
  );
}

/* ============================ 我的任务 ============================ */
function MineTab({ active, message }: { active: boolean; message: any }) {
  const { modal } = App.useApp();
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState({ pageNum: 1, pageSize: 20 });
  const [status, setStatus] = useState<string>();
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(false);
  const [editing, setEditing] = useState<any>(null);
  const [form] = Form.useForm();

  const fetchData = useCallback(() => {
    setLoading(true);
    getMyDispatchTasks({ ...page, status, keyword, taskYear: YEAR })
      .then((res: any) => { setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [page, status, keyword]);

  useEffect(() => { if (active) fetchData(); }, [active, fetchData]);

  const openProcess = (row: any) => {
    setEditing(row);
    form.setFieldsValue({
      processTime: row.processTime ? dayjs(row.processTime) : dayjs(),
      processDesc: row.processDesc || '',
      submitPath: row.submitPath || '',
    });
  };

  // 处理动作按来源分流：补丁走"确认"语义（不要求提交物路径），其余走处理弹窗
  const handleProcess = (r: any) => {
    if (r.source === '补丁') {
      modal.confirm({
        title: '确认补丁代办',
        content: `确认「${r.customerName} / ${r.node}」补丁代办？确认后数据将流转到补丁信息。`,
        okText: '确认', cancelText: '取消',
        onOk() {
          return confirmPatchTaskDetails([r.refId]).then((res: any) => {
            message.success(res.msg || '确认成功');
            fetchData();
          });
        },
      });
    } else {
      openProcess(r);
    }
  };

  const saveProcess = () => {
    form.validateFields().then((v) => {
      return processDispatchTask({
        id: editing.id,
        processTime: v.processTime.format('YYYY-MM-DD'),
        processDesc: v.processDesc,
        submitPath: v.submitPath,
      }).then((res: any) => {
        message.success(res.msg || '处理成功');
        setEditing(null);
        fetchData();
      });
    });
  };

  const columns: ColumnsType<any> = [
    { title: '客户名称', dataIndex: 'customerName', width: 160 },
    { title: '任务来源', dataIndex: 'source', width: 100 },
    { title: '任务名称', dataIndex: 'taskName', width: 140 },
    { title: '节点', dataIndex: 'node', width: 110 },
    { title: '产品模块/服务项', dataIndex: 'productMode', width: 190 },
    { title: '金额/频率', dataIndex: 'amountOrFreq', width: 120 },
    { title: '完成窗口', dataIndex: 'windowEnd', width: 130, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    { title: '状态', dataIndex: 'status', width: 100, render: (v: string, r: any) => statusTag(v, r.windowEnd) },
    { title: '处理时间', dataIndex: 'processTime', width: 120, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    {
      title: '操作', width: 90, fixed: 'right',
      render: (_: any, r: any) => r.status === '已处理'
        ? <span style={{ color: '#999' }}>已处理</span>
        : <Button size="small" type="link" onClick={() => handleProcess(r)}>{r.source === '补丁' ? '确认' : '处理'}</Button>,
    },
  ];

  return (
    <div>
      <Space style={{ marginBottom: 12 }} wrap>
        <Select placeholder="全部状态" allowClear style={{ width: 130 }} value={status} onChange={(v) => { setStatus(v); setPage((p) => ({ ...p, pageNum: 1 })); }}
          options={[{ value: '待处理', label: '待处理' }, { value: '已处理', label: '已处理' }]} />
        <Input.Search placeholder="搜索客户/任务/模块" allowClear style={{ width: 240 }}
          onSearch={(v) => { setKeyword(v); setPage((p) => ({ ...p, pageNum: 1 })); }} />
      </Space>
      <Table size="small" rowKey={(r) => `${r.source}:${r.id}`} loading={loading} dataSource={rows} columns={columns} scroll={{ x: 1200 }}
        pagination={{
          current: page.pageNum, pageSize: page.pageSize, total, showSizeChanger: true,
          pageSizeOptions: ['20', '50', '100'],
          onChange: (pageNum, pageSize) => setPage({ pageNum, pageSize }),
        }} />

      <Modal open={!!editing} title="处理任务" onCancel={() => setEditing(null)} onOk={saveProcess} destroyOnHidden>
        {editing && (
          <div style={{ marginBottom: 12, color: '#657287', fontSize: 13 }}>
            <Text strong>{editing.taskName} / {editing.node}</Text> — {editing.customerName}
            <div style={{ marginTop: 4 }}>{editing.taskDesc}</div>
          </div>
        )}
        <Form form={form} layout="vertical">
          <Form.Item name="processTime" label="处理时间" rules={[{ required: true, message: '请选择处理时间' }]}>
            <DatePicker style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="processDesc" label="处理描述" rules={[{ required: true, message: '请填写处理描述' }]}>
            <Input.TextArea rows={3} placeholder="例如：已完成客户新签意向确认……" />
          </Form.Item>
          <Form.Item name="submitPath" label="提交物路径" rules={[{ required: true, message: '请填写提交物路径' }]}>
            <Input placeholder="例如：Z:\客服二部\2026任务\客户A\新签意向确认.pdf" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}

/* ============================ 任务台账 ============================ */
function LedgerTab({ active, message }: { active: boolean; message: any }) {
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState({ pageNum: 1, pageSize: 20 });
  const [source, setSource] = useState<string>();
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(false);

  const fetchData = useCallback(() => {
    setLoading(true);
    getDispatchLedger({ ...page, source, keyword, taskYear: YEAR })
      .then((res: any) => { setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [page, source, keyword]);

  useEffect(() => { if (active) fetchData(); }, [active, fetchData]);

  const copyPath = (path: string) => {
    navigator.clipboard?.writeText(path).then(
      () => message.success('提交物路径已复制'),
      () => message.warning('当前浏览器不允许复制，请手动选中路径'),
    );
  };

  const columns: ColumnsType<any> = [
    { title: '客户名称', dataIndex: 'customerName', width: 160 },
    { title: '责任人', dataIndex: 'responsible', width: 100 },
    { title: '任务来源', dataIndex: 'source', width: 100 },
    { title: '任务名称', dataIndex: 'taskName', width: 140 },
    { title: '节点', dataIndex: 'node', width: 110 },
    { title: '产品模块/服务项', dataIndex: 'productMode', width: 190 },
    { title: '完成窗口', dataIndex: 'windowEnd', width: 130, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    { title: '状态', dataIndex: 'status', width: 100, render: (v: string, r: any) => statusTag(v, r.windowEnd) },
    { title: '处理描述', dataIndex: 'processDesc', width: 180, render: (v: string) => v || '-' },
    {
      title: '提交物路径', dataIndex: 'submitPath', width: 260,
      render: (v: string) => v
        ? <Space size={4}><Text code style={{ fontSize: 12 }}>{v}</Text><Button size="small" icon={<CopyOutlined />} onClick={() => copyPath(v)} /></Space>
        : '-',
    },
  ];

  return (
    <div>
      <Space style={{ marginBottom: 12 }} wrap>
        <Input.Search placeholder="搜索客户/负责人/任务/模块" allowClear style={{ width: 260 }}
          onSearch={(v) => { setKeyword(v); setPage((p) => ({ ...p, pageNum: 1 })); }} />
        <Select placeholder="全部来源" allowClear style={{ width: 140 }} value={source} onChange={(v) => { setSource(v); setPage((p) => ({ ...p, pageNum: 1 })); }}
          options={[{ value: '新签', label: '新签' }, { value: '客户服务', label: '客户服务' }, { value: '补丁', label: '补丁' }]} />
      </Space>
      <Table size="small" rowKey={(r) => `${r.source}:${r.id}`} loading={loading} dataSource={rows} columns={columns} scroll={{ x: 1400 }}
        pagination={{
          current: page.pageNum, pageSize: page.pageSize, total, showSizeChanger: true,
          pageSizeOptions: ['20', '50', '100'],
          onChange: (pageNum, pageSize) => setPage({ pageNum, pageSize }),
        }} />
    </div>
  );
}
