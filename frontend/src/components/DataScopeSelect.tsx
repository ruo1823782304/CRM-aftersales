import React from 'react';
import { Select as SemiSelect } from '@douyinfe/semi-ui';
import { usePermission } from '../contexts/PermissionContext';

interface DataScopeSelectProps {
  value?: string;
  onChange?: (value: string | string[] | undefined) => void;
  style?: React.CSSProperties;
  variant?: 'default' | 'semi';
}

/**
 * 数据范围选择器
 * 根据当前用户的角色级别显示可选数据范围（全部/部门/仅本人）。
 * 下属角色仅显示"仅本人"且禁用。
 */
export default function DataScopeSelect({ value, onChange, style, variant = 'default' }: DataScopeSelectProps) {
  const { scopeOptions, defaultScope, roleLevel } = usePermission();

  if (!scopeOptions || scopeOptions.length === 0) {
    return null;
  }

  const isStaff = roleLevel === 'staff';

  const options = scopeOptions.map(opt => ({
    value: opt.value,
    label: opt.label,
  }));

  return (
    <SemiSelect
      value={value || defaultScope}
      onChange={onChange}
      disabled={isStaff}
      style={variant === 'semi' ? style : { width: 160, ...style }}
      optionList={options}
    />
  );
}
