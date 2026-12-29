import React, { useEffect, useRef, useState } from 'react';
import { AutoComplete, Select } from '@douyinfe/semi-ui';
import { AutoComplete as SearchAutoComplete } from 'antd';
import request from '../utils/request';
import { ALL_FILTER_VALUE, filterValues, selectedFilterValues } from '../utils/listFilters';

/** Suggestions use the module list endpoint, including its server-side role and department checks. */
export default function ListFilterControl({ children, name, api, optionList, text = false, loadSuggestions, ...controlled }: {
  children: React.ReactElement<any>; name: string; api?: string; optionList?: any[]; text?: boolean;
  loadSuggestions?: (keyword: string, signal: AbortSignal, name: string) => Promise<string[]>;
  value?: unknown; onChange?: (value: any) => void;
}) {
  const props = { ...children.props, ...controlled };
  const [options, setOptions] = useState<string[]>([]);
  const [loading, setLoading] = useState(false);
  const [keyword, setKeyword] = useState('');
  const sequence = useRef(0);
  useEffect(() => {
    const id = ++sequence.current;
    setOptions([]);
    if ((!api && !loadSuggestions) || !text || !keyword.trim() || props.disabled) { setLoading(false); return; }
    const controller = new AbortController();
    const timer = setTimeout(() => {
      setLoading(true);
      // ponytail: preview up to 50 matching rows; use a distinct-value endpoint if duplicate-heavy data outgrows this.
      const search = loadSuggestions ? loadSuggestions(keyword.trim(), controller.signal, name) : request.get<any, { rows: Record<string, any>[] }>(/\/(myTasks|ledger)$/.test(api!) ? api! : `${api}/list`, {
        params: { pageNum: 1, pageSize: 50, 'params[dataScope]': 'all', textSearch: JSON.stringify({ [name]: [keyword.trim()] }),
          ...(api?.startsWith('/crm/dispatch/') ? { source: '新签' } : {}) },
        signal: controller.signal,
      }).then(result => {
        const fields = name === 'keyword' ? ['customerName', 'responsible', 'taskName', 'productMode']
          : api === '/crm/mojiadi' && ['customerName', 'productName'].includes(name)
            ? name === 'customerName' ? ['beforeCustomerName', 'afterCustomerName'] : ['beforeProductName', 'afterProductName'] : [name];
        return (result.rows || []).flatMap(row => fields.map(field => String(row[field] ?? '')));
      });
      search.then(values => {
        if (sequence.current === id) setOptions([...new Set(values.filter(value => value && value.toLocaleLowerCase().includes(keyword.trim().toLocaleLowerCase())))]);
      }).catch(() => {}).finally(() => { if (sequence.current === id) setLoading(false); });
    }, 250);
    return () => { clearTimeout(timer); controller.abort(); sequence.current++; };
  }, [api, name, text, keyword, props.disabled, loadSuggestions]);

  if (text && (api || loadSuggestions) && props.onSearch) return <SearchAutoComplete style={{ width: '100%', ...props.style }}
    options={options.map(value => ({ value }))} onSearch={setKeyword} onSelect={value => props.onSearch(value)}>{children}</SearchAutoComplete>;
  if (text && (api || loadSuggestions)) return <AutoComplete style={{ width: '100%', ...props.style }} disabled={props.disabled}
    showClear value={Array.isArray(props.value) ? props.value[0] || '' : props.value || ''} placeholder={props.placeholder || '输入文字预览'} loading={loading}
    data={options} onSearch={setKeyword} onChange={value => {
      const next = String(value ?? '');
      setKeyword(next); props.onChange?.(props.multiple || props.mode === 'multiple' ? next ? [next] : [] : next);
    }} />;
  const choices = optionList ?? props.optionList ?? props.options;
  if (!choices) return children;
  const values = filterValues(props.value);
  const selectable = choices.filter((o: any) => o.value !== '' && o.value != null && o.value !== ALL_FILTER_VALUE)
    .map((o: any) => ({ ...o, value: String(o.value) }));
  const focusField = ({ '/crm/contract': 'focus', '/crm/contractAnomaly': 'focus', '/crm/invoice': 'focus', '/crm/invoiceAnomaly': 'focus', '/crm/payment': 'focus', '/crm/paymentAnomaly': 'focus',
    '/crm/customerServiceDone': 'focus', '/crm/projectHandover': 'adjustType', '/crm/mojiadi': 'focusType', '/crm/issue': 'issueStatus' } as Record<string, string>)[api || ''];
  const completed = name === focusField ? selectable.filter((option: any) => (api === '/crm/issue' ? ['关闭'] : ['已完成', '历史完成']).includes(option.value)).map((option: any) => option.label) : [];
  return <Select {...props} children={undefined} multiple filter showClear maxTagCount={Math.max(1, selectable.length, values.length)} ellipsisTrigger expandRestTagsOnClick={false} placeholder={completed.length ? `默认不含${completed.join('、')}` : '全部'}
    value={values} optionList={[{ value: ALL_FILTER_VALUE, label: '全部' }, ...selectable]}
    onChange={next => {
      const selected = selectedFilterValues(next, selectable);
      props.onChange?.(props.multiple || props.mode === 'multiple' ? selected : selected.length ? JSON.stringify(selected) : '');
    }} />;
}
