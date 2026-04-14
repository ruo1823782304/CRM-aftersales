import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal } from 'antd';
import { SearchOutlined, ExportOutlined, ImportOutlined, DownloadOutlined, DeleteOutlined } from '@ant-design/icons';
import DataScopeSelect from '../../components/DataScopeSelect';
import { Resizable } from 'react-resizable';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import {
  listIssues, updateIssue, exportIssues, downloadIssueTemplate, importIssues,
  deleteIssues, getProductSolutions, markAnomaly,
} from '../../api/issue';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import 'react-resizable/css/styles.css';

const { TextArea } = Input;

const anomalySituations = ['大批量问题', '补丁引发问题', '售后解决的需求', '承诺补丁未提供', '客诉问题', '迟报漏报错报', '其他'];
const anomalySituationsAll = ['无', ...anomalySituations];
const issueCategories = ['问题', '产品优化', '需求工单'];
const followResponsibilities = ['技术支持', '客服', '产品'];
const retainNatures = ['新增问题', '历史问题'];
const issueStatuses = ['已解决', '技术支持处理中', '研发处理中', '客户验证中', '客服沟通中', '挂起'];

const statusColorMap: Record<string, string> = {
  '已解决': 'green', '技术支持处理中': 'orange', '研发处理中': 'purple',
  '客户验证中': 'blue', '客服沟通中': 'cyan', '挂起': 'default',
};

const anomalyColorMap: Record<string, string> = {
  '大批量问题': 'red', '补丁引发问题': 'volcano', '售后解决的需求': 'orange',
  '承诺补丁未提供': 'gold', '客诉问题': 'magenta', '迟报漏报错报': 'purple',
  '无': 'green', '其他': 'default',
};

const ResizableTitle = (props: any) => {
  const { onResize, width, ...restProps } = props;
  if (!width) return <th {...restProps} />;
  return (
    <Resizable width={width} height={0}
      handle={<span className="react-resizable-handle" onClick={(e) => e.stopPropagation()}
        style={{ position: 'absolute', right: -4, bottom: 0, zIndex: 1, width: 8, height: '100%', cursor: 'col-resize' }} />}
      onResize={onResize} draggableOpts={{ enableUserSelectHack: false }}>
      <th {...restProps} style={{ position: 'relative', ...restProps.style }} />
    </Resizable>
  );
};

const defaultWidths: Record<string, number> = {
  anomalySituation: 120, situationDesc: 140, issueCategory: 100, followResponsibility: 100,
  retainDays: 120, retainNature: 120, issueStatus: 140, currentProgress: 160,
  primaryResponsible: 110, issueNo: 120, title: 160, submitTime: 140,
  description: 220, assigner: 90, customerName: 160, productSolution: 160,
  contractName: 200, issueType: 120, currentStatus: 100, submitter: 90,
  assignerSolution: 160, registerTime: 140, closeTime: 140, resolveTime: 140, estimatedHours: 100,
};

export default function IssueList() {
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<any>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [productOptions, setProductOptions] = useState<string[]>([]);

  // 异常标记弹窗
  const [anomalyModalOpen, setAnomalyModalOpen] = useState(false);
  const [anomalyRecord, setAnomalyRecord] = useState<any>(null);
  const [anomalyType, setAnomalyType] = useState<string>('');

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_issue_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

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

  useEffect(() => { getProductSolutions().then(res => setProductOptions(res.data || [])).catch(() => {}); }, []);

  const handleResize = useCallback(
    (key: string) => (_: any, { size }: { size: { width: number } }) => {
      setColWidths(prev => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_issue_col_widths', JSON.stringify(next));
        return next;
      });
    }, []);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    listIssues({ pageNum, pageSize, ...params })
      .then(res => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const v = form.getFieldsValue();
    const params: Record<string, any> = {};
    if (v.issueNo) params.issueNo = v.issueNo;
    if (v.customerName) params.customerName = v.customerName;
    if (v.productSolution) params.productSolution = v.productSolution;
    if (v.currentStatus) params.currentStatus = v.currentStatus;
    setPageNum(1);
    setSearchParams(params);
  };

  const fileInputRef = useRef<HTMLInputElement>(null);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
    URL.revokeObjectURL(url);
  };

  const handleExport = async () => {
    const ids = selectedRowKeys.length ? (selectedRowKeys as number[]) : undefined;
    const blob = await exportIssues(searchParams, ids);
    triggerDownload(blob as unknown as Blob, ids ? `售后问题数据_选中${ids.length}条.xlsx` : '售后问题数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadIssueTemplate();
    triggerDownload(blob as unknown as Blob, '售后问题导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const formData = new FormData();
    formData.append('file', file);
    e.target.value = '';
    modal.confirm({
      title: '导入确认',
      content: '导入将会删除所有非异常问题数据，然后全量导入 Excel 数据。确认继续？',
      okText: '确认导入', cancelText: '取消',
      onOk: async () => {
        try {
          const res = await importIssues(formData);
          setImportResult(res.data);
          fetchData();
        } catch (err: any) {
          if (!err?.message) message.error('导入失败，请检查文件格式或联系管理员');
        }
      },
    });
  };

  // 修改弹窗
  const openModal = (record: any) => {
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      anomalySituation: record.anomalySituation,
      situationDesc: record.situationDesc,
      issueCategory: record.issueCategory,
      followResponsibility: record.followResponsibility,
      retainNature: record.retainNature,
      issueStatus: record.issueStatus,
      currentProgress: record.currentProgress,
    });
    setModalOpen(true);
  };

  const closeModal = () => { setModalOpen(false); setCurrentRecord(null); modalForm.resetFields(); };

  const handleSave = () => {
    const values = modalForm.getFieldsValue();
    updateIssue({ id: currentRecord.id, ...values }).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
  };

  // 异常标记弹窗
  const openAnomalyModal = (record: any) => {
    setAnomalyRecord(record);
    setAnomalyType('');
    setAnomalyModalOpen(true);
  };

  const handleMarkAnomaly = async () => {
    if (!anomalyType) { message.warning('请选择异常情况类型'); return; }
    await markAnomaly({ id: anomalyRecord.id, anomalySituation: anomalyType });
    message.success('已标记为异常');
    setAnomalyModalOpen(false);
    fetchData();
  };

  // 删除
  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？此操作不可恢复。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deleteIssues(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  const calcRetainDays = (submitTime: string) => {
    if (!submitTime) return '-';
    const days = dayjs().diff(dayjs(submitTime), 'day');
    return `${days}天`;
  };

  const col = (key: string, title: string, extra: object = {}) => ({
    title, dataIndex: key, width: colWidths[key],
    onHeaderCell: (column: any) => ({ width: column.width, onResize: handleResize(key) }),
    ...extra,
  });

  const columns: ColumnsType<any> = [
    col('anomalySituation', '异常情况', {
      render: (v: string) => <Tag color={anomalyColorMap[v] || 'default'}>{v || '无'}</Tag>,
    }),
    col('situationDesc', '情况说明', { ellipsis: true }),
    col('issueCategory', '问题类型'),
    col('followResponsibility', '跟进责任'),
    col('retainDays', '问题留存时间', {
      dataIndex: 'submitTime',
      render: (_: any, record: any) => calcRetainDays(record.submitTime),
    }),
    col('retainNature', '问题留存性质'),
    col('issueStatus', '问题状态', {
      render: (v: string) => <Tag color={statusColorMap[v] || 'default'}>{v || '-'}</Tag>,
    }),
    col('currentProgress', '目前进度', { ellipsis: true }),
    col('primaryResponsible', '首要责任人'),
    col('issueNo', '问题编号'),
    col('title', '标题', { ellipsis: true }),
    col('submitTime', '提出时间', { render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm') : '-' }),
    col('description', '问题描述', { ellipsis: true }),
    col('assigner', '分配人'),
    col('customerName', '客户名称', { ellipsis: true }),
    col('productSolution', '产品解决方案', { ellipsis: true }),
    col('contractName', '合同名称', { ellipsis: true }),
    col('issueType', '问题类别'),
    col('currentStatus', '当前状态'),
    col('submitter', '提出人'),
    col('assignerSolution', '分配人解决方案', { ellipsis: true }),
    col('registerTime', '登记时间', { render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm') : '-' }),
    col('closeTime', '关闭时间', { render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm') : '-' }),
    col('resolveTime', '解决时间', { render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD HH:mm') : '-' }),
    col('estimatedHours', '预估工时', { align: 'right' }),
    {
      title: '操作', width: 140, fixed: 'right',
      render: (_: any, record: any) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => openModal(record)}>修改</Button>
          <Button type="link" size="small" danger onClick={() => openAnomalyModal(record)}>异常</Button>
        </Space>
      ),
    },
  ];
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_issue_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 140;

  return (
    <Space direction="vertical" size="middle" style={{ width: '100%' }}>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20 }}>
        <Card>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="issueNo" label="问题编号">
              <Input placeholder="请输入问题编号" allowClear style={{ width: 160 }} />
            </Form.Item>
            <Form.Item name="customerName" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="productSolution" label="产品解决方案">
              <Select placeholder="全部" allowClear showSearch style={{ width: 200 }}
                filterOption={(input, option) => (option?.children as unknown as string)?.toLowerCase().includes(input.toLowerCase())}>
                {productOptions.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="currentStatus" label="当前状态">
              <Input placeholder="请输入当前状态" allowClear style={{ width: 140 }} />
            </Form.Item>
            <Form.Item name="dataScope" label="数据范围">
              <DataScopeSelect />
            </Form.Item>
            <Form.Item>
              <Space wrap>
                <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
                <Button icon={<ExportOutlined />} onClick={handleExport}>导出</Button>
                <Button icon={<DownloadOutlined />} onClick={handleTemplateExport}>模板下载</Button>
                <Button icon={<ImportOutlined />} onClick={handleImport}>导入</Button>
                <Button danger icon={<DeleteOutlined />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</Button>
                <ColumnFreezeControl
                  options={freezeOptions}
                  value={draftFrozenColumnKeys}
                  appliedCount={frozenColumnKeys.length}
                  onChange={setDraftFrozenColumnKeys}
                  onConfirm={confirmFrozenColumns}
                />
              </Space>
            </Form.Item>
          </Form>
        </Card>
      </div>

      <Card>
        <FreezableTable<any>
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          components={{ header: { cell: ResizableTitle } }}
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </Card>

      {/* 修改弹窗 */}
      <Modal title="修改问题信息" open={modalOpen} onCancel={closeModal} width={760} destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}>
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="anomalySituation" label="异常情况" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {anomalySituationsAll.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="situationDesc" label="情况说明" style={{ marginBottom: 0, width: 320 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="issueCategory" label="问题类型" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {issueCategories.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="followResponsibility" label="跟进责任" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {followResponsibilities.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item label="问题留存时间" style={{ marginBottom: 0, width: 320 }}>
                <Input readOnly value={currentRecord ? calcRetainDays(currentRecord.submitTime) : '-'} />
              </Form.Item>
              <Form.Item name="retainNature" label="问题留存性质" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {retainNatures.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="issueStatus" label="问题状态" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {issueStatuses.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Form.Item name="currentProgress" label="目前进度" style={{ marginBottom: 0 }}>
              <TextArea rows={3} maxLength={2000} showCount placeholder="请输入目前进度" />
            </Form.Item>
          </Space>
        </Form>
      </Modal>

      {/* 异常标记弹窗 */}
      <Modal title="标记异常" open={anomalyModalOpen} onCancel={() => setAnomalyModalOpen(false)} width={420} destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleMarkAnomaly}>确认</Button><Button onClick={() => setAnomalyModalOpen(false)}>取消</Button></Space>}>
        <div style={{ marginTop: 16 }}>
          <div style={{ marginBottom: 8 }}>选择异常情况类型：</div>
          <Select style={{ width: '100%' }} value={anomalyType || undefined} placeholder="请选择异常情况"
            onChange={v => setAnomalyType(v)}>
            {anomalySituations.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
          </Select>
        </div>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </Space>
  );
}
