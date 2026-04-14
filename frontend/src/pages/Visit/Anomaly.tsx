import React, { useState, useEffect, useCallback, useRef } from 'react';
import { Card, Form, Input, Select, Button, Table, Tag, Space, message } from 'antd';
import { SearchOutlined } from '@ant-design/icons';
import DataScopeSelect from '../../components/DataScopeSelect';
import { Resizable } from 'react-resizable';
import 'react-resizable/css/styles.css';
import { generateAnomalies } from '../../mock/data';

const { Option } = Select;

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
  customer: 120, grade: 90, visitDate: 120, anomalyLevel: 100,
  description: 200, responsible: 80, leaderComment: 200,
};

export default function VisitAnomaly() {
  const [form] = Form.useForm();
  const [dataSource, setDataSource] = useState(() => generateAnomalies('回访'));

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_visit_anomaly_col_widths');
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
        localStorage.setItem('crm_visit_anomaly_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const baseCols = [
    { title: '客户名称', dataIndex: 'customer', key: 'customer', width: colWidths.customer },
    { title: '客户分级', dataIndex: 'grade', key: 'grade', width: colWidths.grade },
    { title: '回访时间', dataIndex: 'visitDate', key: 'visitDate', width: colWidths.visitDate },
    {
      title: '异常类别', dataIndex: 'anomalyLevel', key: 'anomalyLevel', width: colWidths.anomalyLevel,
      render: (val: string) => (
        <Tag color={val === '一级异常' ? '#FAAD14' : '#FF4D4F'}>{val}</Tag>
      ),
    },
    { title: '异常说明', dataIndex: 'description', key: 'description', width: colWidths.description },
    { title: '责任人', dataIndex: 'responsible', key: 'responsible', width: colWidths.responsible },
    {
      title: '领导批注', dataIndex: 'leaderComment', key: 'leaderComment', width: colWidths.leaderComment,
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

  const columns = baseCols.map((col: any) => {
    const key = col.dataIndex as string;
    if (!key || !colWidths[key]) return col;
    return { ...col, onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }) };
  });

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0);

  const handleSave = () => {
    message.success('保存成功');
  };

  const handleSendTask = () => {
    message.success('任务已发送');
  };

  return (
    <div style={{ width: '100%' }}>
      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20, background: '#f5f7fa' }}>
        <Card style={{ borderBottomLeftRadius: 0, borderBottomRightRadius: 0 }}>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customer" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear />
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
              <Button type="primary" icon={<SearchOutlined />}>查询</Button>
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
            scroll={{ x: totalWidth }}
            pagination={{
              pageSize: 20, showSizeChanger: true,
              pageSizeOptions: ['20', '50', '100'],
              showTotal: (total: number) => `共 ${total} 条`,
            }}
          />
        </div>
        <div style={{ marginTop: 16, textAlign: 'right' }}>
          <Space>
            <Button type="primary" onClick={handleSave}>保存</Button>
            <Button type="primary" onClick={handleSendTask}>任务发送</Button>
          </Space>
        </div>
      </Card>
    </div>
  );
}
