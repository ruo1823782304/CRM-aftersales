import useRecordSort from '../../hooks/useRecordSort';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import dayjs from 'dayjs';
import {
  Button as SemiButton,
  DatePicker as SemiDatePicker,
  Input as SemiInput,
} from '@douyinfe/semi-ui';
import { IconRefresh, IconSearch } from '@douyinfe/semi-icons';
import type { ColumnsType } from '../../components/SemiAntCompat';
import FreezableTable from '../../components/FreezableTable';
import {
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';
import { listOperationLogs, type OperationLogItem, type OperationLogQuery } from '../../api/operationLog';

type FilterState = {
  user: string;
  content: string;
  timeRange?: any[];
};

const initialFilters: FilterState = {
  user: '',
  content: '',
  timeRange: undefined,
};

const pageSizeOptions = ['20', '50', '100'];

const columns: ColumnsType<any> = [
  { title: '用户', dataIndex: 'user', key: 'user', width: 180, ellipsis: true },
  { title: '操作时间', dataIndex: 'operTime', key: 'operTime', width: 200 },
  { title: '操作内容', dataIndex: 'operationContent', key: 'operationContent', width: 720, ellipsis: true },
];

const SCROLL_X = columns.reduce((sum, column: any) => sum + (Number(column.width) || 120), 0);

export default function OperationLog() {
  const [filters, setFilters] = useState<FilterState>(initialFilters);
  const [searchParams, setSearchParams] = useState<OperationLogQuery>({});
  const [dataSource, setDataSource] = useState<OperationLogItem[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(96);

  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  const buildQuery = useCallback((next: FilterState): OperationLogQuery => {
    const params: OperationLogQuery = {
      user: next.user.trim() || undefined,
      content: next.content.trim() || undefined,
    };
    if (next.timeRange?.[0] && next.timeRange?.[1]) {
      params.beginTime = dayjs(next.timeRange[0]).format('YYYY-MM-DD HH:mm:ss');
      params.endTime = dayjs(next.timeRange[1]).format('YYYY-MM-DD HH:mm:ss');
    }
    return params;
  }, []);

  const fetchData = useCallback(() => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    listOperationLogs({ ...sorting.query, ...searchParams, pageNum, pageSize })
      .then((res) => { if (!isCurrent()) return;
        setDataSource(res.rows || []);
        setTotal(res.total || 0);
      })
      .catch(() => {})
      .finally(() => { if (isCurrent()) setLoading(false); });
  }, [sorting.query, sorting.beginRequest, pageNum, pageSize, searchParams]);

  useEffect(() => {
    fetchData();
  }, [fetchData]);

  const handleSearch = () => {
    setPageNum(1);
    setSearchParams(buildQuery(filters));
  };

  const handleReset = () => { sorting.reset();
    setFilters(initialFilters);
    setPageNum(1);
    setSearchParams({});
  };

  const tableRows = useMemo(
    () => dataSource.map((row, index) => ({ ...row, __rowKey: row.operId ?? `${pageNum}-${index}` })),
    [dataSource, pageNum]
  );

  return (
    <SemiDataPage>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="用户" name="user">
            <SemiInput
              placeholder="请输入用户"
              showClear
              value={filters.user}
              onChange={(value) => setFilters((prev) => ({ ...prev, user: value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="操作时间">
            <SemiDatePicker
              type="dateTimeRange"
              value={filters.timeRange}
              onChange={(value) => setFilters((prev) => ({ ...prev, timeRange: Array.isArray(value) ? value : undefined }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="操作内容" name="operationContent">
            <SemiInput
              placeholder="请输入操作内容"
              showClear
              value={filters.content}
              onChange={(value) => setFilters((prev) => ({ ...prev, content: value }))}
            />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="light" type="tertiary" icon={<IconRefresh />} onClick={handleReset}>重置</SemiButton>
            </>
          }
        />
      </SemiStickyFilter>

      <SemiTableCard>
        <FreezableTable<any> recordSort={sorting}
          columns={columns}
          dataSource={tableRows}
          rowKey="__rowKey"
          loading={loading}
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          freezeOptions={[]}
          frozenColumnKeys={[]}
          scrollX={SCROLL_X}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum,
            pageSize,
            total,
            showSizeChanger: true,
            pageSizeOptions,
            showTotal: (t) => `共 ${t} 条`,
            onChange: (page, size) => {
              setPageNum(page);
              setPageSize(size);
            },
          }}
        />
      </SemiTableCard>
    </SemiDataPage>
  );
}
