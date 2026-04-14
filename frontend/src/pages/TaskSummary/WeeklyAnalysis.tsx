import { useState, useEffect, useCallback } from 'react';
import { Card, Collapse, Row, Col, Spin, Empty } from 'antd';
import {
  LineChart, Line, BarChart, Bar, XAxis, YAxis, CartesianGrid,
  Tooltip, Legend, ResponsiveContainer,
} from 'recharts';
import PivotTable from '../../components/PivotTable';
import type { FieldDef, PivotConfig } from '../../components/PivotTable/types';
import { EMPTY_CONFIG } from '../../components/PivotTable/types';
import {
  getPivotData, getPivotFields, getPivotConfig, savePivotConfig,
} from '../../api/weeklyAnalysis';
import { getTrend } from '../../api/weeklyReport';

const MODULES = [
  { key: 'contract', label: '合同新签' },
  { key: 'invoice', label: '开票管理' },
  { key: 'payment', label: '回款管理' },
  { key: 'issue', label: '售后问题' },
  { key: 'patch', label: '补丁推送' },
  { key: 'customer_service', label: '客户关怀' },
];

const COLORS = ['#1890FF', '#52C41A', '#FAAD14', '#FF4D4F', '#722ED1', '#13C2C2'];

interface ModuleState {
  data: Record<string, any>[];
  fields: FieldDef[];
  config: PivotConfig;
  loading: boolean;
  loaded: boolean;
}

export default function WeeklyAnalysis() {
  const [moduleStates, setModuleStates] = useState<Record<string, ModuleState>>(() => {
    const init: Record<string, ModuleState> = {};
    MODULES.forEach(m => {
      init[m.key] = { data: [], fields: [], config: EMPTY_CONFIG, loading: false, loaded: false };
    });
    return init;
  });
  const [trendData, setTrendData] = useState<any[]>([]);
  const [trendLoading, setTrendLoading] = useState(false);

  useEffect(() => {
    setTrendLoading(true);
    getTrend(12).then(res => setTrendData(res.data || [])).finally(() => setTrendLoading(false));
  }, []);

  const loadModule = useCallback(async (moduleKey: string) => {
    const state = moduleStates[moduleKey];
    if (state?.loaded) return;

    setModuleStates(prev => ({
      ...prev,
      [moduleKey]: { ...prev[moduleKey], loading: true },
    }));

    try {
      const [dataRes, fieldsRes, configRes] = await Promise.all([
        getPivotData(moduleKey),
        getPivotFields(moduleKey),
        getPivotConfig(moduleKey).catch(() => ({ data: null })),
      ]);

      let config = EMPTY_CONFIG;
      if (configRes.data?.configJson) {
        try {
          config = JSON.parse(configRes.data.configJson);
        } catch {}
      }

      setModuleStates(prev => ({
        ...prev,
        [moduleKey]: {
          data: dataRes.data || [],
          fields: (fieldsRes.data || []).map((f: any) => ({
            field: f.field,
            title: f.title,
            type: f.type || 'string',
          })),
          config,
          loading: false,
          loaded: true,
        },
      }));
    } catch {
      setModuleStates(prev => ({
        ...prev,
        [moduleKey]: { ...prev[moduleKey], loading: false },
      }));
    }
  }, [moduleStates]);

  const handleConfigChange = useCallback((moduleKey: string, config: PivotConfig) => {
    setModuleStates(prev => ({
      ...prev,
      [moduleKey]: { ...prev[moduleKey], config },
    }));
    savePivotConfig(moduleKey, JSON.stringify(config)).catch(() => {});
  }, []);

  const handleCollapseChange = (keys: string | string[]) => {
    const activeKeys = Array.isArray(keys) ? keys : [keys];
    activeKeys.forEach(key => loadModule(key));
  };

  // 将趋势数据转换为图表格式
  const totalTrendChart = trendData.map((item: any) => {
    const row: any = { weekKey: item.weekKey };
    MODULES.forEach(m => {
      row[m.label] = item[m.key + '_total'] ?? 0;
    });
    return row;
  });

  const incrementTrendChart = trendData.map((item: any) => {
    const row: any = { weekKey: item.weekKey };
    MODULES.forEach(m => {
      row[m.label + '-新增'] = item[m.key + '_new'] ?? 0;
      row[m.label + '-变更'] = item[m.key + '_changed'] ?? 0;
    });
    return row;
  });

  return (
    <div>
      <h3 style={{ marginBottom: 16 }}>周报分析</h3>

      <Collapse
        accordion={false}
        onChange={handleCollapseChange}
        items={MODULES.map(m => ({
          key: m.key,
          label: <span style={{ fontWeight: 500 }}>{m.label} - 数据透视分析</span>,
          children: (
            <Spin spinning={moduleStates[m.key]?.loading || false}>
              {moduleStates[m.key]?.loaded ? (
                moduleStates[m.key].data.length > 0 ? (
                  <PivotTable
                    data={moduleStates[m.key].data}
                    fields={moduleStates[m.key].fields}
                    initialConfig={moduleStates[m.key].config}
                    onConfigChange={(cfg) => handleConfigChange(m.key, cfg)}
                  />
                ) : (
                  <Empty description="暂无数据" />
                )
              ) : (
                <Empty description="展开以加载数据" />
              )}
            </Spin>
          ),
        }))}
      />

      {trendData.length > 0 && (
        <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
          <Col span={24}>
            <Card title="历史数据总量趋势" styles={{ body: { padding: '12px 16px' } }}>
              <Spin spinning={trendLoading}>
                <ResponsiveContainer width="100%" height={320}>
                  <LineChart data={totalTrendChart}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                    <XAxis dataKey="weekKey" fontSize={12} />
                    <YAxis fontSize={12} />
                    <Tooltip />
                    <Legend />
                    {MODULES.map((m, i) => (
                      <Line
                        key={m.label}
                        type="monotone"
                        dataKey={m.label}
                        stroke={COLORS[i]}
                        strokeWidth={2}
                        dot={{ r: 3 }}
                      />
                    ))}
                  </LineChart>
                </ResponsiveContainer>
              </Spin>
            </Card>
          </Col>
          <Col span={24}>
            <Card title="每周新增/变更数量" styles={{ body: { padding: '12px 16px' } }}>
              <Spin spinning={trendLoading}>
                <ResponsiveContainer width="100%" height={320}>
                  <BarChart data={incrementTrendChart}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                    <XAxis dataKey="weekKey" fontSize={12} />
                    <YAxis fontSize={12} />
                    <Tooltip />
                    <Legend />
                    {MODULES.map((m, i) => (
                      <Bar key={m.label + '-新增'} dataKey={m.label + '-新增'} fill={COLORS[i]} opacity={0.8} />
                    ))}
                  </BarChart>
                </ResponsiveContainer>
              </Spin>
            </Card>
          </Col>
        </Row>
      )}
    </div>
  );
}
