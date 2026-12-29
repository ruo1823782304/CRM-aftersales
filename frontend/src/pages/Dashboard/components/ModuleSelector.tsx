import React, { useLayoutEffect, useRef, useState } from 'react';

const MODULES = [
  { key: 'contract', label: '新签' },
  { key: 'invoice', label: '开票' },
  { key: 'payment', label: '回款' },
  { key: 'issue', label: '售后问题' },
  { key: 'patch', label: '补丁推送' },
  { key: 'service', label: '客户关怀' },
  { key: 'handover', label: '结项转售后' },
  { key: 'mojiadi', label: '摸家底' },
  { key: 'businessLead', label: '线索跟进' },
  { key: 'bidInfo', label: '中标信息' },
  { key: 'businessPromotion', label: '制度升级' },
  { key: 'marketPromotion', label: '市场调研推广' },
] as const;

export type ModuleKey = typeof MODULES[number]['key'];

interface ModuleSelectorProps {
  value: ModuleKey;
  onChange: (key: ModuleKey) => void;
}

const ModuleSelector: React.FC<ModuleSelectorProps> = ({ value, onChange }) => {
  const containerRef = useRef<HTMLDivElement>(null);
  const [indicator, setIndicator] = useState<{ left: number; width: number; height: number } | null>(null);

  useLayoutEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    const measure = () => {
      const active = container.querySelector<HTMLButtonElement>('.module-btn.active');
      if (!active) return;
      const next = { left: active.offsetLeft, width: active.offsetWidth, height: active.offsetHeight };
      setIndicator(current => current?.left === next.left && current.width === next.width && current.height === next.height ? current : next);
      if (next.left < container.scrollLeft) container.scrollLeft = Math.max(0, next.left - 3);
      else if (next.left + next.width > container.scrollLeft + container.clientWidth)
        container.scrollLeft = next.left + next.width - container.clientWidth + 3;
    };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(container);
    container.querySelectorAll('.module-btn').forEach(button => observer.observe(button));
    return () => observer.disconnect();
  }, [value]);

  return (
    <div ref={containerRef} className="module-selector" role="group" aria-label="看板业务模块" data-indicator-ready={Boolean(indicator)}>
      {indicator && <span className="module-selector-indicator" aria-hidden="true"
        style={{ width: indicator.width, height: indicator.height, transform: `translateX(${indicator.left}px)` }} />}
      {MODULES.map((m) => (
        <button
          key={m.key}
          type="button"
          aria-pressed={value === m.key}
          className={`module-btn${value === m.key ? ' active' : ''}`}
          onClick={() => onChange(m.key)}
        >
          {m.label}
        </button>
      ))}
    </div>
  );
};

export default ModuleSelector;
export { MODULES };
