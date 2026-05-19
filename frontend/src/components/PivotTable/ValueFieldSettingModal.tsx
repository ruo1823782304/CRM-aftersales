import { useEffect, useState } from 'react';
import { Modal, Form, Input, Select, Radio, RadioGroup, InputNumber, Switch } from '@douyinfe/semi-ui';
import type { ValueField, AggType, NumberFormat, ShowAs } from './types';
import { AGG_LABELS, DEFAULT_NUMBER_FORMAT } from './types';
import { SHOW_AS_LABELS } from './formatValue';

interface Props {
  visible: boolean;
  value: ValueField | null;
  onOk: (updated: ValueField) => void;
  onCancel: () => void;
}

type FormatKind = NumberFormat['kind'];

export default function ValueFieldSettingModal({ visible, value, onOk, onCancel }: Props) {
  const [alias, setAlias] = useState('');
  const [agg, setAgg] = useState<AggType>('sum');
  const [fmtKind, setFmtKind] = useState<FormatKind>('number');
  const [decimals, setDecimals] = useState(2);
  const [thousand, setThousand] = useState(true);
  const [currencySymbol, setCurrencySymbol] = useState('¥');
  const [showAs, setShowAs] = useState<ShowAs>('raw');

  useEffect(() => {
    if (!value) return;
    setAlias(value.alias || '');
    setAgg(value.agg);
    const fmt = value.format || DEFAULT_NUMBER_FORMAT;
    setFmtKind(fmt.kind);
    if (fmt.kind === 'number') {
      setDecimals(fmt.decimals);
      setThousand(fmt.thousand);
    } else if (fmt.kind === 'percent') {
      setDecimals(fmt.decimals);
    } else if (fmt.kind === 'currency') {
      setDecimals(fmt.decimals);
      setCurrencySymbol(fmt.symbol);
    }
    setShowAs(value.showAs || 'raw');
  }, [value, visible]);

  const handleOk = () => {
    if (!value) return;
    let format: NumberFormat;
    switch (fmtKind) {
      case 'raw': format = { kind: 'raw' }; break;
      case 'number': format = { kind: 'number', decimals, thousand }; break;
      case 'percent': format = { kind: 'percent', decimals }; break;
      case 'currency': format = { kind: 'currency', symbol: currencySymbol, decimals }; break;
    }
    onOk({
      ...value,
      alias: alias.trim() || undefined,
      agg,
      format,
      showAs,
    });
  };

  return (
    <Modal
      title="值字段设置"
      visible={visible}
      onOk={handleOk}
      onCancel={onCancel}
      width={460}
      okText="确定"
      cancelText="取消"
    >
      <Form labelPosition="left" labelAlign="right" labelWidth={90}>
        <Form.Slot label="源字段">
          <span style={{ color: '#666' }}>{value?.title}</span>
        </Form.Slot>
        <Form.Slot label="自定义名称">
          <Input
            value={alias}
            onChange={setAlias}
            placeholder={value?.title || ''}
            style={{ width: 280 }}
          />
        </Form.Slot>
        <Form.Slot label="汇总方式">
          <Select
            value={agg}
            onChange={v => setAgg(v as AggType)}
            style={{ width: 180 }}
            optionList={(Object.keys(AGG_LABELS) as AggType[]).map(k => ({
              value: k,
              label: AGG_LABELS[k],
            }))}
          />
        </Form.Slot>
        <Form.Slot label="数值格式">
          <RadioGroup value={fmtKind} onChange={e => setFmtKind(e.target.value as FormatKind)}>
            <Radio value="raw">原始</Radio>
            <Radio value="number">数字</Radio>
            <Radio value="percent">百分比</Radio>
            <Radio value="currency">货币</Radio>
          </RadioGroup>
        </Form.Slot>
        {(fmtKind === 'number' || fmtKind === 'percent' || fmtKind === 'currency') && (
          <Form.Slot label="小数位数">
            <InputNumber
              min={0}
              max={6}
              value={decimals}
              onChange={v => setDecimals(Number(v) || 0)}
              style={{ width: 120 }}
            />
          </Form.Slot>
        )}
        {fmtKind === 'number' && (
          <Form.Slot label="千分位分隔">
            <Switch checked={thousand} onChange={setThousand} />
          </Form.Slot>
        )}
        {fmtKind === 'currency' && (
          <Form.Slot label="货币符号">
            <Input
              value={currencySymbol}
              onChange={setCurrencySymbol}
              style={{ width: 120 }}
              placeholder="¥"
            />
          </Form.Slot>
        )}
        <Form.Slot label="显示方式">
          <Select
            value={showAs}
            onChange={v => setShowAs(v as ShowAs)}
            style={{ width: 200 }}
            optionList={(Object.keys(SHOW_AS_LABELS) as ShowAs[]).map(k => ({
              value: k,
              label: SHOW_AS_LABELS[k],
            }))}
          />
        </Form.Slot>
      </Form>
    </Modal>
  );
}
