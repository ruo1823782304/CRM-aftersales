import { useState, useEffect } from 'react';
import { Card, Form, Input, Select, Button, Table, Tag, Space, Modal, DatePicker, message } from 'antd';
import { SearchOutlined, ExportOutlined } from '@ant-design/icons';
import DataScopeSelect from '../../components/DataScopeSelect';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import { listInspections, updateInspection } from '../../api/inspection';

type InspectionRecord = any;

const { RangePicker } = DatePicker;

const frequencyOptions = ['月', '季度', '半年', '年'];

export default function InspectionList() {
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<InspectionRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<InspectionRecord | null>(null);

  const fetchData = (extraParams = {}) => {
    setLoading(true);
    listInspections({ pageNum, pageSize, ...extraParams })
      .then((res) => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  };

  useEffect(() => { fetchData(); }, [pageNum, pageSize]);

  const handleSearch = () => {
    const values = form.getFieldsValue();
    setPageNum(1);
    const dateRange = values.visitDate;
    fetchData({
      customerName: values.customer,
      visitDateStart: dateRange?.[0] ? dayjs(dateRange[0]).format('YYYY-MM-DD') : undefined,
      visitDateEnd: dateRange?.[1] ? dayjs(dateRange[1]).format('YYYY-MM-DD') : undefined,
      pageNum: 1,
    });
  };

  const handleExport = () => message.success('导出成功');

  const handleUpdate = (record: InspectionRecord) => {
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      ...record,
      visitDate: record.visitDate ? dayjs(record.visitDate) : null,
    });
    setModalOpen(true);
  };

  const closeModal = () => {
    setModalOpen(false);
    setCurrentRecord(null);
    modalForm.resetFields();
  };

  const handleSave = () => {
    const values = modalForm.getFieldsValue();
    const data = {
      ...currentRecord,
      ...values,
      visitDate: values.visitDate ? dayjs(values.visitDate).format('YYYY-MM-DD') : null,
    };
    updateInspection(data).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
  };

  const handleSubmit = () => {
    modalForm.validateFields().then((values) => {
      const data = {
        ...currentRecord,
        ...values,
        visitDate: values.visitDate ? dayjs(values.visitDate).format('YYYY-MM-DD') : null,
        weeklyStatus: '本周已更新',
      };
      updateInspection(data).then(() => { message.success('提交成功'); closeModal(); fetchData(); });
    });
  };

  const handleNoUpdate = () => {
    message.success('已标记为本周无新增');
    closeModal();
  };

  const yesNoRender = (val: string) => <Tag color={val === '是' ? 'green' : 'red'}>{val}</Tag>;

  const columns: ColumnsType<InspectionRecord> = [
    { title: '客户名称', dataIndex: 'customerName', width: 120 },
    { title: '客户城市', dataIndex: 'city', width: 90 },
    { title: '走访频率', dataIndex: 'frequency', width: 90 },
    { title: '走访形式', dataIndex: 'visitMethod', width: 90 },
    { title: '走访时间', dataIndex: 'visitDate', width: 120 },
    { title: '客户接待', dataIndex: 'contact', width: 100 },
    { title: '客户满意度', dataIndex: 'customerSatisfied', width: 110, render: yesNoRender },
    { title: '责任人', dataIndex: 'responsible', width: 80 },
    {
      title: '周报状态', dataIndex: 'weeklyStatus', width: 110,
      render: (val: string) => {
        const colorMap: Record<string, string> = { '本周已更新': 'green', '本周无新增': 'default', '未更新': 'red' };
        return <Tag color={colorMap[val] || 'default'}>{val}</Tag>;
      },
    },
    {
      title: '操作', width: 80, fixed: 'right',
      render: (_, record) => <Button type="link" size="small" onClick={() => handleUpdate(record)}>更新</Button>,
    },
  ];

  return (
    <Card title="走访信息列表">
      <Form form={form} layout="inline" style={{ marginBottom: 16, flexWrap: 'wrap', gap: '8px 0' }}>
        <Form.Item name="customer" label="客户名称">
          <Input placeholder="请输入客户名称" allowClear />
        </Form.Item>
        <Form.Item name="visitDate" label="走访日期">
          <RangePicker />
        </Form.Item>
        <Form.Item name="dataScope" label="数据范围">
          <DataScopeSelect />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
            <Button icon={<ExportOutlined />} onClick={handleExport}>导出</Button>
          </Space>
        </Form.Item>
      </Form>

      <Table
        columns={columns}
        dataSource={dataSource}
        rowKey="id"
        loading={loading}
        scroll={{ x: 1100 }}
        pagination={{
          current: pageNum,
          pageSize,
          total,
          showSizeChanger: true,
          pageSizeOptions: ['20', '50', '100'],
          showTotal: (t) => `共 ${t} 条`,
          onChange: (page, size) => { setPageNum(page); setPageSize(size); },
        }}
      />

      <Modal
        title="走访更新"
        open={modalOpen}
        onCancel={closeModal}
        width={640}
        destroyOnClose
        footer={
          <Space>
            <Button onClick={handleSave}>保存</Button>
            <Button type="primary" onClick={handleSubmit}>提交</Button>
            <Button onClick={handleNoUpdate}>本周无新增</Button>
            <Button onClick={closeModal}>取消</Button>
          </Space>
        }
      >
        <Form form={modalForm} labelCol={{ span: 6 }} wrapperCol={{ span: 16 }} style={{ marginTop: 16 }}>
          <Form.Item name="customerName" label="客户名称">
            <Input readOnly />
          </Form.Item>
          <Form.Item name="city" label="客户城市">
            <Input readOnly />
          </Form.Item>
          <Form.Item name="frequency" label="走访频率">
            <Select>
              {frequencyOptions.map((f) => (
                <Select.Option key={f} value={f}>{f}</Select.Option>
              ))}
            </Select>
          </Form.Item>
          <Form.Item name="visitMethod" label="走访形式">
            <Select>
              <Select.Option value="线上">线上</Select.Option>
              <Select.Option value="线下">线下</Select.Option>
            </Select>
          </Form.Item>
          <Form.Item name="visitDate" label="走访时间">
            <DatePicker style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="contact" label="客户接待">
            <Input />
          </Form.Item>
          <Form.Item name="customerSatisfied" label="客户满意度">
            <Select>
              <Select.Option value="是">是</Select.Option>
              <Select.Option value="否">否</Select.Option>
            </Select>
          </Form.Item>
          <Form.Item name="responsible" label="责任人">
            <Input readOnly />
          </Form.Item>
        </Form>
      </Modal>
    </Card>
  );
}
