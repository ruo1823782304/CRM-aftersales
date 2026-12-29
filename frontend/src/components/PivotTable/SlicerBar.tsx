import { useMemo, useState } from 'react';
import { Select, Button } from '@douyinfe/semi-ui';
import { IconClose, IconFilter } from '@douyinfe/semi-icons';
import type { Slicer, DropZoneType, FieldDef } from './types';
import { getUniqueValues } from './pivotEngine';
import ListFilterControl from '../ListFilterControl';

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

  const handleSelectChange = (index: number, selected: string[]) => {
    onChange(slicers.map((s, i) => i === index ? { ...s, selected } : s));
  };

  const handleRemove = (index: number) => {
    onChange(slicers.filter((_, i) => i !== index));
  };

  const clearAll = () => {
    onChange(slicers.map(s => ({ ...s, selected: [] })));
  };

  const hasAnySelection = slicers.some(s => s.selected.length > 0);

  return (
    <div
      className={`pivot-slicer-bar${dragOver ? ' pivot-drop-active' : ''}`}
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
    >
      <strong className="pivot-slicer-heading"><IconFilter />筛选条件</strong>
      {slicers.length === 0 && (
        <span style={{ color: 'var(--semi-color-text-2)', fontSize: 12 }}>
          拖入字段，筛选数据
        </span>
      )}
      {slicers.map((s, index) => (
        <SlicerItem
          key={`${s.field}:${index}`}
          slicer={s}
          data={data}
          onChange={selected => handleSelectChange(index, selected)}
          onRemove={() => handleRemove(index)}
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
    return slicer.options ?? getUniqueValues(data, slicer.field).map(v => ({ value: v, label: v }));
  }, [data, slicer.field, slicer.options]);

  const control = <Select size="small" multiple={slicer.multiple} showClear filter
    style={{ width: '100%' }} aria-label={slicer.title} placeholder="全部" value={slicer.selected} optionList={options}
    onChange={v => onChange((Array.isArray(v) ? v : v != null ? [v] : []) as string[])} />;

  return (
    <div className="pivot-slicer-item">
      <span className="pivot-slicer-label">{slicer.title}</span>
      <div className="pivot-slicer-control">
        {slicer.multiple ? <ListFilterControl name={slicer.field}>{control}</ListFilterControl> : control}
        {!slicer.fixed && <Button theme="borderless" size="small" aria-label={`移除${slicer.title}筛选条件`}
          icon={<IconClose />} onClick={onRemove}
        />}
      </div>
    </div>
  );
}
