import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  App, DatePicker, Form, Input, InputNumber, Modal, Select, Tag,
} from '../../components/SemiAntCompat';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import { IconDelete, IconDownload, IconExport, IconImport, IconPlus, IconSearch } from '@douyinfe/semi-icons';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import {
  addBusinessPromotion, deleteBusinessPromotions, downloadBusinessPromotionTemplate,
  exportBusinessPromotions, importBusinessPromotions, listBusinessPromotions, updateBusinessPromotion,
  type BusinessPromotionQuery,
} from '../../api/businessPromotion';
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

const FOLLOW_STATUSES = ['停止跟进', '商务跟进', '客服跟进', '已签署预售', '已签署合同'];
const YES_NO = ['是', '否'];

function downloadBlob(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url; a.download = name; a.click(); URL.revokeObjectURL(url);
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

export default function BusinessPromotionList() {
  const { message, modal } = App.useApp();
  const { searchCardRef, searchBarH } = useStickyFilterHeight();
  const permission = usePermission();
  const canWriteRow = useCanWriteRow();
  const isAdmin = permission.roleLevel === 'admin' || permission.roleLevel === 'sysadmin';
  const { submitted, refreshSubmitStatus, markSubmitted } = useWeeklySubmitStatus('business_promotion');
  const [form] = Form.useForm();
  const fileRef = useRef<HTMLInputElement>(null);
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [filters, setFilters] = useState<BusinessPromotionQuery>({});
  const [searchParams, setSearchParams] = useState<BusinessPromotionQuery>({});
  const [selected, setSelected] = useState<React.Key[]>([]);
  const [editing, setEditing] = useState<any | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);

  const writableManagers = useMemo(() => managers.filter((m) =>
    permission.writableAll || permission.writableUserIds.includes(m.userId)),
  [managers, permission.writableAll, permission.writableUserIds]);

  const fetchData = useCallback(() => {
    setLoading(true);
    listBusinessPromotions({ ...searchParams, pageNum, pageSize })
      .then((res) => { setRows(res.rows || []); setTotal(res.total || 0); })
      .finally(() => setLoading(false));
  }, [searchParams, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [fetchData]);
  useEffect(() => { refreshSubmitStatus(); getVisibleManagers().then((res: any) => setManagers(res.data || res || [])); }, [refreshSubmitStatus]);

  const openAdd = () => {
    setEditing(null);
    setFormOpen(true);
  };
  const openEdit = (row: any) => {
    setEditing(row);
    setFormOpen(true);
  };
  useEffect(() => {
    if (!formOpen) return;
    form.resetFields();
    if (editing) {
      const notificationDate = editing.notificationDate ? dayjs(editing.notificationDate) : null;
      form.setFieldsValue({
        ...editing,
        notificationDate: notificationDate?.isValid() ? notificationDate : null,
      });
    } else if (!isAdmin && writableManagers.length === 1) {
      form.setFieldValue('serviceManager', writableManagers[0].nickName);
    }
  }, [editing, form, formOpen, isAdmin, writableManagers]);
  const save = async () => {
    const values = await form.validateFields();
    setSaving(true);
    try {
      const payload = {
        ...values,
        id: editing?.id,
        notificationDate: values.notificationDate ? dayjs(values.notificationDate).format('YYYY-MM-DD') : null,
      };
      if (editing) await updateBusinessPromotion(payload); else await addBusinessPromotion(payload);
      message.success(editing ? '修改成功' : '新增成功');
      setFormOpen(false); fetchData(); refreshSubmitStatus();
    } finally { setSaving(false); }
  };
  const remove = () => {
    if (!selected.length) return message.warning('请选择要删除的数据');
    modal.confirm({ title: '确认删除', content: `确认删除选中的 ${selected.length} 条商务推广数据？`, okButtonProps: { danger: true },
      onOk: () => deleteBusinessPromotions(selected as number[]).then(() => { message.success('删除成功'); setSelected([]); fetchData(); refreshSubmitStatus(); }) });
  };
  const submit = () => modal.confirm({ title: '提交本周数据', content: '提交代表本周商务推广数据已确认无误。',
    onOk: () => submitWeek('business_promotion').then(() => { markSubmitted(); message.success('本周数据已提交'); }) });
  const exportData = async () => {
    const blob = await exportBusinessPromotions(searchParams, selected as number[]) as unknown as Blob;
    downloadBlob(blob, `商务推广_${dayjs().format('YYYYMMDD')}.xlsx`);
  };
  const template = async () => {
    const blob = await downloadBusinessPromotionTemplate() as unknown as Blob;
    downloadBlob(blob, '商务推广导入模板.xlsx');
  };
  const importFile = async (file: File) => {
    const fd = new FormData(); fd.append('file', file);
    try {
      const res: any = await importBusinessPromotions(fd);
      setImportResult(res.data || res); fetchData(); refreshSubmitStatus();
    } catch (e) { message.error(getImportErrorMessage(e)); }
    if (fileRef.current) fileRef.current.value = '';
  };

  const columns: ColumnsType<any> = [
    { title: '发文名称', dataIndex: 'publicationName', width: 160 },
    { title: '客户经理', dataIndex: 'serviceManager', width: 110 },
    { title: '客户名称', dataIndex: 'customerName', width: 200 },
    { title: '产品名称', dataIndex: 'productName', width: 180 },
    { title: '通知时间', dataIndex: 'notificationDate', width: 115 },
    { title: '跟进状态', dataIndex: 'followStatus', width: 110,
      render: (v) => v ? <Tag color="blue">{v}</Tag> : <Tag color="orange">待完善</Tag> },
    { title: '是否商务客户', dataIndex: 'isBusinessCustomer', width: 120,
      render: (v) => v || <Tag color="orange">待完善</Tag> },
    { title: '报价（元）', dataIndex: 'quotation', width: 110 },
    { title: '成交价（元）', dataIndex: 'dealPrice', width: 110 },
    { title: '是否签署预售', dataIndex: 'isPresaleSigned', width: 120 },
    { title: '是否签署合同', dataIndex: 'isContractSigned', width: 120 },
    { title: '进度', dataIndex: 'progress', width: 280, ellipsis: true,
      render: (v) => v || <Tag color="orange">待完善</Tag> },
    { title: '操作', key: 'action', fixed: 'right', width: 80, render: (_, row) =>
      canWriteRow(row.responsibleUserId)
        ? <SemiButton theme="borderless" size="small" type="primary" onClick={() => openEdit(row)}>修改</SemiButton>
        : null },
  ];
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_business_promotion_freeze_columns', columns);
  const totalWidth = columns.reduce((sum, column: any) => sum + (Number(column.width) || 120), 0);

  const businessKeyDisabled = !!editing;
  return (
    <SemiDataPage>
      <input ref={fileRef} hidden type="file" accept=".xlsx,.xls" onChange={(e) => e.target.files?.[0] && importFile(e.target.files[0])} />
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="发文名称">
            <SemiInput showClear placeholder="请输入发文名称" value={filters.publicationName}
              onChange={(value) => setFilters((prev) => ({ ...prev, publicationName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称">
            <SemiInput showClear placeholder="请输入客户名称" value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <SemiInput showClear placeholder="请输入客户经理" value={filters.serviceManager}
              onChange={(value) => setFilters((prev) => ({ ...prev, serviceManager: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="产品名称">
            <SemiInput showClear placeholder="请输入产品名称" value={filters.productName}
              onChange={(value) => setFilters((prev) => ({ ...prev, productName: value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="跟进状态">
            <SemiSelect showClear placeholder="全部" value={filters.followStatus}
              onChange={(value) => setFilters((prev) => ({ ...prev, followStatus: normalizeSemiValue(value) }))}
              optionList={FOLLOW_STATUSES.map((value) => ({ label: value, value }))} />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={<>
            <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={() => { setPageNum(1); setSearchParams(filters); }}>查询</SemiButton>
            <SemiButton theme="solid" type={submitted ? 'primary' : 'warning'}
              style={submitted ? { backgroundColor: '#52c41a', borderColor: '#52c41a' } : undefined}
              onClick={submit}>提交本周数据</SemiButton>
            <SemiButton theme="light" type="secondary" icon={<IconPlus />} onClick={openAdd}>新增</SemiButton>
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
        <FreezableTable<any>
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
          pagination={{ current: pageNum, pageSize, total, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'],
            showTotal: (count) => `共 ${count} 条`, onChange: (page, size) => { setPageNum(page); setPageSize(size); } }}
        />
      </SemiTableCard>
      <Modal title={editing ? '修改商务推广' : '新增商务推广'} open={formOpen} onCancel={() => setFormOpen(false)} onOk={save} confirmLoading={saving} width={760} destroyOnHidden>
        <Form form={form} layout="vertical">
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0 16px' }}>
            <Form.Item name="publicationName" label="发文名称" rules={[{ required: true }]}><Input disabled={businessKeyDisabled} maxLength={200} /></Form.Item>
            <Form.Item name="serviceManager" label="客户经理"><Select allowClear showSearch optionFilterProp="label" optionList={(isAdmin ? managers : writableManagers).map((m) => ({ value: m.nickName, label: m.nickName }))} /></Form.Item>
            <Form.Item name="customerName" label="客户名称" rules={[{ required: true }]}><Input disabled={businessKeyDisabled} maxLength={200} /></Form.Item>
            <Form.Item name="productName" label="产品名称" rules={[{ required: true }]}><Input disabled={businessKeyDisabled} maxLength={200} /></Form.Item>
            <Form.Item name="notificationDate" label="通知时间"><DatePicker format="YYYY-MM-DD" style={{ width: '100%' }} /></Form.Item>
            <Form.Item name="followStatus" label="跟进状态"><Select allowClear optionList={FOLLOW_STATUSES.map((v) => ({ value: v, label: v }))} /></Form.Item>
            <Form.Item name="isBusinessCustomer" label="是否商务客户"><Select allowClear optionList={YES_NO.map((v) => ({ value: v, label: v }))} /></Form.Item>
            <Form.Item name="quotation" label="报价（元）"><InputNumber min={0} precision={2} style={{ width: '100%' }} /></Form.Item>
            <Form.Item name="dealPrice" label="成交价（元）"><InputNumber min={0} precision={2} style={{ width: '100%' }} /></Form.Item>
            <Form.Item name="isPresaleSigned" label="是否签署预售"><Select allowClear optionList={YES_NO.map((v) => ({ value: v, label: v }))} /></Form.Item>
            <Form.Item name="isContractSigned" label="是否签署合同"><Select allowClear optionList={YES_NO.map((v) => ({ value: v, label: v }))} /></Form.Item>
          </div>
          <Form.Item name="progress" label="进度"><Input.TextArea rows={5} maxLength={2000} showCount /></Form.Item>
        </Form>
      </Modal>
      <ImportResultModal open={!!importResult} result={importResult} onClose={() => setImportResult(null)} />
    </SemiDataPage>
  );
}
