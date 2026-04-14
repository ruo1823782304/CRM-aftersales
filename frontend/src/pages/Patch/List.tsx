import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, DatePicker } from 'antd';
import { SearchOutlined, ExportOutlined, ImportOutlined, DownloadOutlined, DeleteOutlined } from '@ant-design/icons';
import DataScopeSelect from '../../components/DataScopeSelect';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import { Resizable } from 'react-resizable';
import 'react-resizable/css/styles.css';
import {
  listPatches, updatePatch, exportPatches,
  downloadPatchTemplate, importPatches, deletePatches,
} from '../../api/patch';
import { getProductModes } from '../../api/contract';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';

type PatchRecord = any;

const versions = ['UPRR', 'UPS', 'NUPS', 'SUPS', 'SUPRR', '其他'];

const yesNoColor: Record<string, string> = { '是': 'green', '否': 'red' };

const ResizableTitle = (props: any) => {
  const { onResize, width, ...restProps } = props;
  if (!width) return <th {...restProps} />;
  return (
    <Resizable
      width={width}
      height={0}
      handle={
        <span
          className="react-resizable-handle"
          onClick={(e) => e.stopPropagation()}
          style={{ position: 'absolute', right: -4, bottom: 0, zIndex: 1, width: 8, height: '100%', cursor: 'col-resize' }}
        />
      }
      onResize={onResize}
      draggableOpts={{ enableUserSelectHack: false }}
    >
      <th {...restProps} style={{ ...restProps.style, position: 'relative' }} />
    </Resizable>
  );
};

const defaultWidths: Record<string, number> = {
  serviceManager: 100,
  customerName: 130,
  productModule: 110,
  version: 90,
  patchVersion: 130,
  opsPatchVersion: 140,
  patchPushTime: 160,
  receiver: 80,
  receiverConfirmed: 130,
  suggestUpdateTime: 120,
  customerUpdateTime: 120,
  updated: 100,
};

export default function PatchList() {
  const { modal, message } = App.useApp();
  const [form] = Form.useForm();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<PatchRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<PatchRecord | null>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [productModes, setProductModes] = useState<string[]>([]);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_patch_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch {
      return defaultWidths;
    }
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
      const tableBody = (
        tableWrap.querySelector('.ant-table-body') ||
        tableWrap.querySelector('.ant-table-content')
      ) as HTMLElement | null;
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
        localStorage.setItem('crm_patch_col_widths', JSON.stringify(next));
        return next;
      });
    },
    []
  );

  useEffect(() => {
    getProductModes().then((res) => setProductModes(res.data || [])).catch(() => {});
  }, []);

  const fetchData = useCallback((params: Record<string, any> = searchParams) => {
    setLoading(true);
    listPatches({ pageNum, pageSize, ...params })
      .then((res) => { setDataSource(res.rows); setTotal(res.total); })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const v = form.getFieldsValue();
    const params: Record<string, any> = {};
    if (v.customerName) params.customerName = v.customerName;
    if (v.productModule) params.productModule = v.productModule;
    if (v.updated) params.updated = v.updated;
    if (v.timeRange && v.timeRange.length === 2) {
      params.beginPatchPushTime = v.timeRange[0].format('YYYY-MM-DD 00:00:00');
      params.endPatchPushTime = v.timeRange[1].format('YYYY-MM-DD 23:59:59');
    }
    setPageNum(1);
    setSearchParams(params);
  };

  // ---- 文件操作 ----
  const triggerDownload = (blob: Blob, filename: string) => {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = filename; a.click();
    URL.revokeObjectURL(url);
  };

  const handleExport = async () => {
    const ids = selectedRowKeys.length ? (selectedRowKeys as number[]) : undefined;
    const blob = await exportPatches(searchParams, ids);
    triggerDownload(blob as unknown as Blob,
      ids ? `补丁信息数据_选中${ids.length}条.xlsx` : '补丁信息数据.xlsx');
  };

  const handleTemplateExport = async () => {
    const blob = await downloadPatchTemplate();
    triggerDownload(blob as unknown as Blob, '补丁信息导入模板.xlsx');
  };

  const handleImport = () => fileInputRef.current?.click();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const formData = new FormData();
    formData.append('file', file);
    e.target.value = '';
    try {
      const res = await importPatches(formData);
      setImportResult(res.data);
      fetchData();
    } catch (err: any) {
      message.error(getImportErrorMessage(err));
    }
  };

  const handleDelete = () => {
    if (!selectedRowKeys.length) { message.warning('请先选择要删除的记录'); return; }
    const ids = [...selectedRowKeys] as number[];
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${ids.length} 条记录？此操作不可恢复。`,
      okText: '删除', okButtonProps: { danger: true }, cancelText: '取消',
      onOk() {
        return deletePatches(ids).then(() => {
          message.success(`已删除 ${ids.length} 条记录`);
          setSelectedRowKeys([]);
          fetchData();
        });
      },
    });
  };

  // ---- 编辑弹窗 ----
  const openModal = (record: PatchRecord) => {
    setCurrentRecord(record);
    modalForm.setFieldsValue({
      ...record,
      patchPushTime: record.patchPushTime ? dayjs(record.patchPushTime) : null,
      suggestUpdateTime: record.suggestUpdateTime ? dayjs(record.suggestUpdateTime) : null,
      customerUpdateTime: record.customerUpdateTime ? dayjs(record.customerUpdateTime) : null,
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
      patchPushTime: values.patchPushTime ? dayjs(values.patchPushTime).format('YYYY-MM-DD HH:mm:ss') : null,
      suggestUpdateTime: values.suggestUpdateTime ? dayjs(values.suggestUpdateTime).format('YYYY-MM-DD') : null,
      customerUpdateTime: values.customerUpdateTime ? dayjs(values.customerUpdateTime).format('YYYY-MM-DD') : null,
    };
    updatePatch(data).then(() => { message.success('保存成功'); closeModal(); fetchData(); });
  };

  const columns: ColumnsType<PatchRecord> = [
    { title: '客服经理', dataIndex: 'serviceManager', width: 100 },
    { title: '客户名称', dataIndex: 'customerName', width: 130, ellipsis: true },
    { title: '产品模块', dataIndex: 'productModule', width: 110 },
    { title: '版本', dataIndex: 'version', width: 90 },
    { title: '补丁版本编号', dataIndex: 'patchVersion', width: 130 },
    { title: '运维补丁版本号', dataIndex: 'opsPatchVersion', width: 140 },
    { title: '补丁推送时间', dataIndex: 'patchPushTime', width: 160 },
    { title: '接收人', dataIndex: 'receiver', width: 80 },
    {
      title: '接收人是否确认', dataIndex: 'receiverConfirmed', width: 130,
      render: (v: string) => <Tag color={yesNoColor[v] || 'default'}>{v || '-'}</Tag>,
    },
    { title: '建议更新时间', dataIndex: 'suggestUpdateTime', width: 120 },
    { title: '客户更新时间', dataIndex: 'customerUpdateTime', width: 120 },
    {
      title: '是否已更新', dataIndex: 'updated', width: 100,
      render: (v: string) => <Tag color={yesNoColor[v] || 'default'}>{v || '-'}</Tag>,
    },
    {
      title: '操作', width: 80, fixed: 'right',
      render: (_: any, record: PatchRecord) => (
        <Button type="link" size="small" onClick={() => openModal(record)}>编辑</Button>
      ),
    },
  ];

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 140;

  const resizableCols = columns.map((col: any) => {
    const key = col.dataIndex || col.key;
    if (!key || !colWidths[key]) return col;
    return {
      ...col,
      width: colWidths[key],
      onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }),
    };
  });
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<PatchRecord>('crm_patch_freeze_columns', resizableCols);

  return (
    <div style={{ width: '100%' }}>
      <div ref={searchCardRef} style={{ position: 'sticky', top: 0, zIndex: 20, background: '#f5f7fa' }}>
        <Card style={{ borderBottomLeftRadius: 0, borderBottomRightRadius: 0 }}>
          <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
            <Form.Item name="customerName" label="客户名称">
              <Input placeholder="请输入客户名称" allowClear style={{ width: 180 }} />
            </Form.Item>
            <Form.Item name="productModule" label="产品模块">
              <Select placeholder="全部" allowClear showSearch
                filterOption={(input, option) => (option?.children as unknown as string)?.toLowerCase().includes(input.toLowerCase())}
                style={{ width: 240 }}>
                {productModes.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="dataScope" label="数据范围">
              <DataScopeSelect />
            </Form.Item>
            <Form.Item name="updated" label="是否已更新">
              <Select placeholder="全部" allowClear style={{ width: 120 }}>
                <Select.Option value="是">是</Select.Option>
                <Select.Option value="否">否</Select.Option>
              </Select>
            </Form.Item>
            <Form.Item name="timeRange" label="推送时间">
              <DatePicker.RangePicker style={{ width: 240 }} />
            </Form.Item>
            <Form.Item>
              <Space wrap>
                <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>查询</Button>
                <Button icon={<ExportOutlined />} onClick={handleExport}>导出</Button>
                <Button icon={<DownloadOutlined />} onClick={handleTemplateExport}>模板下载</Button>
                <Button icon={<ImportOutlined />} onClick={handleImport}>导入</Button>
                <Button danger icon={<DeleteOutlined />} onClick={handleDelete} disabled={!selectedRowKeys.length}>
                  删除
                </Button>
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
          <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />
        </Card>
      </div>
      <Card style={{ borderTop: 'none', borderTopLeftRadius: 0, borderTopRightRadius: 0 }}>
        <FreezableTable<PatchRecord>
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          components={{ header: { cell: ResizableTitle } }}
          columns={resizableCols}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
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
      </Card>

      {/* 编辑弹窗 */}
      <Modal
        title="编辑补丁信息"
        open={modalOpen}
        onOk={handleSave}
        onCancel={closeModal}
        width={720}
        destroyOnClose
        okText="保存"
      >
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="serviceManager" label="客服经理" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
              <Form.Item name="customerName" label="客户名称" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="productModule" label="产品模块" style={{ marginBottom: 0, width: 310 }}>
                <Select showSearch
                  filterOption={(input, option) => (option?.children as unknown as string)?.toLowerCase().includes(input.toLowerCase())}>
                  {productModes.map(p => <Select.Option key={p} value={p}>{p}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="version" label="版本" style={{ marginBottom: 0, width: 310 }}>
                <Select>
                  {versions.map(v => <Select.Option key={v} value={v}>{v}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="patchVersion" label="补丁版本编号" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
              <Form.Item name="opsPatchVersion" label="运维补丁版本号" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="patchPushTime" label="补丁推送时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker showTime style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="receiver" label="接收人" style={{ marginBottom: 0, width: 310 }}>
                <Input />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="receiverConfirmed" label="接收人是否确认" style={{ marginBottom: 0, width: 310 }}>
                <Select>
                  <Select.Option value="是">是</Select.Option>
                  <Select.Option value="否">否</Select.Option>
                </Select>
              </Form.Item>
              <Form.Item name="suggestUpdateTime" label="建议更新时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="customerUpdateTime" label="客户更新时间" style={{ marginBottom: 0, width: 310 }}>
                <DatePicker style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="updated" label="是否已更新" style={{ marginBottom: 0, width: 310 }}>
                <Select>
                  <Select.Option value="是">是</Select.Option>
                  <Select.Option value="否">否</Select.Option>
                </Select>
              </Form.Item>
            </Space>
          </Space>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </div>
  );
}
