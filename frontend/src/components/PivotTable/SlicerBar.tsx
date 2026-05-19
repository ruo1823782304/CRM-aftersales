import { useMemo, useState } from 'react';
import { Select, Button, Tag } from '@douyinfe/semi-ui';
import { IconClose, IconFilter } from '@douyinfe/semi-icons';
import type { Slicer, DropZoneType, FieldDef } from './types';
import { getUniqueValues } from './pivotEngine';

interface SlicerBarProps {
  slicers: Slicer[];
  data: Record<string, any>[];
  onChange: (slicers: Slicer[]) => void;
  onDropField: (field: FieldDef, from: DropZoneType) => void;
}

export default function SlicerBar({ slicers, data, onChange, onDropField }: SlicerBarProps) {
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
      const payload = JSON.parse(e.dataTransfer.getData('application/json'));
      onDropField(
        { field: payload.field, title: payload.title, type: payload.type },
        payload.from as DropZoneType,
      );
    } catch {}
  };

  const handleSelectChange = (field: string, selected: string[]) => {
    onChange(slicers.map(s => s.field === field ? { ...s, selected } : s));
  };

  const handleRemove = (field: string) => {
    onChange(slicers.filter(s => s.field !== field));
  };

  const clearAll = () => {
    onChange(slicers.map(s => ({ ...s, selected: [] })));
  };

  const hasAnySelection = slicers.some(s => s.selected.length > 0);

  return (
    <div
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
      style={{
        display: 'flex',
        flexWrap: 'wrap',
        alignItems: 'center',
        gap: 8,
        padding: '8px 12px',
        marginBottom: 8,
        border: `1px dashed ${dragOver ? 'var(--semi-color-primary)' : 'var(--semi-color-border)'}`,
        borderRadius: 4,
        background: dragOver ? 'var(--semi-color-primary-light-default)' : 'var(--semi-color-fill-0)',
        minHeight: 44,
      }}
    >
      <Tag size="small" color="blue" prefixIcon={<IconFilter />}>切片器</Tag>
      {slicers.length === 0 && (
        <span style={{ color: 'var(--semi-color-text-2)', fontSize: 12 }}>
          拖拽字段到这里作为顶部切片器
        </span>
      )}
      {slicers.map(s => (
        <SlicerItem
          key={s.field}
          slicer={s}
          data={data}
          onChange={selected => handleSelectChange(s.field, selected)}
          onRemove={() => handleRemove(s.field)}
        />
      ))}
      {hasAnySelection && (
        <Button size="small" theme="borderless" icon={<IconClose />} onClick={clearAll}>
          清除全部
        </Button>
      )}
    </div>
  );
}

interface SlicerItemProps {
  slicer: Slicer;
  data: Record<string, any>[];
  onChange: (selected: string[]) => void;
  onRemove: () => void;
}

function SlicerItem({ slicer, data, onChange, onRemove }: SlicerItemProps) {
  const options = useMemo(() => {
    return getUniqueValues(data, slicer.field).map(v => ({ value: v, label: v }));
  }, [data, slicer.field]);

  return (
    <div style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
      <span style={{ fontSize: 12, color: 'var(--semi-color-text-1)' }}>{slicer.title}：</span>
      <Select
        size="small"
        multiple={slicer.multiple}
        filter
        maxTagCount={2}
        style={{ minWidth: 160 }}
        placeholder="全部"
        value={slicer.selected}
        onChange={v => onChange((Array.isArray(v) ? v : v != null ? [v] : []) as string[])}
        optionList={options}
      />
      <IconClose
        style={{ cursor: 'pointer', color: 'var(--semi-color-text-2)', fontSize: 12 }}
        onClick={onRemove}
      />
    </div>
  );
}
