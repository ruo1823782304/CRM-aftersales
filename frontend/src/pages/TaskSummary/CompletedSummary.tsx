import { useState, useEffect, useCallback, useMemo } from 'react';
import { App, Table, Button, Space, Upload, Spin, Tabs, Tag, Typography, Empty, Modal, Select } from 'antd';
import { Input } from '@douyinfe/semi-ui';
import {
  UploadOutlined, DownloadOutlined, ExportOutlined, ReloadOutlined,
} from '@ant-design/icons';
import {
  downloadCompletedTemplate, importCompletedData, getLatestUpload,
  getSheetData, getSheetColumns, exportCompleted, syncCompleted,
  importCompletedHistory,
} from '../../api/completed';
import { showImportError } from '../../utils/importError';
import { usePermission } from '../../contexts/PermissionContext';
import useRecordSort, { compareRecordValues } from '../../hooks/useRecordSort';
import { formatBusinessDate } from '../../utils/businessDates';
import TableGuide from '../../components/TableGuide';
import { SemiStickyFilter, SemiFilterGrid, SemiFilterItem } from '../../components/SemiDataPage';
import ManagerFilter from '../../components/ManagerFilter';
import ListFilterControl from '../../components/ListFilterControl';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { filterValues } from '../../utils/listFilters';

const { Title } = Typography;

const SHEETS = [
  { key: 'xinqian_standard', label: '新签-标准维护' },
  { key: 'xinqian_product', label: '新签制度包-产品维度' },
  { key: 'xinqian_work_order', label: '新签-工单' },
  { key: 'xinqian_commerce', label: '新签商务明细表-产品维度' },
  { key: 'kaipiao', label: '开票' },
  { key: 'huikuan', label: '回款' },
];

interface SheetState {
  data: Record<string, any>[];
  columns: any[];
  loading: boolean;
  loaded: boolean;
}

interface CompletedFilters {
  customerName: string;
  manager: string;
  groups: string[];
  nature: string[];
}

const emptyFilters = (): CompletedFilters => ({ customerName: '', manager: 'all', groups: [], nature: [] });

export function filterCompletedRows(sheetKey: string, rows: Record<string, any>[], filters: CompletedFilters, managers: ManagerOption[]) {
  const customer = filters.customerName.trim();
  const selectedManagers = filters.manager === 'all' ? [] : filters.manager.split(',');
  const natureField = sheetKey === 'kaipiao' ? '开票性质' : sheetKey === 'huikuan' ? '回款性质' : '新签性质';
  const ownerField = sheetKey === 'kaipiao' ? '开票责任人' : sheetKey === 'huikuan' ? '回款责任人' : '客服专员';
  return rows.filter(row => {
    if (customer && !String(row['客户名称'] || row['实际客户名称'] || '').includes(customer)) return false;
    if (filters.nature.length) {
      const nature = String(row[natureField] || '');
      if (!filters.nature.some(value => value === '本周'
        ? nature.includes('本周') && !nature.includes('非本周') : nature.includes('历史'))) return false;
    }
    if (!selectedManagers.length && !filters.groups.length) return true;
    const owners = row._responsibleUserId != null
      ? managers.filter(person => String(person.userId) === String(row._responsibleUserId))
      : managers.filter(person => person.nickName.trim() === String(row._responsible || row[ownerField] || '').trim());
    // 旧记录缺少ID时，同名人员不猜配，避免把另一组的记录归过来。
    const owner = owners.length === 1 ? owners[0] : undefined;
    return (!selectedManagers.length || selectedManagers.includes(String(row._responsibleUserId ?? owner?.userId)))
      && (!filters.groups.length || !!owner?.deptId && filters.groups.includes(String(owner.deptId)));
  });
}

export function sortCompletedRows(sheetKey: string, rows: Record<string, any>[]) {
  const productSheet = ['xinqian_product', 'xinqian_commerce'].includes(sheetKey);
  const signing = sheetKey.startsWith('xinqian_');
  const dateField = sheetKey === 'kaipiao' ? '实开票时间' : sheetKey === 'huikuan' ? '实回款时间'
    : productSheet ? '合同签署时间' : '签署时间';
  return [...rows].sort((a, b) =>
    compareRecordValues(formatBusinessDate(a[dateField]), formatBusinessDate(b[dateField]), 'desc')
    || (signing ? compareRecordValues(a['客户名称'] || a['实际客户名称'], b['客户名称'] || b['实际客户名称'], 'asc')
      || compareRecordValues(a['产品名称'], b['产品名称'], 'asc') : 0));
}

export function CompletedSheetTable({ sheetKey, state, filters, managers = [] }: {
  sheetKey: string; state: SheetState; filters?: CompletedFilters; managers?: ManagerOption[];
}) {
  const [pageNum, setPageNum] = useState(1);
  const filteredRows = useMemo(() => filters ? filterCompletedRows(sheetKey, state.data, filters, managers) : state.data,
    [sheetKey, state.data, filters, managers]);
  const dateFields = useMemo(() => new Set(state.columns.filter(c => c.type === 'date').map(c => c.dataIndex)), [state.columns]);
  const getValue = useCallback((row: Record<string, any>, field: string) => {
    const value = row[field];
    if (dateFields.has(field)) return formatBusinessDate(value);
    if (field.includes('金额') && value != null && value !== '') {
      const number = Number(String(value).replace(/[,，]/g, ''));
      if (Number.isFinite(number)) return number;
    }
    return value;
  }, [dateFields]);
  const filterOptions = useMemo(() => Object.fromEntries(state.columns.map(c => [c.dataIndex,
    [...new Set(state.data.map(row => String(getValue(row, c.dataIndex) ?? '')))]
      .sort((a, b) => compareRecordValues(a, b, 'asc')),
  ])), [state.columns, state.data, getValue]);
  const sorting = useRecordSort(() => setPageNum(1), filterOptions);
  const defaultRows = useMemo(() => sortCompletedRows(sheetKey, filteredRows), [sheetKey, filteredRows]);
  const displayRows = sorting.sortRows(defaultRows, getValue);
  useEffect(() => { setPageNum(1); }, [filteredRows]);

  return (
    <Spin spinning={state.loading} wrapperClassName="crm-fixed-loading">
      <div className="crm-fixed-page" style={{ padding: '0 12px 12px' }}>
        {state.loaded ? (
          state.data.length > 0 ? (
            <Table
              className="crm-fixed-table"
              columns={sorting.columns(state.columns)}
              dataSource={displayRows}
              rowKey="_rowKey"
              size="small"
              bordered
              sticky
              scroll={{ x: state.columns.reduce((width, column) => width + column.width, 0), y: '100%' }}
              pagination={displayRows.length > 50
                ? { current: pageNum, defaultPageSize: 50, pageSizeOptions: [20, 50, 100],
                  onChange: setPageNum, showSizeChanger: true, showTotal: t => `共 ${t} 条` }
                : false}
            />
          ) : <Empty description="该sheet暂无数据" />
        ) : <div style={{ textAlign: 'center', padding: 40, color: '#8c8c8c' }}>加载中...</div>}
      </div>
    </Spin>
  );
}

export default function CompletedSummary() {
  const { modal, message } = App.useApp();
  const { canImportCompleted, isLeader, roleLevel, currentUserId, loaded: permissionLoaded } = usePermission();
  const currentYear = new Date().getFullYear();
  const historyYearOptions = Array.from({ length: 6 }, (_, index) => currentYear - 1 - index)
    .map(year => ({ label: `${year}年`, value: year }));
  const [uploadId, setUploadId] = useState<number | null>(null);
  const [uploadInfo, setUploadInfo] = useState<any>(null);
  const [activeSheet, setActiveSheet] = useState(SHEETS[0].key);
  const [uploading, setUploading] = useState(false);
  const [historyUploading, setHistoryUploading] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [historyYear, setHistoryYear] = useState(currentYear - 1);
  const [filters, setFilters] = useState<CompletedFilters>(emptyFilters);
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [pageLoading, setPageLoading] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [sheetStates, setSheetStates] = useState<Record<string, SheetState>>(() => {
    const init: Record<string, SheetState> = {};
    SHEETS.forEach(s => {
      init[s.key] = { data: [], columns: [], loading: false, loaded: false };
    });
    return init;
  });

  const loadLatestUpload = useCallback(async () => {
    setPageLoading(true);
    try {
      const res = await getLatestUpload();
      setUploadId(res.data?.id ?? null);
      setUploadInfo(res.data || null);
      return res.data?.id ?? null;
    } catch {} finally { setPageLoading(false); }
    return null;
  }, []);

  useEffect(() => {
    loadLatestUpload();
  }, [loadLatestUpload]);

  useEffect(() => {
    let active = true;
    getVisibleManagers().then((res: any) => { if (active) setManagers(res.data || res || []); }).catch(() => {});
    return () => { active = false; };
  }, []);
  const groupOptions = useMemo(() => [...new Map(managers.filter(person => person.deptId != null && person.deptName)
    .map(person => [String(person.deptId), { value: String(person.deptId), label: person.deptName! }])).values()], [managers]);
  const customerSuggestions = useCallback(async (keyword: string) => Object.values(sheetStates)
    .flatMap(sheet => sheet.data).filter(row => String(row['客户名称'] || row['实际客户名称'] || '').includes(keyword))
    .slice(0, 50).map(row => String(row['客户名称'] || row['实际客户名称'] || '')), [sheetStates]);

  const loadSheetData = useCallback(async (sheetKey: string, targetUploadId = uploadId, force = false) => {
    if (!targetUploadId) return;
    const state = sheetStates[sheetKey];
    if (!force && (state?.loaded || state?.loading)) return;

    setSheetStates(prev => ({
      ...prev,
      [sheetKey]: { ...prev[sheetKey], loading: true },
    }));

    try {
      const [dataRes, colRes] = await Promise.all([
        getSheetData(targetUploadId, sheetKey),
        getSheetColumns(sheetKey),
      ]);

      const columns = (colRes.data || []).map((c: any) => ({
        title: c.title,
        dataIndex: c.dataIndex || c.title,
        key: c.key || c.dataIndex || c.title,
        width: 140,
        ellipsis: true,
        type: c.type,
        ...(c.type === 'date' ? { render: (value: any) => formatBusinessDate(value) ?? '' } : {}),
      }));

      const data = (dataRes.data || []).map((row: any, idx: number) => {
        let parsed: Record<string, any> = {};
        try {
          if (row.dataJson) parsed = JSON.parse(row.dataJson);
        } catch {}
        return { ...parsed, _rowKey: idx, _responsibleUserId: row.responsibleUserId, _responsible: row.responsible };
      });

      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: { data, columns, loading: false, loaded: true },
      }));
    } catch {
      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: { ...prev[sheetKey], loading: false },
      }));
    }
  }, [uploadId, sheetStates]);

  // 加载第一个sheet
  useEffect(() => {
    if (uploadId) {
      loadSheetData(activeSheet);
    }
  }, [uploadId]);

  const handleTabChange = (key: string) => {
    setActiveSheet(key);
    loadSheetData(key);
  };

  const showIgnoredSheetWarning = (data: any) => {
    const sheetNames = Array.isArray(data?.ignoredSheetNames)
      ? data.ignoredSheetNames.filter((name: unknown) => typeof name === 'string' && name.trim())
      : [];
    if (!sheetNames.length) return;
    message.warning(`以下Sheet页未导入：${sheetNames.join('、')}`, 6);
  };

  const performUpload = async (file: File) => {
    setUploading(true);
    const formData = new FormData();
    formData.append('file', file);
    try {
      const res = await importCompletedData(formData);
      const inserted = Number(res.data?.insertedRows || 0);
      const updated = Number(res.data?.updatedRows || 0);
      message.success(res.data?.importMode === 'replace_department'
        ? `本部门替换完成：导入 ${inserted} 条`
        : res.data?.importMode === 'incremental'
        ? `增量导入完成：新增 ${inserted} 条，修改 ${updated} 条`
        : `全量替换完成：导入 ${inserted} 条`);
      showIgnoredSheetWarning(res.data);
      if (res.data?.id) {
        setUploadId(res.data.id);
        setUploadInfo(res.data);
        // 重置所有sheet缓存
        const init: Record<string, SheetState> = {};
        SHEETS.forEach(s => {
          init[s.key] = { data: [], columns: [], loading: false, loaded: false };
        });
        setSheetStates(init);
        // 加载当前tab
        await loadSheetData(activeSheet, res.data.id, true);
      }
    } catch (err: any) {
      showImportError(err, message.error);
    }
    setUploading(false);
  };

  const handleUpload = (file: File) => {
    if (!permissionLoaded || currentUserId == null) return false;
    const globalImport = currentUserId === 1 || roleLevel === 'admin' || roleLevel === 'sysadmin';
    const fullImport = globalImport || roleLevel === 'data_entry';
    if (fullImport) {
      modal.confirm({
        title: '导入确认',
        content: `您的角色为${globalImport ? '管理员' : '部门管理员'}，导入会先清空${globalImport ? '全系统' : '本部门（含下属组）'}现有已完成数据再导入，请您确认。历史年份数据不受影响。`,
        okText: '确认导入',
        cancelText: '取消',
        onOk: () => performUpload(file),
      });
    } else {
      void performUpload(file);
    }
    return false;
  };

  const handleHistoryUpload = async (file: File) => {
    const year = historyYear;
    setHistoryUploading(true);
    const formData = new FormData();
    formData.append('file', file);
    try {
      const res = await importCompletedHistory(formData, year);
      message.success(`${year}年历史已完成导入完成`);
      showIgnoredSheetWarning(res.data);
      setHistoryOpen(false);
      await loadLatestUpload();
    } catch (err: any) {
      showImportError(err, message.error);
    } finally {
      setHistoryUploading(false);
    }
    return false;
  };

  const handleDownloadTemplate = async () => {
    try {
      const res: any = await downloadCompletedTemplate();
      const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = '已完成-模板.xlsx';
      a.click();
      URL.revokeObjectURL(url);
    } catch {}
  };

  const handleExport = async () => {
    if (!uploadId) {
      message.warning('暂无数据可导出');
      return;
    }
    try {
      const res: any = await exportCompleted(uploadId);
      const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = '已完成数据.xlsx';
      a.click();
      URL.revokeObjectURL(url);
    } catch {}
  };

  const handleRefresh = async () => {
    if (!uploadId) {
      // 没有上传记录时仅刷新页面元数据
      loadLatestUpload();
      return;
    }
    setRefreshing(true);
    try {
      if (isLeader) {
        const [c, i, p] = await Promise.all([
          syncCompleted('contract').catch(err => ({ data: { _err: err?.msg || err?.message || '失败' } })),
          syncCompleted('invoice').catch(err => ({ data: { _err: err?.msg || err?.message || '失败' } })),
          syncCompleted('payment').catch(err => ({ data: { _err: err?.msg || err?.message || '失败' } })),
        ]);
        const summarize = (label: string, res: any) => {
          const d = res?.data || {};
          if (d._err) return `${label}失败: ${d._err}`;
          return `${label} 处理 ${d.totalRows || 0} 行，更新 ${d.updatedRows || 0} 条`;
        };
        message.success(
          `${summarize('新签', c)}；${summarize('开票', i)}；${summarize('回款', p)}`,
          5,
        );
      }
      // 同步完成后重置 sheet 缓存并重新拉取
      const init: Record<string, SheetState> = {};
      SHEETS.forEach(s => {
        init[s.key] = { data: [], columns: [], loading: false, loaded: false };
      });
      setSheetStates(init);
      const latestId = await loadLatestUpload();
      if (latestId) await loadSheetData(activeSheet, latestId, true);
    } catch (err: any) {
      message.error(err?.msg || err?.message || (isLeader ? '对齐未完成失败' : '刷新失败'));
    } finally {
      setRefreshing(false);
    }
  };

  return (
    <Spin spinning={pageLoading} wrapperClassName="crm-fixed-loading">
      <div className="crm-fixed-page" style={{ paddingTop: 20 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
          <Space>
            <Title level={4} style={{ margin: 0 }}>已完成填报</Title>
            {uploadInfo?.latestImport && (
              <Tag color="blue">
                最近上传：{uploadInfo.latestImport.fileName} ({uploadInfo.latestImport.uploadTime}) by {uploadInfo.latestImport.uploader}
              </Tag>
            )}
          </Space>
          <Space>
            <TableGuide guideKey="completed" />
            {['admin', 'sysadmin', 'data_entry'].includes(roleLevel) && <Button icon={<UploadOutlined />}
              onClick={() => setHistoryOpen(true)} disabled={!permissionLoaded || currentUserId == null}>
              导入历史已完成
            </Button>}
            {isLeader && canImportCompleted && <Upload
              showUploadList={false}
              accept=".xlsx,.xls"
              beforeUpload={handleUpload}
            >
              <Button icon={<UploadOutlined />} type="primary" loading={uploading} disabled={!permissionLoaded || currentUserId == null}>
                导入已完成数据
              </Button>
            </Upload>}
            {isLeader && <Button icon={<ExportOutlined />} onClick={handleExport} disabled={!uploadId}>
              导出
            </Button>}
            {isLeader && <Button icon={<DownloadOutlined />} onClick={handleDownloadTemplate}>
              下载模板
            </Button>}
            <Button
              icon={<ReloadOutlined />}
              type="primary"
              ghost
              loading={refreshing}
              onClick={handleRefresh}
              title={isLeader ? '按最新已完成填报对齐新签信息，按笔次更新开票、回款关注标识，再重新读取本页数据' : '重新读取本人已完成数据'}
            >
              {isLeader ? '对齐未完成' : '刷新'}
            </Button>
          </Space>
        </div>

        <SemiStickyFilter>
          <SemiFilterGrid>
            <SemiFilterItem label="客户名称" name="completedCustomer">
              <ListFilterControl name="completedCustomer" text loadSuggestions={customerSuggestions}>
                <Input showClear placeholder="客户名称" value={filters.customerName}
                  onChange={customerName => setFilters(prev => ({ ...prev, customerName }))} />
              </ListFilterControl>
            </SemiFilterItem>
            <SemiFilterItem label="客户经理">
              <ManagerFilter value={filters.manager} options={managers}
                onChange={manager => setFilters(prev => ({ ...prev, manager }))} />
            </SemiFilterItem>
            <SemiFilterItem label="组别" name="completedGroups">
              <ListFilterControl name="completedGroups">
                <Select mode="multiple" allowClear value={filters.groups} options={groupOptions}
                  onChange={value => setFilters(prev => ({ ...prev, groups: filterValues(value) }))} />
              </ListFilterControl>
            </SemiFilterItem>
            <SemiFilterItem label="新签性质" name="completedNature">
              <ListFilterControl name="completedNature">
                <Select mode="multiple" allowClear value={filters.nature}
                  options={['本周', '历史'].map(value => ({ value, label: value }))}
                  onChange={value => setFilters(prev => ({ ...prev, nature: filterValues(value) }))} />
              </ListFilterControl>
            </SemiFilterItem>
            <Button onClick={() => setFilters(emptyFilters())}>重置</Button>
          </SemiFilterGrid>
        </SemiStickyFilter>

        {!uploadId ? (
          <Empty
            description="暂无已完成数据，请先上传Excel文件"
            style={{ padding: '60px 0' }}
          />
        ) : (
          <div className="crm-fixed-page" style={{ background: '#fff', borderRadius: 4 }}>
            <Tabs
              className="crm-fixed-tabs"
              activeKey={activeSheet}
              onChange={handleTabChange}
              type="card"
              items={SHEETS.map(s => ({
                key: s.key,
                label: (
                  <span style={{ fontSize: 12, padding: '0 4px' }}>
                    {s.label}
                    {sheetStates[s.key]?.loaded && (
                      <span style={{ color: '#8c8c8c', marginLeft: 4 }}>
                        ({filterCompletedRows(s.key, sheetStates[s.key].data, filters, managers).length})
                      </span>
                    )}
                  </span>
                ),
                children: <CompletedSheetTable sheetKey={s.key} state={sheetStates[s.key]} filters={filters} managers={managers} />,
              }))}
            />
          </div>
        )}

        {['admin', 'sysadmin', 'data_entry'].includes(roleLevel) && (
        <Modal title="导入历史已完成" open={historyOpen} footer={null}
          onCancel={() => setHistoryOpen(false)} closable={!historyUploading} maskClosable={!historyUploading} keyboard={!historyUploading}>
          <p>选择历史年份后上传，数据将归入所选年份，用于同期取值，不覆盖当前已完成快照。</p>
          <Space wrap>
            <label htmlFor="completed-history-year">历史年份</label>
            <Select
              id="completed-history-year"
              value={historyYear}
              onChange={setHistoryYear}
              style={{ width: 120 }}
              options={historyYearOptions}
              disabled={historyUploading}
            />
            <Button icon={<DownloadOutlined />} onClick={handleDownloadTemplate}>下载模板</Button>
            <Upload
              showUploadList={false}
              accept=".xlsx,.xls"
              disabled={historyUploading}
              beforeUpload={(file) => { handleHistoryUpload(file); return false; }}
            >
              <Button type="primary" icon={<UploadOutlined />} loading={historyUploading}>
                导入{historyYear}年数据
              </Button>
            </Upload>
          </Space>
          <p style={{ marginBottom: 0, color: '#667085' }}>历史新签支持产品明细模板：合同大类填写标准维护、商务新签或制度包，实际签署金额取产品方案金额，责任人取匹配财务-责任人。部门管理员请导入本部门该年份完整数据。</p>
        </Modal>
        )}
      </div>
    </Spin>
  );
}
