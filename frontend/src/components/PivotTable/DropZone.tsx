import { useState } from 'react';
import { Tag, Select } from 'antd';
import { CloseOutlined } from '@ant-design/icons';
import type { FieldDef, DropZoneType, ValueField, AggType, AGG_LABELS as AggLabelsType } from './types';
import { AGG_LABELS } from './types';

interface DropZoneProps {
  title: string;
  zone: DropZoneType;
  items: (FieldDef | ValueField)[];
  onDrop: (field: FieldDef, from: DropZoneType) => void;
  onRemove: (field: string) => void;
  onAggChange?: (field: string, agg: AggType) => void;
  showAgg?: boolean;
}

export default function DropZone({ title, zone, items, onDrop, onRemove, onAggChange, showAgg }: DropZoneProps) {
  const [dragOver, setDragOver] = useState(false);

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
        minHeight: 48,
        padding: '6px 8px',
        border: `1px dashed ${dragOver ? '#1890ff' : '#d9d9d9'}`,
        borderRadius: 4,
        background: dragOver ? '#e6f7ff' : '#fafafa',
        transition: 'all 0.2s',
      }}
    >
      <div style={{ fontSize: 11, color: '#8c8c8c', marginBottom: 4, fontWeight: 500 }}>{title}</div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4 }}>
        {items.map(item => (
          <Tag
            key={item.field}
            draggable
            onDragStart={e => handleItemDragStart(e, item)}
            style={{ cursor: 'grab', userSelect: 'none', margin: 0, display: 'inline-flex', alignItems: 'center', gap: 4 }}
            color="processing"
          >
            {item.title}
            {showAgg && 'agg' in item && (
              <Select
                size="small"
                value={(item as ValueField).agg}
                onChange={v => onAggChange?.(item.field, v)}
                onClick={e => e.stopPropagation()}
                style={{ width: 60, marginLeft: 2 }}
                options={Object.entries(AGG_LABELS).map(([k, v]) => ({ label: v, value: k }))}
                variant="borderless"
              />
            )}
            <CloseOutlined
              style={{ fontSize: 10, cursor: 'pointer' }}
              onClick={e => { e.stopPropagation(); onRemove(item.field); }}
            />
          </Tag>
        ))}
        {items.length === 0 && (
          <span style={{ color: '#bfbfbf', fontSize: 11 }}>拖拽字段到此处</span>
        )}
      </div>
    </div>
  );
}
