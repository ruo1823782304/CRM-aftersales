import { useEffect, useRef, useState } from 'react';
import { Select } from '@douyinfe/semi-ui';
import { getVisibleManagers, type ManagerOption } from '../api/scope';
import { usePermission } from '../contexts/PermissionContext';
import { ALL_FILTER_VALUE, defaultManagerFilter, selectedFilterValues } from '../utils/listFilters';

/** 使用服务端可见人员，多选仍由后端按数据权限取交集。all 表示显式清除本人默认范围。 */
export default function ManagerFilter({ value, onChange, options, module, disabled }: {
  value?: string; onChange: (value: string) => void; options?: ManagerOption[]; module?: string; disabled?: boolean;
}) {
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const permission = usePermission();
  const { loaded } = permission;
  const defaultValue = defaultManagerFilter(permission);
  const initialized = useRef(false);
  useEffect(() => {
    if (!loaded || disabled || initialized.current) return;
    initialized.current = true;
    if (!value && defaultValue !== 'all') onChange(defaultValue);
  }, [loaded, defaultValue, disabled, value, onChange]);
  useEffect(() => {
    if (options) return;
    let active = true;
    getVisibleManagers(module).then((res: any) => {
      if (active) setManagers(res.data || res || []);
    }).catch(() => {});
    return () => { active = false; };
  }, [options, module]);
  const choices = (options || managers).map(m => ({ value: String(m.userId), label: m.nickName }));
  return <Select multiple showClear filter maxTagCount={Math.max(1, choices.length)} ellipsisTrigger expandRestTagsOnClick={false} placeholder="全部" disabled={disabled}
    style={{ width: '100%' }} value={(value || defaultValue) === 'all' ? [] : (value || defaultValue).split(',')}
    onChange={next => onChange(selectedFilterValues(next, choices).join(',') || 'all')}
    optionList={[{ value: ALL_FILTER_VALUE, label: '全部' }, ...choices]} />;
}
