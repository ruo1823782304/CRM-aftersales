import { useEffect, useRef, useState } from 'react';
import { Button, Spin } from '@douyinfe/semi-ui';
import PivotTable from '../../../components/PivotTable';
import { EMPTY_CONFIG, normalizeConfig, type FieldDef, type PivotConfig } from '../../../components/PivotTable/types';
import { researchPivotConfig, researchPivotData, saveResearchPivotConfig } from '../../../api/marketResearch';
import { useDashboardQuery } from './DashboardQuery';

export default function MarketResearchPivot({ taskId, period, generatedAt }: { taskId: number; period: string; generatedAt?: string }) {
  const { filters, ready } = useDashboardQuery();
  const [dataset, setDataset] = useState<{ data: Record<string, unknown>[]; fields: FieldDef[] } | null>(null);
  const [config, setConfig] = useState<PivotConfig | null>(null);
  const [loading, setLoading] = useState(true);
  const [saveFailed, setSaveFailed] = useState(false);
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  const pending = useRef(false);
  const queued = useRef<string | null>(null);
  const active = useRef(true);
  useEffect(() => { active.current = true; return () => { active.current = false; }; }, []);

  useEffect(() => {
    if (config !== null) return;
    let current = true;
    researchPivotConfig(taskId).then(response => {
      const next = normalizeConfig(response.data.configJson ? JSON.parse(response.data.configJson) : EMPTY_CONFIG);
      if (current) setConfig(next);
    }).catch(() => { if (current) setFailed(true); });
    return () => { current = false; };
  }, [taskId, retry, config]);

  useEffect(() => {
    if (!ready) return;
    let current = true;
    setLoading(true);
    researchPivotData(taskId, { ...filters, period }).then(response => {
      if (current) setDataset(response.data);
    }).catch(() => { if (current) { setDataset(null); setFailed(true); } })
      .finally(() => { if (current) setLoading(false); });
    return () => { current = false; };
  }, [taskId, period, filters, ready, generatedAt, retry]);

  const save = async () => {
    if (pending.current || queued.current === null) return;
    pending.current = true;
    if (active.current) setSaveFailed(false);
    try {
      while (queued.current !== null) {
        const snapshot = queued.current;
        queued.current = null;
        try { await saveResearchPivotConfig(taskId, snapshot); }
        catch {
          queued.current ??= snapshot;
          if (active.current) setSaveFailed(true);
          break;
        }
      }
    }
    finally { pending.current = false; }
  };
  const changeConfig = (next: PivotConfig) => {
    setConfig(next);
    queued.current = JSON.stringify(next);
    void save();
  };

  if (failed) return <div role="alert">透视数据或配置读取失败。<Button onClick={() => { setFailed(false); setRetry(value => value + 1); }}>重试</Button></div>;
  if (!config || loading || !ready || !dataset) return <Spin tip="正在读取任务透视表" />;
  return <>
    {saveFailed && <p role="alert">配置保存失败，当前选择已保留。<Button onClick={save}>重试</Button></p>}
    <PivotTable data={dataset.data} fields={dataset.fields} initialConfig={config} onConfigChange={changeConfig} />
  </>;
}
