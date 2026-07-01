import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import dayjs from 'dayjs';
import {
  Button as SemiButton,
  DatePicker as SemiDatePicker,
  Empty,
  Input as SemiInput,
  Select as SemiSelect,
  Spin,
  Tag,
} from '@douyinfe/semi-ui';
import { IconExport, IconRefresh, IconSearch } from '@douyinfe/semi-icons';
import type { ColumnsType } from '../../components/SemiAntCompat';
import { App } from '../../components/SemiAntCompat';
import ColumnFreezeControl, { getColumnKey, useColumnFreeze } from '../../components/ColumnFreezeControl';
import ColumnVisibilityControl, { useHiddenColumns } from '../../components/ColumnVisibilityControl';
import DataScopeSelect from '../../components/DataScopeSelect';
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
  exportDataQuery,
  getDataQueryTables,
  queryData,
  type DataQueryColumn,
  type DataQueryParams,
  type DataQueryTable,
} from '../../api/dataQuery';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';

type DataRow = Record<string, any>;

type FilterState = {
  customerName: string;
  managerUserId?: string;
  managerName?: string;
  timeColumn?: string;
  timeRange?: any[];
  dataScope?: string;
};

const initialFilters: FilterState = {
  customerName: '',
  managerUserId: undefined,
  managerName: undefined,
  timeColumn: undefined,
  timeRange: undefined,
  dataScope: undefined,
};

const pageSizeOptions = ['20', '50', '100', '200'];

const triggerDownload = (blob: Blob, filename: string) => {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
};

const cleanFilename = (name: string) => name.replace(/[\\/:*?"<>|]/g, '_');

const formatCellValue = (value: any) => {
  if (value == null) return '';
  if (typeof value === 'object') {
    try {
      return JSON.stringify(value);
    } catch {
      return String(value);
    }
  }
  return String(value);
};

const estimateColumnWidth = (column: DataQueryColumn) => {
  const labelWidth = Math.max(column.columnLabel.length * 16 + 36, 100);
  const type = (column.dataType || '').toLowerCase();
  if (type.includes('json') || type.includes('text')) return Math.max(labelWidth, 260);
  if (type.includes('datetime') || type.includes('timestamp')) return Math.max(labelWidth, 170);
  if (type.includes('date') || type.includes('time')) return Math.max(labelWidth, 130);
  if (column.columnName.includes('name')) return Math.max(labelWidth, 160);
  if (column.columnName.includes('remark') || column.columnName.includes('reason') || column.columnName.includes('progress')) {
    return Math.max(labelWidth, 220);
  }
  return Math.min(Math.max(labelWidth, 120), 220);
};

export default function DataQuery() {
  const { message } = App.useApp();
  const [tables, setTables] = useState<DataQueryTable[]>([]);
  const [selectedTableKey, setSelectedTableKey] = useState<string>();
  const [filters, setFilters] = useState<FilterState>(initialFilters);
  const [searchParams, setSearchParams] = useState<DataQueryParams>({});
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const [rows, setRows] = useState<DataRow[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [loading, setLoading] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [metaLoading, setMetaLoading] = useState(true);
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(120);
  // 列显隐 / 冻结列控件挂载到查询按钮所在工具栏行（控件状态仍由 DataQueryTablePanel 按表持有）
  const [controlsSlot, setControlsSlot] = useState<HTMLDivElement | null>(null);

  const selectedTable = useMemo(
    () => tables.find((table) => table.tableKey === selectedTableKey),
    [tables, selectedTableKey]
  );

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  useEffect(() => {
    setMetaLoading(true);
    Promise.all([getDataQueryTables(), getVisibleManagers()])
      .then(([tableRes, managerRes]) => {
        const tableList = tableRes.data || [];
        setTables(tableList);
        const first = tableList[0];
        if (first) {
          setSelectedTableKey(first.tableKey);
          setFilters((prev) => ({ ...prev, timeColumn: first.defaultTimeColumn }));
          setSearchParams({ tableKey: first.tableKey, timeColumn: first.defaultTimeColumn });
        }
        const managerList = (managerRes as any)?.data || managerRes || [];
        setManagers(Array.isArray(managerList) ? managerList : []);
      })
      .catch(() => {
        message.error('数据查询元数据加载失败');
      })
      .finally(() => setMetaLoading(false));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const buildQueryParams = useCallback((table: DataQueryTable, nextFilters: FilterState): DataQueryParams => {
    const params: DataQueryParams = {
      tableKey: table.tableKey,
      timeColumn: nextFilters.timeColumn || table.defaultTimeColumn,
    };
    const customerName = nextFilters.customerName.trim();
    if (table.supportsCustomerFilter && customerName) {
      params.customerName = customerName;
    }
    if (table.supportsManagerFilter && nextFilters.managerUserId) {
      const managerUserId = Number(nextFilters.managerUserId);
      if (!Number.isNaN(managerUserId)) {
        params.managerUserId = managerUserId;
      }
      if (nextFilters.managerName) {
        params.managerName = nextFilters.managerName;
      }
    }
    if (nextFilters.timeRange?.[0] && nextFilters.timeRange?.[1] && params.timeColumn) {
      params.beginTime = dayjs(nextFilters.timeRange[0]).format('YYYY-MM-DD');
      params.endTime = dayjs(nextFilters.timeRange[1]).format('YYYY-MM-DD');
    }
    if (nextFilters.dataScope) {
      params.dataScope = nextFilters.dataScope;
    }
    return params;
  }, []);

  const fetchData = useCallback(() => {
    if (!selectedTableKey) return;
    setLoading(true);
    queryData({ tableKey: selectedTableKey, ...searchParams, pageNum, pageSize })
      .then((res) => {
        const data = res.data;
        setRows(data?.rows || []);
        setTotal(data?.total || 0);
      })
      .finally(() => setLoading(false));
  }, [pageNum, pageSize, searchParams, selectedTableKey]);

  useEffect(() => {
    fetchData();
  }, [fetchData]);

  const handleTableChange = (value: unknown) => {
    const tableKey = normalizeSemiValue(value);
    const table = tables.find((item) => item.tableKey === tableKey);
    if (!table) return;
    setSelectedTableKey(table.tableKey);
    setPageNum(1);
    setRows([]);
    setTotal(0);
    setFilters((prev) => ({ ...prev, timeColumn: table.defaultTimeColumn, timeRange: undefined }));
    setSearchParams({ tableKey: table.tableKey, timeColumn: table.defaultTimeColumn });
  };

  const handleManagerChange = (value: unknown) => {
    const managerUserId = normalizeSemiValue(value);
    const manager = managers.find((item) => String(item.userId) === managerUserId);
    setFilters((prev) => ({
      ...prev,
      managerUserId,
      managerName: manager?.nickName,
    }));
  };

  const handleSearch = () => {
    if (!selectedTable) return;
    setPageNum(1);
    setSearchParams(buildQueryParams(selectedTable, filters));
  };

  const handleReset = () => {
    if (!selectedTable) return;
    const nextFilters = {
      ...initialFilters,
      timeColumn: selectedTable.defaultTimeColumn,
    };
    setFilters(nextFilters);
    setPageNum(1);
    setSearchParams({ tableKey: selectedTable.tableKey, timeColumn: selectedTable.defaultTimeColumn });
  };

  const handleExport = async () => {
    if (!selectedTable) return;
    setExporting(true);
    try {
      const blob = await exportDataQuery(buildQueryParams(selectedTable, filters));
      triggerDownload(blob as Blob, `${cleanFilename(`数据查询_${selectedTable.tableLabel}`)}.xlsx`);
      message.success('导出已开始');
    } finally {
      setExporting(false);
    }
  };

  return (
    <SemiDataPage>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="数据表">
            <SemiSelect
              placeholder="请选择数据表"
              filter
              value={selectedTableKey}
              onChange={handleTableChange}
              optionList={tables.map((table) => ({ label: table.tableLabel, value: table.tableKey }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户">
            <SemiInput
              placeholder={selectedTable?.supportsCustomerFilter ? '请输入客户名称' : '该表无客户字段'}
              showClear
              disabled={!selectedTable?.supportsCustomerFilter}
              value={filters.customerName}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <SemiSelect
              placeholder={selectedTable?.supportsManagerFilter ? '全部' : '该表无客户经理字段'}
              showClear
              filter
              disabled={!selectedTable?.supportsManagerFilter}
              value={filters.managerUserId}
              onChange={handleManagerChange}
              optionList={managers.map((manager) => ({ value: String(manager.userId), label: manager.nickName }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="时间字段">
            <SemiSelect
              placeholder={selectedTable?.timeColumns?.length ? '选择时间字段' : '该表无时间字段'}
              showClear
              filter
              disabled={!selectedTable?.timeColumns?.length}
              value={filters.timeColumn}
              onChange={(value) => setFilters((prev) => ({ ...prev, timeColumn: normalizeSemiValue(value) }))}
              optionList={(selectedTable?.timeColumns || []).map((column) => ({
                value: column.columnName,
                label: column.columnLabel,
              }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="时间范围">
            <SemiDatePicker
              type="dateRange"
              value={filters.timeRange}
              disabled={!selectedTable?.timeColumns?.length}
              onChange={(value) => setFilters((prev) => ({ ...prev, timeRange: Array.isArray(value) ? value : undefined }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="数据范围">
            <DataScopeSelect
              variant="semi"
              value={filters.dataScope}
              onChange={(value) => setFilters((prev) => ({ ...prev, dataScope: normalizeSemiValue(value) }))}
              style={{ width: '100%' }}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch} disabled={!selectedTable}>查询</SemiButton>
              <SemiButton theme="light" type="secondary" icon={<IconExport />} onClick={handleExport} loading={exporting} disabled={!selectedTable}>导出</SemiButton>
              <SemiButton theme="light" type="tertiary" icon={<IconRefresh />} onClick={handleReset} disabled={!selectedTable}>重置</SemiButton>
              {selectedTable && (
                <Tag color="blue" style={{ marginLeft: 4 }}>
                  {selectedTable.columns.length} 个字段
                </Tag>
              )}
            </>
          }
          freeze={<div ref={setControlsSlot} style={{ display: 'contents' }} />}
        />
      </SemiStickyFilter>

      <Spin spinning={metaLoading}>
        {selectedTable ? (
          <DataQueryTablePanel
            key={selectedTable.tableKey}
            table={selectedTable}
            rows={rows}
            total={total}
            pageNum={pageNum}
            pageSize={pageSize}
            loading={loading}
            topOffset={searchBarH}
            controlsSlot={controlsSlot}
            onPageChange={(page, size) => {
              setPageNum(page);
              setPageSize(size);
            }}
          />
        ) : (
          <SemiTableCard>
            <Empty description="暂无可查询的 CRM 数据表" />
          </SemiTableCard>
        )}
      </Spin>
    </SemiDataPage>
  );
}

function DataQueryTablePanel({
  table,
  rows,
  total,
  pageNum,
  pageSize,
  loading,
  topOffset,
  controlsSlot,
  onPageChange,
}: {
  table: DataQueryTable;
  rows: DataRow[];
  total: number;
  pageNum: number;
  pageSize: number;
  loading: boolean;
  topOffset: number;
  controlsSlot: HTMLDivElement | null;
  onPageChange: (page: number, pageSize: number) => void;
}) {
  const columns = useMemo<ColumnsType<DataRow>>(
    () => table.columns.map((column) => ({
      title: column.columnLabel,
      dataIndex: column.columnName,
      key: column.columnName,
      width: estimateColumnWidth(column),
      ellipsis: true,
      render: (value: any) => formatCellValue(value),
    })),
    [table.columns]
  );

  const hiddenStorageKey = `crm_data_query_${table.tableKey}_hidden_columns`;
  const freezeStorageKey = `crm_data_query_${table.tableKey}_freeze_columns`;
  const { visibilityOptions, hiddenColumnKeys, setHiddenColumnKeys } = useHiddenColumns(hiddenStorageKey, columns);
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze(freezeStorageKey, columns);

  const hiddenSet = useMemo(() => new Set(hiddenColumnKeys), [hiddenColumnKeys]);
  const visibleColumns = useMemo(
    () => columns.filter((column) => !hiddenSet.has(getColumnKey(column))),
    [columns, hiddenSet]
  );
  const visibleKeys = useMemo(() => new Set(visibleColumns.map((column) => getColumnKey(column))), [visibleColumns]);
  const appliedFrozenKeys = useMemo(
    () => frozenColumnKeys.filter((key) => visibleKeys.has(key)),
    [frozenColumnKeys, visibleKeys]
  );
  const visibleFreezeOptions = useMemo(
    () => freezeOptions.filter((option) => visibleKeys.has(option.value)),
    [freezeOptions, visibleKeys]
  );
  const tableRows = useMemo(
    () => rows.map((row, index) => ({ ...row, __rowKey: row.id ?? `${pageNum}-${index}` })),
    [pageNum, rows]
  );
  const scrollX = useMemo(
    () => Math.max(visibleColumns.reduce((sum, column: any) => sum + (Number(column.width) || 120), 0), 900),
    [visibleColumns]
  );

  return (
    <SemiTableCard>
      {controlsSlot &&
        createPortal(
          <>
            <ColumnVisibilityControl
              options={visibilityOptions}
              value={hiddenColumnKeys}
              onChange={setHiddenColumnKeys}
            />
            <ColumnFreezeControl
              options={visibleFreezeOptions}
              value={draftFrozenColumnKeys}
              appliedCount={appliedFrozenKeys.length}
              onChange={setDraftFrozenColumnKeys}
              onConfirm={confirmFrozenColumns}
            />
          </>,
          controlsSlot
        )}
      <FreezableTable
        columns={visibleColumns}
        dataSource={tableRows}
        rowKey="__rowKey"
        loading={loading}
        size="small"
        sticky={{ offsetHeader: topOffset + 6 }}
        freezeOptions={visibleFreezeOptions}
        frozenColumnKeys={appliedFrozenKeys}
        scrollX={scrollX}
        topOffset={topOffset}
        compactBottomArea
        pagination={{
          current: pageNum,
          pageSize,
          total,
          showSizeChanger: true,
          pageSizeOptions,
          showTotal: (count) => `共 ${count} 条`,
          onChange: onPageChange,
        }}
      />
    </SemiTableCard>
  );
}
