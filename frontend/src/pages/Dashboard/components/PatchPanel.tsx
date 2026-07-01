import React, { useEffect, useState } from 'react';
import { Table, Spin, Empty } from 'antd';
import { useNavigate } from 'react-router-dom';
import AnomalyStatsTable from './AnomalyStatsTable';
import SectionHeader from './SectionHeader';
import { exportTableToCsv } from '../utils/exportTable';
import { getPatchStats } from '../../../api/dashboard';

const DEFAULT_PATCH_STATS = {
  monthlyStats: [],
  overallStats: {},
  moduleStats: [],
  taskModuleStats: [],
  details: [],
  byManager: [],
  anomalyStats: [],
  anomalyDetails: [],
  anomalyTrend: [],
};

const PatchPanel: React.FC = () => {
  const navigate = useNavigate();
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getPatchStats()
      .then((res: any) => {
        if (!cancelled) setData(res.data || DEFAULT_PATCH_STATS);
      })
      .catch(() => {
        if (!cancelled) setData(DEFAULT_PATCH_STATS);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) return <div style={{ textAlign: 'center', padding: 40 }}><Spin /></div>;
  if (!data) return <Empty />;

  const num = (value: any) => Number(value) || 0;
  const currentYear = new Date().getFullYear();
  const moduleRows = (data.moduleStats || []).map((r: any, i: number) => ({
    ...r,
    key: `${r.productModule || 'module'}-${i}`,
    patchVersionCount: num(r.patchVersionCount),
    customerCount: num(r.customerCount),
    shouldPushCustomerCount: num(r.shouldPushCustomerCount),
    pushedCustomerCount: num(r.pushedCustomerCount),
    notPushedCustomerCount: num(r.notPushedCustomerCount),
    confirmedReceived: num(r.confirmedReceived),
    updatedCount: num(r.updatedCount),
    notUpdatedCount: num(r.notUpdatedCount),
  }));
  const taskRows = (data.taskModuleStats || []).map((r: any, i: number) => ({
    ...r,
    key: `${r.productModule || 'module'}-${r.patchVersion || 'patch'}-${i}`,
    taskCount: num(r.taskCount),
    shouldPushCustomerCount: num(r.shouldPushCustomerCount),
    confirmedCustomerCount: num(r.confirmedCustomerCount),
    pendingCustomerCount: num(r.pendingCustomerCount),
  }));

  const buildPath = (pathname: string, params: Record<string, string | number | undefined>) => {
    const query = new URLSearchParams();
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== '' && value !== '未填写') {
        query.set(key, String(value));
      }
    });
    const queryString = query.toString();
    return queryString ? `${pathname}?${queryString}` : pathname;
  };

  const linkNumber = (value: any, pathname: string, params: Record<string, string | number | undefined> = {}) => (
    <button
      type="button"
      onClick={() => navigate(buildPath(pathname, params))}
      style={{
        padding: 0,
        border: 0,
        background: 'transparent',
        color: '#1677ff',
        cursor: 'pointer',
        font: 'inherit',
        fontWeight: 600,
      }}
    >
      {num(value).toLocaleString()}
    </button>
  );

  return (
    <div>
      {/* ① 按模块整体统计 */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="按模块整体统计"
          onExport={() => exportTableToCsv('补丁按模块整体统计', [
            { title: '产品模块', get: (r: any) => r.productModule },
            { title: '补丁版本数', get: (r: any) => r.patchVersionCount },
            { title: '涉及客户数', get: (r: any) => r.customerCount },
            { title: '应推送客户数', get: (r: any) => r.shouldPushCustomerCount },
            { title: '已推送客户数', get: (r: any) => r.pushedCustomerCount },
            { title: '未推送客户数', get: (r: any) => r.notPushedCustomerCount },
            { title: '已确认收到', get: (r: any) => r.confirmedReceived },
            { title: '已更新', get: (r: any) => r.updatedCount },
            { title: '未更新', get: (r: any) => r.notUpdatedCount },
          ], moduleRows)}
        />
        <Table
          dataSource={moduleRows}
          columns={[
            { title: '产品模块', dataIndex: 'productModule', width: 260 },
            {
              title: '补丁版本数', dataIndex: 'patchVersionCount', align: 'right' as const,
              render: (v: number, r: any) => linkNumber(v, '/patch/task', { productModule: r.productModule, year: currentYear }),
            },
            {
              title: '涉及客户数', dataIndex: 'customerCount', align: 'right' as const,
              render: (v: number, r: any) => linkNumber(v, '/patch/list', { productModule: r.productModule }),
            },
            {
              title: '应推送客户数', dataIndex: 'shouldPushCustomerCount', align: 'right' as const,
              render: (v: number, r: any) => linkNumber(v, '/patch/list', { productModule: r.productModule }),
            },
            {
              title: '已推送客户数', dataIndex: 'pushedCustomerCount', align: 'right' as const,
              render: (v: number, r: any) => linkNumber(v, '/patch/list', { productModule: r.productModule, patchPushStatus: 'pushed' }),
            },
            {
              title: '未推送客户数', dataIndex: 'notPushedCustomerCount', align: 'right' as const,
              render: (v: number, r: any) => linkNumber(v, '/patch/list', { productModule: r.productModule, patchPushStatus: 'notPushed' }),
            },
            {
              title: '已确认收到', dataIndex: 'confirmedReceived', align: 'right' as const,
              render: (v: number, r: any) => linkNumber(v, '/patch/list', { productModule: r.productModule, receiverConfirmed: '是' }),
            },
            {
              title: '已更新', dataIndex: 'updatedCount', align: 'right' as const,
              render: (v: number, r: any) => linkNumber(v, '/patch/list', { productModule: r.productModule, updatedStatus: 'updated' }),
            },
            {
              title: '未更新', dataIndex: 'notUpdatedCount', align: 'right' as const,
              render: (v: number, r: any) => linkNumber(v, '/patch/list', { productModule: r.productModule, updatedStatus: 'notUpdated' }),
            },
          ]}
          pagination={false}
          size="small"
          className="anomaly-detail-table"
          scroll={{ x: 1180 }}
        />
      </div>

      {/* ② 今年补丁任务明细 */}
      <div className="chart-container" style={{ marginBottom: 16 }}>
        <SectionHeader
          title="今年补丁任务明细"
          onExport={() => exportTableToCsv('今年补丁任务明细', [
            { title: '产品模块', get: (r: any) => r.productModule },
            { title: '补丁版本编号', get: (r: any) => r.patchVersion },
            { title: '版本', get: (r: any) => r.version },
            { title: '运维补丁版本号', get: (r: any) => r.opsPatchVersion },
            { title: '建议更新时间', get: (r: any) => r.suggestUpdateTime },
            { title: '任务数', get: (r: any) => r.taskCount },
            { title: '应推送客户数', get: (r: any) => r.shouldPushCustomerCount },
            { title: '已确认客户数', get: (r: any) => r.confirmedCustomerCount },
            { title: '待确认客户数', get: (r: any) => r.pendingCustomerCount },
          ], taskRows)}
        />
        {taskRows.length > 0 ? (
          <Table
            dataSource={taskRows}
            columns={[
              { title: '产品模块', dataIndex: 'productModule', width: 220 },
              { title: '补丁版本编号', dataIndex: 'patchVersion', width: 180 },
              { title: '版本', dataIndex: 'version', width: 100 },
              { title: '运维补丁版本号', dataIndex: 'opsPatchVersion', width: 180 },
              { title: '建议更新时间', dataIndex: 'suggestUpdateTime', width: 130 },
              {
                title: '任务数', dataIndex: 'taskCount', align: 'right' as const,
                render: (v: number, r: any) => linkNumber(v, '/patch/task', { productModule: r.productModule, patchVersion: r.patchVersion, year: currentYear }),
              },
              {
                title: '应推送客户数', dataIndex: 'shouldPushCustomerCount', align: 'right' as const,
                render: (v: number, r: any) => linkNumber(v, '/patch/task', { productModule: r.productModule, patchVersion: r.patchVersion, year: currentYear }),
              },
              {
                title: '已确认客户数', dataIndex: 'confirmedCustomerCount', align: 'right' as const,
                render: (v: number, r: any) => linkNumber(v, '/patch/list', { productModule: r.productModule, patchVersion: r.patchVersion, patchPushStatus: 'pushed' }),
              },
              {
                title: '待确认客户数', dataIndex: 'pendingCustomerCount', align: 'right' as const,
                render: (v: number, r: any) => linkNumber(v, '/patch/task', { productModule: r.productModule, patchVersion: r.patchVersion, year: currentYear }),
              },
            ]}
            pagination={false}
            size="small"
            className="anomaly-detail-table"
            scroll={{ x: 1320 }}
          />
        ) : <Empty description="暂无数据" />}
      </div>

      {/* ③ 异常统计 */}
      <AnomalyStatsTable module="patch" />
    </div>
  );
};

export default PatchPanel;
