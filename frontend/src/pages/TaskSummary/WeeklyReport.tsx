import { useState, useEffect, useCallback } from 'react';
import { App, Row, Col, Card, Table, Tag, Select, Button, Space, Typography, Spin } from 'antd';
import { ExportOutlined, ReloadOutlined, SendOutlined, MergeCellsOutlined, DownloadOutlined } from '@ant-design/icons';
import {
  LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, Legend,
  ResponsiveContainer,
} from 'recharts';
import {
  getMatrix, getModuleSummary, getTrend, consolidate,
  downloadSnapshot, submitToSuperior, getCurrentWeek,
} from '../../api/weeklyReport';

const { Title, Text } = Typography;

const COLORS = ['#1890FF', '#52C41A', '#FAAD14', '#FF4D4F', '#722ED1', '#13C2C2'];
const MODULES = ['合同新签', '开票管理', '回款管理', '售后问题', '补丁推送', '客户关怀'];

const STATUS_DOT: Record<string, { color: string; label: string }> = {
  submitted_changed: { color: '#52C41A', label: '已提交-有变化' },
  submitted_unchanged: { color: '#D9D9D9', label: '已提交-无变化' },
  not_submitted: { color: '#FF4D4F', label: '未提交' },
};

const STATUS_TAG_COLOR: Record<string, string> = {
  '已提交': 'green',
  '部分未提交': 'orange',
  '未提交': 'red',
};

interface MatrixRow {
  name: string;
  modules: Record<string, string>;
  status: string;
}

interface ModuleSummaryRow {
  module: string;
  stock: number;
  increment: number;
  added: number;
  changed: number;
  ratio: string;
  submittedCount: number;
  totalCount: number;
}

export default function WeeklyReport() {
  const { modal, message } = App.useApp();
  const [loading, setLoading] = useState(false);
  const [weekKey, setWeekKey] = useState<string>('');
  const [matrix, setMatrix] = useState<MatrixRow[]>([]);
  const [moduleSummary, setModuleSummary] = useState<ModuleSummaryRow[]>([]);
  const [trendData, setTrendData] = useState<any[]>([]);
  const [snapshotId, setSnapshotId] = useState<number | null>(null);
  const [snapshotStatus, setSnapshotStatus] = useState<string>('');

  const fetchData = useCallback(async (wk?: string) => {
    setLoading(true);
    try {
      const [matrixRes, summaryRes, trendRes] = await Promise.all([
        getMatrix(wk),
        getModuleSummary(wk),
        getTrend(12),
      ]);
      setMatrix(matrixRes.data || []);
      setModuleSummary(summaryRes.data || []);
      setTrendData(trendRes.data || []);
    } catch {
      // 拦截器已处理
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    getCurrentWeek().then(res => {
      const wk = res.data || '';
      setWeekKey(wk);
      fetchData(wk);
    });
  }, [fetchData]);

  const handleConsolidate = () => {
    modal.confirm({
      title: '汇总确认',
      content: '确认将当前所有下属的数据汇总为快照？汇总后可提交给上级。',
      okText: '确认汇总',
      cancelText: '取消',
      onOk: () => {
        return consolidate(weekKey).then(res => {
          const snap = res.data;
          setSnapshotId(snap?.id || null);
          setSnapshotStatus(snap?.status || '已汇总');
          message.success('数据汇总完成，可点击「提交」将汇总数据提交给上级');
        });
      },
    });
  };

  const handleSubmitToSuperior = () => {
    if (!snapshotId) {
      message.warning('请先点击「汇总」按钮聚合下属数据');
      return;
    }
    modal.confirm({
      title: '提交确认',
      content: '确认将汇总数据提交给上级领导？',
      okText: '确认提交',
      cancelText: '取消',
      onOk: () => {
        return submitToSuperior(snapshotId).then(() => {
          setSnapshotStatus('已提交');
          message.success('汇总数据已提交给上级领导');
        });
      },
    });
  };

  const handleDownload = () => {
    if (!snapshotId) {
      message.warning('请先汇总数据');
      return;
    }
    downloadSnapshot(snapshotId).then((res: any) => {
      const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `周报汇总_${weekKey}.xlsx`;
      a.click();
      URL.revokeObjectURL(url);
    });
  };

  const matrixColumns = [
    {
      title: '姓名',
      dataIndex: 'name',
      key: 'name',
      width: 80,
      fixed: 'left' as const,
      render: (v: string) => <span style={{ fontWeight: 500 }}>{v}</span>,
    },
    ...MODULES.map((mod) => ({
      title: mod,
      key: mod,
      width: 90,
      align: 'center' as const,
      render: (_: unknown, record: MatrixRow) => {
        const status = record.modules?.[mod] || 'submitted_unchanged';
        const st = STATUS_DOT[status] || STATUS_DOT.submitted_unchanged;
        return (
          <span
            title={st.label}
            style={{
              display: 'inline-block',
              width: 14,
              height: 14,
              borderRadius: '50%',
              backgroundColor: st.color,
              boxShadow: `0 0 4px ${st.color}66`,
            }}
          />
        );
      },
    })),
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 110,
      render: (v: string) => <Tag color={STATUS_TAG_COLOR[v] || 'default'}>{v}</Tag>,
    },
  ];

  const summaryColumns = [
    { title: '模块', dataIndex: 'module', key: 'module', width: 100, render: (v: string) => <span style={{ fontWeight: 500 }}>{v}</span> },
    { title: '存量合计', dataIndex: 'stock', key: 'stock', width: 90, align: 'right' as const },
    {
      title: '本期增量',
      dataIndex: 'increment',
      key: 'increment',
      width: 90,
      align: 'right' as const,
      render: (v: number) => <span style={{ color: '#52C41A', fontWeight: 600 }}>+{v}</span>,
    },
    { title: '新增数', dataIndex: 'added', key: 'added', width: 80, align: 'right' as const },
    { title: '变更数', dataIndex: 'changed', key: 'changed', width: 80, align: 'right' as const },
    {
      title: '环比变化',
      dataIndex: 'ratio',
      key: 'ratio',
      width: 100,
      render: (v: string) => {
        const color = v?.startsWith('↑') ? '#52C41A' : v?.startsWith('↓') ? '#FF4D4F' : '#8c8c8c';
        return <span style={{ color, fontWeight: 500 }}>{v}</span>;
      },
    },
    {
      title: '提交人数/应提交',
      key: 'submitRatio',
      width: 130,
      align: 'center' as const,
      render: (_: unknown, r: ModuleSummaryRow) => {
        const allDone = r.submittedCount >= r.totalCount;
        return (
          <Tag color={allDone ? 'green' : 'orange'}>
            {r.submittedCount}/{r.totalCount}
          </Tag>
        );
      },
    },
  ];

  return (
    <Spin spinning={loading}>
      <div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 20 }}>
          <Space>
            <Title level={4} style={{ margin: 0 }}>周报汇总</Title>
            {weekKey && <Tag>{weekKey}</Tag>}
            {snapshotStatus === '已汇总' && <Tag color="blue">已汇总，待提交</Tag>}
            {snapshotStatus === '已提交' && <Tag color="green">已提交给上级</Tag>}
          </Space>
          <Space>
            <Button
              type="primary"
              ghost
              icon={<MergeCellsOutlined />}
              onClick={handleConsolidate}
              disabled={snapshotStatus === '已汇总' || snapshotStatus === '已提交'}
            >
              汇总
            </Button>
            <Button
              type="primary"
              icon={<SendOutlined />}
              onClick={handleSubmitToSuperior}
              disabled={snapshotStatus !== '已汇总'}
            >
              提交
            </Button>
            <Button icon={<DownloadOutlined />} onClick={handleDownload} disabled={!snapshotId}>
              导出
            </Button>
            <Button icon={<ReloadOutlined />} onClick={() => {
              setSnapshotId(null);
              setSnapshotStatus('');
              fetchData(weekKey);
            }}>
              刷新
            </Button>
          </Space>
        </div>

        <Card
          title="提交进度矩阵"
          styles={{ body: { padding: '12px 16px' } }}
          extra={
            <Text type="secondary" style={{ fontSize: 12 }}>
              下属提交 → 组长汇总提交 → 经理汇总提交 → 总监查看
            </Text>
          }
        >
          <div style={{ marginBottom: 12, display: 'flex', gap: 20 }}>
            {Object.entries(STATUS_DOT).map(([, v]) => (
              <span key={v.label} style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 13, color: '#595959' }}>
                <span style={{ display: 'inline-block', width: 10, height: 10, borderRadius: '50%', backgroundColor: v.color }} />
                {v.label}
              </span>
            ))}
          </div>
          <Table
            columns={matrixColumns}
            dataSource={matrix}
            pagination={false}
            size="small"
            rowKey="name"
            scroll={{ x: 800 }}
            bordered
          />
        </Card>

        <Card title="增量汇总表" style={{ marginTop: 16 }} styles={{ body: { padding: '12px 16px' } }}>
          <Table
            columns={summaryColumns}
            dataSource={moduleSummary}
            pagination={false}
            size="small"
            rowKey="module"
            bordered
            summary={() => {
              const totalStock = moduleSummary.reduce((s, r) => s + r.stock, 0);
              const totalIncr = moduleSummary.reduce((s, r) => s + r.increment, 0);
              const totalAdded = moduleSummary.reduce((s, r) => s + r.added, 0);
              const totalChanged = moduleSummary.reduce((s, r) => s + r.changed, 0);
              return (
                <Table.Summary.Row>
                  <Table.Summary.Cell index={0}><strong>合计</strong></Table.Summary.Cell>
                  <Table.Summary.Cell index={1} align="right"><strong>{totalStock}</strong></Table.Summary.Cell>
                  <Table.Summary.Cell index={2} align="right">
                    <strong style={{ color: '#52C41A' }}>+{totalIncr}</strong>
                  </Table.Summary.Cell>
                  <Table.Summary.Cell index={3} align="right"><strong>{totalAdded}</strong></Table.Summary.Cell>
                  <Table.Summary.Cell index={4} align="right"><strong>{totalChanged}</strong></Table.Summary.Cell>
                  <Table.Summary.Cell index={5} />
                  <Table.Summary.Cell index={6} />
                </Table.Summary.Row>
              );
            }}
          />
        </Card>

        {trendData.length > 0 && (
          <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
            <Col span={24}>
              <Card title="增量趋势" styles={{ body: { padding: '12px 16px' } }}>
                <ResponsiveContainer width="100%" height={320}>
                  <LineChart data={trendData}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                    <XAxis dataKey="weekKey" fontSize={12} />
                    <YAxis fontSize={12} />
                    <Tooltip />
                    <Legend />
                    {MODULES.map((mod, i) => (
                      <Line
                        key={mod}
                        type="monotone"
                        dataKey={mod}
                        stroke={COLORS[i]}
                        strokeWidth={2}
                        dot={{ r: 3 }}
                        activeDot={{ r: 5 }}
                      />
                    ))}
                  </LineChart>
                </ResponsiveContainer>
              </Card>
            </Col>
          </Row>
        )}
      </div>
    </Spin>
  );
}
