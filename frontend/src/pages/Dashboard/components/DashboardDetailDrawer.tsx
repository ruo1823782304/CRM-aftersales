import Table from './DashboardTable';
import React, { useEffect, useMemo, useState } from 'react';
import { Alert, App, Button, Drawer, Empty, Input, Spin } from 'antd';
import { ExportOutlined, SearchOutlined } from '@ant-design/icons';
import apiRequest from '../../../utils/request';
import { formatBusinessDate, isBusinessDateField } from '../../../utils/businessDates';
import type { DashboardDetailRequest } from './DashboardDetailContext';
import { useDashboardDetail } from './DashboardDetailContext';
import ContractDataTable from './ContractDataTable';
import { contractRangeLabel } from '../utils/contractWorkspace';
import { defaultDetailGroup, detailGroupLabel, detailSummaryColumns, summarizeDetails, type DetailSummary } from '../utils/detailGroups';
import { exportTableToCsv } from '../utils/exportTable';

const LABELS: Record<string, string> = {
  responsible: '责任人', manager: '责任人', serviceManager: '客服经理', primaryResponsible: '首要责任人',
  customerName: '客户名称', productName: '产品/模块', productModule: '产品模块', contractNo: '合同编号',
  contractName: '合同名称', paymentRound: '开票/回款笔次', focus: '关注标识', status: '状态',
  needChange: '是否需要变更', amount: '金额', estimatedAmount: '预测维护金额', actualAmount: '预计/实际签署金额',
  diffAmount: '差异金额', anomalyCategory: '异常类别', anomalyDetail: '异常明细', anomalySituation: '异常情况',
  situation: '异常情况', reason: '原因', issueNo: '问题编号', title: '标题', projectNo: '项目编号',
  projectName: '项目名称', projectManager: '项目经理', version: '版本', patchVersion: '补丁版本',
  receiver: '接收人', receiverConfirmed: '是否确认', updated: '是否更新', date: '时间', expected: '应完成',
  done: '已完成', pending: '待完成', visit: '回访', inspection: '巡检', issueTracking: '问题追踪', serviceReport: '服务报告',
  customerGrade: '客户等级', changeCount: '变更次数', expectedChangeTime: '预计变更时间',
  invoiceDueDate: '应开票时间', expectedPaymentTime: '预计回款时间', paymentDueDate: '应回款时间', canSign: '是否能正常签署', paymentType: '款项类型',
  expectedSignDate: '预计签署时间', expectedInvoiceTime: '预计开票时间', maintainStart: '维护开始时间', maintainEnd: '维护结束时间',
  currentStatus: '当前状态', majorCategory: '大类', category: '分类',
  customerCount: '客户数', recordCount: '笔次/合同数', starred: '星标', currentProgress: '目前进度',
  submitTime: '提出时间', planYear: '计划年度', planMonth: '计划月份', deadlineDate: '截止日期',
  completionTime: '完成时间', flowArriveTime: '流程到达时间', adjustType: '关注分类', maintainType: '维护类型',
  statusCategory: '状态分类', outputAmount: '产出（万元）',
  bidTimeType: '中标时间', bidDate: '中标日期', leadNumber: '线索编号', leadName: '线索名称',
  customerRelationOwner: '客户关系责任人', bidAmount: '中标金额', contractSignDate: '合同签署日期',
  publicationName: '发文名称', notificationDate: '通知时间', followStatus: '跟进状态', dealPrice: '成交价', progress: '进度',
  createTime: '创建时间', updateTime: '修改时间', applyTime: '申请时间', changedTime: '变更后时间', changeReason: '变更原因',
};

const BUSINESS_PROMOTION_COLUMNS = [
  'publicationName', 'customerName', 'productModule', 'serviceManager', 'followStatus', 'dealPrice', 'progress',
];

const downloadBlob = (blob: Blob, fileName: string) => {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.click();
  URL.revokeObjectURL(url);
};

interface DashboardDetailDrawerProps {
  request: DashboardDetailRequest | null;
  onClose: () => void;
}

const DashboardDetailDrawer: React.FC<DashboardDetailDrawerProps> = ({ request, onClose }) => {
  const { message } = App.useApp();
  const openDetail = useDashboardDetail();
  const [rows, setRows] = useState<Record<string, any>[]>([]);
  const [detailColumns, setDetailColumns] = useState<{ key: string; title: string }[]>([]);
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(false);
  const [failed, setFailed] = useState(false);
  const [expanded, setExpanded] = useState<{ label: string; members: Record<string, any>[] } | null>(null);
  const group = expanded ? 'raw' : request ? request.groupBy ?? defaultDetailGroup(request) : 'raw';

  useEffect(() => {
    if (!request) return;
    let active = true;
    setRows([]);
    setDetailColumns([]);
    setKeyword('');
    setExpanded(null);
    setLoading(true);
    setFailed(false);
    const params = {
      moduleType: request.moduleType,
      metricKey: request.metricKey,
      ...(request.filters || {}),
    };
    apiRequest.get('/crm/dashboard/detail', { params })
      .then((res: any) => {
        if (!active) return;
        setRows(res.data?.rows || []);
        setDetailColumns(res.data?.columns || []);
      })
      .catch(() => { if (active) setFailed(true); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [request]);

  const terms = keyword.split(',').map((term) => term.trim()).filter(Boolean);
  const filteredRows = useMemo(() => {
    const currentRows = expanded?.members ?? rows;
    if (!terms.length) return currentRows;
    return currentRows.filter((row) => terms.every((term) => Object.entries(row).some(([key, value]) =>
      String(request?.moduleType === 'contract' && isBusinessDateField(key) ? formatBusinessDate(value) ?? '' : value ?? '').toLowerCase().includes(term.toLowerCase()))));
  }, [rows, expanded, terms, request?.moduleType]);

  const columns = useMemo(() => {
    const availableKeys = Array.from(new Set(filteredRows.flatMap((row) => Object.keys(row)))).filter((key) => key !== 'id');
    const schema = detailColumns.length ? detailColumns : (
      request?.moduleType === 'business_promotion'
        ? BUSINESS_PROMOTION_COLUMNS.filter((key) => availableKeys.includes(key))
        : availableKeys
    ).map((key) => ({ key, title: LABELS[key] || key }));
    return schema.map(({ key, title }) => ({
      title: expanded && request?.moduleType === 'invoice' && request.filters?.completionGroup === 'remaining' && key === 'amount' ? '计入剩余开票金额（元）' : title,
      dataIndex: key,
      key,
      width: 140,
      ellipsis: true,
      render: (value: any, row?: Record<string, any>) => {
        if (value == null || value === '') return '-';
        if (key === 'taskName' && request?.moduleType === 'market_promotion' && !request.filters?.taskId && !request.filters?.taskName && openDetail)
          return <button type="button" className="dashboard-drilldown" onClick={() => openDetail({ ...request, title: `市场调研推广 · ${value}`, groupBy: 'raw', filters: { ...request.filters, taskId: row?.taskId } })}>{value}</button>;
        if (request?.moduleType === 'market_promotion' && ['followDates', 'followProgress'].includes(key))
          return <span style={{ whiteSpace: 'pre-line' }}>{key === 'followDates'
            ? String(value).split(/\r?\n/).map(date => formatBusinessDate(date)).join('\n') : value}</span>;
        if (key === 'starred') return Number(value) === 1 ? '★ 已标星' : '未标星';
        if (isBusinessDateField(key)) return formatBusinessDate(value);
        return typeof value === 'number' ? value.toLocaleString('zh-CN') : value;
      },
    }));
  }, [detailColumns, filteredRows, request, openDetail, expanded]);

  const summaryRows = useMemo(() => group === 'raw' ? [] : summarizeDetails(filteredRows, group), [filteredRows, group]);
  const hasMergedRows = summaryRows.some(row => row.members.length > 1);
  const summarySchema = request ? detailSummaryColumns(group, filteredRows, columns.map(({ key, title }) => ({ key, title })), request) : [];
  const drillInto = (row: DetailSummary) => {
    if (!request || row.members.length < 2) return;
    const labelKey = Array.isArray(row.balanceDetails) ? 'contractNo' : ({ customer: 'customerName', contract: 'contractNo', round: 'paymentRound', product: 'productName', patch: 'patchVersion', publication: 'publicationName' } as Record<string, string>)[group] || 'label';
    setExpanded({ label: String(row[labelKey]), members: row.members });
  };
  const summaryColumns = [...summarySchema.map(({ key, title }, index) => ({ key, dataIndex: key, title, width: index === 0 ? 220 : 150,
    sorter: (a: any, b: any) => typeof a[key] === 'number' && typeof b[key] === 'number' ? a[key] - b[key] : String(a[key] ?? '').localeCompare(String(b[key] ?? ''), 'zh-CN'),
    render: (value: any, row: DetailSummary) => {
      const original = columns.find(column => column.key === key);
      const label = original && value !== '多项，展开查看' ? original.render(value)
        : value == null || value === '' ? '—' : typeof value === 'number' ? value.toLocaleString('zh-CN', { maximumFractionDigits: 20 }) : value;
      return index === 0 && row.members.length > 1 ? <button type="button" className="dashboard-drilldown" onClick={() => drillInto(row)}>{label}</button> : label;
    },
  })), { key: 'drill', title: '操作', width: 120, fixed: 'right', render: (_: any, row: DetailSummary) =>
    row.members.length > 1 ? <Button type="link" onClick={() => drillInto(row)}>展开明细（{row.members.length}条）</Button> : null }];

  const handleExport = async () => {
    if (!request) return;
    if (hasMergedRows || expanded) {
      const schema = hasMergedRows ? summarySchema : columns;
      exportTableToCsv(`${request.title}_${hasMergedRows ? detailGroupLabel(group, request) + '汇总' : '原始明细'}`,
        schema.map(column => ({ title: column.title, type: isBusinessDateField(column.key) ? 'date' : ['createTime', 'updateTime', 'actionTime'].includes(column.key) ? 'datetime' : 'auto', get: row => row[column.key] })),
        hasMergedRows ? summaryRows : filteredRows);
      return;
    }
    try {
      const params = {
        moduleType: request.moduleType,
        metricKey: request.metricKey,
        ...(request.filters || {}),
        keyword,
      };
      const blob = await apiRequest.get('/crm/dashboard/detail/export', { params, responseType: 'blob' }) as unknown as Blob;
      downloadBlob(blob, `${request.title || '首页看板明细'}.xlsx`);
    } catch {
      message.error('导出失败');
    }
  };

  return (
    <Drawer
      title={request?.title || '首页看板明细'}
      width="80%"
      rootClassName="crm-drilldown-drawer"
      open={Boolean(request)}
      onClose={onClose}
      extra={<Button icon={<ExportOutlined />} disabled={loading || failed || !filteredRows.length} onClick={handleExport}>{hasMergedRows ? '导出当前汇总' : '导出明细'}</Button>}
    >
      {request && ['contract', 'invoice', 'payment', 'issue', 'patch', 'service', 'business_promotion', 'market_promotion'].includes(request.moduleType) && <div className="contract-detail-range">
        <Button onClick={onClose}>{request.moduleType === 'business_promotion' ? '返回发文统计' : '返回分类统计'}</Button>
        <p>当前选中：{request.title}；{request.filters?.dashboardScopeLabel}；{request.moduleType === 'business_promotion' ? '报价与成交价分别展示；跟进状态、进展按每项任务展示'
          : request.moduleType === 'market_promotion' ? '来源：市场调研推广任务；按每条记录下发时间统计，未知时间仅进入全部。多任务显示公共字段，点击任务名称查看专属字段' : contractRangeLabel(request.filters)}；来源：首页看板。</p>
      </div>}
      {request && (hasMergedRows || expanded) && <div className="contract-detail-range">
        {expanded && <><Button onClick={() => setExpanded(null)}>返回上一级</Button><span> {expanded.label}</span></>}
        <p>{hasMergedRows ? `${detailGroupLabel(group, request)}汇总：${summaryRows.length} 行` : '原始明细'} · {filteredRows.length} 条明细。{hasMergedRows && '单条直接展示完整字段；合并行金额累加，差异字段展开查看。'}</p>
      </div>}
      <Input
        allowClear
        prefix={<SearchOutlined />}
        value={keyword}
        onChange={(event) => setKeyword(event.target.value)}
        placeholder="输入关键词；多个条件用英文逗号分隔，例如：张三,华东"
        style={{ marginBottom: 16 }}
      />
      <Spin spinning={loading}>
        {request?.metricKey === 'issue_total' && request.filters?.showCounts === 1 && (
          <p>
            问题总数 {filteredRows.length} · 进行中 {filteredRows.filter(row => ['待分配', '待解决', '待审核', '待验证', '审核打回到分配人', '验证打回到分配人'].includes(row.status)).length}
            {' · '}异常 {filteredRows.filter(row => !['', '无', '无问题'].includes(String(row.anomalySituation ?? '').trim())).length}
            {' · '}已标星 {filteredRows.filter(row => Number(row.starred) === 1).length}
          </p>
        )}
        {failed ? <Alert type="error" message="明细读取失败，请返回分类统计后重试" /> : hasMergedRows ? (
          <ContractDataTable key={`merged:${group}`} tableKey={`crm_dashboard_detail_merged:${request?.moduleType}:${request?.metricKey}:${group}`}
            columns={summaryColumns} rows={summaryRows} />
        ) : request && ['contract', 'invoice', 'payment', 'issue', 'patch', 'service', 'market_promotion'].includes(request.moduleType) ? (
          <ContractDataTable tableKey={`crm_${request.moduleType}_detail:${request.metricKey}`}
            columns={columns.map(column => ({ ...column, ellipsis: false, sorter: (left: any, right: any) => {
              const a = left[column.key], b = right[column.key];
              return typeof a === 'number' && typeof b === 'number' ? a - b : String(a ?? '').localeCompare(String(b ?? ''), 'zh-CN');
            } }))}
            rows={filteredRows.map((row, index) => Object.fromEntries([
              ...Object.entries(row).map(([key, value]) => [key, isBusinessDateField(key) ? formatBusinessDate(value) : value]),
              ['key', row.sourceKey ?? row.id ?? index],
            ]))} />
        ) : filteredRows.length ? (
          <Table tableKey={`detail/${request?.moduleType}/${request?.metricKey}`}
            rowKey={(row, index) => row.sourceKey ?? (request?.moduleType === 'bid_info'
              ? JSON.stringify([row.id, row.productName, row.phaseStatus]) : row.id ?? index)}
            dataSource={filteredRows}
            columns={columns}
            size="small"
            scroll={{ x: 'max-content', y: '100%' }}
            pagination={{ pageSize: 20, showSizeChanger: true, showTotal: (total) => `共 ${total} 条` }}
          />
        ) : <Empty description="暂无明细" />}
      </Spin>
    </Drawer>
  );
};

export { DashboardDetailDrawer };
