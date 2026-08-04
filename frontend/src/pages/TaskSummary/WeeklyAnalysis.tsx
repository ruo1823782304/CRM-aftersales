import { useCallback, useEffect, useMemo, useState, type MouseEvent, type ReactNode } from 'react';
import {
  App, Button, Drawer, Empty, Input, Progress, Space,
  Spin, Table, Tabs, Tag, Typography,
} from 'antd';
import {
  BarChartOutlined, DownloadOutlined, ExportOutlined, MergeCellsOutlined, ReloadOutlined, SearchOutlined,
} from '@ant-design/icons';
import { consolidate, downloadSnapshot, getCurrentWeek } from '../../api/weeklyReport';
import {
  LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer,
} from 'recharts';
import PivotTable from '../../components/PivotTable';
import type { FieldDef, PivotConfig } from '../../components/PivotTable/types';
import { EMPTY_CONFIG } from '../../components/PivotTable/types';
import {
  HANDOVER_SITUATIONS,
  ISSUE_SITUATIONS,
  moveNoProblemLast,
  UNCLASSIFIED,
} from '../Dashboard/anomalyTaxonomy';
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
  { key: 'issue', label: '售后问题' },
  { key: 'patch', label: '补丁推送' },
  { key: 'service', label: '客户服务' },
  { key: 'handover', label: '结项转售后' },
  { key: 'mojiadi', label: '摸家底' },
  { key: 'business_promotion', label: '商务推广' },
  { key: 'business_lead', label: '线索跟进' },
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
  { key: 'business_promotion', label: '商务推广' },
  { key: 'business_lead', label: '线索跟进' },
];

const FOCUS_ORDER = ['2周', '4周', '6周', '已超期'];
const CONTRACT_FOCUS_ORDER = ['2周', '4周', '6周', '60天内', '90天内', '已超期'];
const CHANGE_GROUP_ORDER = ['无需变更', '需要变更'];
const HANDOVER_STATUS_ORDER = ['待处理', '已办结', '已打回'];
const HANDOVER_ADJUST_TYPES = ['本周新增', '历史完成'];

const DETAIL_LABELS: Record<string, string> = {
  id: 'ID',
  responsible: '责任人',
  manager: '责任人',
  customerName: '客户名称',
  productName: '产品/模块',
  productModule: '产品模块',
  contractNo: '合同编号',
  contractName: '合同名称',
  paymentRound: '回款笔次',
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
  anomalySituation: '异常情况',
  anomalyCategory: '异常类别',
  anomalyDetail: '异常明细',
  anomalyType: '异常情况',
  reason: '原因',
  currentProgress: '目前进度',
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
  adjustType: '关注标识',
  afterProductName: '调整后产品',
  beforeProductName: '调整前产品',
  customerNature: '客户性质',
  promotionProduct: '推广产品',
  expectedOutputAmount: '预计产出（万元）',
  expectedCompletionDate: '应完成时间',
  cycleDays: '时间周期',
  expectedChangeDate: '预计变更时间',
  anomalyReason: '异常原因',
  currentStage: '当前节点',
  stakeDate: '打桩日期',
  stakeStatus: '打桩情况',
  groupChatReturned: '交流群是否回传',
  returnDate: '回传日期',
  fiveStakeExecution: '五个桩子执行情况',
  fiveStakeDate: '五个桩子打桩日期',
  fiveStakeReviewDate: '五个桩子review日期',
  statusCategory: '状态分类',
  followUpDescription: '跟进情况说明',
  leadStatus: '线索状态',
  leadType: '线索类型',
  leadCategory: '线索分类',
  leadRegion: '线索区域',
  businessDirection: '业务方向',
  businessLine: '业务条线',
  leadDescription: '线索描述',
  productInfo: '产品信息',
  leadName: '线索名称',
  registrationDate: '登记日期',
  ourParticipants: '我方参与人',
  externalParticipants: '外方参与人',
  externalParticipantTitles: '外方参与人职务',
  externalContact: '外方参与联系方式',
  leadConfirmationDate: '确认线索日期',
  discoveryScenario: '发现场景',
  expectedProjectDirector: '预计项目总监',
  feedbackInfo: '反馈信息',
  registrant: '登记人',
  projectApprovalDate: '立项日期',
  businessOwner: '业务负责人',
  customerRelationOwner: '客户关系负责人',
  bidFlag: '是否投标',
  currentStakeNumber: '当前桩子编号',
  leadNumber: '线索编号',
  freezeDeadline: '冻结截止日期',
  feedbackFrequency: '反馈频度',
  followUpPlan: '后续计划说明',
};

interface ModuleState {
  data: Record<string, any>[];
  fields: FieldDef[];
  config: PivotConfig;
  loading: boolean;
  loaded: boolean;
}

// 把 createTime（"yyyy-MM-dd HH:mm:ss"）格式化为 M.D，如 6.1
const formatMonthDay = (createTime: any): string => {
  const text = String(createTime ?? '').slice(0, 10);
  const [, m, d] = text.split('-');
  return m && d ? `${Number(m)}.${Number(d)}` : '';
};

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
  const { message, modal } = App.useApp();
  const [activeModule, setActiveModule] = useState('contract');
  const [manager, setManager] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [overview, setOverview] = useState<any>(null);
  const [loading, setLoading] = useState(false);
  const [consolidating, setConsolidating] = useState(false);
  const [consolidateInfo, setConsolidateInfo] = useState<{ snapshotId?: number; weekKey?: string; lastTime?: string } | null>(null);
  const [snapshotDownloading, setSnapshotDownloading] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [drawerTitle, setDrawerTitle] = useState('');
  const [detailRows, setDetailRows] = useState<any[]>([]);
  const [detailParams, setDetailParams] = useState<WeeklyAnalysisParams>({});
  const [detailLoading, setDetailLoading] = useState(false);

  const baseParams = useMemo<WeeklyAnalysisParams>(() => ({
    moduleType: activeModule,
    year: new Date().getFullYear(),
    manager: manager.trim() || undefined,
    customerName: customerName.trim() || undefined,
  }), [activeModule, manager, customerName]);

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

  // 执行汇总：成功后展示数据口径（时间范围 + 本次汇总时间），并刷新分析数据
  const runConsolidate = useCallback((weekKey: string | undefined, force: boolean) => {
    setConsolidating(true);
    return consolidate(weekKey, force)
      .then((res: any) => {
        const data = res.data;
        // 后端校验到仍有模块未提交的人员时返回 needConfirm + notSubmitted，不实际汇总
        if (res.needConfirm) {
          const names = (res.notSubmitted || []).join('、');
          modal.confirm({
            title: '部分人员尚有本周数据未提交',
            content: `以下人员仍有模块尚未提交本周数据：${names}。是否继续汇总（未提交模块的数据按空处理）？`,
            okText: '继续汇总',
            cancelText: '取消',
            onOk: () => runConsolidate(weekKey, true),
          });
          return;
        }
        setConsolidateInfo({
          snapshotId: data?.id,
          weekKey: data?.weekKey || weekKey,
          lastTime: data?.createTime || new Date().toLocaleString('zh-CN'),
        });
        message.success('汇总成功');
        loadOverview();
      })
      .catch(() => { /* 拦截器已提示 */ })
      .finally(() => setConsolidating(false));
  }, [modal, message, loadOverview]);

  const startConsolidate = () => {
    return getCurrentWeek()
      .then((res: any) => runConsolidate(res.data || undefined, false))
      .catch(() => runConsolidate(undefined, false));
  };

  const handleConsolidate = () => {
    modal.confirm({
      title: '确认汇总',
      content: '点击汇总后会清空上周数据并汇总本周数据，是否确认？',
      okText: '确认',
      cancelText: '取消',
      onOk: startConsolidate,
    });
  };

  const latestSnapshotId = consolidateInfo?.snapshotId || overview?.weeklySnapshot?.id;

  const handleDownloadSnapshot = async () => {
    if (!latestSnapshotId) {
      message.warning('请先汇总生成Excel');
      return;
    }
    setSnapshotDownloading(true);
    try {
      const blob = await downloadSnapshot(latestSnapshotId) as unknown as Blob;
      const weekKey = consolidateInfo?.weekKey || overview?.weeklySnapshot?.weekKey || overview?.currentWeek || '最新';
      downloadBlob(blob, `周报汇总_${weekKey}.xlsx`);
    } catch {
      message.error('下载失败');
    } finally {
      setSnapshotDownloading(false);
    }
  };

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
      title: key === 'serviceManager' && (activeModule === 'handover' || activeModule === 'mojiadi')
        ? '客户经理'
        : key === 'paymentRound' && activeModule === 'invoice'
          ? '开票笔次'
          : (DETAIL_LABELS[key] || key),
      dataIndex: key,
      key,
      width: ['customerName', 'contractName', 'projectName', 'title', 'reason'].includes(key) ? 220 : 120,
      ellipsis: true,
      render: (value: any) => typeof value === 'number' && /amount|金额/i.test(key) ? money(value) : (value ?? '-'),
    }));
  }, [detailRows, activeModule]);

  const activeLabel = MODULES.find(item => item.key === activeModule)?.label || '';

  return (
    <div className="weekly-analysis-page dashboard-page">
      <div className="weekly-analysis-header">
        <div>
          <Title level={4} style={{ margin: 0, color: '#1d1d1f', fontWeight: 700 }}>
            周报分析
          </Title>
          <Text type="secondary">周报数据视图 · {overview?.currentWeek || '-'}</Text>
        </div>
        <Space wrap>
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
          <Button
            type="primary"
            icon={<MergeCellsOutlined />}
            loading={consolidating}
            onClick={handleConsolidate}
          >
            汇总
          </Button>
          <Button
            icon={<DownloadOutlined />}
            loading={snapshotDownloading}
            disabled={!latestSnapshotId}
            onClick={handleDownloadSnapshot}
          >
            下载
          </Button>
          <Button icon={<ReloadOutlined />} onClick={loadOverview}>刷新</Button>
        </Space>
      </div>

      {consolidateInfo && (
        <div className="weekly-meta-row" style={{ marginBottom: 8 }}>
          <Tag color="green">本次数据口径：{consolidateInfo.weekKey || '-'}</Tag>
          <span>本次汇总时间：{consolidateInfo.lastTime || '-'}</span>
        </div>
      )}

      <Tabs
        defaultActiveKey="dashboard"
        items={[
          {
            key: 'dashboard',
            label: '周报数据视图',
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

                  {overview?.hasWeeklyData ? (
                    <>
                      <div className="weekly-meta-row">
                        <Tag color="blue">{activeLabel}</Tag>
                        <span>更新时间：{overview.lastUpdated || '-'}</span>
                        {overview.weeklySnapshot?.hasSnapshot ? (
                          <Tag color={overview.weeklySnapshot.status === '已提交' ? 'green' : 'blue'}>
                            数据来源：{formatMonthDay(overview.weeklySnapshot.createTime)}汇总已提交周报后数据
                          </Tag>
                        ) : (
                          <Tag color="default">暂无本周快照</Tag>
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
                    <Empty description="暂无本周周报数据，请先提交并汇总本周数据" style={{ padding: '56px 0' }} />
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
    <div className="weekly-summary-grid">
      {(cards || []).map(card => (
        <button
          type="button"
          className={`weekly-stat-card weekly-stat-${card.level || 'normal'}${card.drillable ? '' : ' weekly-stat-static'}`}
          onClick={() => card.drillable && onOpenDetail(card.key, card.label)}
          aria-disabled={!card.drillable}
          key={card.key}
        >
          <span className="weekly-stat-label">{card.label}</span>
          <span className="weekly-stat-value">{money(card.value)}</span>
          <span className="weekly-stat-unit">{card.unit}</span>
        </button>
      ))}
    </div>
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
        <WeeklyAnomalyMatrix
          moduleType="issue"
          rows={sections.weeklyAnomalyStats || sections.anomalyDetails || []}
          onOpenDetail={onOpenDetail}
        />
        <SimpleTable
          title="问题状态汇总"
          rows={sections.statusSummary || []}
          columns={[['status', '问题状态'], ['count', '数量', 'number']]}
          summary={{ labelKey: 'status', label: '汇总', sumKeys: ['count'] }}
          numberAlign="right"
        />
        <SimpleTable
          title="按责任人处理情况"
          rows={sections.byManager || []}
          columns={[
            ['manager', '责任人'],
            ['total', '问题数量', 'number'],
            ['techSupport', '技术支持', 'number'],
            ['customerVerify', '客户验证', 'number'],
            ['rdProcessing', '研发处理', 'number'],
            ['serviceComm', '客服沟通', 'number'],
            ['resolved', '已解决', 'number'],
          ]}
        />
      </>
    );
  }

  if (moduleType === 'handover') {
    return (
      <>
        <WeeklyAnomalyMatrix
          moduleType="handover"
          rows={sections.weeklyAnomalyStats || sections.anomalyByManager || []}
          onOpenDetail={onOpenDetail}
        />
        <HandoverStatusSummary rows={sections.statusStats || []} onOpenDetail={onOpenDetail} />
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
          ['customerCount', '客户数', 'number'],
          ['expected', '应完成', 'number'],
          ['done', '已完成', 'number'],
          ['pending', '待完成', 'number'],
          ['overduePending', '超期待完成', 'number'],
          ['visitOverdue', '回访超期', 'number'],
          ['inspectionOverdue', '巡检超期', 'number'],
          ['issueTrackingOverdue', '问题追踪超期', 'number'],
          ['serviceReportOverdue', '服务报告超期', 'number'],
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
        <SimpleTable title="补丁核心汇总" rows={statsRows} columns={[['label', '指标'], ['value', '数量', 'number']]} />
        <SimpleTable
          title="补丁客户明细预览"
          rows={sections.details || []}
          columns={[
            ['serviceManager', '客服经理'],
            ['customerName', '客户名称'],
            ['productModule', '产品模块'],
            ['patchVersion', '补丁版本'],
            ['receiverConfirmed', '确认', 'status'],
            ['updated', '更新', 'status'],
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
        title="摸家底新增统计"
        rows={[
          ...rows,
          { key: 'total', serviceManager: '总计', ...total, isSummary: true },
        ]}
        columns={[
          ['serviceManager', '客户经理'],
          ['thisWeek', '本周新增', 'number'],
          ['thisMonth', '本月新增', 'number'],
          ['thisYear', '本年新增', 'number'],
        ]}
        action={<Button size="small" onClick={() => onOpenDetail('mojiadi_this_week', '摸家底本周新增')}>查看本周明细</Button>}
        rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : ''}
      />
    );
  }

  if (moduleType === 'business_promotion') {
    const overall = sections.overallStats || {};
    return (
      <SimpleTable
        title="商务推广本周汇总"
        rows={[
          { key: 'total', label: '商务推广总数', count: num(overall.totalCount) },
          { key: 'new', label: '本周新增', count: num(overall.newCount) },
          { key: 'changed', label: '本周变更', count: num(overall.changedCount) },
        ]}
        columns={[
          ['label', '统计项'],
          ['count', '数量', 'number'],
        ]}
      />
    );
  }

  if (moduleType === 'business_lead') {
    const overall = sections.overallStats || {};
    return (
      <>
        <SimpleTable
          title="线索跟进本周汇总"
          rows={[
            { key: 'total', label: '线索总数', count: num(overall.totalCount) },
            { key: 'new', label: '本周新增', count: num(overall.newCount) },
            { key: 'changed', label: '本周变更', count: num(overall.changedCount) },
          ]}
          columns={[[ 'label', '统计项' ], [ 'count', '数量', 'number' ]]}
        />
        <SimpleTable
          title="线索明细预览"
          rows={sections.details || []}
          columns={[
            ['leadNumber', '线索编号'],
            ['customerName', '客户名称'],
            ['customerRelationOwner', '客户关系负责人'],
            ['statusCategory', '状态分类'],
            ['currentStage', '当前节点'],
            ['needChange', '是否需要变更', 'status'],
            ['followUpDescription', '跟进情况说明'],
          ]}
          action={<Button size="small" onClick={() => onOpenDetail('business_lead_total', '线索跟进明细')}>查看全部明细</Button>}
        />
      </>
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

function HandoverStatusSummary({
  rows,
  onOpenDetail,
}: {
  rows: any[];
  onOpenDetail: (key: string, title: string, extra?: Partial<WeeklyAnalysisParams>) => void;
}) {
  const normalizedRows = rows || [];

  const buildRows = (adjustType: string, withProjectChildren: boolean) => {
    const statusMap: Record<string, any> = {};
    normalizedRows
      .filter((group: any) => (group.adjustType === '本周新增' ? '本周新增' : '历史完成') === adjustType)
      .forEach((group: any) => {
        if (group?.status) statusMap[group.status] = group;
      });
    const groups = HANDOVER_STATUS_ORDER.map(status => {
      const group = statusMap[status] || {};
      const children = withProjectChildren
        ? (group.children || []).map((child: any, index: number) => ({
          ...child,
          key: child.key || `${adjustType}_${status}_${child.projectName || index}`,
          rowType: 'project',
          adjustType,
          status,
          label: child.projectName || '未填项目',
          count: num(child.count),
        })).filter((child: any) => num(child.count) > 0)
        : undefined;
      return {
        ...group,
        key: `${adjustType}_${status}`,
        rowType: 'status',
        adjustType,
        status,
        label: status,
        count: num(group.count) || (children || []).reduce((sum: number, child: any) => sum + num(child.count), 0),
        ...(children ? { children } : {}),
      };
    });
    const total = groups.reduce((acc: any, row: any) => ({
      ...acc,
      count: acc.count + num(row.count),
    }), { key: `${adjustType}_total`, rowType: 'total', adjustType, label: '总计', count: 0, isSummary: true });
    return [...groups, total];
  };

  const openRow = (row: any) => {
    if (!row) return;
    const adjustType = row.adjustType === '本周新增' ? '本周新增' : '历史完成';
    if (row.rowType === 'total') {
      onOpenDetail('handover_status', `${adjustType}结项总计`, { adjustType });
      return;
    }
    const extra: Partial<WeeklyAnalysisParams> = { adjustType, status: row.status };
    if (row.rowType === 'project') extra.projectName = row.projectName;
    onOpenDetail('handover_status', `${adjustType}结项${row.status}${row.rowType === 'project' ? `-${row.projectName || '未填项目'}` : ''}明细`, extra);
  };

  const renderTable = (adjustType: string) => (
    <div className="chart-container weekly-section">
      <div className="chart-title-row">
        <div className="chart-title">{adjustType}结项状态统计</div>
      </div>
      <Table
        rowKey="key"
        dataSource={buildRows(adjustType, true)}
        columns={[
          {
            title: '结项状态',
            dataIndex: 'label',
            width: 320,
            render: (value: string, row: any) => row.isSummary ? <span style={{ fontWeight: 700 }}>{value}</span> : value,
          },
          { title: '项目数量', dataIndex: 'count', align: 'right' as const, render: (value: number) => money(value) },
        ]}
        defaultExpandAllRows
        size="small"
        pagination={false}
        className="anomaly-detail-table weekly-pivot-table"
        rowClassName={(row: any) => row.isSummary ? 'subtotal-row' : 'weekly-clickable-row'}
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

  return (
    <>
      {HANDOVER_ADJUST_TYPES.map(adjustType => renderTable(adjustType))}
    </>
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
        ['roundCount', countLabel, 'number'],
      ]}
      onRow={(row: any) => ({
        onClick: () => onOpenDetail(`${moduleType}_forecast`, `${row.focus}${countLabel}`, { focus: row.focus }),
      })}
    />
  );
}

type WeeklyAnomalyModule = 'issue' | 'handover';

interface WeeklyAnomalyDisplayRow {
  key: string;
  sub: string;
  count: number;
  isSummary?: boolean;
}

const WEEKLY_ANOMALY_CFG: Record<WeeklyAnomalyModule, {
  subLabel: string;
  countLabel: string;
  orderedSubs: readonly string[];
  metricKey: string;
  allTitle: string;
  rowSub: (row: any) => string;
}> = {
  issue: {
    subLabel: '具体分类',
    countLabel: '异常问题数量',
    orderedSubs: ISSUE_SITUATIONS,
    metricKey: 'issue_situation',
    allTitle: '问题异常 / 风险明细',
    rowSub: (row: any) => row.situation || row.anomalySituation || row.anomalyType || UNCLASSIFIED,
  },
  handover: {
    subLabel: '异常情况',
    countLabel: '数量',
    orderedSubs: HANDOVER_SITUATIONS,
    metricKey: 'handover_anomaly',
    allTitle: '结项异常 / 风险明细',
    rowSub: (row: any) => row.situation || row.anomalySituation || row.status || UNCLASSIFIED,
  },
};

function normalizeWeeklyAnomalySub(value: any) {
  const text = String(value ?? '').trim();
  if (!text) return UNCLASSIFIED;
  return text === '待处理' ? '超期未处理' : text;
}

function WeeklyAnomalyMatrix({
  moduleType,
  rows,
  onOpenDetail,
}: {
  moduleType: WeeklyAnomalyModule;
  rows: any[];
  onOpenDetail: (key: string, title: string, extra?: Partial<WeeklyAnalysisParams>) => void;
}) {
  const cfg = WEEKLY_ANOMALY_CFG[moduleType];
  const displayRows = useMemo<WeeklyAnomalyDisplayRow[]>(() => {
    const countMap: Record<string, number> = {};
    const orderedSubs = [...cfg.orderedSubs];

    (rows || []).forEach((row) => {
      const sub = normalizeWeeklyAnomalySub(cfg.rowSub(row));
      if (!orderedSubs.includes(sub)) orderedSubs.push(sub);
      const hasAggregatedCount = row?.count !== undefined || row?.productCount !== undefined;
      const count = hasAggregatedCount ? num(row.count ?? row.productCount) : 1;
      countMap[sub] = (countMap[sub] || 0) + count;
    });
    const finalOrderedSubs = moduleType === 'issue' ? moveNoProblemLast(orderedSubs) : orderedSubs;

    let total = 0;
    const data: WeeklyAnomalyDisplayRow[] = finalOrderedSubs.map((sub) => {
      const count = countMap[sub] || 0;
      total += count;
      return { key: sub, sub, count };
    });
    data.push({ key: '__summary__', sub: '汇总', count: total, isSummary: true });
    return data;
  }, [rows, cfg]);

  const openRow = (row: WeeklyAnomalyDisplayRow) => {
    const extra = row.isSummary ? undefined : { anomalySituation: row.sub };
    const title = row.isSummary ? cfg.allTitle : `${cfg.allTitle} - ${row.sub}`;
    onOpenDetail(cfg.metricKey, title, extra);
  };

  return (
    <div className="chart-container weekly-section">
      <div className="chart-title-row">
        <div className="chart-title">异常 / 风险明细</div>
        <Button size="small" danger onClick={() => openRow(displayRows[displayRows.length - 1])}>查看全部</Button>
      </div>
      {displayRows.length > 1 ? (
        <Table
          rowKey="key"
          dataSource={displayRows}
          columns={[
            {
              title: cfg.subLabel,
              dataIndex: 'sub',
              render: (value: string, row: WeeklyAnomalyDisplayRow) => (
                row.isSummary ? <span style={{ fontWeight: 700 }}>汇总</span> : value
              ),
            },
            {
              title: cfg.countLabel,
              dataIndex: 'count',
              width: 150,
              align: 'right' as const,
              render: (value: number, row: WeeklyAnomalyDisplayRow) => (
                <span
                  className="weekly-drilldown-number"
                  onClick={() => openRow(row)}
                  title="点击查看明细"
                >
                  {value.toLocaleString()}
                </span>
              ),
            },
          ]}
          size="small"
          pagination={false}
          bordered
          className="anomaly-detail-table weekly-anomaly-matrix"
          rowClassName={(row) => row.isSummary ? 'subtotal-row' : ''}
        />
      ) : (
        <Empty description="暂无异常统计" />
      )}
    </div>
  );
}

function SimpleTable({
  title,
  rows,
  columns,
  action,
  rowClassName,
  onRow,
  summary,
  numberAlign = 'center',
}: {
  title: string;
  rows: any[];
  columns: [string, string, ('text' | 'number' | 'money' | 'status')?][];
  action?: ReactNode;
  rowClassName?: (row: any) => string;
  onRow?: (row: any) => any;
  summary?: { labelKey: string; label: string; sumKeys: string[] };
  numberAlign?: 'left' | 'center' | 'right';
}) {
  const visibleColumns = columns.filter(([key]) => (rows || []).some(row => row?.[key] !== undefined && row?.[key] !== null && row?.[key] !== ''));
  const tableColumns = (visibleColumns.length ? visibleColumns : columns.slice(0, 2)).map(([key, label, configuredType], index) => {
    const values = (rows || [])
      .map(row => row?.[key])
      .filter(value => value !== undefined && value !== null && value !== '');
    const type = configuredType || (values.length > 0 && values.every(value => typeof value === 'number') ? 'number' : 'text');
    const align = type === 'money' ? 'right' as const
      : type === 'number' ? numberAlign
        : type === 'status' ? 'center' as const : 'left' as const;
    return {
      title: label,
      dataIndex: key,
      key,
      ellipsis: true,
      align,
      width: type === 'money' ? 160 : type === 'number' ? 124 : type === 'status' ? 112 : index === 0 ? 180 : 168,
      className: `weekly-table-cell weekly-table-cell-${type}`,
      render: (value: any) => {
        if (value === undefined || value === null || value === '') return '-';
        if (type === 'money') return <span className="weekly-tabular-number">{money(value)}</span>;
        if (type === 'number') {
          const display = typeof value === 'number' ? value.toLocaleString('zh-CN') : value;
          return <span className="weekly-tabular-number">{display}</span>;
        }
        return value;
      },
    };
  });
  const minTableWidth = tableColumns.reduce((total, column) => total + Number(column.width || 0), 0);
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
          className="anomaly-detail-table weekly-data-table"
          rowClassName={rowClassName}
          onRow={onRow}
          scroll={{ x: Math.max(minTableWidth, 720) }}
          summary={() => summary ? (
            <Table.Summary.Row className="subtotal-row">
              {(visibleColumns.length ? visibleColumns : columns.slice(0, 2)).map(([key], index) => {
                let value: ReactNode = '-';
                if (key === summary.labelKey) value = summary.label;
                if (summary.sumKeys.includes(key)) {
                  value = (rows || []).reduce((total, row) => total + (Number(row?.[key]) || 0), 0).toLocaleString('zh-CN');
                }
                return (
                  <Table.Summary.Cell
                    index={index}
                    key={key}
                    align={summary.sumKeys.includes(key) ? numberAlign : undefined}
                  >
                    {value}
                  </Table.Summary.Cell>
                );
              })}
            </Table.Summary.Row>
          ) : null}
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

  // Tabs 的 onChange 不会在首个默认激活的标签上触发，需主动加载第一个模块
  useEffect(() => {
    loadModule(ADVANCED_MODULES[0].key);
    // eslint-disable-next-line react-hooks/exhaustive-deps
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
