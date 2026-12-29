import { useRef, useState } from 'react';
import { Button, Input, Select, TextArea } from '@douyinfe/semi-ui';
import type { ResearchField } from '../../api/marketResearch';

const keys = ['taskName', 'serviceManager', 'institutionName'];
const emptyField = (): ResearchField => ({ id: '', label: '', required: false, type: 'text', options: [] });

export default function ResearchRulesEditor({ value, onChange }: {
  value: ResearchField[]; onChange: (fields: ResearchField[]) => void;
}) {
  const [adding, setAdding] = useState(false);
  const [after, setAfter] = useState('');
  const [draft, setDraft] = useState<ResearchField>(emptyField);
  const nextId = useRef(0);
  const inputs = (field: ResearchField, change: (patch: Partial<ResearchField>) => void) => <div className="crm-service-edit-grid">
    <div className="semi-compat-form-item"><label className="semi-compat-form-label" htmlFor={`rules-label-${field.id}`}>字段名</label>
      <Input id={`rules-label-${field.id}`} value={field.label} maxLength={200} onChange={label => change({ label })} />
    </div>
    <div className="semi-compat-form-item"><label className="semi-compat-form-label" htmlFor={`rules-required-${field.id}`}>填写要求</label>
      <Select id={`rules-required-${field.id}`} value={field.required ? 'required' : 'optional'} optionList={[{ value: 'required', label: '提交必填（允许暂存）' }, { value: 'optional', label: '选填' }]}
        onChange={next => change({ required: next === 'required' })} />
    </div>
    <div className="semi-compat-form-item"><label className="semi-compat-form-label" htmlFor={`rules-type-${field.id}`}>填写类型</label>
      <Select id={`rules-type-${field.id}`} value={field.type} optionList={[{ value: 'text', label: '文本（可配置枚举）' }, { value: 'number', label: '数值' }, { value: 'date', label: '日期' }]}
        onChange={next => change({ type: next as ResearchField['type'], options: next === 'text' ? field.options : [] })} />
    </div>
    <div className="semi-compat-form-item"><label className="semi-compat-form-label" htmlFor={`rules-options-${field.id}`}>枚举选项（每行一项，留空为普通填写）</label>
      <TextArea id={`rules-options-${field.id}`} value={field.options.join('\n')} disabled={field.type !== 'text'} rows={3}
        onChange={text => change({ options: text ? text.split('\n') : [] })} />
    </div>
  </div>;
  return <section aria-label="维护任务表样">
    <p>三项主键不可修改或删除。修改名称与顺序保留原填写；新增字段初始为空。必填仅用于提交本周数据，普通保存仍可暂存。</p>
    <p>删除字段仅从当前表样隐藏并保留底层原值；重新新增同名字段会作为新字段。</p>
    {value.map(field => {
      const primary = keys.includes(field.id);
      return <fieldset key={field.id}>
        <legend>{field.label || '未命名字段'} · {primary ? '主键' : '非主键'}</legend>
        {primary ? <p>{field.label} / 提交必填 / 普通填写（不可修改）</p>
          : inputs(field, patch => onChange(value.map(item => item.id === field.id ? { ...item, ...patch } : item)))}
        <Button type="danger" disabled={primary} title={primary ? '三项主键不可删除' : '保存表样后生效，保留底层原值'}
          onClick={() => onChange(value.filter(item => item.id !== field.id))}>删除字段</Button>
      </fieldset>;
    })}
    <Button disabled={adding} onClick={() => { setAfter(value[value.length - 1]?.id || ''); setDraft(emptyField()); setAdding(true); }}>新增字段</Button>
    {adding && <fieldset><legend>新增字段</legend>
      <div className="semi-compat-form-item"><label className="semi-compat-form-label" htmlFor="rules-insert-after">在哪个字段后新增</label>
        <Select id="rules-insert-after" value={after} optionList={value.map(field => ({ value: field.id, label: field.label }))} onChange={next => setAfter(String(next))} />
      </div>
      {inputs(draft, patch => setDraft(old => ({ ...old, ...patch })))}
      <Button theme="solid" disabled={!draft.label.trim() || !value.some(field => field.id === after)} onClick={() => {
        const index = value.findIndex(field => field.id === after);
        onChange([...value.slice(0, index + 1), { ...draft, id: `new_${++nextId.current}` }, ...value.slice(index + 1)]); setAdding(false);
      }}>加入表样</Button>
      <Button onClick={() => setAdding(false)}>取消新增</Button>
      <p>先点击“加入表样”，再点击窗口底部“保存表样”生效。</p>
    </fieldset>}
  </section>;
}
