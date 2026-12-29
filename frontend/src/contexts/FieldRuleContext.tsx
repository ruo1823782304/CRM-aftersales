import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { DatePicker, Input, InputNumber, Select } from '@douyinfe/semi-ui';
import dayjs from 'dayjs';
import { readEffectiveFields, type EffectiveFields, type MaintainedField } from '../api/fieldMaintenance';
import { setFieldRuleRequestState } from '../utils/fieldRuleState';
import ListFilterControl from '../components/ListFilterControl';

const TABLE_ROUTES: Record<string, [string, string]> = {
  '/data-maintenance/customers': ['customer', '/crm/customer'],
  '/contract/list': ['contract', '/crm/contract'], '/contract/anomaly': ['contractAnomaly', '/crm/contractAnomaly'],
  '/invoice/list': ['invoice', '/crm/invoice'], '/invoice/anomaly': ['invoiceAnomaly', '/crm/invoiceAnomaly'],
  '/invoice/change': ['invoiceChange', '/crm/invoiceChange'],
  '/payment/list': ['payment', '/crm/payment'], '/payment/anomaly': ['paymentAnomaly', '/crm/paymentAnomaly'],
  '/payment/change': ['paymentChange', '/crm/paymentChange'],
  '/issue/list': ['issue', '/crm/issue'], '/issue/anomaly': ['issueAnomaly', '/crm/issue'],
  '/patch/list': ['patch', '/crm/patch'], '/patch/anomaly': ['patchAnomaly', '/crm/patchAnomaly'],
  '/care/service': ['customerService', '/crm/customerService'], '/care/anomaly': ['customerServiceAnomaly', '/crm/customerServiceAnomaly'],
  '/care/done': ['customerServiceDone', '/crm/customerServiceDone'],
  '/handover/list': ['projectHandover', '/crm/projectHandover'], '/handover/anomaly': ['projectHandoverAnomaly', '/crm/projectHandoverAnomaly'],
  '/mojiadi/list': ['mojiadi', '/crm/mojiadi'], '/business-promotion/list': ['businessPromotion', '/crm/businessPromotion'],
  '/business-promotion/lead-follow-up': ['businessLead', '/crm/businessLead'],
  '/business-promotion/bid-info': ['bidInfo', '/crm/bidInfo'],
  '/business-promotion/project-forecast': ['projectForecast', '/crm/projectForecast'],
};

type FieldContext = { tableKey?: string; api?: string; version: number; fields: Record<string, MaintainedField>; filterOptions?: Record<string, string[]>; refresh: () => Promise<void> };
export const FieldRuleContext = createContext<FieldContext>({ version: 0, fields: {}, refresh: async () => {} });
export const fieldDateFormat = (field: MaintainedField) => field.format.replace(/yyyy/g, 'YYYY').replace(/dd/g, 'DD');

export function configuredFieldError(field: MaintainedField, raw: unknown): string | undefined {
  const rule = field.configured;
  if (!rule) return undefined;
  const format = fieldDateFormat(field);
  const value = raw == null ? '' : dayjs.isDayjs(raw) ? raw.format(format)
    : raw instanceof Date ? dayjs(raw).format(format) : String(raw);
  if (!value.trim()) return rule.required ? `请填写${field.label}` : undefined;
  if (field.length > 0 && Array.from(value).length > field.length) return `${field.label}超出长度限制`;
  if (rule.type === 'ENUM' && !rule.options.some(option => option.value === value)) return `${field.label}请选择当前允许的选项`;
  if (rule.type === 'AMOUNT') {
    if (!/^-?\d+(?:\.\d+)?$/.test(value)) return `${field.label}请填写金额数字`;
    const decimal = (value.split('.')[1] || '').replace(/0+$/, '');
    if (decimal.length > field.scale) return `${field.label}最多保留${field.scale}位小数`;
  }
  if (rule.type === 'DATE' && (!dayjs(value).isValid() || dayjs(value).format(format) !== value)) return `${field.label}时间格式应为${field.format}`;
  return undefined;
}

export function FieldRulesBoundary({ children, table }: { children: React.ReactNode; table?: [string, string] }) {
  const { pathname } = useLocation();
  const entry = table ?? TABLE_ROUTES[pathname];
  const tableKey = entry?.[0];
  const api = entry?.[1] || ({ '/business-promotion/signing-change': '/crm/signingChange',
    '/data-maintenance/sign-forecast': '/crm/signForecast', '/settings/logs': '/crm/operation-log' } as Record<string, string>)[pathname];
  const [snapshot, setSnapshot] = useState<EffectiveFields>();
  const generation = useRef(0);
  const refresh = useCallback(async () => {
    const current = ++generation.current;
    if (!tableKey || !api) { setSnapshot(undefined); return; }
    const next = await readEffectiveFields(tableKey);
    if (current !== generation.current || !next) return;
    setSnapshot(next);
    setFieldRuleRequestState(api, next.writeVersion ?? next.version, payload => {
      for (const field of next.fields) {
        if (!Object.prototype.hasOwnProperty.call(payload, field.key)) continue;
        const error = configuredFieldError(field, payload[field.key]);
        if (error) return error;
      }
      return undefined;
    }, next.fields.filter(field => field.configured?.type === 'ENUM').map(field => field.key));
  }, [tableKey, api]);

  useEffect(() => {
    setSnapshot(undefined);
    void refresh();
    const update = () => { void refresh(); };
    const visible = () => { if (document.visibilityState === 'visible') update(); };
    window.addEventListener('focus', update);
    window.addEventListener('crm-field-rules-changed', update);
    window.addEventListener('storage', update);
    document.addEventListener('visibilitychange', visible);
    return () => {
      generation.current++;
      window.removeEventListener('focus', update);
      window.removeEventListener('crm-field-rules-changed', update);
      window.removeEventListener('storage', update);
      document.removeEventListener('visibilitychange', visible);
    };
  }, [refresh]);

  const fields = useMemo(() => Object.fromEntries(
    snapshot && snapshot.tableKey === tableKey ? snapshot.fields.map(field => [field.key, field]) : [],
  ), [snapshot, tableKey]);
  const filterOptions = snapshot && snapshot.tableKey === tableKey ? snapshot.filterOptions : undefined;
  return <FieldRuleContext.Provider value={{ tableKey, api, version: snapshot && snapshot.tableKey === tableKey ? snapshot.version : 0, fields, filterOptions, refresh }}>{children}</FieldRuleContext.Provider>;
}

/** 没有已配置规则时原样返回原控件；只替换管理员确认维护的普通输入。 */
export function RuleField({ name, children, valueMode = 'raw' }: {
  name: string; children: React.ReactElement<any>; valueMode?: 'raw' | 'event';
}) {
  const { fields } = useContext(FieldRuleContext);
  const field = fields[name];
  const [draft, setDraft] = useState<unknown>(children.props.defaultValue);
  if (!field?.configured || children.props.disabled || children.props.readOnly) return children;
  const rule = field.configured;
  const props = children.props;
  const value = 'value' in props ? props.value : draft;
  const emit = (next: unknown) => {
    setDraft(next);
    props.onChange?.(valueMode === 'event' ? { target: { value: next } } : next);
  };
  if (rule.type === 'ENUM') return <Select style={{ width: '100%', ...props.style }} disabled={props.disabled}
    value={value == null || value === '' ? undefined : field.storage === 'INTEGER' ? Number(value) : String(value)}
    showClear={!rule.required} filter optionList={rule.options.map(option => ({
      value: field.storage === 'INTEGER' ? Number(option.value) : option.value, label: option.value,
    }))} onChange={emit} placeholder={rule.required ? '请选择（必填）' : '请选择'} />;
  if (rule.type === 'AMOUNT' && field.storage === 'TEXT') return <InputNumber style={{ width: '100%', ...props.style }}
    value={value == null || value === '' ? undefined : Number(value)} precision={field.scale}
    onChange={next => emit(next == null || next === '' ? '' : String(next))} />;
  if (rule.type === 'DATE' && field.storage === 'TEXT') return <DatePicker style={{ width: '100%', ...props.style }}
    type={field.format.includes('H') ? 'dateTime' : 'date'} format={fieldDateFormat(field)}
    disabledDate={props.disabledDate ? (date?: Date) => date ? props.disabledDate(dayjs(date)) : false : undefined}
    value={value ? dayjs(String(value)).toDate() : undefined}
    onChange={next => emit(next ? dayjs(next as Date).format(fieldDateFormat(field)) : '')} />;
  if (rule.type === 'NONE' && field.type === 'ENUM' && field.storage === 'TEXT') return <Input style={{ width: '100%', ...props.style }}
    value={value == null ? '' : String(value)} maxLength={field.length || undefined} onChange={emit} />;
  return children;
}

export function useRefreshFieldRules(open: boolean) {
  const { refresh } = useContext(FieldRuleContext);
  const previous = useRef(false);
  useEffect(() => {
    if (open && !previous.current) void refresh();
    previous.current = open;
  }, [open, refresh]);
}

export function RuleFilter({ name, children, api: sourceApi }: { name: string; children: React.ReactElement<any>; api?: string }) {
  const { fields, api } = useContext(FieldRuleContext);
  const field = fields[name];
  // Nested RuleFilter already applies the effective options and filter behavior.
  if (children.type === RuleFilter) return children;
  const options = field?.configured?.type === 'ENUM'
    ? field.configured.options.map(option => ({ value: option.value, label: option.value })) : undefined;
  const previewFields = ['customerName', 'productMode', 'productModule', 'productSolution', 'productName'];
  const isText = field?.configured ? field.configured.type === 'NONE' && field.storage === 'TEXT'
    && (field.type === 'ENUM' || !children.props.optionList || previewFields.includes(name))
    : field?.storage === 'TEXT' && field.type !== 'ENUM' && (!children.props.optionList || previewFields.includes(name));
  return <ListFilterControl name={name} api={sourceApi || api} text={isText || (!field && (!children.props.optionList || previewFields.includes(name)))} optionList={options}>{children}</ListFilterControl>;
}
