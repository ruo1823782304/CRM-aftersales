import { useCallback, useEffect, useMemo, useState, type MouseEvent, type ReactNode } from 'react';
import {
  App, Button, Col, Drawer, Empty, Input, Progress, Row, Segmented, Space,
  Spin, Table, Tabs, Tag, Typography,
} from 'antd';
import {
  BarChartOutlined, DownloadOutlined, ExportOutlined, ReloadOutlined, SearchOutlined,
} from '@ant-design/icons';
import {
  LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer,
} from 'recharts';
import PivotTable from '../../components/PivotTable';
import type { FieldDef, PivotConfig } from '../../components/PivotTable/types';
import { EMPTY_CONFIG } from '../../components/PivotTable/types';
import {
  exportDetail,
  getDetail,
  getOverview,
  getPivotConfig,
  getPivotData,
  getPivotFields,
  savePivotConfig,
  type WeeklyAnalysisParams,
} from '../../api/weeklyAnalysis';
import '../Dashboard/styles/dashboard.css';
import './weekly-analysis.css';

const { Title, Text } = Typography;

const MODULES = [
  { key: 'contract', label: '新签' },
  { key: 'invoice', label: '开票' },
  { key: 'payment', label: '回款' },
  { key: 'issue', label: '问题' },
  { key: 'handover', label: '结项' },
  { key: 'service', label: '客户服务' },
  { key: 'mojiadi', label: '摸家底' },
  { key: 'patch', label: '补丁' },
];

const ADVANCED_MODULES = [
  { key: 'contract', label: '合同新签' },
  { key: 'invoice', label: '开票管理' },
  { key: 'payment', label: '回款管理' },
  { key: 'issue', label: '售后问题' },
  { key: 'patch', label: '补丁推送' },
  { key: 'customer_service', label: '客户关怀' },
  { key: 'handover', label: '结项转售后' },
  { key: 'mojiadi', label: '摸家底' },
];

const FOCUS_ORDER = ['2周', '4周', '6周', '已超期'];
const CONTRACT_FOCUS_ORDER = ['2周', '4周', '6周', '60天内', '已超期'];
const CHANGE_GROUP_ORDER = ['无需变更', '需要变更'];
const RANGE_OPTIONS = [
  { label: '本周', value: 'week' },
  { label: '本月', value: 'month' },
  { label: '本年', value: 'year' },
];

const DETAIL_LABELS: Record<string, string> = {
  id: 'ID',
  responsible: '责任人',
  manager: '责任人',
  customerName: '客户名称',
  productName: '产品/模块',
  productModule: '产品模块',
  contractNo: '合同编号',
  contractName: '合同名称',
  paymentRound: '笔次',
  issueNo: '问题编号',
  title: '标题',
  projectNo: '项目编号',
  projectName: '项目名称',
  projectManager: '项目经理',
  serviceManager: '客服经理',
  focus: '关注标识',
  canSign: '是否能正常签署',
  status: '状态',
  situation: '异常情况',
  reason: '原因',
  estimatedAmount: '预计金额',
  actualAmount: '实际金额',
  diffAmount: '差异金额',
  amountChangeDirection: '签署金额变更方向',
  amount: '金额',
  needChange: '是否变更',
  paymentType: '款项类型',
  contractAmount: '合同金额',
  paymentCondition: '支付条件',
  changeCount: '变更次数',
  expectedChangeTime: '预计变更时间',
  invoiceDueDate: '应开票时间',
  paymentDueDate: '应回款时间',
  date: '时间',
  expected: '应完成',
  done: '已完成',
  pending: '待完成',
  visit: '回访',
  inspection: '巡检',
  issueTracking: '问题追踪',
  serviceReport: '服务报告',
  version: '版本',
  patchVersion: '补丁版本',
  receiver: '接收人',
  receiverConfirmed: '是否确认',
  updated: '是否更新',
  afterProductName: '调整后产品',
  beforeProductName: '调整前产品',
};

interface ModuleState {
  data: Record<string, any>[];
  fields: FieldDef[];
  config: PivotConfig;
  loading: boolean;
  loaded: boolean;
}

const num = (value: any) => Number(value) || 0;
const money = (value: any) => num(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 });
const pct = (part: number, total: number) => (total > 0 ? Math.round(part / total * 100) : 0);

const downloadBlob = (blob: Blob, fileName: string) => {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(url);
};

export default function WeeklyAnalysis() {
  const { message } = App.useApp();
  const [activeModule, setActiveModule] = useState('contract');
  const [range, setRange] = useState<string>('year');
  const [manager, setManager] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [overview, setOverview] = useState<any>(null);
  const [loading, setLoading] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [drawerTitle, setDrawerTitle] = useState('');
  const [detailRows, setDetailRows] = useState<any[]>([]);
  const [detailParams, setDetailParams] = useState<WeeklyAnalysisParams>({});
  const [detailLoading, setDetailLoading] = useState(false);

  const baseParams = useMemo<WeeklyAnalysisParams>(() => ({
    moduleType: activeModule,
    range,
    year: new Date().getFullYear(),
    manager: manager.trim() || undefined,
    customerName: customerName.trim() || undefined,
  }), [activeModule, range, manager, customerName]);

  const loadOverview = useCallback(() => {
    setLoading(true);
    getOverview(baseParams)
      .then((res: any) => setOverview(res.data || null))
      .catch(() => setOverview(null))
      .finally(() => setLoading(false));
  }, [baseParams]);

  useEffect(() => {
    loadOverview();
  }, [loadOverview]);

  const openDetail = (metricKey: string, title: string, extra?: Partial<WeeklyAnalysisParams>) => {
    const params = { ...baseParams, metricKey, ...extra };
    setDrawerTitle(title);
    setDetailParams(params);
    setDrawerOpen(true);
    setDetailLoading(true);
    getDetail(params)
      .then((res: any) => setDetailRows(res.data?.rows || []))
      .catch(() => setDetailRows([]))
      .finally(() => setDetailLoading(false));
  };

  const handleExport = async () => {
    try {
      const blob = await exportDetail(detailParams) as unknown as Blob;
      downloadBlob(blob, `周报分析明细_${activeModule}.csv`);
    } catch {
      message.error('导出失败');
    }
  };

  const detailColumns = useMemo(() => {
    const keys = Array.from(new Set(detailRows.flatMap(row => Object.keys(row || {})))).filter(key => key !== 'key');
    return keys.map(key => ({
      title: DETAIL_LABELS[key] || key,
      dataIndex: key,
      key,
      width: ['customerName', 'contractName', 'projectName', 'title', 'reason'].includes(key) ? 220 : 120,
      ellipsis: true,
      render: (value: any) => typeof value === 'number' && /amount|金额/i.test(key) ? money(value) : (value ?? '-'),
    }));
  }, [detailRows]);

  const activeLabel = MODULES.find(item => item.key === activeModule)?.label || '';

  return (
    <div className="weekly-analysis-page dashboard-page">
      <div className="weekly-analysis-header">
        <div>
          <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>
            周报分析
          </Title>
          <Text type="secondary">老板周会视图 · {overview?.currentWeek || '-'}</Text>
        </div>
        <Space wrap>
          <Segmented value={range} options={RANGE_OPTIONS} onChange={(value) => setRange(String(value))} />
          <Input
            allowClear
            prefix={<SearchOutlined />}
            placeholder="责任人"
            value={manager}
            onChange={(e) => setManager(e.target.value)}
            className="weekly-filter-input"
          />
          <Input
            allowClear
            prefix={<SearchOutlined />}
            placeholder="客户名称"
            value={customerName}
            onChange={(e) => setCustomerName(e.target.value)}
            className="weekly-filter-input"
          />
          <Button icon={<ReloadOutlined />} onClick={loadOverview}>刷新</Button>
        </Space>
      </div>

      <Tabs
        defaultActiveKey="dashboard"
        items={[
          {
            key: 'dashboard',
            label: '老板周会视图',
            children: (
              <Spin spinning={loading}>
                <div className="dashboard-glass-card weekly-main-card">
                  <div className="module-selector weekly-module-selector">
                    {MODULES.map(module => (
                      <button
                        key={module.key}
                        className={`module-btn ${activeModule === module.key ? 'active' : ''}`}
                        onClick={() => setActiveModule(module.key)}
                        type="button"
                      >
                        {module.label}
                      </button>
                    ))}
                  </div>

                  {overview ? (
                    <>
                      <div className="weekly-meta-row">
                        <Tag color="blue">{activeLabel}</Tag>
                        <span>更新时间：{overview.lastUpdated || '-'}</span>
                        {overview.weeklySnapshot?.hasSnapshot ? (
                          <Tag color={overview.weeklySnapshot.status === '已提交' ? 'green' : 'blue'}>
                            快照：{overview.weeklySnapshot.status || '已汇总'}
                          </Tag>
                        ) : (
                          <Tag color="default">暂无本周快照</Tag>
                        )}
                        {!overview.hasLastYearData && ['contract', 'invoice', 'payment'].includes(activeModule) && (
                          <Tag color="warning">暂无25年同期数据</Tag>
                        )}
                      </div>

                      <SummaryCards cards={overview.summaryCards || []} onOpenDetail={openDetail} />
                      <ModuleDashboard
                        moduleType={activeModule}
                        overview={overview}
                        onOpenDetail={openDetail}
                      />
                      <TrendPanel moduleType={activeModule} rows={overview.trend || []} />
                    </>
                  ) : (
                    <Empty description="暂无周报分析数据" style={{ padding: '56px 0' }} />
                  )}
                </div>
              </Spin>
            ),
          },
          {
            key: 'advanced',
            label: '高级透视',
            children: <AdvancedPivotAnalysis />,
          },
        ]}
      />

      <Drawer
        title={drawerTitle || '明细'}
        width="78vw"
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        extra={<Button icon={<ExportOutlined />} onClick={handleExport}>导出明细</Button>}
      >
        <Spin spinning={detailLoading}>
          {detailRows.length ? (
            <Table
              dataSource={detailRows.map((row, index) => ({ ...row, key: row.id ?? index }))}
              columns={detailColumns}
              size="small"
              scroll={{ x: 'max-content' }}
              pagination={{ pageSize: 20, showSizeChanger: true, showTotal: total => `共 ${total} 条` }}
            />
          ) : (
            <Empty description="暂无明细" />
          )}
        </Spin>
      </Drawer>
    </div>
  );
}

function SummaryCards({ cards, onOpenDetail }: { cards: any[]; onOpenDetail: (key: string, title: string) => void }) {
  return (
    <Row gutter={[12, 12]} className="weekly-summary-grid">
      {(cards || []).map(card => (
        <Col xs={24} sm={12} lg={8} xl={card.label?.length > 5 ? 4 : 5} key={card.key}>
          <button
            type="button"
            className={`weekly-stat-card weekly-stat-${card.level || 'normal'}`}
            onClick={() => card.drillable && onOpenDetail(card.key, card.label)}
          >
            <span className="weekly-stat-label">{card.label}</span>
            <span className="weekly-stat-value">{money(card.value)}</span>
            <span className="weekly-stat-unit">{card.unit}</span>
          </button>
        </Col>
      ))}
    </Row>
  );
}

function ModuleDashboard({
  moduleType,
  overview,
  onOpenDetail,
}: {
  moduleType: string;
  overview: any;
  onOpenDetail: (key: string, title: string, extra?: Partial<WeeklyAnalysisParams>) => void;
}) {
  const sections = overview.sections || {};
  const completed = overview.completed;

  if (moduleType === 'contract') {
    return (
      <Contract246Summary rows={sections.forecastByFocus || sections.forecast || []} onOpenDetail={onOpenDetail} />
    );
  }

  if (moduleType === 'invoice' || moduleType === 'payment') {
    const isInvoice = moduleType === 'invoice';
    return (
      <Change246Summary
        moduleType={moduleType}
        rows={sections.changeForecast || []}
        amountLabel={isInvoice ? '开票金额' : '回款金额'}
        countLabel={isInvoice ? '开票笔次' : '回款笔次'}
        onOpenDetail={onOpenDetail}
      />
    );
  }

  if (moduleType === 'issue') {
    return (
      <>
        <RiskPreview rows={sections.anomalyDetails || []} onOpenDetail={() => onOpenDetail('issue_anomaly', '问题异常明细')} />
        <SimpleTable
          title="问题状态汇总"
          rows={sections.statusSummary || []}
          columns={[['status', '问题状态'], ['count', '数量']]}
        />
        <SimpleTable
          title="按责任人处理情况"
          rows={sections.byManager || []}
          columns={[
            ['manager', '责任人'],
            ['total', '问题数量'],
            ['techSupport', '技术支持'],
            ['customerVerify', '客户验证'],
            ['rdProcessing', '研发处理'],
            ['serviceComm', '客服沟通'],
            ['resolved', '已解决'],
          ]}
        />
      </>
    );
  }

  if (moduleType === 'handover') {
    return (
      <>
        <RiskPreview rows={sections.anomalyByManager || []} onOpenDetail={() => onOpenDetail('handover_anomaly', '结项异常明细')} />
        <SimpleTable
          title="结项状态统计"
          rows={sections.statusStats || []}
          columns={[['status', '流程状态'], ['count', '数量']]}
        />
      </>
    );
  }

  if (moduleType === 'service') {
    const rows = (sections.progressByManager || []).map((row: any) => {
      const expected = num(row.visitExpected) + num(row.inspectionExpected) + num(row.issueTrackingExpected) + num(row.serviceReportExpected);
      const done = num(row.visitDone) + num(row.inspectionDone) + num(row.issueTrackingDone) + num(row.serviceReportDone);
      return { ...row, expected, done, pending: Math.max(expected - done, 0) };
    });
    return (
      <SimpleTable
        title="人员进度"
        rows={rows}
        columns={[
          ['responsible', '责任人'],
          ['customerCount', '客户数'],
          ['expected', '应完成'],
          ['done', '已完成'],
          ['pending', '待完成'],
          ['overduePending', '超期待完成'],
          ['visitOverdue', '回访超期'],
          ['inspectionOverdue', '巡检超期'],
          ['issueTrackingOverdue', '问题追踪超期'],
          ['serviceReportOverdue', '服务报告超期'],
        ]}
        action={<Button size="small" onClick={() => onOpenDetail('service_pending', '客户服务待完成')}>查看待完成</Button>}
      />
    );
  }

  if (moduleType === 'patch') {
    const overall = sections.overallStats || {};
    const statsRows = [
      { label: '补丁版本', value: overall.patchVersionCount },
      { label: '涉及客户', value: overall.customerCount },
      { label: '应推客户', value: overall.shouldPushCustomerCount },
      { label: '已推客户', value: overall.pushedCustomerCount },
      { label: '已确认收到', value: overall.confirmedReceived },
      { label: '未更新客户', value: overall.notUpdatedCount },
    ];
    return (
      <>
        <SimpleTable title="补丁核心汇总" rows={statsRows} columns={[['label', '指标'], ['value', '数量']]} />
        <SimpleTable
          title="补丁客户明细预览"
          rows={sections.details || []}
          columns={[
            ['serviceManager', '客服经理'],
            ['customerName', '客户名称'],
            ['productModule', '产品模块'],
            ['patchVersion', '补丁版本'],
            ['receiverConfirmed', '确认'],
            ['updated', '更新'],
          ]}
          action={<Button size="small" onClick={() => onOpenDetail('patch_not_updated', '补丁未更新客户')}>查看未更新</Button>}
        />
      </>
    );
  }

  if (moduleType === 'mojiadi') {
    const rows = (sections.managerStats || []).map((row: any) => ({
      ...row,
      thisWeek: num(row.thisWeek),
      thisMonth: num(row.thisMonth),
      thisYear: num(row.thisYear),
    }));
    const total = rows.reduce((acc: any, row: any) => ({
      thisWeek: acc.thisWeek + row.thisWeek,
      thisMonth: acc.thisMonth + row.thisMonth,
      thisYear: acc.thisYear + row.thisYear,
    }), { thisWeek: 0, thisMonth: 0, thisYear: 0 });
    return (
      <SimpleTable
        title="摸家底修改统计"
        rows={[
          ...rows,
          { key: 'total', serviceManager: '总计', ...total, isSummary: true },
        ]}
        columns={[
          ['serviceManager', '客户经理'],
          ['thisWeek', '本周修改'],
          ['thisMonth', '本月修改'],
          ['thisYear', '本年修改'],
        ]}
        action={<Button size="small" onClick={() => onOpenDetail('mojiadi_this_week', '摸家底本周修改')}>查看本周明细</Button>}
        rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : ''}
      />
    );
  }

  return <Empty description="暂无模块数据" />;
}

function Contract246Summary({
  rows,
  onOpenDetail,
}: {
  rows: any[];
  onOpenDetail: (key: string, title: string, extra?: Partial<WeeklyAnalysisParams>) => void;
}) {
  const map: Record<string, any> = {};
  (rows || []).forEach(row => { map[row.focus] = row; });
  const data = CONTRACT_FOCUS_ORDER.map(focus => ({
    key: focus,
    focus,
    estimatedAmount: num(map[focus]?.estimatedAmount),
    productCount: num(map[focus]?.productCount),
  }));
  const total = data.reduce((acc, row) => ({
    key: 'total',
    focus: '总计',
    estimatedAmount: acc.estimatedAmount + row.estimatedAmount,
    productCount: acc.productCount + row.productCount,
    isSummary: true,
  }), { key: 'total', focus: '总计', estimatedAmount: 0, productCount: 0, isSummary: true } as any);

  return (
    <div className="chart-container weekly-section">
      <div className="chart-title-row">
        <div className="chart-title">新签 2、4、6 预测</div>
      </div>
      <Table
        rowKey="key"
        dataSource={[...data, total]}
        columns={[
          { title: '行标签', dataIndex: 'focus', width: 160 },
          { title: '求和项:预计维护金额', dataIndex: 'estimatedAmount', align: 'right' as const, render: money },
          { title: '产品数', dataIndex: 'productCount', align: 'right' as const, render: (value: number) => money(value) },
        ]}
        size="small"
        pagination={false}
        className="anomaly-detail-table weekly-pivot-table"
        rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : row.focus === '已超期' ? 'weekly-danger-row' : 'weekly-clickable-row'}
        onRow={(row: any) => ({
          onClick: () => onOpenDetail(
            'contract_forecast',
            row.isSummary ? '新签预测总计' : `新签${row.focus}明细`,
            row.isSummary ? undefined : { focus: row.focus },
          ),
        })}
      />
    </div>
  );
}

function Change246Summary({
  moduleType,
  rows,
  amountLabel,
  countLabel,
  onOpenDetail,
}: {
  moduleType: string;
  rows: any[];
  amountLabel: string;
  countLabel: string;
  onOpenDetail: (key: string, title: string, extra?: Partial<WeeklyAnalysisParams>) => void;
}) {
  const moduleLabel = moduleType === 'invoice' ? '开票' : '回款';
  const groupMap: Record<string, any> = {};
  (rows || []).forEach((group: any) => {
    if (group?.needChange) groupMap[group.needChange] = group;
  });
  const groups = CHANGE_GROUP_ORDER.map(groupName => {
    const group = groupMap[groupName] || {};
    const childMap: Record<string, any> = {};
    (group.children || []).forEach((child: any) => {
      if (child?.focus) childMap[child.focus] = child;
    });
    const children = FOCUS_ORDER.map(focus => {
      const child = childMap[focus] || {};
      return {
        ...child,
        key: child.key || `${groupName}_${focus}`,
        rowType: 'focus',
        needChange: groupName,
        focus,
        amount: num(child.amount),
        roundCount: num(child.roundCount),
      };
    });
    const childAmount = children.reduce((sum, child) => sum + num(child.amount), 0);
    const childRoundCount = children.reduce((sum, child) => sum + num(child.roundCount), 0);
    return {
      ...group,
      key: group.key || groupName,
      rowType: 'group',
      needChange: groupName,
      amount: num(group.amount) || childAmount,
      roundCount: num(group.roundCount) || childRoundCount,
      children,
    };
  });
  const total = groups.reduce((acc: any, row: any) => ({
    ...acc,
    amount: acc.amount + num(row.amount),
    roundCount: acc.roundCount + num(row.roundCount),
  }), { key: 'total', rowType: 'total', needChange: '总计', amount: 0, roundCount: 0, isSummary: true });

  const openRow = (row: any) => {
    if (!row) return;
    if (row.rowType === 'total') {
      onOpenDetail(`${moduleType}_forecast`, `${moduleLabel}预测总计`);
      return;
    }
    const extra: Partial<WeeklyAnalysisParams> = { needChange: row.needChange };
    if (row.focus) extra.focus = row.focus;
    onOpenDetail(
      `${moduleType}_forecast`,
      `${moduleLabel}${row.needChange}${row.focus ? `-${row.focus}` : ''}明细`,
      extra,
    );
  };

  return (
    <div className="chart-container weekly-section">
      <div className="chart-title-row">
        <div className="chart-title">{moduleLabel} 2、4、6 预测</div>
      </div>
      <Table
        rowKey="key"
        dataSource={[...groups, total]}
        columns={[
          {
            title: '是否需要变更',
            dataIndex: 'needChange',
            width: 160,
            render: (value: string, row: any) => row.rowType === 'focus' ? '' : value,
          },
          {
            title: '关注标识',
            dataIndex: 'focus',
            width: 140,
            render: (value: string, row: any) => row.rowType === 'total' ? '' : (value || ''),
          },
          { title: amountLabel, dataIndex: 'amount', align: 'right' as const, render: money },
          { title: countLabel, dataIndex: 'roundCount', align: 'right' as const, render: (value: number) => money(value) },
        ]}
        defaultExpandAllRows
        size="small"
        pagination={false}
        className="anomaly-detail-table weekly-pivot-table"
        rowClassName={(row: any) => {
          if (row.isSummary) return 'subtotal-row';
          if ((row.rowType === 'group' && row.needChange === '需要变更') || row.focus === '已超期') return 'weekly-danger-row';
          return 'weekly-clickable-row';
        }}
        onRow={(row: any) => ({
          onClick: (event: MouseEvent<HTMLElement>) => {
            const target = event.target as HTMLElement;
            if (target.closest('.ant-table-row-expand-icon')) return;
            openRow(row);
          },
        })}
      />
    </div>
  );
}

function CompletedTable({
  section,
  title,
  metricKey,
  onOpenDetail,
}: {
  section: any;
  title: string;
  metricKey: string;
  onOpenDetail: (key: string, title: string) => void;
}) {
  if (!section?.rows) {
    return <Empty description="暂无已完成数据，请先上传已完成汇总" style={{ margin: '24px 0' }} />;
  }
  const rows = [
    ...(section.rows || []).map((row: any, index: number) => ({ ...row, key: index })),
    {
      key: 'total',
      category: '小计(元)',
      thisWeek: section.totalThisWeek,
      thisMonth: section.totalThisMonth,
      thisYear: section.totalThisYear,
      lastYearSamePeriod: section.totalLastYear,
      isSummary: true,
    },
  ];
  return (
    <SimpleTable
      title={title}
      rows={rows}
      columns={[
        ['category', title],
        ['thisWeek', '本周', 'money'],
        ['thisMonth', '本月', 'money'],
        ['thisYear', '本年', 'money'],
        ['lastYearSamePeriod', `${new Date().getFullYear() - 1}年同期`, 'money'],
      ]}
      action={<Button size="small" onClick={() => onOpenDetail(metricKey, title)}>查看明细</Button>}
      rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : ''}
    />
  );
}

function ContractProgress({ rows, onOpenDetail }: { rows: any[]; onOpenDetail: (key: string, title: string) => void }) {
  const map: Record<string, any> = {};
  (rows || []).forEach(row => { map[row.status] = row; });
  const done = num(map['已完成']?.estimatedAmount);
  const pending = num(map['待完成']?.estimatedAmount);
  const should = done + pending;
  const tableRows = ['已完成', '待完成', '超期待完成', '正常待完成', '不能完成'].map(status => ({
    key: status,
    status,
    productCount: num(map[status]?.productCount),
    estimatedAmount: num(map[status]?.estimatedAmount),
    rate: pct(num(map[status]?.estimatedAmount), should),
  }));
  return (
    <div className="chart-container weekly-section">
      <div className="chart-title-row">
        <div className="chart-title">预测进度</div>
        <Progress percent={pct(done, should)} size="small" className="weekly-progress" />
      </div>
      <Table
        rowKey="key"
        dataSource={tableRows}
        columns={[
          { title: '状态', dataIndex: 'status' },
          { title: '产品数', dataIndex: 'productCount', align: 'right' as const },
          { title: '预计金额', dataIndex: 'estimatedAmount', align: 'right' as const, render: money },
          { title: '占比', dataIndex: 'rate', align: 'right' as const, render: (value) => `${value}%` },
        ]}
        size="small"
        pagination={false}
        className="anomaly-detail-table"
        onRow={(row) => ({
          onClick: () => onOpenDetail(row.status === '超期待完成' ? 'contract_overdue' : 'contract_pending', row.status),
        })}
      />
    </div>
  );
}

function Forecast246({
  moduleType,
  rows,
  amountLabel,
  countLabel,
  onOpenDetail,
}: {
  moduleType: string;
  rows: any[];
  amountLabel: string;
  countLabel: string;
  onOpenDetail: (key: string, title: string, extra?: Partial<WeeklyAnalysisParams>) => void;
}) {
  const map: Record<string, any> = {};
  (rows || []).forEach(row => { map[row.focus] = row; });
  const data = FOCUS_ORDER.map(focus => ({
    key: focus,
    focus,
    amount: num(map[focus]?.amount),
    roundCount: num(map[focus]?.roundCount),
  }));
  return (
    <SimpleTable
      title="246预测"
      rows={data}
      columns={[
        ['focus', '关注标识'],
        ['amount', amountLabel, 'money'],
        ['roundCount', countLabel],
      ]}
      onRow={(row: any) => ({
        onClick: () => onOpenDetail(`${moduleType}_forecast`, `${row.focus}${countLabel}`, { focus: row.focus }),
      })}
    />
  );
}

function RiskPreview({
  rows,
  onOpenDetail,
}: {
  rows: any[];
  onOpenDetail: () => void;
}) {
  const preview = (rows || []).slice(0, 6);
  return (
    <SimpleTable
      title="异常 / 风险明细"
      rows={preview}
      columns={[
        ['responsible', '责任人'],
        ['manager', '责任人'],
        ['customerName', '客户名称'],
        ['situation', '异常情况'],
        ['status', '状态'],
        ['reason', '原因'],
      ]}
      action={<Button size="small" danger onClick={onOpenDetail}>查看全部</Button>}
    />
  );
}

function SimpleTable({
  title,
  rows,
  columns,
  action,
  rowClassName,
  onRow,
}: {
  title: string;
  rows: any[];
  columns: [string, string, 'money'?][];
  action?: ReactNode;
  rowClassName?: (row: any) => string;
  onRow?: (row: any) => any;
}) {
  const visibleColumns = columns.filter(([key]) => (rows || []).some(row => row?.[key] !== undefined && row?.[key] !== null && row?.[key] !== ''));
  const tableColumns = (visibleColumns.length ? visibleColumns : columns.slice(0, 2)).map(([key, label, type]) => ({
    title: label,
    dataIndex: key,
    key,
    ellipsis: true,
    align: type === 'money' || /count|数量|金额|完成|客户|产品/.test(label) ? 'right' as const : 'left' as const,
    render: (value: any) => type === 'money' ? money(value) : (value ?? '-'),
  }));
  return (
    <div className="chart-container weekly-section">
      <div className="chart-title-row">
        <div className="chart-title">{title}</div>
        {action}
      </div>
      {(rows || []).length ? (
        <Table
          rowKey={(row, index) => row.key ?? row.id ?? index}
          dataSource={rows}
          columns={tableColumns}
          size="small"
          pagination={false}
          className="anomaly-detail-table"
          rowClassName={rowClassName}
          onRow={onRow}
          scroll={{ x: 'max-content' }}
        />
      ) : (
        <Empty description="暂无数据" />
      )}
    </div>
  );
}

function TrendPanel({ moduleType, rows }: { moduleType: string; rows: any[] }) {
  const moduleRows = (rows || []).filter(row => row.moduleType === moduleType || row.moduleType === (moduleType === 'service' ? 'customer_service' : moduleType));
  if (!moduleRows.length) return null;
  return (
    <div className="chart-container weekly-section">
      <div className="chart-title">近12周数据变化</div>
      <ResponsiveContainer width="100%" height={220}>
        <LineChart data={moduleRows}>
          <CartesianGrid strokeDasharray="3 3" stroke="#edf1f7" />
          <XAxis dataKey="weekKey" fontSize={12} />
          <YAxis fontSize={12} />
          <Tooltip />
          <Line type="monotone" dataKey="totalCount" name="总量" stroke="#0071e3" strokeWidth={2} dot={{ r: 3 }} />
          <Line type="monotone" dataKey="newCount" name="新增" stroke="#34c759" strokeWidth={2} dot={{ r: 3 }} />
          <Line type="monotone" dataKey="changedCount" name="变更" stroke="#ff9500" strokeWidth={2} dot={{ r: 3 }} />
        </LineChart>
      </ResponsiveContainer>
    </div>
  );
}

function AdvancedPivotAnalysis() {
  const [moduleStates, setModuleStates] = useState<Record<string, ModuleState>>(() => {
    const init: Record<string, ModuleState> = {};
    ADVANCED_MODULES.forEach(m => {
      init[m.key] = { data: [], fields: [], config: EMPTY_CONFIG, loading: false, loaded: false };
    });
    return init;
  });

  const loadModule = useCallback(async (moduleKey: string) => {
    const state = moduleStates[moduleKey];
    if (state?.loaded) return;

    setModuleStates(prev => ({
      ...prev,
      [moduleKey]: { ...prev[moduleKey], loading: true },
    }));

    try {
      const [dataRes, fieldsRes, configRes] = await Promise.all([
        getPivotData(moduleKey),
        getPivotFields(moduleKey),
        getPivotConfig(moduleKey).catch(() => ({ data: null })),
      ]);

      let config = EMPTY_CONFIG;
      if (configRes.data?.configJson) {
        try {
          config = JSON.parse(configRes.data.configJson);
        } catch {}
      }

      setModuleStates(prev => ({
        ...prev,
        [moduleKey]: {
          data: dataRes.data || [],
          fields: (fieldsRes.data || []).map((f: any) => ({
            field: f.field,
            title: f.title,
            type: f.type || 'string',
          })),
          config,
          loading: false,
          loaded: true,
        },
      }));
    } catch {
      setModuleStates(prev => ({
        ...prev,
        [moduleKey]: { ...prev[moduleKey], loading: false },
      }));
    }
  }, [moduleStates]);

  const handleConfigChange = useCallback((moduleKey: string, config: PivotConfig) => {
    setModuleStates(prev => ({
      ...prev,
      [moduleKey]: { ...prev[moduleKey], config },
    }));
    savePivotConfig(moduleKey, JSON.stringify(config)).catch(() => {});
  }, []);

  return (
    <div className="dashboard-glass-card">
      <Tabs
        tabPosition="left"
        onChange={loadModule}
        items={ADVANCED_MODULES.map(m => ({
          key: m.key,
          label: m.label,
          children: (
            <Spin spinning={moduleStates[m.key]?.loading || false}>
              {moduleStates[m.key]?.loaded ? (
                moduleStates[m.key].data.length > 0 ? (
                  <PivotTable
                    data={moduleStates[m.key].data}
                    fields={moduleStates[m.key].fields}
                    initialConfig={moduleStates[m.key].config}
                    onConfigChange={(cfg) => handleConfigChange(m.key, cfg)}
                  />
                ) : (
                  <Empty description="暂无数据" />
                )
              ) : (
                <Empty description="点击左侧模块加载透视数据" />
              )}
            </Spin>
          ),
        }))}
      />
    </div>
  );
}
