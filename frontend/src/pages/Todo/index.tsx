import React, { useState, useEffect, useCallback } from 'react';
import { Card, Form, Input, Select, Button, Table, Tag, Space, DatePicker } from 'antd';
import { SearchOutlined, ReloadOutlined } from '@ant-design/icons';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { listTodos, type TodoQuery, type TodoItem } from '../../api/todo';
import dayjs from 'dayjs';

const { Option } = Select;
const { RangePicker } = DatePicker;

const categoryColorMap: Record<string, string> = {
  新签: '#1890FF',
  开票: '#52C41A',
  回款: '#722ED1',
  问题: '#FF4D4F',
  补丁: '#FAAD14',
  客户服务: '#13C2C2',
};

const statusColorMap: Record<string, string> = {
  待处理: '#FAAD14',
  处理中: '#1890FF',
};

const sourceRouteMap: Record<string, string> = {
  contract_anomaly: '/contract/anomaly',
  invoice_anomaly: '/invoice/anomaly',
  invoice_change: '/invoice/change',
  payment_anomaly: '/payment/anomaly',
  payment_change: '/payment/change',
  issue_anomaly: '/issue/anomaly',
  patch_anomaly: '/patch/anomaly',
  patch_task: '/patch/task?tab=myTasks',
  customer_service_anomaly: '/care/anomaly',
};

export default function TodoIndex() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [form] = Form.useForm();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<TodoItem[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);

  const fetchData = useCallback(async (page = pageNum, size = pageSize) => {
    setLoading(true);
    try {
      const values = form.getFieldsValue();
      const params: TodoQuery = {
        customerName: values.customerName || undefined,
        category: values.category || undefined,
        todoStatus: values.todoStatus || undefined,
        responsible: values.responsible || undefined,
        pageNum: page,
        pageSize: size,
      };
      if (values.dateRange && values.dateRange.length === 2) {
        params.startTime = values.dateRange[0].format('YYYY-MM-DD');
        params.endTime = values.dateRange[1].format('YYYY-MM-DD');
      }
      const res = await listTodos(params);
      setDataSource(res.rows);
      setTotal(res.total);
    } finally {
      setLoading(false);
    }
  }, [form, pageNum, pageSize]);

  useEffect(() => {
    const category = searchParams.get('category');
    const todoStatus = searchParams.get('todoStatus');
    if (category || todoStatus) {
      form.setFieldsValue({
        ...(category ? { category } : {}),
        ...(todoStatus ? { todoStatus } : {}),
      });
    }
    fetchData();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const handleSearch = () => {
    setPageNum(1);
    fetchData(1, pageSize);
  };

  const handleReset = () => {
    form.resetFields();
    setPageNum(1);
    fetchData(1, pageSize);
  };

  const handlePageChange = (page: number, size: number) => {
    setPageNum(page);
    setPageSize(size);
    fetchData(page, size);
  };

  const handleProcess = (record: TodoItem) => {
    const route = sourceRouteMap[record.sourceType];
    if (route) {
      const separator = route.includes('?') ? '&' : '?';
      navigate(`${route}${separator}highlightId=${record.id}`);
    }
  };

  const columns = [
    {
      title: '待办类别',
      dataIndex: 'category',
      key: 'category',
      width: 120,
      render: (val: string, record: TodoItem) => {
        const label = (record.category === '开票' || record.category === '回款' || record.category === '补丁')
          ? `${val}${record.subType || ''}`
          : val;
        return <Tag color={categoryColorMap[val] || 'default'}>{label}</Tag>;
      },
    },
    {
      title: '状态',
      dataIndex: 'todoStatus',
      key: 'todoStatus',
      width: 90,
      render: (val: string) => (
        <Tag color={statusColorMap[val] || 'default'}>{val}</Tag>
      ),
    },
    { title: '客户名称', dataIndex: 'customerName', key: 'customerName', width: 160, ellipsis: true },
    {
      title: '日期',
      dataIndex: 'createTime',
      key: 'createTime',
      width: 120,
      render: (val: string) => val ? dayjs(val).format('YYYY-MM-DD') : '-',
    },
    { title: '责任人', dataIndex: 'responsible', key: 'responsible', width: 100 },
    {
      title: '操作',
      key: 'action',
      width: 80,
      render: (_: unknown, record: TodoItem) => (
        <a onClick={() => handleProcess(record)}>处理</a>
      ),
    },
  ];

  return (
    <Card title="我的待办">
      <Form form={form} layout="inline" style={{ marginBottom: 16, flexWrap: 'wrap', gap: 8 }}>
        <Form.Item name="customerName" label="客户名称">
          <Input placeholder="请输入客户名称" allowClear style={{ width: 160 }} />
        </Form.Item>
        <Form.Item name="category" label="待办类别">
          <Select placeholder="请选择" allowClear style={{ width: 130 }}>
            <Option value="新签">新签</Option>
            <Option value="开票">开票</Option>
            <Option value="回款">回款</Option>
            <Option value="问题">问题</Option>
            <Option value="补丁">补丁</Option>
            <Option value="客户服务">客户服务</Option>
          </Select>
        </Form.Item>
        <Form.Item name="todoStatus" label="状态">
          <Select placeholder="请选择" allowClear style={{ width: 110 }}>
            <Option value="待处理">待处理</Option>
            <Option value="处理中">处理中</Option>
          </Select>
        </Form.Item>
        <Form.Item name="responsible" label="责任人">
          <Input placeholder="请输入责任人" allowClear style={{ width: 120 }} />
        </Form.Item>
        <Form.Item name="dateRange" label="日期">
          <RangePicker />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>
              查询
            </Button>
            <Button icon={<ReloadOutlined />} onClick={handleReset}>
              重置
            </Button>
          </Space>
        </Form.Item>
      </Form>
      <Table
        columns={columns}
        dataSource={dataSource}
        rowKey={(record) => `${record.sourceType}_${record.id}`}
        loading={loading}
        pagination={{
          current: pageNum,
          pageSize,
          total,
          showSizeChanger: true,
          pageSizeOptions: ['20', '50', '100'],
          showTotal: (t: number) => `共 ${t} 条`,
          onChange: handlePageChange,
        }}
      />
    </Card>
  );
}
