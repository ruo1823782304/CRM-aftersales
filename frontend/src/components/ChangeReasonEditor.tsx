import React, { useState } from 'react';
import { Button, Input, Modal } from './SemiAntCompat';
import { RuleField } from '../contexts/FieldRuleContext';

export default function ChangeReasonEditor({ recordId, defaultValue, reasonRef }: {
  recordId: number;
  defaultValue: string;
  reasonRef: React.MutableRefObject<Record<number, string>>;
}) {
  const [open, setOpen] = useState(false);
  const [draft, setDraft] = useState('');
  const [revision, setRevision] = useState(0);

  return (
    <>
      {/* 非受控输入只更新 ref，避免整表重渲染打断中文输入。 */}
      <RuleField key={revision} name="changeReason" valueMode="event">
        <Input.TextArea rows={3} autosize={{ minRows: 3, maxRows: 6 }} maxLength={2000}
          defaultValue={reasonRef.current[recordId] ?? defaultValue}
          onChange={(e) => { reasonRef.current[recordId] = e.target.value; }}
          placeholder="请输入变更原因" style={{ fontSize: 14 }} />
      </RuleField>
      <Button size="small" type="link" onClick={() => {
        setDraft(reasonRef.current[recordId] ?? defaultValue);
        setOpen(true);
      }}>展开编辑</Button>
      <Modal title="编辑变更原因" open={open} width={760}
        style={{ maxWidth: 'calc(100vw - 32px)' }} destroyOnClose
        bodyStyle={{ maxHeight: 'calc(100vh - 180px)', overflowY: 'auto' }}
        okText="应用到本行" onCancel={() => setOpen(false)}
        onOk={() => {
          reasonRef.current[recordId] = draft;
          setRevision(value => value + 1);
          setOpen(false);
        }}>
        <p style={{ margin: '0 0 12px', color: 'var(--semi-color-text-2)' }}>
          应用后，请点击本行的“保存”或“提交”完成保存。
        </p>
        <RuleField name="changeReason" valueMode="event">
          <Input.TextArea rows={12} autosize={{ minRows: 12, maxRows: 20 }} maxLength={2000} showCount
            value={draft} onChange={(e) => setDraft(e.target.value)}
            placeholder="请输入变更原因（最多2000字）" style={{ fontSize: 14, lineHeight: 1.7 }} />
        </RuleField>
      </Modal>
    </>
  );
}
