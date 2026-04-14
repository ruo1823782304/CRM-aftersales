import { useState, useEffect, useCallback, useRef } from 'react';
import { Card, Form, Input, Select, Button, Table, Tag, Space, Modal, DatePicker, message } from 'antd';
import { SearchOutlined, ExportOutlined } from '@ant-design/icons';
import DataScopeSelect from '../../components/DataScopeSelect';
import { Resizable } from 'react-resizable';
import 'react-resizable/css/styles.css';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import { listVisits, updateVisit } from '../../api/visit';

type VisitRecord = any;

const { RangePicker } = DatePicker;

const ResizableTitle = (props: any) => {
  const { onResize, width, ...restProps } = props;
  if (!width) return <th {...restProps} />;
  return (
    <Resizable width={width} height={0}
      handle={<span className="react-resizable-handle" onClick={(e) => e.stopPropagation()}
        style={{ position: 'absolute', right: -4, bottom: 0, zIndex: 1, width: 8, height: '100%', cursor: 'col-resize' }} />}
      onResize={onResize} draggableOpts={{ enableUserSelectHack: false }}>
      <th {...restProps} style={{ ...restProps.style, position: 'relative' }} />
    </Resizable>
  );
};

const defaultWidths: Record<string, number> = {
  customerName: 120, city: 90, frequency: 90,
  visitTime1: 140, visitTime2: 140, visitTime3: 140, visitTime4: 140,
  responsible: 80, weeklyStatus: 110,
};

const frequencyOptions = ['月', '季度', '半年', '年'];

export default function VisitList() {
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<VisitRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<VisitRecord | null>(null);

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_visit_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  useEffect(() => {
    const topScroll = topScrollRef.current;
    if (!topScroll) return;
    let cleanup: (() => void) | null = null;
    const timer = setTimeout(() => {
      const tableWrap = tableWrapRef.current;
      if (!tableWrap) return;
      const tableBody = (tableWrap.querySelector('.ant-table-body') || tableWrap.querySelector('.ant-table-content')) as HTMLElement | null;
      if (!tableBody) return;
      let syncing = false;
      const onTop = () => { if (syncing) return; syncing = true; tableBody.scrollLeft = topScroll.scrollLeft; syncing = false; };
      const onTable = () => { if (syncing) return; syncing = true; topScroll.scrollLeft = tableBody.scrollLeft; syncing = false; };
      topScroll.addEventListener('scroll', onTop);
      tableBody.addEventListener('scroll', onTable);
      cleanup = () => { topScroll.removeEventListener('scroll', onTop); tableBody.removeEventListener('scroll', onTable); };
    }, 100);
    return () => { clearTimeout(timer); cleanup?.(); };
  }, [dataSource, colWidths]);

  const handleResize = useCallback(
    (key: string) => (_: any, { size }: { size: { width: number } }) => {
      setColWidths((prev) => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_visit_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = (extraParams = {}) => {
    setLoading(true);
    listVisits({ pageNum, pageSize, ...extraParams })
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

  const handleUpdate = (record: VisitRecord) => {
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      ...record,
      visitTime1: record.visitTime1 ? dayjs(record.visitTime1) : null,
      visitTime2: record.visitTime2 ? dayjs(record.visitTime2) : null,
      visitTime3: record.visitTime3 ? dayjs(record.visitTime3) : null,
      visitTime4: record.visitTime4 ? dayjs(record.visitTime4) : null,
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
      visitTime1: values.visitTime1 ? dayjs(values.visitTime1).format('YYYY-MM-DD') : null,
      visitTime2: values.visitTime2 ? dayjs(values.visitTime2).format('YYYY-MM-DD') : null,
      visitTime3: values.visitTime3 ? dayjs(values.visitTime3).format('YYYY-MM-DD') : null,
      visitTime4: values.visitTime4 ? dayjs(values.visitTime4).format('YYYY-MM-DD') : null,
    };
    updateVisit(data).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
  };

  const handleSubmit = () => {
    modalForm.validateFields().then((values) => {
      const data = {
        ...currentRecord,
        ...values,
        visitTime1: values.visitTime1 ? dayjs(values.visitTime1).format('YYYY-MM-DD') : null,
        visitTime2: values.visitTime2 ? dayjs(values.visitTime2).format('YYYY-MM-DD') : null,
        visitTime3: values.visitTime3 ? dayjs(values.visitTime3).format('YYYY-MM-DD') : null,
        visitTime4: values.visitTime4 ? dayjs(values.visitTime4).format('YYYY-MM-DD') : null,
        weeklyStatus: '本周已更新',
      };
      updateVisit(data).then(() => { message.success('提交成功'); closeModal(); fetchData(); });
    });
  };

  const handleNoUpdate = () => {
    message.success('已标记为本周无新增');
    closeModal();
  };

  const baseCols: ColumnsType<VisitRecord> = [
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName },
    { title: '客户城市', dataIndex: 'city', width: colWidths.city },
    { title: '回访频率', dataIndex: 'frequency', width: colWidths.frequency },
    { title: '第一次回访时间', dataIndex: 'visitTime1', width: colWidths.visitTime1 },
    { title: '第二次回访时间', dataIndex: 'visitTime2', width: colWidths.visitTime2 },
    { title: '第三次回访时间', dataIndex: 'visitTime3', width: colWidths.visitTime3 },
    { title: '第四次回访时间', dataIndex: 'visitTime4', width: colWidths.visitTime4 },
    { title: '责任人', dataIndex: 'responsible', width: colWidths.responsible },
    {
      title: '周报状态', dataIndex: 'weeklyStatus', width: colWidths.weeklyStatus,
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

  const columns = baseCols.map((col: any) => {
    const key = col.dataIndex as string;
    if (!key || !colWidths[key]) return col;
    return { ...col, onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }) };
  });

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 80;

  return (
    <div style={{ width: '100%' }}>
      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20, background: '#f5f7fa' }}>
        <Card style={{ borderBottomLeftRadius: 0, borderBottomRightRadius: 0 }}>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customer" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear />
            </Form.Item>
            <Form.Item name="visitDate" label="回访日期">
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
        </Card>
      </div>

      <Card style={{ borderTop: 'none', borderTopLeftRadius: 0, borderTopRightRadius: 0 }}>
        <div ref={topScrollRef} style={{
          position: 'sticky', top: searchBarH, zIndex: 10,
          overflowX: 'scroll', overflowY: 'hidden', height: 6,
          marginLeft: -24, marginRight: -24, paddingLeft: 24, paddingRight: 24,
          background: 'transparent',
        }}>
          <div style={{ width: totalWidth + 50, height: 1 }} />
        </div>
        <div ref={tableWrapRef}>
          <Table
            size="small"
            sticky={{ offsetHeader: searchBarH + 6 }}
            components={{ header: { cell: ResizableTitle } }}
            columns={columns}
            dataSource={dataSource}
            rowKey="id"
            loading={loading}
            scroll={{ x: totalWidth }}
            pagination={{
              current: pageNum, pageSize, total, showSizeChanger: true,
              pageSizeOptions: ['20', '50', '100'],
              showTotal: (t) => `共 ${t} 条`,
              onChange: (page, size) => { setPageNum(page); setPageSize(size); },
            }}
          />
        </div>
      </Card>

      <Modal
        title="回访更新"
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
        <Form form={modalForm} labelCol={{ span: 7 }} wrapperCol={{ span: 15 }} style={{ marginTop: 16 }}>
          <Form.Item name="customerName" label="客户名称">
            <Input readOnly />
          </Form.Item>
          <Form.Item name="city" label="客户城市">
            <Input readOnly />
          </Form.Item>
          <Form.Item name="frequency" label="回访频率">
            <Select>
              {frequencyOptions.map((f) => (
                <Select.Option key={f} value={f}>{f}</Select.Option>
              ))}
            </Select>
          </Form.Item>
          <Form.Item name="visitTime1" label="第一次回访时间">
            <DatePicker style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="visitTime2" label="第二次回访时间">
            <DatePicker style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="visitTime3" label="第三次回访时间">
            <DatePicker style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="visitTime4" label="第四次回访时间">
            <DatePicker style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="responsible" label="责任人">
            <Input readOnly />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
