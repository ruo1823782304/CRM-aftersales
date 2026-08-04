import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { App, DatePicker, Form, Input, InputNumber, Modal, Select, Tag } from '../../components/SemiAntCompat';
import type { ColumnsType } from '../../components/SemiAntCompat';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import { IconDelete, IconDownload, IconExport, IconImport, IconSearch } from '@douyinfe/semi-icons';
import dayjs from 'dayjs';
import {
  deleteBusinessLeads, downloadBusinessLeadTemplate, exportBusinessLeads, importBusinessLeads,
  listBusinessLeads, updateBusinessLead, type BusinessLeadQuery, type BusinessLeadRecord,
} from '../../api/businessLead';
import { submitWeek } from '../../api/weeklyReport';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import { useCanWriteRow, usePermission } from '../../contexts/PermissionContext';
import ImportResultModal, { type ImportResult } from '../../components/ImportResultModal';
import { getImportErrorMessage } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue, SemiDataPage, SemiFilterGrid, SemiFilterItem,
  SemiStickyFilter, SemiTableCard, SemiToolbar,
} from '../../components/SemiDataPage';

const CUSTOMER_NATURES = ['无商务客户', '责任商务客户', '新客户', '非责任商务客户'];
const PROMOTION_PRODUCTS = [
  '版本升级类', '新品推广类-S级金数', '新品推广类-跨模块校验', '新品推广类-NUPS金数',
  '新品推广类-其他', '新品推广类-受益所有人', '新品推广类-一表通',
  '制度升级类-26年制度升级', '制度升级类-金数数据质量管理',
];
const STAGES = ['立项', '交流', '预算', '报价', '投标', '投果-中标', '投果-败标'];
const FIVE_STAKES = ['搞清核心决策人', '搞清最主要竞争对手', '谋定更高价格方案', '谋定中标方案', '拿谋定方案去影响核心决策人'];
const STATUS_CATEGORIES = ['意向沟通', '方案交流', '关系建联', '需求确认', '采购竞争', '价格磋商', '预售沟通', '合同签署'];
const YES_NO = ['是', '否'];
const DATE_FIELDS = new Set<keyof BusinessLeadRecord>(['expectedCompletionDate', 'expectedChangeDate', 'stakeDate', 'returnDate', 'fiveStakeDate', 'fiveStakeReviewDate', 'registrationDate', 'leadConfirmationDate', 'projectApprovalDate', 'freezeDeadline']);
const NUMBER_FIELDS = new Set<keyof BusinessLeadRecord>(['expectedOutputAmount', 'cycleDays', 'changeCount']);
const TEXTAREA_FIELDS = new Set<keyof BusinessLeadRecord>([
  'anomalyReason', 'stakeStatus', 'followUpDescription', 'leadDescription', 'productInfo',
  'discoveryScenario', 'feedbackInfo', 'followUpPlan',
]);

const FIELD_COLUMNS: Array<{ key: keyof BusinessLeadRecord; title: string; width?: number }> = [
  { key: 'customerNature', title: '客户性质', width: 130 },
  { key: 'promotionProduct', title: '推广产品', width: 190 },
  { key: 'expectedOutputAmount', title: '预计产出（万元）', width: 135 },
  { key: 'expectedCompletionDate', title: '应完成时间', width: 115 },
  { key: 'cycleDays', title: '时间周期', width: 95 },
  { key: 'needChange', title: '是否需要变更', width: 115 },
  { key: 'expectedChangeDate', title: '预计变更时间', width: 115 },
  { key: 'changeCount', title: '变更次数', width: 90 },
  { key: 'anomalyReason', title: '异常原因', width: 180 },
  { key: 'currentStage', title: '当前节点', width: 110 },
  { key: 'stakeDate', title: '打桩日期', width: 115 },
  { key: 'stakeStatus', title: '打桩情况', width: 180 },
  { key: 'groupChatReturned', title: '交流群是否回传', width: 130 },
  { key: 'returnDate', title: '回传日期', width: 115 },
  { key: 'fiveStakeExecution', title: '五个桩子执行情况', width: 220 },
  { key: 'fiveStakeDate', title: '五个桩子打桩日期', width: 145 },
  { key: 'fiveStakeReviewDate', title: '五个桩子review日期', width: 155 },
  { key: 'statusCategory', title: '状态分类', width: 110 },
  { key: 'followUpDescription', title: '跟进情况说明', width: 240 },
  { key: 'leadStatus', title: '线索状态', width: 110 },
  { key: 'leadType', title: '线索类型', width: 110 },
  { key: 'leadCategory', title: '线索分类', width: 110 },
  { key: 'customerName', title: '客户名称', width: 190 },
  { key: 'leadRegion', title: '线索区域', width: 110 },
  { key: 'businessDirection', title: '业务方向', width: 130 },
  { key: 'businessLine', title: '业务条线', width: 130 },
  { key: 'leadDescription', title: '线索描述', width: 240 },
  { key: 'productInfo', title: '产品信息', width: 190 },
  { key: 'leadName', title: '线索名称', width: 190 },
  { key: 'registrationDate', title: '登记日期', width: 115 },
  { key: 'ourParticipants', title: '我方参与人', width: 140 },
  { key: 'externalParticipants', title: '外方参与人', width: 140 },
  { key: 'externalParticipantTitles', title: '外方参与人职务', width: 150 },
  { key: 'externalContact', title: '外方参与联系方式', width: 160 },
  { key: 'leadConfirmationDate', title: '确认线索日期', width: 120 },
  { key: 'discoveryScenario', title: '发现场景', width: 160 },
  { key: 'expectedProjectDirector', title: '预计项目总监', width: 130 },
  { key: 'feedbackInfo', title: '反馈信息', width: 200 },
  { key: 'registrant', title: '登记人', width: 110 },
  { key: 'projectApprovalDate', title: '立项日期', width: 115 },
  { key: 'businessOwner', title: '业务负责人', width: 120 },
  { key: 'customerRelationOwner', title: '客户关系负责人', width: 140 },
  { key: 'bidFlag', title: '是否投标', width: 95 },
  { key: 'currentStakeNumber', title: '当前桩子编号', width: 125 },
  { key: 'leadNumber', title: '线索编号', width: 150 },
  { key: 'freezeDeadline', title: '冻结截止日期', width: 120 },
  { key: 'feedbackFrequency', title: '反馈频度', width: 110 },
  { key: 'followUpPlan', title: '后续计划说明', width: 240 },
];

const selectOptions = (values: string[]) => values.map((value) => ({ value, label: value }));
const EDITOR_OPTIONS: Partial<Record<keyof BusinessLeadRecord, Array<{ value: string; label: string }>>> = {
  customerNature: selectOptions(CUSTOMER_NATURES),
  promotionProduct: selectOptions(PROMOTION_PRODUCTS),
  needChange: selectOptions(YES_NO),
  currentStage: selectOptions(STAGES),
  groupChatReturned: selectOptions(YES_NO),
  fiveStakeExecution: selectOptions(FIVE_STAKES),
  statusCategory: selectOptions(STATUS_CATEGORIES),
};
const dateValue = (value?: string | null) => value ? dayjs(value) : null;
const dateText = (value: unknown) => value ? String(value).slice(0, 10) : '';
const responsibleUserIds = (value?: string) => (value || '').split(',')
  .map((id) => Number(id.trim())).filter((id) => Number.isFinite(id));

function downloadBlob(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = name;
  anchor.click();
  URL.revokeObjectURL(url);
}

function useStickyFilterHeight(defaultHeight = 112) {
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(defaultHeight);
  useEffect(() => {
    const element = searchCardRef.current;
    if (!element) return;
    const observer = new ResizeObserver(() => setSearchBarH(element.offsetHeight));
    observer.observe(element);
    setSearchBarH(element.offsetHeight);
    return () => observer.disconnect();
  }, []);
  return { searchCardRef, searchBarH };
}

export default function BusinessLeadList() {
  const { message, modal } = App.useApp();
  const { searchCardRef, searchBarH } = useStickyFilterHeight();
  const permission = usePermission();
  const canWriteRow = useCanWriteRow();
  const isAdmin = permission.roleLevel === 'admin' || permission.roleLevel === 'sysadmin';
  const { submitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('business_lead');
  const [form] = Form.useForm();
  const fileRef = useRef<HTMLInputElement>(null);
  const [rows, setRows] = useState<BusinessLeadRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [filters, setFilters] = useState<BusinessLeadQuery>({});
  const [ownerId, setOwnerId] = useState<string>();
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [searchParams, setSearchParams] = useState<BusinessLeadQuery>({});
  const [selected, setSelected] = useState<React.Key[]>([]);
  const [editing, setEditing] = useState<BusinessLeadRecord | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const fetchData = useCallback(() => {
    setLoading(true);
    listBusinessLeads({ ...searchParams, pageNum, pageSize })
      .then((res) => { setRows(res.rows || []); setTotal(res.total || 0); })
      .finally(() => setLoading(false));
  }, [searchParams, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [fetchData]);
  useEffect(() => {
    refreshSubmitStatus();
    getVisibleManagers().then((response: any) => setManagers(response.data || response || [])).catch(() => {});
  }, [refreshSubmitStatus]);

  const openEdit = (row: BusinessLeadRecord) => {
    setEditing(row);
    const values: Record<string, unknown> = {};
    FIELD_COLUMNS.forEach(({ key }) => {
      if (key === 'leadNumber') return;
      const value = row[key];
      values[String(key)] = DATE_FIELDS.has(key) ? dateValue(value == null ? null : String(value)) : value;
    });
    form.setFieldsValue(values);
    setFormOpen(true);
  };

  const save = async () => {
    const values = form.getFieldsValue();
    setSaving(true);
    try {
      const payload: Partial<BusinessLeadRecord> = { ...values, id: editing?.id };
      DATE_FIELDS.forEach((key) => {
        const value = values[String(key)];
        (payload as Record<string, unknown>)[String(key)] = value ? dayjs(value).format('YYYY-MM-DD') : null;
      });
      await updateBusinessLead(payload);
      message.success('修改成功');
      setFormOpen(false);
      fetchData();
      refreshSubmitStatus();
    } finally { setSaving(false); }
  };

  const editorFor = (key: keyof BusinessLeadRecord) => {
    if (DATE_FIELDS.has(key)) return <DatePicker format="YYYY-MM-DD" style={{ width: '100%' }} />;
    if (NUMBER_FIELDS.has(key)) {
      return <InputNumber min={0} precision={key === 'expectedOutputAmount' ? 2 : 0} style={{ width: '100%' }} />;
    }
    const options = EDITOR_OPTIONS[key];
    if (options) return <Select allowClear options={options} />;
    if (TEXTAREA_FIELDS.has(key)) return <Input.TextArea rows={2} />;
    return <Input allowClear />;
  };

  const remove = () => {
    if (!selected.length) return message.warning('请选择要删除的数据');
    modal.confirm({
      title: '确认删除',
      content: `确认删除选中的 ${selected.length} 条线索跟进数据？`,
      okButtonProps: { danger: true },
      onOk: () => deleteBusinessLeads(selected as number[]).then(() => {
        message.success('删除成功'); setSelected([]); fetchData(); refreshSubmitStatus();
      }),
    });
  };

  const submit = () => modal.confirm({
    title: '提交本周数据',
    content: '提交代表本周线索跟进数据已确认无误。',
    onOk: () => submitWeek('business_lead').then(() => { markSubmitted(); message.success('本周数据已提交'); }),
  });

  const exportData = async () => {
    const blob = await exportBusinessLeads(searchParams, selected as number[]) as unknown as Blob;
    downloadBlob(blob, `线索跟进_${dayjs().format('YYYYMMDD')}.xlsx`);
  };

  const template = async () => {
    const blob = await downloadBusinessLeadTemplate() as unknown as Blob;
    downloadBlob(blob, '线索跟进导入模板.xlsx');
  };

  const importFile = async (file: File) => {
    const data = new FormData();
    data.append('file', file);
    try {
      const response: any = await importBusinessLeads(data);
      setImportResult(response.data || response);
      fetchData();
      refreshSubmitStatus();
    } catch (error) { message.error(getImportErrorMessage(error)); }
    if (fileRef.current) fileRef.current.value = '';
  };

  const columns = useMemo<ColumnsType<BusinessLeadRecord>>(() => [
    ...FIELD_COLUMNS.map(({ key, title, width }) => ({
      title,
      dataIndex: key,
      key: String(key),
      width,
      ellipsis: !DATE_FIELDS.has(key),
      render: (value: unknown) => DATE_FIELDS.has(key) ? dateText(value) :
        key === 'needChange' && value ? <Tag color={value === '是' ? 'red' : 'green'}>{String(value)}</Tag> :
          value == null ? '' : String(value),
    })),
    {
      title: '操作', key: 'action', fixed: 'right', width: 80,
      render: (_value, row) => {
        const ownerIds = responsibleUserIds(row.responsibleUserIds);
        const writable = ownerIds.length
          ? permission.writableAll || ownerIds.some((id) => permission.writableUserIds.includes(id))
          : canWriteRow(row.responsibleUserId);
        return writable
          ? <SemiButton theme="borderless" size="small" type="primary" onClick={() => openEdit(row)}>修改</SemiButton>
          : null;
      },
    },
  ], [canWriteRow, permission.writableAll, permission.writableUserIds]);
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<BusinessLeadRecord>('crm_business_lead_freeze_columns', columns);
  const totalWidth = columns.reduce((sum, column) => sum + (Number(column.width) || 120), 0);

  return (
    <SemiDataPage>
      <input ref={fileRef} hidden type="file" accept=".xlsx,.xls" onChange={(event) => event.target.files?.[0] && importFile(event.target.files[0])} />
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="客户名称">
            <SemiInput showClear placeholder="请输入客户名称" value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户关系负责人">
            <SemiSelect showClear filter placeholder="全部" value={ownerId}
              optionList={managers.map((item) => ({ value: String(item.userId), label: item.nickName }))}
              onChange={(value) => {
                const nextOwnerId = normalizeSemiValue(value);
                const owner = managers.find((item) => String(item.userId) === nextOwnerId);
                setOwnerId(nextOwnerId);
                setFilters((prev) => ({
                  ...prev,
                  customerRelationOwner: owner?.nickName,
                  'params[dataScope]': nextOwnerId ? `user:${nextOwnerId}` : undefined,
                }));
              }} />
          </SemiFilterItem>
          <SemiFilterItem label="线索编号">
            <SemiInput showClear placeholder="请输入线索编号" value={filters.leadNumber}
              onChange={(value) => setFilters((prev) => ({ ...prev, leadNumber: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="状态分类">
            <SemiSelect showClear placeholder="全部" value={filters.statusCategory}
              optionList={selectOptions(STATUS_CATEGORIES)}
              onChange={(value) => setFilters((prev) => ({ ...prev, statusCategory: normalizeSemiValue(value) }))} />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={<>
            <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={() => { setPageNum(1); setSearchParams(filters); }}>查询</SemiButton>
            <SemiButton theme="solid" type={submitted ? 'primary' : 'warning'}
              style={submitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined}
              onClick={submit}>提交本周数据</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={exportData}>导出</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={template}>模板下载</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={() => fileRef.current?.click()}>导入</SemiButton>
            {isAdmin && <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selected.length} onClick={remove}>删除{selected.length ? `(${selected.length})` : ''}</SemiButton>}
          </>}
          freeze={<ColumnFreezeControl options={freezeOptions} value={draftFrozenColumnKeys}
            appliedCount={frozenColumnKeys.length} onChange={setDraftFrozenColumnKeys} onConfirm={confirmFrozenColumns} />}
        />
      </SemiStickyFilter>
      <SemiTableCard>
        <FreezableTable<BusinessLeadRecord>
          rowKey="id"
          size="small"
          loading={loading}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={rows}
          rowSelection={{ selectedRowKeys: selected, onChange: setSelected }}
          scrollX={totalWidth}
          topOffset={searchBarH}
          sticky={{ offsetHeader: searchBarH + 6 }}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
            showTotal: (count) => `共 ${count} 条`, onChange: (page, size) => { setPageNum(page); setPageSize(size); },
          }} />
      </SemiTableCard>
      <Modal title="修改线索跟进" open={formOpen} onCancel={() => setFormOpen(false)} onOk={save} confirmLoading={saving}
        width={1000} bodyStyle={{ maxHeight: '72vh', overflowY: 'auto' }} destroyOnHidden>
        <Form form={form} layout="vertical">
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0 16px' }}>
            <Form.Item label="线索编号（主键，不可修改）"><Input value={editing?.leadNumber || ''} disabled /></Form.Item>
            {FIELD_COLUMNS.filter(({ key }) => key !== 'leadNumber').map(({ key, title }) => (
              <Form.Item key={String(key)} name={String(key)} label={title}>{editorFor(key)}</Form.Item>
            ))}
          </div>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
