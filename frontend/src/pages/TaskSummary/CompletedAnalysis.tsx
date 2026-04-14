import { useState, useCallback } from 'react';
import { Collapse, Spin, Empty } from 'antd';
import PivotTable from '../../components/PivotTable';
import type { FieldDef, PivotConfig } from '../../components/PivotTable/types';
import { EMPTY_CONFIG } from '../../components/PivotTable/types';
import {
  getPivotData, getPivotFields, getPivotConfig, savePivotConfig,
} from '../../api/completedAnalysis';

const SHEETS = [
  { key: 'xinqian_standard', label: '新签-标准维护' },
  { key: 'xinqian_product', label: '新签制度包-产品维度' },
  { key: 'xinqian_work_order', label: '新签-工单' },
  { key: 'xinqian_commerce', label: '新签-商务' },
  { key: 'kaipiao', label: '开票' },
  { key: 'huikuan', label: '回款' },
];

interface SheetState {
  data: Record<string, any>[];
  fields: FieldDef[];
  config: PivotConfig;
  loading: boolean;
  loaded: boolean;
}

export default function CompletedAnalysis() {
  const [sheetStates, setSheetStates] = useState<Record<string, SheetState>>(() => {
    const init: Record<string, SheetState> = {};
    SHEETS.forEach(s => {
      init[s.key] = { data: [], fields: [], config: EMPTY_CONFIG, loading: false, loaded: false };
    });
    return init;
  });

  const loadSheet = useCallback(async (sheetKey: string) => {
    const state = sheetStates[sheetKey];
    if (state?.loaded) return;

    setSheetStates(prev => ({
      ...prev,
      [sheetKey]: { ...prev[sheetKey], loading: true },
    }));

    try {
      const [dataRes, fieldsRes, configRes] = await Promise.all([
        getPivotData(sheetKey),
        getPivotFields(sheetKey),
        getPivotConfig(sheetKey).catch(() => ({ data: null })),
      ]);

      let config = EMPTY_CONFIG;
      if (configRes.data?.configJson) {
        try {
          config = JSON.parse(configRes.data.configJson);
        } catch {}
      }

      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: {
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
      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: { ...prev[sheetKey], loading: false },
      }));
    }
  }, [sheetStates]);

  const handleConfigChange = useCallback((sheetKey: string, config: PivotConfig) => {
    setSheetStates(prev => ({
      ...prev,
      [sheetKey]: { ...prev[sheetKey], config },
    }));
    savePivotConfig(sheetKey, JSON.stringify(config)).catch(() => {});
  }, []);

  const handleCollapseChange = (keys: string | string[]) => {
    const activeKeys = Array.isArray(keys) ? keys : [keys];
    activeKeys.forEach(key => loadSheet(key));
  };

  return (
    <div>
      <h3 style={{ marginBottom: 16 }}>已完成分析</h3>

      <Collapse
        accordion={false}
        onChange={handleCollapseChange}
        items={SHEETS.map(s => ({
          key: s.key,
          label: <span style={{ fontWeight: 500 }}>{s.label} - 数据透视分析</span>,
          children: (
            <Spin spinning={sheetStates[s.key]?.loading || false}>
              {sheetStates[s.key]?.loaded ? (
                sheetStates[s.key].data.length > 0 ? (
                  <PivotTable
                    data={sheetStates[s.key].data}
                    fields={sheetStates[s.key].fields}
                    initialConfig={sheetStates[s.key].config}
                    onConfigChange={(cfg) => handleConfigChange(s.key, cfg)}
                  />
                ) : (
                  <Empty description="暂无数据，请先在「已完成汇总」中上传数据" />
                )
              ) : (
                <Empty description="展开以加载数据" />
              )}
            </Spin>
          ),
        }))}
      />
    </div>
  );
}
