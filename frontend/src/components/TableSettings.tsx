import { useContext, useState } from 'react';
import { App, Input, Modal, Space } from 'antd';
import { Button } from '@douyinfe/semi-ui';
import { IconSetting } from '@douyinfe/semi-icons';
import { FieldRuleContext } from '../contexts/FieldRuleContext';
import { usePermission } from '../contexts/PermissionContext';
import { saveTableSettings, type MaintainedField } from '../api/fieldMaintenance';
import { TableGuideText } from './TableGuide';
import { getTableGuide } from '../utils/tableGuides';

export default function TableSettings() {
  const { canTableSettings } = usePermission();
  const { tableKey, fields, version, refresh } = useContext(FieldRuleContext);
  const guide = getTableGuide(tableKey);
  const { message } = App.useApp();
  const [draft, setDraft] = useState<MaintainedField[]>();
  const [draftVersion, setDraftVersion] = useState(0);
  const [busy, setBusy] = useState(false);
  if (!canTableSettings || !tableKey) return null;
  return <>
    <Button icon={<IconSetting />} disabled={!Object.keys(fields).length} onClick={() => {
      setDraft(structuredClone(Object.values(fields))); setDraftVersion(version);
    }}>表头及下拉设置</Button>
    <Modal title="表头及下拉设置" open={!!draft} width={900} destroyOnHidden confirmLoading={busy}
      onCancel={() => { if (!busy) setDraft(undefined); }} onOk={async () => {
        if (!draft) return;
        setBusy(true);
        try {
          await saveTableSettings(tableKey, draftVersion, draft);
          await refresh();
          window.dispatchEvent(new Event('crm-field-rules-changed'));
          setDraft(undefined); message.success('设置已保存，导入请使用最新模板');
        } finally { setBusy(false); }
      }}>
      <TableGuideText />
      <p>表头不能重复。下拉选项每行一个；已有数据使用的选项不能删除。系统状态原值须保留。字段标识、类型及主键保持不变。</p>
      {draft?.map((field, index) => {
        const rule = field.configured ?? { fieldKey: field.key, type: field.type, required: field.required, options: field.options };
        return <div key={field.key} style={{ marginBottom: 16 }}>
          <Space><span>{index + 1}列</span>{guide && <span>{guide.sheets.some(sheet => sheet.fields.some(([key]) => key === field.key)) ? '主键字段' : '非主键字段'}</span>}<Input aria-label={`第${index + 1}列表头`} value={field.label} onChange={event =>
            setDraft(old => old?.map((item, i) => i === index ? { ...item, label: event.target.value } : item))} /></Space>
          {rule.type === 'ENUM' && <Input.TextArea aria-label={`${field.label}下拉选项`} rows={4} value={rule.options.map(o => o.value).join('\n')}
            onChange={event => setDraft(old => old?.map((item, i) => i === index ? { ...item, configured: { ...rule,
              options: event.target.value.split('\n').map((value, n) => ({ id: `option_${n}`, value })),
            } } : item))} />}
        </div>;
      })}
    </Modal>
  </>;
}
