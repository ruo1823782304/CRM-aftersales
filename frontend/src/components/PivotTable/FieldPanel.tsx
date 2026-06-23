import { Tag } from '@douyinfe/semi-ui';
import type { FieldDef, DropZoneType } from './types';

interface FieldPanelProps {
  fields: FieldDef[];
  usedFields: Set<string>;
}

export default function FieldPanel({ fields, usedFields }: FieldPanelProps) {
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
        字段列表（可重复拖到行/列/值/筛选）
      </div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, minHeight: 28 }}>
        {fields.map(f => (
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
        {fields.length === 0 && (
          <span style={{ color: 'var(--semi-color-text-2)', fontSize: 12 }}>暂无字段</span>
        )}
      </div>
    </div>
  );
}
