import { useState } from 'react';
import { Tag, Select } from '@douyinfe/semi-ui';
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
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
      style={{
        flex: 1,
        minWidth: 140,
        minHeight: 52,
        padding: '6px 10px',
        border: `1px dashed ${dragOver ? 'var(--semi-color-primary)' : 'var(--semi-color-border)'}`,
        borderRadius: 4,
        background: dragOver ? 'var(--semi-color-primary-light-default)' : 'var(--semi-color-fill-0)',
        transition: 'all 0.2s',
      }}
    >
      <div style={{ fontSize: 11, color: 'var(--semi-color-text-2)', marginBottom: 6, fontWeight: 500 }}>
        {title}
      </div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
        {items.map(item => {
          const isValue = showAgg && 'agg' in item;
          const v = item as ValueField;
          return (
            <div
              key={item.field}
              draggable
              onDragStart={e => handleItemDragStart(e, item)}
              style={{ cursor: 'grab' }}
            >
              <Tag
                color="light-blue"
                size="large"
                style={{ userSelect: 'none', display: 'inline-flex', alignItems: 'center', gap: 4 }}
              >
                <span>{(isValue && v.alias) || item.title}</span>
                {isValue && (
                  <Select
                    size="small"
                    value={v.agg}
                    onChange={val => onAggChange?.(item.field, val as AggType)}
                    style={{ width: 68 }}
                    borderless
                    optionList={(Object.keys(AGG_LABELS) as AggType[]).map(k => ({
                      value: k,
                      label: AGG_LABELS[k],
                    }))}
                  />
                )}
                {isValue && onValueSettingChange && (
                  <IconSetting
                    style={{ cursor: 'pointer', fontSize: 12, color: 'var(--semi-color-text-2)' }}
                    onClick={e => { e.stopPropagation(); setEditingField(v); }}
                  />
                )}
                <IconClose
                  style={{ cursor: 'pointer', fontSize: 12, color: 'var(--semi-color-text-2)' }}
                  onClick={e => { e.stopPropagation(); onRemove(item.field); }}
                />
              </Tag>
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
