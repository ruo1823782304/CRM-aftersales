import { Tag } from '@douyinfe/semi-ui';
import type { FieldDef, DropZoneType } from './types';

interface FieldPanelProps {
  fields: FieldDef[];
  usedFields: Set<string>;
}

export default function FieldPanel({ fields, usedFields }: FieldPanelProps) {
  const available = fields.filter(f => !usedFields.has(f.field));

  const handleDragStart = (e: React.DragEvent, field: FieldDef) => {
    e.dataTransfer.setData('application/json', JSON.stringify({ ...field, from: 'available' as DropZoneType }));
    e.dataTransfer.effectAllowed = 'move';
  };

  const colorFor = (type: FieldDef['type']) => {
    if (type === 'number') return 'blue' as const;
    if (type === 'date') return 'orange' as const;
    return 'grey' as const;
  };

  return (
    <div style={{ padding: '8px 0' }}>
      <div style={{ fontSize: 12, color: 'var(--semi-color-text-2)', marginBottom: 6 }}>
        可用字段（拖拽到下方区域）
      </div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, minHeight: 28 }}>
        {available.map(f => (
          <div
            key={f.field}
            draggable
            onDragStart={e => handleDragStart(e, f)}
            style={{ cursor: 'grab' }}
          >
            <Tag color={colorFor(f.type)} size="large" style={{ userSelect: 'none' }}>
              {f.title}
            </Tag>
          </div>
        ))}
        {available.length === 0 && (
          <span style={{ color: 'var(--semi-color-text-2)', fontSize: 12 }}>所有字段已分配</span>
        )}
      </div>
    </div>
  );
}
