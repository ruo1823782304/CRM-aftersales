import React, { useState } from 'react';
import { Card, Form, Input, Select, Button, Table, Tag, Space, message } from 'antd';
import { SearchOutlined } from '@ant-design/icons';
import DataScopeSelect from '../../components/DataScopeSelect';
import { generateAnomalies } from '../../mock/data';

const { Option } = Select;

export default function OtherServiceAnomaly() {
  const [form] = Form.useForm();
  const [dataSource, setDataSource] = useState(() => generateAnomalies('服务'));

  const columns = [
    { title: '客户名称', dataIndex: 'customer', key: 'customer', width: 120 },
    { title: '客户分级', dataIndex: 'grade', key: 'grade', width: 90 },
    { title: '服务类型', dataIndex: 'serviceType', key: 'serviceType', width: 100 },
    {
      title: '异常类别',
      dataIndex: 'anomalyLevel',
      key: 'anomalyLevel',
      width: 100,
      render: (val: string) => (
        <Tag color={val === '一级异常' ? '#FAAD14' : '#FF4D4F'}>{val}</Tag>
      ),
    },
    { title: '异常说明', dataIndex: 'description', key: 'description', width: 200 },
    { title: '责任人', dataIndex: 'responsible', key: 'responsible', width: 80 },
    {
      title: '领导批注',
      dataIndex: 'leaderComment',
      key: 'leaderComment',
      width: 200,
      render: (val: string, _: Record<string, unknown>, index: number) => (
        <Input
          defaultValue={val}
          placeholder="请输入批注"
          onChange={(e) => {
            const newData = [...dataSource];
            (newData[index] as Record<string, unknown>).leaderComment = e.target.value;
            setDataSource(newData);
          }}
        />
      ),
    },
  ];

  const handleSave = () => {
    message.success('保存成功');
  };

  const handleSendTask = () => {
    message.success('任务已发送');
  };

  return (
    <Card title="服务异常">
      <Form form={form} layout="inline" style={{ marginBottom: 16 }}>
        <Form.Item name="customer" label="客户名称">
          <Input placeholder="请输入客户名称" allowClear />
        </Form.Item>
        <Form.Item name="serviceType" label="服务类型">
          <Select placeholder="请选择" allowClear style={{ width: 130 }}>
            <Option value="产品培训">产品培训</Option>
            <Option value="问题阐释">问题阐释</Option>
            <Option value="服务报告">服务报告</Option>
          </Select>
        </Form.Item>
        <Form.Item name="anomalyLevel" label="异常类别">
          <Select placeholder="请选择" allowClear style={{ width: 130 }}>
            <Option value="一级异常">一级异常</Option>
            <Option value="二级异常">二级异常</Option>
          </Select>
        </Form.Item>
        <Form.Item name="dataScope" label="数据范围">
          <DataScopeSelect />
        </Form.Item>
        <Form.Item>
          <Button type="primary" icon={<SearchOutlined />}>
            查询
          </Button>
        </Form.Item>
      </Form>
      <Table
        columns={columns}
        dataSource={dataSource}
        rowKey="id"
        scroll={{ x: 1000 }}
        pagination={{
          pageSize: 20,
          showSizeChanger: true,
          pageSizeOptions: ['20', '50', '100'],
          showTotal: (total: number) => `共 ${total} 条`,
        }}
      />
      <div style={{ marginTop: 16, textAlign: 'right' }}>
        <Space>
          <Button type="primary" onClick={handleSave}>保存</Button>
          <Button type="primary" onClick={handleSendTask}>任务发送</Button>
        </Space>
      </div>
    </Card>
  );
}
