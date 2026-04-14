import React, { useState, useMemo } from 'react';
import { Row, Col, Card, Statistic, Table, Tag, Radio, Select, Button, DatePicker, Space, Typography, message } from 'antd';
import { ArrowUpOutlined, ArrowDownOutlined, BarChartOutlined } from '@ant-design/icons';
import {
  LineChart, Line, BarChart, Bar, PieChart, Pie,
  XAxis, YAxis, CartesianGrid, Tooltip, Legend,
  ResponsiveContainer, Cell,
} from 'recharts';
import type { ColumnsType } from 'antd/es/table';
import { dashboardData, generateTodos, generateAnomalies, generateDashboardByModule } from '../../mock/data';

const { Title } = Typography;
const { RangePicker } = DatePicker;

const COLORS = ['#1890FF', '#52C41A', '#FAAD14', '#FF4D4F', '#722ED1', '#13C2C2'];
const LINE_KEYS = ['新签', '开票', '回款', '问题', '补丁', '回访'] as const;

const DASHBOARD_MODULES = [
  { label: '全部模块', value: 'all' },
  { label: '合同新签', value: '合同新签' },
  { label: '开票管理', value: '开票管理' },
  { label: '回款管理', value: '回款管理' },
  { label: '售后问题', value: '售后问题' },
  { label: '补丁推送', value: '补丁推送' },
  { label: '客户回访', value: '客户回访' },
  { label: '客户巡检', value: '客户巡检' },
  { label: '其他服务', value: '其他服务' },
];

type TodoItem = ReturnType<typeof generateTodos>[number];
type AnomalyItem = ReturnType<typeof generateAnomalies>[number];

const Dashboard: React.FC = () => {
  const [timeRange, setTimeRange] = useState('month');

  const [selectedModule, setSelectedModule] = useState('all');
  const [customDateRange, setCustomDateRange] = useState<[unknown, unknown] | null>(null);
  const [moduleChartData, setModuleChartData] = useState<ReturnType<typeof generateDashboardByModule> | null>(null);
  const [chartGenerated, setChartGenerated] = useState(false);

  const todos = useMemo(() => generateTodos(5), []);
  const anomalies = useMemo(() => generateAnomalies('综合', 5), []);

  const { kpiCards, anomalyTrend, invoicePayment, anomalyDistribution, moduleCompletion } = dashboardData;

  const handleGenerateChart = () => {
    if (selectedModule === 'all') {
      message.info('请选择具体模块后再生成图表');
      return;
    }
    const data = generateDashboardByModule(selectedModule, 6);
    setModuleChartData(data);
    setChartGenerated(true);
    message.success(`已生成「${selectedModule}」图表`);
  };

  const todoColumns: ColumnsType<TodoItem> = [
    {
      title: '来源',
      dataIndex: 'category',
      key: 'category',
      width: 80,
      render: (t: string) => <Tag color="blue">{t}</Tag>,
    },
    {
      title: '内容',
      key: 'content',
      ellipsis: true,
      render: (_: unknown, r: TodoItem) =>
        `${r.customer}${r.category}事项待处理`,
    },
    { title: '客户', dataIndex: 'customer', key: 'customer', width: 100 },
    { title: '时间', dataIndex: 'date', key: 'date', width: 110 },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 80,
      render: (s: string) => {
        const colorMap: Record<string, string> = {
          '已完成': 'green', '待处理': 'orange', '处理中': 'blue', '已关闭': 'default',
        };
        return <Tag color={colorMap[s] || 'default'}>{s}</Tag>;
      },
    },
  ];

  const anomalyColumns: ColumnsType<AnomalyItem> = [
    {
      title: '来源',
      dataIndex: 'product',
      key: 'product',
      width: 100,
      render: (t: string) => <Tag color="red">{t}</Tag>,
    },
    { title: '类型', dataIndex: 'level', key: 'level', width: 70 },
    { title: '客户', dataIndex: 'customer', key: 'customer', width: 100 },
    { title: '责任人', dataIndex: 'responsible', key: 'responsible', width: 80 },
    { title: '时间', dataIndex: 'createDate', key: 'createDate', width: 110 },
  ];

  const detailColumns: ColumnsType<{ key: string; primaryName: string; customer: string; amount: number; status: string; responsible: string; date: string }> = [
    { title: '名称', dataIndex: 'primaryName', width: 220, ellipsis: true },
    { title: '客户', dataIndex: 'customer', width: 100 },
    {
      title: '金额', dataIndex: 'amount', width: 120, align: 'right',
      render: (v: number) => v.toLocaleString(),
    },
    {
      title: '状态', dataIndex: 'status', width: 90,
      render: (v: string) => {
        const colorMap: Record<string, string> = { '已完成': 'green', '进行中': 'blue', '待处理': 'orange', '已超期': 'red' };
        return <Tag color={colorMap[v] || 'default'}>{v}</Tag>;
      },
    },
    { title: '责任人', dataIndex: 'responsible', width: 80 },
    { title: '日期', dataIndex: 'date', width: 110 },
  ];

  return (
    <div style={{ padding: 0 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 20 }}>
        <Title level={4} style={{ margin: 0 }}>工作台</Title>
        <Radio.Group
          value={timeRange}
          onChange={(e) => setTimeRange(e.target.value)}
          optionType="button"
          buttonStyle="solid"
        >
          <Radio.Button value="today">今日</Radio.Button>
          <Radio.Button value="week">本周</Radio.Button>
          <Radio.Button value="month">本月</Radio.Button>
          <Radio.Button value="quarter">本季度</Radio.Button>
        </Radio.Group>
      </div>

      <Row gutter={[16, 16]}>
        {kpiCards.map((kpi, i) => (
          <Col span={4} key={i}>
            <Card hoverable styles={{ body: { padding: '20px 16px' } }}>
              <Statistic
                title={<span style={{ fontSize: 13, color: '#8c8c8c' }}>{kpi.title}</span>}
                value={kpi.value}
                suffix={kpi.unit}
                precision={kpi.unit === '%' ? 1 : 0}
                style={{
                  color: kpi.trend === 'up' ? '#52C41A' : '#FF4D4F',
                  fontSize: 28,
                  fontWeight: 600,
                }}
                prefix={kpi.trend === 'up' ? <ArrowUpOutlined /> : <ArrowDownOutlined />}
              />
              <div style={{ marginTop: 8, fontSize: 12, color: kpi.trend === 'up' ? '#52C41A' : '#FF4D4F' }}>
                较上期 {kpi.trend === 'up' ? '+' : ''}{kpi.change}{kpi.unit === '%' ? '%' : ''}
              </div>
            </Card>
          </Col>
        ))}
      </Row>

      <Card
        style={{ marginTop: 16 }}
        title="模块筛选与按需图表"
        styles={{ body: { padding: '16px' } }}
        extra={
          <Space>
            <Select
              value={selectedModule}
              onChange={(v) => { setSelectedModule(v); setChartGenerated(false); }}
              style={{ width: 150 }}
              options={DASHBOARD_MODULES}
            />
            <RangePicker
              onChange={(dates) => setCustomDateRange(dates as [unknown, unknown] | null)}
              style={{ width: 240 }}
            />
            <Button
              type="primary"
              icon={<BarChartOutlined />}
              onClick={handleGenerateChart}
            >
              生成图表
            </Button>
          </Space>
        }
      >
        {!chartGenerated ? (
          <div style={{ textAlign: 'center', padding: '60px 0', color: '#8c8c8c' }}>
            <BarChartOutlined style={{ fontSize: 48, marginBottom: 16, color: '#d9d9d9' }} />
            <div style={{ fontSize: 14 }}>请选择模块和时间范围，点击「生成图表」查看明细数据</div>
          </div>
        ) : moduleChartData && (
          <div>
            <Row gutter={[16, 16]}>
              <Col span={12}>
                <Card title={`${selectedModule} - 异常趋势`} size="small" styles={{ body: { padding: '8px 12px' } }}>
                  <ResponsiveContainer width="100%" height={260}>
                    <LineChart data={moduleChartData.anomalyTrend}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                      <XAxis dataKey="period" fontSize={12} />
                      <YAxis fontSize={12} />
                      <Tooltip />
                      <Legend />
                      <Line type="monotone" dataKey="异常数" stroke="#FF4D4F" strokeWidth={2} dot={{ r: 3 }} />
                      <Line type="monotone" dataKey="已处理" stroke="#52C41A" strokeWidth={2} dot={{ r: 3 }} />
                    </LineChart>
                  </ResponsiveContainer>
                </Card>
              </Col>
              <Col span={12}>
                <Card title={`${selectedModule} - 开票回款进度`} size="small" styles={{ body: { padding: '8px 12px' } }}>
                  <ResponsiveContainer width="100%" height={260}>
                    <BarChart data={moduleChartData.invoicePayment}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                      <XAxis dataKey="period" fontSize={12} />
                      <YAxis fontSize={12} />
                      <Tooltip formatter={(v) => `${(v ?? 0) as number}万`} />
                      <Legend />
                      <Bar dataKey="开票金额" fill="#1890FF" radius={[4, 4, 0, 0]} />
                      <Bar dataKey="回款金额" fill="#52C41A" radius={[4, 4, 0, 0]} />
                    </BarChart>
                  </ResponsiveContainer>
                </Card>
              </Col>
            </Row>
            <Card
              title={`${selectedModule} - 明细数据`}
              size="small"
              style={{ marginTop: 16 }}
              styles={{ body: { padding: '8px 12px' } }}
            >
              <Table
                columns={detailColumns}
                dataSource={moduleChartData.detailData}
                size="small"
                rowKey="key"
                pagination={{
                  pageSize: 10,
                  showSizeChanger: true,
                  showTotal: (total) => `共 ${total} 条`,
                }}
              />
            </Card>
          </div>
        )}
      </Card>

      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col span={12}>
          <Card title="异常趋势折线图" styles={{ body: { padding: '12px 16px' } }}>
            <ResponsiveContainer width="100%" height={300}>
              <LineChart data={anomalyTrend}>
                <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                <XAxis dataKey="month" fontSize={12} />
                <YAxis fontSize={12} />
                <Tooltip />
                <Legend />
                {LINE_KEYS.map((key, i) => (
                  <Line
                    key={key}
                    type="monotone"
                    dataKey={key}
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
        <Col span={12}>
          <Card title="开票回款进度柱状图" styles={{ body: { padding: '12px 16px' } }}>
            <ResponsiveContainer width="100%" height={300}>
              <BarChart data={invoicePayment}>
                <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                <XAxis dataKey="month" fontSize={12} />
                <YAxis fontSize={12} />
                <Tooltip formatter={(v) => `${(v ?? 0) as number}万`} />
                <Legend />
                <Bar dataKey="开票金额" fill="#1890FF" radius={[4, 4, 0, 0]} />
                <Bar dataKey="回款金额" fill="#52C41A" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </Card>
        </Col>
      </Row>

      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col span={12}>
          <Card title="异常来源分布饼图" styles={{ body: { padding: '12px 16px' } }}>
            <ResponsiveContainer width="100%" height={300}>
              <PieChart>
                <Pie
                  data={anomalyDistribution}
                  dataKey="value"
                  nameKey="name"
                  cx="50%"
                  cy="50%"
                  outerRadius={100}
                  label={(props: any) => {
                    const name = props?.name ?? '';
                    const percent = typeof props?.percent === 'number' ? props.percent : 0;
                    return `${name} ${(percent * 100).toFixed(0)}%`;
                  }}
                >
                  {anomalyDistribution.map((_, i) => (
                    <Cell key={i} fill={COLORS[i % COLORS.length]} />
                  ))}
                </Pie>
                <Tooltip />
                <Legend />
              </PieChart>
            </ResponsiveContainer>
          </Card>
        </Col>
        <Col span={12}>
          <Card title="各模块完成率横向柱状图" styles={{ body: { padding: '12px 16px' } }}>
            <ResponsiveContainer width="100%" height={300}>
              <BarChart data={moduleCompletion} layout="vertical" margin={{ left: 10 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                <XAxis type="number" domain={[0, 100]} fontSize={12} tickFormatter={(v) => `${v}%`} />
                <YAxis type="category" dataKey="name" width={85} fontSize={12} />
                <Tooltip formatter={(v) => `${(v ?? 0) as number}%`} />
                <Bar dataKey="value" barSize={18} radius={[0, 4, 4, 0]}>
                  {moduleCompletion.map((_, i) => (
                    <Cell key={i} fill={COLORS[i % COLORS.length]} />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </Card>
        </Col>
      </Row>

      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col span={12}>
          <Card title="最新待办速览" styles={{ body: { padding: '8px 16px' } }}>
            <Table
              columns={todoColumns}
              dataSource={todos}
              pagination={false}
              size="small"
              rowKey="key"
            />
          </Card>
        </Col>
        <Col span={12}>
          <Card title="最新异常速览" styles={{ body: { padding: '8px 16px' } }}>
            <Table
              columns={anomalyColumns}
              dataSource={anomalies}
              pagination={false}
              size="small"
              rowKey="key"
            />
          </Card>
        </Col>
      </Row>
    </div>
  );
};

export default Dashboard;
