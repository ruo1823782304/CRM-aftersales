import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import LeaderSummary from './LeaderSummary';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { App, DatePicker, Form, Input, InputNumber, Modal, Select, Tag } from '../../components/SemiAntCompat';
import { RuleFilter } from '../../contexts/FieldRuleContext';
import type { ColumnsType } from '../../components/SemiAntCompat';
import { AutoComplete, Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import { IconDelete, IconDownload, IconExport, IconImport, IconPlus, IconSearch } from '@douyinfe/semi-icons';
import dayjs from 'dayjs';
import {
  BUSINESS_LEAD_STAKES, addBusinessLead, deleteBusinessLeads, downloadBusinessLeadTemplate, exportBusinessLeads, importBusinessLeads,
  listBusinessLeads, searchLeadContracts, updateBusinessLead, type BusinessLeadQuery, type BusinessLeadRecord, type LeadContract, type LeadFollowUpStatus,
} from '../../api/businessLead';
import { submitWeek } from '../../api/weeklyReport';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import useWeeklySubmitStatus from '../../hooks/useWeeklySubmitStatus';
import { useCanWriteModuleRow, usePermission } from '../../contexts/PermissionContext';
import ImportResultModal, { type ImportResult } from '../../components/ImportResultModal';
import { showImportError } from '../../utils/importError';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue, SemiDataPage, SemiFilterGrid, SemiFilterItem,
  SemiStickyFilter, SemiTableCard, SemiToolbar,
} from '../../components/SemiDataPage';

const LEAD_STATUSES: LeadFollowUpStatus[] = ['线索放弃', '中标未签署合同', '中标已签署合同', '跟进中'];
const DEFAULT_FILTERS: BusinessLeadQuery = {};
const CUSTOMER_NATURES = ['无商务客户', '责任商务客户', '新客户', '非责任商务客户'];
const PROMOTION_PRODUCTS = [
  '制度升级', '版本升级类', '新品推广-S金数', '新品推广-财务公司EAST', '新品推广-数据治理',
  '新品推广-统一监管报送', '新品推广-一表通', '新品推广-征信', '功能改造类', '接口改造类',
];
const STAGES = ['立项', '交流', '预算', '报价', '投标', '投果-中标', '投果-败标'];
const CYCLE_DAYS = [14, 28, 42, 56];
const STATUS_CATEGORIES = ['意向沟通', '方案交流', '关系建联', '需求确认', '采购竞争', '价格磋商', '预售沟通', '合同签署'];
const YES_NO = ['是', '否'];
const DATE_FIELDS = new Set<keyof BusinessLeadRecord>(['expectedSignDate', 'expectedBidResultDate', 'expectedCompletionDate', 'stakeDate', 'returnDate', 'leadConfirmationDate', ...BUSINESS_LEAD_STAKES.map(stake => stake.key)]);
const NUMBER_FIELDS = new Set<keyof BusinessLeadRecord>(['outputAmount']);
const TEXTAREA_FIELDS = new Set<keyof BusinessLeadRecord>([
  'followUpDescription',
]);

const FIELD_COLUMNS: Array<{ key: keyof BusinessLeadRecord; title: string; width?: number }> = [
  { key: 'followUpStatus', title: '跟进情况', width: 165 },
  { key: 'customerNature', title: '客户性质', width: 130 },
  { key: 'promotionProduct', title: '推广产品', width: 190 },
  { key: 'outputAmount', title: '产出（金额：万元）', width: 145 },
  { key: 'contractNo', title: '合同编号', width: 160 },
  { key: 'expectedCompletionDate', title: '应完成时间', width: 115 },
  { key: 'cycleDays', title: '时间周期', width: 95 },
  { key: 'currentStage', title: '当前节点', width: 110 },
  { key: 'stakeDate', title: '打桩日期', width: 115 },
  { key: 'groupChatReturned', title: '交流群是否回传', width: 130 },
  { key: 'returnDate', title: '回传日期', width: 115 },
  ...BUSINESS_LEAD_STAKES.map(stake => ({ key: stake.key, title: `${stake.label}打桩日期`, width: 210 })),
  { key: 'customerHasBudget', title: '客户是否有预算', width: 125 },
  { key: 'ourCompanyIsIntendedVendor', title: '我司是否是意向厂商', width: 155 },
  { key: 'projectHasHandshake', title: '工程是否握手', width: 115 },
  { key: 'statusCategory', title: '状态分类', width: 110 },
  { key: 'followUpDescription', title: '跟进情况说明', width: 240 },
  { key: 'customerName', title: '客户名称', width: 190 },
  { key: 'leadName', title: '线索名称', width: 190 },
  { key: 'leadConfirmationDate', title: '确认线索日期', width: 120 },
  { key: 'leadNumber', title: '线索编号', width: 150 },
  { key: 'customerRelationOwner', title: '客户关系负责人', width: 140 },
  { key: 'businessOwner', title: '业务负责人', width: 120 },
  { key: 'expectedSignDate', title: '预计签署时间', width: 125 },
  { key: 'expectedBidResultDate', title: '预计投果时间', width: 125 },
  { key: 'needChange', title: '是否需要变更', width: 115 },
  { key: 'changeType', title: '变更类型', width: 115 },
  { key: 'generateChange', title: '是否生成变更', width: 115 },
];

const selectOptions = <T extends string | number>(values: T[]) => values.map((value) => ({ value, label: String(value) }));
const EDITOR_OPTIONS: Partial<Record<keyof BusinessLeadRecord, Array<{ value: string | number; label: string }>>> = {
  customerNature: selectOptions(CUSTOMER_NATURES),
  promotionProduct: selectOptions(PROMOTION_PRODUCTS),
  cycleDays: selectOptions(CYCLE_DAYS),
  needChange: selectOptions(YES_NO),
  generateChange: selectOptions(YES_NO),
  currentStage: selectOptions(STAGES),
  groupChatReturned: selectOptions(YES_NO),
  customerHasBudget: selectOptions(YES_NO),
  ourCompanyIsIntendedVendor: selectOptions(YES_NO),
  projectHasHandshake: selectOptions(YES_NO),
  statusCategory: selectOptions(STATUS_CATEGORIES),
};
const contractValue = (contract: LeadContract) => JSON.stringify([contract.contractNo, contract.customer, contract.product]);
const contractLabel = (contract: LeadContract) => [contract.contractNo, contract.customer, contract.product].join(' · ');
const dateValue = (value?: string | null) => value ? dayjs(value) : null;
const dateText = (value: unknown) => value ? String(value).slice(0, 10) : '';
const signingWarningStyle = (days: number) => days < 0 ? { background: '#a8071a', color: '#fff' }
  : days <= 5 ? { background: '#fff1f0', color: '#a8071a' }
  : days <= 28 ? { background: '#f6ffed', color: '#237804' }
  : { background: '#237804', color: '#fff' };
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
  const canWriteRow = useCanWriteModuleRow('business_lead');
  const { submitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('business_lead');
  const [form] = Form.useForm();
  const [followUpStatus, setFollowUpStatus] = useState<LeadFollowUpStatus>('跟进中');
  const [currentStage, setCurrentStage] = useState<string>();
  const [stakeDate, setStakeDate] = useState<dayjs.Dayjs | null>(null);
  const [groupChatReturned, setGroupChatReturned] = useState<string>();
  const cycleDays = currentStage === '报价' ? 56 : currentStage === '投标' ? 14 : currentStage === '投果-中标' ? 42
    : ['立项', '交流', '预算'].includes(currentStage || '') ? 28 : undefined;
  const expectedCompletionDate = stakeDate && cycleDays ? stakeDate.add(cycleDays, 'day') : null;
  const [contractTerm, setContractTerm] = useState('');
  const [contractChoices, setContractChoices] = useState<LeadContract[]>([]);
  const [contractChoice, setContractChoice] = useState<LeadContract>();
  const [contractLoading, setContractLoading] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const [rows, setRows] = useState<BusinessLeadRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [filters, setFilters] = useState<BusinessLeadQuery>(DEFAULT_FILTERS);
  const [ownerId, setOwnerId] = useState<string>();
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [searchParams, setSearchParams] = useState<BusinessLeadQuery>(DEFAULT_FILTERS);
  useEffect(() => {
    if (permission.loaded && ['admin', 'sysadmin', 'data_entry'].includes(permission.roleLevel)) { setFilters({}); setSearchParams({}); }
  }, [permission.loaded, permission.roleLevel]);
  const [selected, setSelected] = useState<React.Key[]>([]);
  const [editing, setEditing] = useState<BusinessLeadRecord | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  useEffect(() => {
    if (formOpen) form.setFieldsValue({ cycleDays, expectedCompletionDate,
      ...(followUpStatus === '中标已签署合同' ? { statusCategory: '合同签署' } : {}),
      changeType: ['线索放弃', '中标已签署合同'].includes(followUpStatus) ? undefined
        : followUpStatus.startsWith('中标') || currentStage === '投果-中标' ? '签合变更' : currentStage === '投标' ? '投标变更' : undefined });
  }, [form, formOpen, cycleDays, expectedCompletionDate?.valueOf(), followUpStatus, currentStage]);
  const [saving, setSaving] = useState(false);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const fetchData = useCallback(() => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listBusinessLeads({ ...sorting.query, ...searchParams, pageNum, pageSize })
      .then((res) => { if (!isCurrent()) return; setRows(res.rows || []); setTotal(res.total || 0); })
      .catch(() => { setRows([]); setTotal(0); })
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, searchParams, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [fetchData]);
  useEffect(() => {
    refreshSubmitStatus();
    getVisibleManagers('business_lead').then((response: any) => setManagers(response.data || response || [])).catch(() => {});
  }, [refreshSubmitStatus]);

  useEffect(() => {
    setContractChoices([]);
    const term = contractTerm.trim();
    if (!formOpen || !term) {
      setContractLoading(false);
      return;
    }
    let active = true;
    setContractLoading(true);
    const timer = window.setTimeout(() => {
      searchLeadContracts(term)
        .then(res => { if (active) setContractChoices(res.data || []); })
        .catch(() => {})
        .finally(() => { if (active) setContractLoading(false); });
    }, 250);
    return () => { active = false; window.clearTimeout(timer); };
  }, [contractTerm, formOpen]);

  const openEdit = (row: Partial<BusinessLeadRecord> = {}) => {
    setEditing(row.id == null ? null : row as BusinessLeadRecord);
    setFollowUpStatus(row.followUpStatus ?? '跟进中');
    setCurrentStage(row.currentStage);
    setStakeDate(dateValue(row.stakeDate));
    setGroupChatReturned(row.groupChatReturned);
    form.resetFields();
    setContractTerm('');
    const choice = row.contractNo && row.contractCustomer && row.contractProduct
      ? { contractNo: row.contractNo, customer: row.contractCustomer, product: row.contractProduct }
      : undefined;
    setContractChoice(choice);
    const values: Record<string, unknown> = { contractNo: row.contractNo ?? '' };
    FIELD_COLUMNS.forEach(({ key }) => {
      if (key === 'leadNumber' || key === 'contractNo') return;
      const value = row[key];
      values[String(key)] = DATE_FIELDS.has(key) ? dateValue(value == null ? null : String(value)) : value;
    });
    form.setFieldsValue({ ...values, followUpStatus: row.followUpStatus ?? '跟进中' });
    setFormOpen(true);
  };

  const save = async () => {
    const { contractNo, ...values } = await form.validateFields();
    if (!editing && !String(values.leadNumber ?? '').trim()) return message.warning('请填写线索编号');
    if (followUpStatus.startsWith('中标') && values.outputAmount == null) return message.warning('中标线索必须填写产出');
    const signed = followUpStatus === '中标已签署合同';
    const number = String(contractNo ?? '').trim();
    if (signed && !number) return message.warning('请填写合同编号');
    setSaving(true);
    try {
      const payload: Partial<BusinessLeadRecord> = { ...values, followUpStatus, id: editing?.id };
      if (signed) {
        payload.contractNo = number;
        if (contractChoice?.contractNo === number) {
          payload.contractCustomer = contractChoice.customer;
          payload.contractProduct = contractChoice.product;
        }
      }
      DATE_FIELDS.forEach((key) => {
        const value = values[String(key)];
        (payload as Record<string, unknown>)[String(key)] = value ? dayjs(value).format('YYYY-MM-DD') : null;
      });
      if (signed) delete payload.expectedSignDate;
      const res = await (editing ? updateBusinessLead : addBusinessLead)(payload);
      if (res.data?.missingBid) message.warning('线索已保存，请按线索编号补录中标信息');
      else message.success(editing ? '修改成功' : '新增成功');
      setFormOpen(false);
      fetchData();
      refreshSubmitStatus();
    } finally { setSaving(false); }
  };

  const editorFor = (key: keyof BusinessLeadRecord) => {
    const changeDisabled = !['投标', '投果-中标'].includes(currentStage || '');
    if (DATE_FIELDS.has(key)) return <DatePicker format="YYYY-MM-DD" style={{ width: '100%' }}
      disabled={key === 'expectedCompletionDate' || (key === 'expectedSignDate' && followUpStatus === '中标已签署合同')} onChange={key === 'stakeDate' ? setStakeDate : undefined} />;
    if (NUMBER_FIELDS.has(key)) {
      return <InputNumber min={0} precision={2} style={{ width: '100%' }} />;
    }
    if (key === 'followUpStatus') return <Select optionList={selectOptions(LEAD_STATUSES)}
      onChange={(value: LeadFollowUpStatus) => setFollowUpStatus(value)} style={{ width: '100%' }} />;
    if (key === 'currentStage') return <Select allowClear optionList={EDITOR_OPTIONS.currentStage}
      onChange={setCurrentStage} style={{ width: '100%' }} />;
    if (key === 'needChange') return <Select allowClear disabled={changeDisabled} optionList={selectOptions(YES_NO)} style={{ width: '100%' }}
      onChange={(value) => { if (value === '否') form.setFieldsValue({ generateChange: '否' }); }} />;
    if (key === 'changeType') return <Input disabled />;
    if (key === 'cycleDays') return <InputNumber disabled style={{ width: '100%' }} />;
    if (key === 'groupChatReturned') return <Select allowClear optionList={selectOptions(YES_NO)} onChange={setGroupChatReturned} style={{ width: '100%' }} />;
    const options = EDITOR_OPTIONS[key];
    if (options) return <Select allowClear disabled={(key === 'generateChange' && changeDisabled) || (key === 'statusCategory' && followUpStatus === '中标已签署合同')} optionList={options} style={{ width: '100%' }} />;
    if (key === 'contractNo') {
      return <AutoComplete showClear loading={contractLoading}
        placeholder="填写合同编号，也可选择已完成新签"
        data={contractChoices.map(item => ({ ...item, key: contractValue(item), value: item.contractNo, label: contractLabel(item) }))}
        onSearch={(term) => { setContractTerm(term); setContractChoice(undefined); }}
        onSelectWithObject onSelect={setContractChoice}
        style={{ width: '100%' }} />;
    }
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

  const submit = () => submitWeek('business_lead').then(({ data }) => {
    if (data.submitted) markSubmitted();
  }).catch(() => { /* 请求拦截器显示校验或提交失败原因。 */ });

  const exportData = async () => {
    const blob = await exportBusinessLeads({ ...sorting.query, ...searchParams }, selected as number[]) as unknown as Blob;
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
    } catch (error) { showImportError(error, message.error); }
    if (fileRef.current) fileRef.current.value = '';
  };

  const columns = useMemo<ColumnsType<BusinessLeadRecord>>(() => [
    { title: '', key: 'leaderSummary', width: 44, fixed: 'left', lockPosition: true, sortable: false, resize: false,
      render: (_value, row) => <LeaderSummary key={row.id} recordId={row.id} summaries={row.leaderSummaries}
        read={row.leaderSummaryRead} version={row.leaderSummaryVersion} /> },
    ...FIELD_COLUMNS.filter(({ key }) => !['needChange', 'changeType', 'generateChange'].includes(key)).map(({ key, title, width }) => ({
      title,
      dataIndex: key,
      key: String(key),
      width,
      sortable: key !== 'followUpStatus',
      ellipsis: !DATE_FIELDS.has(key),
      render: (value: unknown, row: BusinessLeadRecord) => DATE_FIELDS.has(key) ? dateText(value) :
        key === 'followUpStatus' ? <Tag color={row.contractNeedsReview || (row.leadDisposition === '中标' && !row.bidLinked) ? 'orange' : 'default'}>
          {String(value || '跟进中')}{row.contractNeedsReview ? ' · 合同待核对' : row.leadDisposition === '中标' && !row.bidLinked ? ' · 待补录' : ''}
        </Tag> :
          value == null ? '' : String(value),
    })),
    { title: '截止时间', dataIndex: 'stageDeadline', key: 'stageDeadline', width: 120, sortable: false },
    {
      title: '剩余时间', dataIndex: 'stageRemainingDays', key: 'stageRemainingDays', width: 165, sortable: false,
      render: (days?: number) => days == null ? '—' : <span style={{ ...signingWarningStyle(days), padding: '2px 8px', borderRadius: 4 }}>
        {days < 0 ? `超期 ${-days} 天` : `${days} 天`}
      </span>,
    },
    ...FIELD_COLUMNS.filter(({ key }) => ['needChange', 'changeType', 'generateChange'].includes(key)).map(({ key, title, width }) => ({
      title, dataIndex: key, key: String(key), width,
      render: (value: string) => value || '',
    })),
    {
      title: '操作', key: 'action', fixed: 'right', width: 80,
      render: (_value, row) => {
        const ownerIds = responsibleUserIds(row.responsibleUserIds);
        const writable = ownerIds.length
          ? ownerIds.some((id) => canWriteRow(id))
          : canWriteRow(row.responsibleUserId);
        return writable
          ? <SemiButton theme="borderless" size="small" type="primary" onClick={() => openEdit(row)}>修改</SemiButton>
          : null;
      },
    },
  ], [canWriteRow]);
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
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput showClear placeholder="请输入客户名称" value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="负责人">
            <ManagerFilter module="business_lead" value={ownerId} options={managers}
              onChange={(value) => {
                const nextOwnerId = value || undefined;
                setOwnerId(nextOwnerId);
                setFilters((prev) => ({
                  ...prev,
                  'params[dataScope]': nextOwnerId ? `user:${nextOwnerId}` : undefined,
                }));
              }} />
          </SemiFilterItem>
          <SemiFilterItem label="线索编号" name="leadNumber">
            <SemiInput showClear placeholder="请输入线索编号" value={filters.leadNumber}
              onChange={(value) => setFilters((prev) => ({ ...prev, leadNumber: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="跟进情况" name="followUpStatuses">
            <SemiSelect showClear placeholder="全部" value={filters.followUpStatuses}
              optionList={selectOptions(LEAD_STATUSES)}
              onChange={(value) => setFilters((prev) => ({ ...prev, followUpStatuses: normalizeSemiValue(value) }))} />
          </SemiFilterItem>
          <SemiFilterItem label="状态分类" name="statusCategory">
            <RuleFilter name="statusCategory">
              <SemiSelect showClear placeholder="全部" value={filters.statusCategory}
                optionList={selectOptions(STATUS_CATEGORIES)}
                onChange={(value) => setFilters((prev) => ({ ...prev, statusCategory: normalizeSemiValue(value) }))} />
            </RuleFilter>
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={<>
            <SemiButton theme="solid" type="primary" icon={<IconPlus />} onClick={() => openEdit()}>新增</SemiButton>
            <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={() => { setPageNum(1); setSearchParams(filters); }}>查询</SemiButton>
            <SemiButton theme="light" onClick={() => {
              const defaults = ['admin', 'sysadmin', 'data_entry'].includes(permission.roleLevel) ? {} : DEFAULT_FILTERS;
              setOwnerId(undefined); setPageNum(1); setFilters(defaults); setSearchParams(defaults);
            }}>重置</SemiButton>
            <SemiButton theme="solid" type={submitted ? 'primary' : 'warning'}
              style={submitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined}
              onClick={submit}>提交本周数据</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={exportData}>导出</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconDownload />} onClick={template}>模板下载</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconImport />} onClick={() => fileRef.current?.click()}>导入</SemiButton>
            {permission.isLeader && <SemiButton theme="light" type="danger" icon={<IconDelete />} disabled={!selected.length} onClick={remove}>删除{selected.length ? `(${selected.length})` : ''}</SemiButton>}
          </>}
          freeze={<ColumnFreezeControl options={freezeOptions} value={draftFrozenColumnKeys}
            appliedCount={frozenColumnKeys.length} onChange={setDraftFrozenColumnKeys} onConfirm={confirmFrozenColumns} />}
        />
      </SemiStickyFilter>
      <SemiTableCard>
        <FreezableTable<BusinessLeadRecord> recordSort={sorting}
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
      <Modal title={editing ? '修改线索跟进' : '新增线索跟进'} open={formOpen} onCancel={() => setFormOpen(false)} onOk={save} confirmLoading={saving}
        width={1000} bodyStyle={{ maxHeight: '72vh', overflowY: 'auto' }} destroyOnHidden>
        <Form form={form} record={editing} layout="vertical">
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0 16px' }}>
            {FIELD_COLUMNS.filter(({ key }) => (key !== 'contractNo' || followUpStatus === '中标已签署合同')).map(({ key, title }) => key === 'leadNumber' ? (
              <Form.Item key={String(key)} name={editing ? undefined : 'leadNumber'} label={editing ? '线索编号（主键，不可修改）' : '线索编号'}
                rules={editing ? undefined : [{ required: true, message: '请填写线索编号' }]}>
                {editing ? <Input value={editing.leadNumber || ''} disabled /> : <Input allowClear maxLength={100} />}
              </Form.Item>
            ) : (
              <Form.Item key={String(key)} name={String(key)} label={title}
                rules={['contractNo', 'currentStage', 'statusCategory', 'leadConfirmationDate'].includes(key) || (key === 'returnDate' && groupChatReturned === '是') || (key === 'outputAmount' && followUpStatus.startsWith('中标'))
                  ? [{ required: true, message: `请填写${title}` }] : undefined}>{editorFor(key)}</Form.Item>
            ))}
          </div>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
