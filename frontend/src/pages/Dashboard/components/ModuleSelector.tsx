import React from 'react';

const MODULES = [
  { key: 'contract', label: '新签' },
  { key: 'invoice', label: '开票' },
  { key: 'payment', label: '回款' },
  { key: 'issue', label: '售后问题' },
  { key: 'patch', label: '补丁推送' },
  { key: 'service', label: '客户服务' },
] as const;

export type ModuleKey = typeof MODULES[number]['key'];

interface ModuleSelectorProps {
  value: ModuleKey;
  onChange: (key: ModuleKey) => void;
}

const ModuleSelector: React.FC<ModuleSelectorProps> = ({ value, onChange }) => {
  return (
    <div className="module-selector">
      {MODULES.map((m) => (
        <button
          key={m.key}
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
