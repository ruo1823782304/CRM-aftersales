import Table from './DashboardTable';
import React, { useEffect, useMemo, useState } from 'react';
import { Empty } from 'antd';
import { getVisibleManagers, type ManagerOption } from '../../../api/scope';
import ManagerFilter from '../../../components/ManagerFilter';
import { usePermission } from '../../../contexts/PermissionContext';
import { defaultManagerFilter } from '../../../utils/listFilters';

type AnomalyDetailSectionProps = {
  details: any[];
  columns: any[];
  scroll?: Record<string, any>;
};

const DETAIL_TITLE = '\u5f02\u5e38\u660e\u7ec6';
const EMPTY_TEXT = '\u6682\u65e0\u6570\u636e';

const normalizeManagerName = (value: unknown) => {
  if (value == null) return '';
  return String(value).trim();
};

const AnomalyDetailSection: React.FC<AnomalyDetailSectionProps> = ({ details, columns, scroll }) => {
  const [selectedManagers, setSelectedManagers] = useState<string>();
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const permission = usePermission();
  const manager = selectedManagers || defaultManagerFilter(permission);

  useEffect(() => {
    getVisibleManagers()
      .then((res: any) => {
        const list = res?.data || res || [];
        setManagers(Array.isArray(list) ? list : []);
      })
      .catch(() => {
        setManagers([]);
      });
  }, []);

  const filteredDetails = useMemo(() => {
    if (manager === 'all') return details;
    const ids = new Set(manager.split(','));
    const managerSet = new Set(managers.filter(item => ids.has(String(item.userId))).map(item => normalizeManagerName(item.nickName)));
    return details.filter((detail) => managerSet.has(normalizeManagerName(detail?.responsible)));
  }, [details, manager, managers]);

  return (
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <div className="chart-title-row">
        <div className="chart-title" style={{ marginBottom: 0 }}>{DETAIL_TITLE}</div>
        <div className="dashboard-manager-filter"><ManagerFilter value={selectedManagers} options={managers} onChange={setSelectedManagers} /></div>
      </div>

      {filteredDetails.length > 0 ? (
        <Table tableKey="anomaly/inline-detail"
          dataSource={filteredDetails.map((row: any, index: number) => ({ ...row, key: row?.id ?? index }))}
          columns={columns}
          pagination={{ pageSize: 5, showSizeChanger: false, size: 'small' }}
          size="small"
          className="anomaly-detail-table"
          scroll={scroll}
        />
      ) : (
        <Empty description={EMPTY_TEXT} />
      )}
    </div>
  );
};

export default AnomalyDetailSection;
