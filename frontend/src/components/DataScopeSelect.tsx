import React from 'react';
import { Select } from 'antd';
import { usePermission } from '../contexts/PermissionContext';

interface DataScopeSelectProps {
  value?: string;
  onChange?: (value: string) => void;
  style?: React.CSSProperties;
}

/**
 * 数据范围选择器
 * 根据当前用户的角色级别显示可选数据范围（全部/部门/仅本人）。
 * 下属角色仅显示"仅本人"且禁用。
 */
export default function DataScopeSelect({ value, onChange, style }: DataScopeSelectProps) {
  const { scopeOptions, defaultScope, roleLevel } = usePermission();

  if (!scopeOptions || scopeOptions.length === 0) {
    return null;
  }

  const isStaff = roleLevel === 'staff';

  return (
    <Select
      value={value || defaultScope}
      onChange={onChange}
      disabled={isStaff}
      style={{ width: 160, ...style }}
      options={scopeOptions.map(opt => ({
        value: opt.value,
        label: opt.label,
      }))}
    />
  );
}
