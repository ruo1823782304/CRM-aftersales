import React, { useState, useEffect, useCallback, useRef } from 'react';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal } from '../../components/SemiAntCompat';
import { IconSearch, IconExport, IconImport, IconDownload, IconDelete } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import {
  listIssues, updateIssue, exportIssues, downloadIssueTemplate, importIssues,
  deleteIssues, getProductSolutions, getIssueCustomerNames, markAnomaly,
} from '../../api/issue';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission, useCanWriteRow } from '../../contexts/PermissionContext';
import { submitWeek } from '../../api/weeklyReport';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import ImportResultModal, { ImportResult } from '../../components/ImportResultModal';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue,
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';
import {
  ISSUE_ANOMALY_COLOR_MAP,
  ISSUE_ANOMALY_OPTIONS,
  ISSUE_ANOMALY_OPTIONS_WITH_NONE,
} from './anomalyOptions';

const { TextArea } = Input;

const issueCategories = ['问题', '产品优化', '需求工单'];
const issueStatuses = ['已解决', '技术支持处理中', '研发处理中', '客户验证中', '客服沟通中', '挂起'];

// 问题状态 → 跟进责任 映射（仅用于前端即时显示；落库以后端为准，E-1）
const statusToFollow: Record<string, string> = {
  '已解决': '技术支持', '技术支持处理中': '技术支持',
  '研发处理中': '产品',
  '客户验证中': '客服', '客服沟通中': '客服', '挂起': '客服',
};

const statusColorMap: Record<string, string> = {
  '已解决': 'green', '技术支持处理中': 'orange', '研发处理中': 'purple',
  '客户验证中': 'blue', '客服沟通中': 'cyan', '挂起': 'default',
};

const defaultWidths: Record<string, number> = {
  anomalySituation: 120, cause: 220, followUpPlan: 220, issueCategory: 100, followResponsibility: 100,
  retainDays: 120, retainNature: 120, issueStatus: 140, currentProgress: 160,
  primaryResponsible: 110, issueNo: 120, title: 160, submitTime: 140,
  description: 220, assigner: 90, customerName: 160, productSolution: 160,
  contractName: 200, issueType: 120, currentStatus: 100, submitter: 90,
  assignerSolution: 160, registerTime: 140, closeTime: 140, resolveTime: 140, estimatedHours: 100,
};

type IssueFilterState = {
  issueNo: string;
  customerName: string;
  productSolution?: string;
  anomalySituation?: string[];
  manager?: string;
};

const initialFilters: IssueFilterState = {
  issueNo: '',
  customerName: '',
  productSolution: undefined,
  anomalySituation: undefined,
  manager: undefined,
};

export default function IssueList() {
  const { modal, message } = App.useApp();
  const { submitted: weekSubmitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('issue');
  const { canDelete } = usePermission();
  const canWriteRow = useCanWriteRow();
  const [modalForm] = Form.useForm();
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [modalOpen, setModalOpen] = useState(false);
  const [currentRecord, setCurrentRecord] = useState<any>(null);
  const [searchParams, setSearchParams] = useState<Record<string, any>>({});
  const [filters, setFilters] = useState<IssueFilterState>(initialFilters);
  const [selectedRowKeys, setSelectedRowKeys] = useState<React.Key[]>([]);
  const [productOptions, setProductOptions] = useState<string[]>([]);
  const [customerOptions, setCustomerOptions] = useState<string[]>([]);
  const [managers, setManagers] = useState<ManagerOption[]>([]);

  useEffect(() => {
    getVisibleManagers().then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);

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
  useEffect(() => { getIssueCustomerNames().then(res => setCustomerOptions(res.data || [])).catch(() => {}); }, []);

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
      .finally(() => { setLoading(false); refreshSubmitStatus(); });
  }, [pageNum, pageSize, searchParams, refreshSubmitStatus]);

  useEffect(() => { fetchData(); }, [fetchData]);

  const handleSearch = () => {
    const params: Record<string, any> = {};
    if (filters.issueNo.trim()) params.issueNo = filters.issueNo.trim();
    if (filters.customerName.trim()) params.customerName = filters.customerName.trim();
    if (filters.productSolution) params.productSolution = filters.productSolution;
    if (filters.anomalySituation && filters.anomalySituation.length) params.anomalySituation = filters.anomalySituation.join(',');
    if (filters.manager) params['params[dataScope]'] = `user:${filters.manager}`;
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
      content: '导入将先清空您负责的非异常问题数据，再全量导入 Excel；已进入异常流程的问题将被保留并跳过（不会重复、不会覆盖其流程数据）。问题编号为必填项。确认继续？',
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
      cause: record.cause,
      followUpPlan: record.followUpPlan,
      issueCategory: record.issueCategory,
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

  const handleSubmitWeek = () => {
    modal.confirm({
      title: '提交本周数据',
      content: '是否提交本周数据至上级，提交代表本周数据确认已修改无误',
      okText: '是', cancelText: '否',
      onOk() {
        return submitWeek('issue').then(() => {
          markSubmitted();
          message.success('本周数据已提交');
        });
      },
    });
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

  const formatRetainDays = (retainDays: number | null | undefined) => {
    return retainDays == null ? '-' : `${retainDays}天`;
  };

  const col = (key: string, title: string, extra: object = {}) => ({
    title, dataIndex: key, width: colWidths[key],
    onHeaderCell: (column: any) => ({ width: column.width, onResize: handleResize(key) }),
    ...extra,
  });

  const columns: ColumnsType<any> = [
    col('anomalySituation', '异常情况', {
      render: (v: string) => v ? <Tag color={ISSUE_ANOMALY_COLOR_MAP[v] || 'default'}>{v}</Tag> : '',
    }),
    col('cause', '原因', { ellipsis: true }),
    col('followUpPlan', '后续计划', { ellipsis: true }),
    col('issueCategory', '问题类型'),
    col('followResponsibility', '跟进责任'),
    col('retainDays', '问题留存时间', {
      render: (value: number | null) => formatRetainDays(value),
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
        <div className="semi-contract-row-actions">
          {canWriteRow((record as any).primaryResponsibleUserId) && (
            <SemiButton theme="borderless" size="small" type="primary" onClick={() => openModal(record)}>修改</SemiButton>
          )}
          <SemiButton theme="borderless" size="small" type="danger" onClick={() => openAnomalyModal(record)}>异常</SemiButton>
        </div>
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
    <SemiDataPage>
      <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={handleFileChange} />

      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="问题编号">
            <SemiInput
              placeholder="请输入问题编号"
              showClear
              value={filters.issueNo}
              onChange={(value) => setFilters((prev) => ({ ...prev, issueNo: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称">
            <SemiSelect
              placeholder="全部"
              showClear
              filter
              value={filters.customerName || undefined}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: normalizeSemiValue(value) || '' }))}
              optionList={customerOptions.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="产品解决方案">
            <SemiSelect
              placeholder="全部"
              showClear
              filter
              value={filters.productSolution}
              onChange={(value) => setFilters((prev) => ({ ...prev, productSolution: normalizeSemiValue(value) }))}
              optionList={productOptions.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="异常情况">
            <SemiSelect
              placeholder="全部"
              showClear
              multiple
              maxTagCount={2}
              value={filters.anomalySituation}
              onChange={(value) => setFilters((prev) => ({ ...prev, anomalySituation: value as string[] }))}
              optionList={ISSUE_ANOMALY_OPTIONS_WITH_NONE.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <SemiSelect
              placeholder="全部"
              showClear
              filter
              value={filters.manager}
              onChange={(value) => setFilters((prev) => ({ ...prev, manager: normalizeSemiValue(value) }))}
              optionList={managers.map((m) => ({ value: String(m.userId), label: m.nickName }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="solid" type={weekSubmitted ? 'primary' : 'warning'} style={weekSubmitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined} onClick={handleSubmitWeek}>提交本周数据</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={handleExport}>导出</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={handleTemplateExport}>模板下载</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={handleImport}>导入</SemiButton>
              {canDelete && <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selectedRowKeys.length} onClick={handleDelete}>删除</SemiButton>}
            </>
          }
          freeze={
            <ColumnFreezeControl
              options={freezeOptions}
              value={draftFrozenColumnKeys}
              appliedCount={frozenColumnKeys.length}
              onChange={setDraftFrozenColumnKeys}
              onConfirm={confirmFrozenColumns}
            />
          }
        />
      </SemiStickyFilter>

      <SemiTableCard>
        <FreezableTable<any>
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }}
        />
      </SemiTableCard>

      {/* 修改弹窗 */}
      <Modal title="修改问题信息" open={modalOpen} onCancel={closeModal} width={760} destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleSave}>保存</Button><Button onClick={closeModal}>取消</Button></Space>}>
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Form.Item name="anomalySituation" label="异常情况" style={{ marginBottom: 0, width: 320 }}>
              <Select allowClear>
                {ISSUE_ANOMALY_OPTIONS_WITH_NONE.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
              </Select>
            </Form.Item>
            <Form.Item name="cause" label="原因" style={{ marginBottom: 0, width: 656 }}>
              <TextArea rows={3} maxLength={1000} showCount placeholder="请输入原因（1000 字以内）" />
            </Form.Item>
            <Form.Item name="followUpPlan" label="后续计划" style={{ marginBottom: 0, width: 656 }}>
              <TextArea rows={3} maxLength={1000} showCount placeholder="请输入后续计划（1000 字以内）" />
            </Form.Item>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="issueCategory" label="问题类型" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {issueCategories.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item label="跟进责任（按状态自动判定）" style={{ marginBottom: 0, width: 320 }}>
                <Input readOnly value={statusToFollow[modalForm.getFieldValue('issueStatus')] || '-'} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item label="问题留存时间" style={{ marginBottom: 0, width: 320 }}>
                <Input readOnly value={formatRetainDays(currentRecord?.retainDays)} />
              </Form.Item>
              <Form.Item label="问题留存性质" style={{ marginBottom: 0, width: 320 }}>
                <Input readOnly value={currentRecord?.retainNature || '-'} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="issueStatus" label="问题状态" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {issueStatuses.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Form.Item name="currentProgress" label="目前进度" style={{ marginBottom: 0, width: 656 }}>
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
            {ISSUE_ANOMALY_OPTIONS.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
          </Select>
        </div>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
