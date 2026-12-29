import { Tag } from '@douyinfe/semi-ui';
import { IconCalendar, IconHash, IconText, IconTick } from '@douyinfe/semi-icons';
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

  return (
    <div className="pivot-field-panel">
      <div className="pivot-field-heading">
        <strong>可用字段</strong><span>拖入下方分组、指标或筛选条件</span>
      </div>
      <div className="pivot-field-list">
        {fields.map(f => (
          <div
            key={f.field}
            draggable
            onDragStart={e => handleDragStart(e, f)}
            className="pivot-field-item"
            title={`${f.title} · ${f.type === 'number' ? '数字' : f.type === 'date' ? '日期' : '文本'}${usedFields.has(f.field) ? ' · 已使用' : ''}`}
          >
            <Tag color={usedFields.has(f.field) ? 'light-blue' : 'grey'} size="large"
              prefixIcon={f.type === 'number' ? <IconHash /> : f.type === 'date' ? <IconCalendar /> : <IconText />}>
              <span className="pivot-field-name" title={f.title}>{f.title}</span>
              {usedFields.has(f.field) && <IconTick aria-label="已使用" className="pivot-field-used" />}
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
