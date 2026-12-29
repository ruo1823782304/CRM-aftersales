import { useState } from 'react';
import { Button, Select } from '@douyinfe/semi-ui';
import { IconClose, IconSetting } from '@douyinfe/semi-icons';
import type { FieldDef, DropZoneType, ValueField, AggType } from './types';
import { AGG_LABELS } from './types';
import ValueFieldSettingModal from './ValueFieldSettingModal';

interface DropZoneProps {
  title: string;
  zone: DropZoneType;
  items: (FieldDef | ValueField)[];
  onDrop: (field: FieldDef, from: DropZoneType) => void;
  onRemove: (field: string) => void;
  onAggChange?: (field: string, agg: AggType) => void;
  showAgg?: boolean;
  onValueSettingChange?: (updated: ValueField) => void;
}

export default function DropZone({
  title, zone, items, onDrop, onRemove, onAggChange, showAgg, onValueSettingChange,
}: DropZoneProps) {
  const [dragOver, setDragOver] = useState(false);
  const [editingField, setEditingField] = useState<ValueField | null>(null);

  const handleDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    e.dataTransfer.dropEffect = 'move';
    setDragOver(true);
  };
  const handleDragLeave = () => setDragOver(false);
  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    setDragOver(false);
    try {
      const data = JSON.parse(e.dataTransfer.getData('application/json'));
      const from = data.from as DropZoneType;
      onDrop({ field: data.field, title: data.title, type: data.type }, from);
    } catch {}
  };

  const handleItemDragStart = (e: React.DragEvent, item: FieldDef | ValueField) => {
    e.dataTransfer.setData('application/json', JSON.stringify({ ...item, from: zone }));
    e.dataTransfer.effectAllowed = 'move';
  };

  return (
    <div
      className={`pivot-drop-zone${dragOver ? ' pivot-drop-active' : ''}`}
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
    >
      <div style={{ fontSize: 12, color: 'var(--semi-color-text-1)', marginBottom: 8, fontWeight: 600 }}>
        {title}
      </div>
      <div className="pivot-config-fields">
        {items.map(item => {
          const isValue = showAgg && 'agg' in item;
          const v = item as ValueField;
          return (
            <div
              key={item.field}
              draggable
              onDragStart={e => handleItemDragStart(e, item)}
              className={`pivot-config-field${isValue ? ' pivot-config-value' : ''}`}
            >
              <span className="pivot-field-name" title={(isValue && v.alias) || item.title}>{(isValue && v.alias) || item.title}</span>
              <div className="pivot-field-actions">
                {isValue && (
                  <Select
                    size="small"
                    value={v.agg}
                    onChange={val => onAggChange?.(item.field, val as AggType)}
                    className="pivot-agg-select"
                    aria-label={`${item.title}聚合方式`}
                    borderless
                    optionList={(Object.keys(AGG_LABELS) as AggType[]).map(k => ({
                      value: k,
                      label: AGG_LABELS[k],
                    }))}
                  />
                )}
                {isValue && onValueSettingChange && (
                  <Button theme="borderless" size="small" icon={<IconSetting />}
                    aria-label={`设置${item.title}`} title={`设置${item.title}`}
                    onClick={e => { e.stopPropagation(); setEditingField(v); }}
                  />
                )}
                <Button theme="borderless" size="small" icon={<IconClose />}
                  aria-label={`移除${item.title}`} title={`移除${item.title}`}
                  onClick={e => { e.stopPropagation(); onRemove(item.field); }}
                />
              </div>
            </div>
          );
        })}
        {items.length === 0 && (
          <span style={{ color: 'var(--semi-color-text-2)', fontSize: 12 }}>拖拽字段到此处</span>
        )}
      </div>

      {showAgg && onValueSettingChange && (
        <ValueFieldSettingModal
          visible={!!editingField}
          value={editingField}
          onOk={(updated) => {
            onValueSettingChange(updated);
            setEditingField(null);
          }}
          onCancel={() => setEditingField(null)}
        />
      )}
    </div>
  );
}
