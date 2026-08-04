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
  processDispatchTask, getDispatchYears,
} from '../../api/taskDispatch';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import PatchTask from '../Patch/PatchTask';
import BusinessPromotionTask from '../BusinessPromotion/Task';

const { Text } = Typography;

function statusTag(status: string) {
  if (status === '已完成' || status === '已处理') return <Tag color="green">已完成</Tag>;
  if (status === '已超期') return <Tag color="red">已超期</Tag>;
  if (status === '即将到期') return <Tag color="volcano">即将到期</Tag>;
  if (status === '未触发') return <Tag>未触发</Tag>;
  if (status === '待下发') return <Tag>待下发</Tag>;
  if (status === '已下发') return <Tag color="green">已下发</Tag>;
  if (status === '部分下发') return <Tag color="blue">部分下发</Tag>;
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
  // 导入分析、下发计划、补丁下发、商务推广任务下发仅 admin/sysadmin 可见
  const isAdmin = permission.roleLevel === 'admin' || permission.roleLevel === 'sysadmin';
  const [activeTab, setActiveTab] = useState(isAdmin ? 'import' : 'mine');
  // 年度来自服务端（当前年度 + 已有年度），避免前端按浏览器时钟取年导致看不到数据
  const [year, setYear] = useState<number>(dayjs().year());
  const [yearOptions, setYearOptions] = useState<number[]>([]);

  useEffect(() => {
    getDispatchYears().then((res: any) => {
      const data = res.data || res || {};
      if (Array.isArray(data.years)) setYearOptions(data.years);
      if (data.currentYear) setYear(data.currentYear);
    }).catch(() => {});
  }, []);

  return (
    <Card styles={{ body: { padding: 12 } }}>
      <Tabs
        activeKey={activeTab}
        onChange={setActiveTab}
        tabBarExtraContent={
          <Space>
            <Text type="secondary">年度</Text>
            <Select size="small" style={{ width: 110 }} value={year} onChange={setYear}
              options={(yearOptions.length ? yearOptions : [year]).map((y) => ({ value: y, label: `${y} 年` }))} />
          </Space>
        }
        items={[
          ...(isAdmin
            ? [
                { key: 'import', label: '导入分析', children: <ImportTab year={year} onConfirmed={() => setActiveTab('plan')} /> },
                { key: 'plan', label: '下发计划', children: <PlanTab active={activeTab === 'plan'} year={year} /> },
              ]
            : []),
          { key: 'mine', label: '我的任务', children: <MineTab active={activeTab === 'mine'} message={message} year={year} /> },
          { key: 'ledger', label: '任务台账', children: <LedgerTab active={activeTab === 'ledger'} message={message} year={year} /> },
          ...(isAdmin
            ? [
                { key: 'patch', label: '补丁下发', children: <PatchTask /> },
                { key: 'businessPromotion', label: '商务推广任务下发', children: <BusinessPromotionTask /> },
              ]
            : []),
        ]}
      />
    </Card>
  );
}

/* ============================ 导入分析 ============================ */
function ImportTab({ onConfirmed, year }: { onConfirmed: () => void; year: number }) {
  const { message } = App.useApp();
  const [analysis, setAnalysis] = useState<any>(null);
  const [loading, setLoading] = useState(false);
  const [subTab, setSubTab] = useState<'contract' | 'service'>('contract');

  const refreshAnalysis = useCallback(() => {
    getDispatchAnalysis(year).then((res: any) => setAnalysis(res.data || res)).catch(() => {});
  }, [year]);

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
      const res: any = await generateDispatchNodes(year);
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
        <Tag color="blue">年度：{year}</Tag>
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
function PlanTab({ active, year }: { active: boolean; year: number }) {
  const { message } = App.useApp();
  const [rows, setRows] = useState<any[]>([]);
  const [source, setSource] = useState<string>();
  const [status, setStatus] = useState<string>();
  const [loading, setLoading] = useState(false);

  const fetchData = useCallback(() => {
    setLoading(true);
    getDispatchPlan({ year, source, status })
      .then((res: any) => setRows(res.data || res || []))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [year, source, status]);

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
      const res: any = await generateDispatchNodes(year);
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
          options={[{ value: '新签', label: '新签' }, { value: '客户服务', label: '客户服务' }]} />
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
function MineTab({ active, message, year }: { active: boolean; message: any; year: number }) {
  const permission = usePermission();
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState({ pageNum: 1, pageSize: 20 });
  const [status, setStatus] = useState<string>();
  const [customerName, setCustomerName] = useState('');
  const [source, setSource] = useState<string>();
  const [moduleKeyword, setModuleKeyword] = useState('');
  const [manager, setManager] = useState<string>();
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [loading, setLoading] = useState(false);
  const [editing, setEditing] = useState<any>(null);
  const [form] = Form.useForm();

  useEffect(() => {
    getVisibleManagers().then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);

  const fetchData = useCallback(() => {
    setLoading(true);
    getMyDispatchTasks({
      ...page,
      businessStatus: status,
      customerName,
      source,
      moduleKeyword,
      responsible: manager,
      taskYear: year,
    })
      .then((res: any) => { setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [page, status, customerName, source, moduleKeyword, manager, year]);

  useEffect(() => { if (active) fetchData(); }, [active, fetchData]);

  const openProcess = (row: any) => {
    setEditing(row);
    form.resetFields();
    if (row.source === '客户服务') {
      form.setFieldsValue({
        completionMethod: undefined,
        completionTime: undefined,
        contact: '',
        visitEmailFeedbackTime: undefined,
        remainingIssues: '',
      });
    } else {
      form.setFieldsValue({
        processTime: row.processTime ? dayjs(row.processTime) : dayjs(),
        processDesc: row.processDesc || '',
        submitPath: row.submitPath || '',
      });
    }
  };

  const saveProcess = () => {
    form.validateFields().then((v) => {
      const payload = editing.source === '客户服务'
        ? {
            id: editing.id,
            completionMethod: v.completionMethod as '现场' | '远程',
            completionTime: v.completionTime.format('YYYY-MM-DD'),
            contact: v.contact.trim(),
            visitEmailFeedbackTime: v.visitEmailFeedbackTime?.format('YYYY-MM-DD'),
            remainingIssues: v.remainingIssues?.trim(),
          }
        : {
            id: editing.id,
            processTime: v.processTime.format('YYYY-MM-DD'),
            processDesc: v.processDesc,
            submitPath: v.submitPath,
          };
      return processDispatchTask(payload).then((res: any) => {
        message.success(res.msg || '处理成功');
        setEditing(null);
        fetchData();
      });
    });
  };

  // OPT-6: 判断是否本人任务（只有本人任务才显示处理按钮）
  const isMyTask = (r: any) => {
    const myId = permission.currentUserId;
    return myId != null && r.responsibleUserId != null && Number(r.responsibleUserId) === Number(myId);
  };

  const columns: ColumnsType<any> = [
    { title: '客户名称', dataIndex: 'customerName', width: 160 },
    { title: '责任人', dataIndex: 'responsible', width: 100 },
    { title: '任务来源', dataIndex: 'source', width: 100 },
    { title: '任务名称', dataIndex: 'taskName', width: 140 },
    { title: '节点', dataIndex: 'node', width: 110 },
    { title: '产品模块/服务项', dataIndex: 'productMode', width: 190 },
    { title: '金额/频率', dataIndex: 'amountOrFreq', width: 120 },
    { title: '完成窗口', dataIndex: 'windowEnd', width: 130, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    { title: '状态', dataIndex: 'businessStatus', width: 100, render: (v: string) => statusTag(v) },
    { title: '处理时间', dataIndex: 'processTime', width: 120, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    {
      title: '操作', width: 90, fixed: 'right',
      render: (_: any, r: any) => {
        if (r.businessStatus === '已完成') return <span style={{ color: '#999' }}>已完成</span>;
        if (r.businessStatus === '未触发') return <span style={{ color: '#999' }}>-</span>;
        // OPT-6: 上级看下级任务只读，仅本人任务可处理
        if (!isMyTask(r)) return <span style={{ color: '#999' }}>-</span>;
        return <Button size="small" type="link" onClick={() => openProcess(r)}>处理</Button>;
      },
    },
  ];

  return (
    <div>
      <Space style={{ marginBottom: 12 }} wrap>
        <Select placeholder="全部状态" allowClear style={{ width: 130 }} value={status} onChange={(v) => { setStatus(v); setPage((p) => ({ ...p, pageNum: 1 })); }}
          options={[
            { value: '已超期', label: '已超期' },
            { value: '即将到期', label: '即将到期' },
            { value: '待处理', label: '待处理' },
            { value: '未触发', label: '未触发' },
            { value: '已完成', label: '已完成' },
          ]} />
        <Select placeholder="全部客户经理" allowClear showSearch style={{ width: 160 }} value={manager}
          filterOption={(input, opt) => (opt?.label as string)?.includes(input)}
          onChange={(v) => { setManager(v); setPage((p) => ({ ...p, pageNum: 1 })); }}
          options={managers.map((m) => ({ value: m.nickName, label: m.nickName }))} />
        <Input.Search placeholder="搜索客户" allowClear style={{ width: 170 }}
          onSearch={(v) => { setCustomerName(v); setPage((p) => ({ ...p, pageNum: 1 })); }} />
        <Select placeholder="全部任务来源" allowClear style={{ width: 170 }} value={source}
          onChange={(v) => { setSource(v); setPage((p) => ({ ...p, pageNum: 1 })); }}
          options={[
            { value: '新签', label: '新签' },
            { value: '客户服务', label: '客户服务' },
          ]} />
        <Input.Search placeholder="搜索模块/服务项" allowClear style={{ width: 190 }}
          onSearch={(v) => { setModuleKeyword(v); setPage((p) => ({ ...p, pageNum: 1 })); }} />
      </Space>
      <Table size="small" rowKey={(r) => `${r.source}:${r.id}`} loading={loading} dataSource={rows} columns={columns} scroll={{ x: 1300 }}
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
          {editing?.source === '客户服务' ? (
            <>
              <Form.Item label="客户经理">
                <Input value={editing.responsible || ''} disabled />
              </Form.Item>
              <Form.Item label="客户名称">
                <Input value={editing.customerName || ''} disabled />
              </Form.Item>
              <Form.Item label="服务类型">
                <Input value={editing.taskName === '问题追踪' ? '问题追踪记录表' : (editing.taskName || '')} disabled />
              </Form.Item>
              <Form.Item name="completionMethod" label="完成方式" rules={[{ required: true, message: '请选择完成方式' }]}>
                <Select placeholder="请选择现场或远程" options={[
                  { value: '现场', label: '现场' },
                  { value: '远程', label: '远程' },
                ]} />
              </Form.Item>
              <Form.Item name="completionTime" label="完成时间" rules={[{ required: true, message: '请选择完成时间' }]}>
                <DatePicker
                  style={{ width: '100%' }}
                  disabledDate={(current) => !!current && current.startOf('day').isAfter(dayjs().startOf('day'))}
                />
              </Form.Item>
              <Form.Item name="contact" label="客户对接人" rules={[
                { required: true, message: '请填写客户对接人' },
                { whitespace: true, message: '客户对接人不能为空' },
              ]}>
                <Input maxLength={255} placeholder="请输入客户对接人" />
              </Form.Item>
              {editing.taskName === '回访' && (
                <Form.Item name="visitEmailFeedbackTime" label="回访邮件反馈时间" rules={[{ required: true, message: '请选择回访邮件反馈时间' }]}>
                  <DatePicker style={{ width: '100%' }} />
                </Form.Item>
              )}
              <Form.Item name="remainingIssues" label="遗留事项" rules={[{ max: 1000, message: '遗留事项不能超过1000字' }]}>
                <Input.TextArea rows={3} maxLength={1000} showCount placeholder="选填，不影响提交" />
              </Form.Item>
            </>
          ) : (
            <>
              <Form.Item name="processTime" label="处理时间" rules={[{ required: true, message: '请选择处理时间' }]}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="processDesc" label="处理描述" rules={[{ required: true, message: '请填写处理描述' }]}>
                <Input.TextArea rows={3} placeholder="例如：已完成客户新签意向确认……" />
              </Form.Item>
              <Form.Item name="submitPath" label="提交物路径" rules={[{ required: true, message: '请填写提交物路径' }]}>
                <Input placeholder="例如：Z:\客服二部\2026任务\客户A\新签意向确认.pdf" />
              </Form.Item>
            </>
          )}
        </Form>
      </Modal>
    </div>
  );
}

/* ============================ 任务台账 ============================ */
function LedgerTab({ active, message, year }: { active: boolean; message: any; year: number }) {
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState({ pageNum: 1, pageSize: 20 });
  const [source, setSource] = useState<string>();
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(false);

  const fetchData = useCallback(() => {
    setLoading(true);
    getDispatchLedger({ ...page, source, keyword, taskYear: year })
      .then((res: any) => { setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [page, source, keyword, year]);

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
    { title: '状态', dataIndex: 'businessStatus', width: 100, render: (v: string) => statusTag(v) },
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
          options={[{ value: '新签', label: '新签' }, { value: '客户服务', label: '客户服务' }]} />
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
