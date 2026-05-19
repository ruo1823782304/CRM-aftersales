import React, { useEffect, useMemo, useState } from 'react';
import { Empty, Select, Table } from 'antd';
import { getVisibleManagers, type ManagerOption } from '../../../api/scope';

type AnomalyDetailSectionProps = {
  details: any[];
  columns: any[];
  scroll?: Record<string, any>;
};

const ALL_PLACEHOLDER = '\u5168\u90e8';
const DETAIL_TITLE = '\u5f02\u5e38\u660e\u7ec6';
const EMPTY_TEXT = '\u6682\u65e0\u6570\u636e';

const normalizeManagerName = (value: unknown) => {
  if (value == null) return '';
  return String(value).trim();
};

const buildManagerOptions = (managers: ManagerOption[], details: any[]) => {
  const optionMap = new Map<string, { label: string; value: string }>();

  managers.forEach((manager) => {
    const name = normalizeManagerName(manager?.nickName);
    if (name) {
      optionMap.set(name, { label: name, value: name });
    }
  });

  details.forEach((detail) => {
    const name = normalizeManagerName(detail?.responsible);
    if (name && !optionMap.has(name)) {
      optionMap.set(name, { label: name, value: name });
    }
  });

  return Array.from(optionMap.values()).sort((a, b) => a.label.localeCompare(b.label, 'zh-CN'));
};

const AnomalyDetailSection: React.FC<AnomalyDetailSectionProps> = ({ details, columns, scroll }) => {
  const [selectedManagers, setSelectedManagers] = useState<string[]>([]);
  const [managers, setManagers] = useState<ManagerOption[]>([]);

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

  const managerOptions = useMemo(
    () => buildManagerOptions(managers, details),
    [details, managers],
  );

  const filteredDetails = useMemo(() => {
    if (!selectedManagers.length) return details;
    const managerSet = new Set(selectedManagers.map((item) => normalizeManagerName(item)));
    return details.filter((detail) => managerSet.has(normalizeManagerName(detail?.responsible)));
  }, [details, selectedManagers]);

  return (
    <div className="chart-container" style={{ marginBottom: 16 }}>
      <div className="chart-title-row">
        <div className="chart-title" style={{ marginBottom: 0 }}>{DETAIL_TITLE}</div>
        <Select
          mode="multiple"
          allowClear
          showSearch
          maxTagCount="responsive"
          value={selectedManagers}
          placeholder={ALL_PLACEHOLDER}
          options={managerOptions}
          optionFilterProp="label"
          className="dashboard-manager-filter"
          onChange={(value) => setSelectedManagers(Array.isArray(value) ? value.map(String) : [])}
          filterOption={(input, option) =>
            String(option?.label || '').toLowerCase().includes(input.trim().toLowerCase())
          }
        />
      </div>

      {filteredDetails.length > 0 ? (
        <Table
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
