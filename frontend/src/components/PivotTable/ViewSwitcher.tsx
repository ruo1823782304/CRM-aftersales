import { RadioGroup, Radio } from '@douyinfe/semi-ui';
import { IconList, IconHistogram, IconGridView } from '@douyinfe/semi-icons';
import type { ViewMode } from './types';

interface ViewSwitcherProps {
  value: ViewMode;
  onChange: (mode: ViewMode) => void;
}

export default function ViewSwitcher({ value, onChange }: ViewSwitcherProps) {
  return (
    <RadioGroup
      type="button"
      buttonSize="small"
      value={value}
      onChange={e => onChange(e.target.value as ViewMode)}
    >
      <Radio value="table">
        <IconList style={{ marginRight: 4 }} />数据
      </Radio>
      <Radio value="chart">
        <IconHistogram style={{ marginRight: 4 }} />图表
      </Radio>
      <Radio value="split">
        <IconGridView style={{ marginRight: 4 }} />数据+图表
      </Radio>
    </RadioGroup>
  );
}
