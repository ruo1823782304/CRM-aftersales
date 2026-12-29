import React, { useCallback, useContext, useMemo, useState } from 'react';
import { FieldRuleContext } from '../contexts/FieldRuleContext';
import { Button, Select } from '@douyinfe/semi-ui';
import { IconEyeOpened } from '@douyinfe/semi-icons';
import type { ColumnsType } from './SemiAntCompat';
import { getColumnKey } from './ColumnFreezeControl';

/**
 * 「默认隐藏列」通用机制（C-1 特殊异常确认起用，G-4 实开票/回款时间复用）。
 *
 * 设计：
 * - 列表默认隐藏 defaultHidden 中的列；用户可在「列显隐」下拉里勾掉以显示、勾选以隐藏。
 * - 用户的显隐偏好存 localStorage(storageKey)。
 * - 关键：区分「从未设置过」(localStorage 无键 → 套用 defaultHidden) 与「设置为空」([] → 全部显示)，
 *   这样默认隐藏只在用户第一次进页面时生效，之后尊重用户选择。
 */

export type VisibilityOption = {
  label: string;
  value: string;
};

const getColumnTitleText = (title: any): string => {
  if (typeof title === 'string' || typeof title === 'number') return String(title);
  if (React.isValidElement(title)) {
    const children = (title.props as { children?: unknown }).children;
    if (typeof children === 'string' || typeof children === 'number') return String(children);
  }
  return '';
};

export const getHideableColumnOptions = <T extends Record<string, any>>(columns: ColumnsType<T>): VisibilityOption[] =>
  columns
    .map((column: any) => {
      const value = getColumnKey(column);
      const label = getColumnTitleText(column.title);
      // 操作列(fixed right)不参与显隐
      return value && label && column.fixed !== 'right' ? { value, label } : null;
    })
    .filter((option): option is VisibilityOption => Boolean(option));

const readHidden = (storageKey: string, defaultHidden: string[]): string[] => {
  if (typeof window === 'undefined') return defaultHidden;
  const saved = window.localStorage.getItem(storageKey);
  if (saved == null) return defaultHidden;
  try {
    const parsed = JSON.parse(saved);
    return Array.isArray(parsed) ? parsed.filter((k) => typeof k === 'string') : defaultHidden;
  } catch {
    return defaultHidden;
  }
};

const saveHidden = (storageKey: string, keys: string[]) => {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(storageKey, JSON.stringify(keys));
  } catch {
    // localStorage 在隐私模式 / 受限环境下可能不可用
  }
};

export const useHiddenColumns = <T extends Record<string, any>>(
  storageKey: string,
  columns: ColumnsType<T>,
  defaultHidden: string[] = [],
) => {
  const { fields } = useContext(FieldRuleContext);
  const options = useMemo(() => getHideableColumnOptions(columns).map(option => ({ ...option, label: fields[option.value]?.label ?? option.label })), [columns, fields]);
  const [hiddenKeys, setHiddenKeys] = useState<string[]>(() => readHidden(storageKey, defaultHidden));

  const setHidden = useCallback((keys: string[]) => {
    const norm = (Array.isArray(keys) ? keys : []).map((k) => String(k)).filter(Boolean);
    setHiddenKeys(norm);
    saveHidden(storageKey, norm);
  }, [storageKey]);

  return {
    visibilityOptions: options,
    hiddenColumnKeys: hiddenKeys,
    setHiddenColumnKeys: setHidden,
  };
};

type ColumnVisibilityControlProps = {
  options: VisibilityOption[];
  value: string[];
  onChange: (value: string[]) => void;
};

export default function ColumnVisibilityControl({ options, value, onChange }: ColumnVisibilityControlProps) {
  const normalizeValue = (nextValue: unknown) =>
    Array.isArray(nextValue) ? nextValue.map((item) => String(item)).filter(Boolean) : [];

  return (
    <div className="column-visibility-control" style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
      <Button theme="borderless" type="tertiary" icon={<IconEyeOpened />} style={{ pointerEvents: 'none' }}>列显隐</Button>
      <Select
        multiple
        showClear
        maxTagCount={Math.max(1, options.length, value.length)} ellipsisTrigger expandRestTagsOnClick={false}
        placeholder="隐藏列选择"
        value={value}
        onChange={(nextValue) => onChange(normalizeValue(nextValue))}
        style={{ minWidth: 200, width: 280 }}
        optionList={options}
      />
    </div>
  );
}
