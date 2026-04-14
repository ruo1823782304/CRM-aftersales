import { Tag } from 'antd';
import type { FieldDef, DropZoneType } from './types';

interface FieldPanelProps {
  fields: FieldDef[];
  /** 已经在其他区域的字段 */
  usedFields: Set<string>;
}

export default function FieldPanel({ fields, usedFields }: FieldPanelProps) {
  const available = fields.filter(f => !usedFields.has(f.field));

  const handleDragStart = (e: React.DragEvent, field: FieldDef) => {
    e.dataTransfer.setData('application/json', JSON.stringify({ ...field, from: 'available' as DropZoneType }));
    e.dataTransfer.effectAllowed = 'move';
  };

  return (
    <div style={{ padding: '8px 0' }}>
      <div style={{ fontSize: 12, color: '#8c8c8c', marginBottom: 6 }}>
        可用字段（拖拽到下方区域）
      </div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4, minHeight: 28 }}>
        {available.map(f => (
          <Tag
            key={f.field}
            draggable
            onDragStart={e => handleDragStart(e, f)}
            style={{ cursor: 'grab', userSelect: 'none', margin: 0 }}
            color={f.type === 'number' ? 'blue' : f.type === 'date' ? 'orange' : 'default'}
          >
            {f.title}
          </Tag>
        ))}
        {available.length === 0 && (
          <span style={{ color: '#bfbfbf', fontSize: 12 }}>所有字段已分配</span>
        )}
      </div>
    </div>
  );
}
