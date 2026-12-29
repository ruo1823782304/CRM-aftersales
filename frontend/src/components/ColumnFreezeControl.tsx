import React, { useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { FieldRuleContext } from '../contexts/FieldRuleContext';
import { Button, Select } from '@douyinfe/semi-ui';
import { IconCheckChoiceStroked } from '@douyinfe/semi-icons';
import type { ColumnsType } from './SemiAntCompat';

const CLEAR_FREEZE_KEY = '__crm_cancel_column_freeze__';

export type ColumnOption = {
  label: string;
  value: string;
};

type ColumnFreezeControlProps = {
  options: ColumnOption[];
  value: string[];
  appliedCount: number;
  onChange: (value: string[]) => void;
  onConfirm: () => void;
};

const readStoredKeys = (storageKey: string) => {
  if (typeof window === 'undefined') return [];
  try {
    const saved = window.localStorage.getItem(storageKey);
    const parsed = saved ? JSON.parse(saved) : [];
    return Array.isArray(parsed) ? parsed.filter((key) => typeof key === 'string') : [];
  } catch {
    return [];
  }
};

const saveStoredKeys = (storageKey: string, keys: string[]) => {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(storageKey, JSON.stringify(keys));
  } catch {
    // localStorage may be unavailable in private browsing or restricted shells.
  }
};

export const getColumnKey = (column: any) => {
  if (column?.key != null) return String(column.key);
  const dataIndex = column?.dataIndex;
  if (Array.isArray(dataIndex)) return dataIndex.join('.');
  if (dataIndex != null) return String(dataIndex);
  return '';
};

const getColumnTitle = (title: any) => {
  if (typeof title === 'string' || typeof title === 'number') return String(title);
  if (React.isValidElement(title)) {
    const children = (title.props as { children?: unknown }).children;
    if (typeof children === 'string' || typeof children === 'number') return String(children);
  }
  return '';
};

const arrayEqual = (a: string[], b: string[]) => a.length === b.length && a.every((item, index) => item === b[index]);

export const getFreezableColumnOptions = <T extends Record<string, any>>(columns: ColumnsType<T>): ColumnOption[] => {
  return columns
    .map((column: any) => {
      const value = getColumnKey(column);
      const label = getColumnTitle(column.title);
      return value && label && !column.lockPosition && column.fixed !== 'right' ? { value, label } : null;
    })
    .filter((option): option is ColumnOption => Boolean(option));
};

export const isLeftPrefixFreeze = (options: ColumnOption[], frozenKeys: string[]) => {
  if (!frozenKeys.length) return true;
  const frozenSet = new Set(frozenKeys);
  if (frozenSet.size !== frozenKeys.length) return false;
  const prefix = options.slice(0, frozenKeys.length);
  return prefix.length === frozenKeys.length && prefix.every((option) => frozenSet.has(option.value));
};

export const applyFrozenColumns = <T extends Record<string, any>>(columns: ColumnsType<T>, frozenKeys: string[]): ColumnsType<T> => {
  const frozenSet = new Set(frozenKeys);
  return columns.map((column: any) => {
    const key = getColumnKey(column);
    const nextColumn = { ...column };
    if (key && frozenSet.has(key)) {
      nextColumn.fixed = 'left';
      return nextColumn;
    }
    if (nextColumn.fixed === 'left') {
      delete nextColumn.fixed;
    }
    return nextColumn;
  }) as ColumnsType<T>;
};

export const useColumnFreeze = <T extends Record<string, any>>(storageKey: string, columns: ColumnsType<T>) => {
  const { fields } = useContext(FieldRuleContext);
  const options = useMemo(() => getFreezableColumnOptions(columns).map(option => ({ ...option, label: fields[option.value]?.label ?? option.label })), [columns, fields]);
  const optionKeys = useMemo(() => options.map((option) => option.value), [options]);
  const optionSignature = optionKeys.join('|');
  const [frozenKeys, setFrozenKeys] = useState<string[]>(() => readStoredKeys(storageKey));
  const [draftKeys, setDraftKeys] = useState<string[]>(() => readStoredKeys(storageKey));

  useEffect(() => {
    const available = new Set(optionKeys);
    setFrozenKeys((prev) => {
      const next = prev.filter((key) => available.has(key));
      if (!arrayEqual(prev, next)) saveStoredKeys(storageKey, next);
      return arrayEqual(prev, next) ? prev : next;
    });
    setDraftKeys((prev) => {
      if (prev.includes(CLEAR_FREEZE_KEY)) return prev;
      const next = prev.filter((key) => available.has(key));
      return arrayEqual(prev, next) ? prev : next;
    });
  }, [optionSignature, optionKeys, storageKey]);

  const handleDraftChange = useCallback((keys: string[]) => {
    if (keys.includes(CLEAR_FREEZE_KEY)) {
      setDraftKeys([CLEAR_FREEZE_KEY]);
      return;
    }
    setDraftKeys(keys);
  }, []);

  const confirmFrozenColumns = useCallback(() => {
    const available = new Set(optionKeys);
    const nextKeys = draftKeys.includes(CLEAR_FREEZE_KEY)
      ? []
      : draftKeys.filter((key) => available.has(key));
    setFrozenKeys(nextKeys);
    setDraftKeys(nextKeys);
    saveStoredKeys(storageKey, nextKeys);
  }, [draftKeys, optionKeys, storageKey]);

  return {
    freezeOptions: options,
    frozenColumnKeys: frozenKeys,
    draftFrozenColumnKeys: draftKeys,
    setDraftFrozenColumnKeys: handleDraftChange,
    confirmFrozenColumns,
  };
};

export default function ColumnFreezeControl({
  options,
  value,
  appliedCount,
  onChange,
  onConfirm,
}: ColumnFreezeControlProps) {
  const isCancel = value.includes(CLEAR_FREEZE_KEY);
  const selectedCount = isCancel ? 0 : value.length;
  const buttonText = isCancel || (!selectedCount && appliedCount)
    ? '取消冻结'
    : selectedCount
      ? `冻结${selectedCount}列`
      : '确认';
  const normalizeValue = (nextValue: unknown) => {
    if (!Array.isArray(nextValue)) return [];
    return nextValue.map((item) => String(item)).filter(Boolean);
  };

  return (
    <div className="column-freeze-control">
      <Select
        multiple
        showClear
        maxTagCount={Math.max(1, options.length, value.length)} ellipsisTrigger expandRestTagsOnClick={false}
        placeholder="冻结列选择"
        value={value}
        onChange={(nextValue) => onChange(normalizeValue(nextValue))}
        style={{ minWidth: 220, width: 300 }}
        optionList={[
          { label: '取消冻结', value: CLEAR_FREEZE_KEY },
          ...options,
        ]}
      />
      <Button theme="outline" type="secondary" icon={<IconCheckChoiceStroked />} onClick={onConfirm}>
        {buttonText}
      </Button>
    </div>
  );
}
