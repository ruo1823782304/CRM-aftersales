import React, { createContext, useContext, useEffect, useMemo, useState } from 'react';
import dayjs from 'dayjs';
import { EXPECTED_DATE_FIELDS, isPastBusinessDate } from '../utils/businessDates';
import type { Dayjs } from 'dayjs';
import { watchWeeklyRequiredFields } from '../api/fieldMaintenance';
import { FieldRuleContext, RuleField, configuredFieldError, useRefreshFieldRules } from '../contexts/FieldRuleContext';
import {
  Button as SemiButton,
  Card,
  DatePicker as SemiDatePicker,
  Descriptions as SemiDescriptions,
  Input as SemiInput,
  InputNumber,
  Modal as SemiModal,
  Select as SemiSelect,
  Space as SemiSpace,
  Table as SemiTable,
  Tabs as SemiTabs,
  Tag as SemiTag,
  TextArea as SemiTextArea,
  Toast,
  Tooltip as SemiTooltip,
  TreeSelect as SemiTreeSelect,
} from '@douyinfe/semi-ui';

type Listener = () => void;
type FieldRule = { required?: boolean; message?: string };
type FieldMeta = { label?: React.ReactNode; rules?: FieldRule[]; validate?: (value: unknown) => string | undefined };
type FormValues = Record<string, any>;

type CompatColumn<T extends Record<string, any> = any> = {
  title?: React.ReactNode;
  dataIndex?: string | number | Array<string | number>;
  key?: React.Key;
  width?: number | string;
  fixed?: 'left' | 'right' | boolean;
  align?: 'left' | 'right' | 'center';
  ellipsis?: boolean;
  render?: (value: any, record: T, index: number) => React.ReactNode;
  sorter?: (a: T, b: T) => number;
  onHeaderCell?: (column: CompatColumn<T>) => Record<string, any>;
  children?: CompatColumn<T>[];
  [key: string]: any;
};

export type ColumnsType<T extends Record<string, any> = any> = CompatColumn<T>[];

type CompatFormInstance = {
  resetFields: () => void;
  getFieldValue: (name: string) => any;
  setFieldValue: (name: string, value: any) => void;
  setFieldsValue: (values: FormValues) => void;
  getFieldsValue: () => FormValues;
  validateFields: () => Promise<FormValues>;
  __getValue: (name: string) => any;
  __setValue: (name: string, value: any) => void;
  __registerField: (name: string, meta: FieldMeta) => () => void;
  __subscribe: (listener: Listener) => () => void;
};

const normalizeButtonProps = (props: any = {}) => {
  const { danger, type, htmlType, ...rest } = props;
  const next: any = { ...rest };

  if (danger) {
    next.type = 'danger';
    next.theme = type === 'link' ? 'borderless' : 'solid';
  } else if (type === 'primary') {
    next.type = 'primary';
    next.theme = 'solid';
  } else if (type === 'link') {
    next.type = 'primary';
    next.theme = 'borderless';
  } else {
    next.type = type || 'secondary';
    next.theme = rest.theme || 'light';
  }

  if (htmlType) next.htmlType = htmlType;
  return next;
};

export const Button = React.forwardRef<any, any>((props, ref) => (
  <SemiButton ref={ref} {...normalizeButtonProps(props)} />
));
Button.displayName = 'SemiCompatButton';

const isEmptyValue = (value: any) =>
  value == null || value === '' || (Array.isArray(value) && value.length === 0);

const createFormInstance = (): CompatFormInstance => {
  let values: FormValues = {};
  const fields = new Map<string, FieldMeta>();
  const listeners = new Set<Listener>();

  const notify = () => listeners.forEach((listener) => listener());

  return {
    resetFields: () => {
      values = {};
      notify();
    },
    getFieldValue: (name) => values[name],
    setFieldValue: (name, value) => {
      values = { ...values, [name]: value };
      notify();
    },
    setFieldsValue: (nextValues) => {
      values = { ...values, ...nextValues };
      notify();
    },
    getFieldsValue: () => ({ ...values }),
    validateFields: async () => {
      for (const [name, meta] of fields.entries()) {
        const requiredRule = meta.rules?.find((rule) => rule.required);
        if (requiredRule && isEmptyValue(values[name])) {
          const message = requiredRule.message || `请填写${meta.label || name}`;
          Toast.warning(message);
          throw { [name]: message };
        }
        const configuredError = meta.validate?.(values[name]);
        if (configuredError) { Toast.warning(configuredError); throw { [name]: configuredError }; }
      }
      return { ...values };
    },
    __getValue: (name) => values[name],
    __setValue: (name, value) => {
      values = { ...values, [name]: value };
      notify();
    },
    __registerField: (name, meta) => {
      fields.set(name, meta);
      return () => fields.delete(name);
    },
    __subscribe: (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
};

const FormContext = createContext<CompatFormInstance | null>(null);
const WeeklyRequiredContext = createContext<Set<string>>(new Set());

const extractValue = (args: any[]) => {
  const [first] = args;
  if (first && typeof first === 'object' && 'target' in first) return first.target?.value;
  return first;
};

function FormComponent({ form, record, children, style, className, onSubmit, ...rest }: any) {
  const fallbackForm = useMemo(() => createFormInstance(), []);
  const formInstance = form || fallbackForm;
  const { tableKey } = useContext(FieldRuleContext);
  const [weeklyRequired, setWeeklyRequired] = useState<Set<string>>(new Set());
  const recordKey = JSON.stringify(record);
  useEffect(() => watchWeeklyRequiredFields(tableKey, formInstance, record, setWeeklyRequired), [tableKey, formInstance, recordKey]);

  return (
    <form
      {...rest}
      className={className}
      style={style}
      onSubmit={(event) => {
        event.preventDefault();
        onSubmit?.(event);
      }}
    >
      <FormContext.Provider value={formInstance}><WeeklyRequiredContext.Provider value={weeklyRequired}>{children}</WeeklyRequiredContext.Provider></FormContext.Provider>
    </form>
  );
}

function FormItem({ name, label, rules, children, style }: any) {
  const form = useContext(FormContext);
  const { fields } = useContext(FieldRuleContext);
  const field = fields[name];
  const weeklyRequired = useContext(WeeklyRequiredContext);
  const [, forceUpdate] = useState(0);
  const readOnly = React.isValidElement(children) && !!((children.props as any).disabled || (children.props as any).readOnly || (children.props as any).readonly);
  const required = !readOnly && (weeklyRequired.has(name) || (field?.configured?.required ?? rules?.some((rule: any) =>
    (typeof rule === 'function' && form ? rule(form) : typeof rule === 'object' ? rule : undefined)?.required)));
  const value = form && name ? form.__getValue(name) : React.isValidElement(children) ? (children.props as any).value : undefined;
  const expectedDate = EXPECTED_DATE_FIELDS.has(name) && !readOnly;
  const empty = isEmptyValue(value) || typeof value === 'string' && !value.trim();

  useEffect(() => {
    if (!form || !name) return undefined;
    const validate = (value: unknown) => expectedDate && isPastBusinessDate(value)
      ? `${field?.label ?? label}不能早于当天（当天可选）` : field?.configured ? configuredFieldError(field, value) : undefined;
    if (!field?.configured) return form.__registerField(name, { label, rules, validate });
    const maintainedRules = (rules || []).map((rule: any) => rule && typeof rule === 'object' && 'required' in rule
      ? { ...rule, required: field.configured!.required } : rule);
    return form.__registerField(name, {
      label, rules: [...maintainedRules, { required: field.configured.required }],
      validate,
    });
  }, [form, label, name, rules, field, expectedDate]);

  useEffect(() => {
    if (!form) return undefined;
    return form.__subscribe(() => forceUpdate((value) => value + 1));
  }, [form]);

  const child = React.isValidElement(children) && ((form && name) || readOnly)
    ? React.cloneElement(children as React.ReactElement<any>, {
      ...(form && name ? {
        value: form.__getValue(name),
        'aria-required': required || undefined,
        onChange: (...args: any[]) => {
          form.__setValue(name, extractValue(args));
          (children as React.ReactElement<any>).props.onChange?.(...args);
        },
      } : {}),
      ...(expectedDate ? { disabledDate: (current: Dayjs) => isPastBusinessDate(current) || !!(children.props as any).disabledDate?.(current) } : {}),
      ...(readOnly ? { disabled: true } : {}),
    })
    : children;

  return (
    <div className="semi-compat-form-item" data-required={required ? 'true' : undefined} data-empty={empty ? 'true' : undefined} data-readonly={readOnly ? 'true' : undefined} style={style}>
      {label && <div className="semi-compat-form-label">{required && <span className="crm-form-required" aria-hidden="true">* </span>}{field?.label ?? label}</div>}
      {field?.configured && React.isValidElement(child) ? <RuleField name={name}>{child as React.ReactElement<any>}</RuleField> : child}
    </div>
  );
}

export const Form = Object.assign(FormComponent, {
  Item: FormItem,
  useForm: () => [useMemo(() => createFormInstance(), [])],
});

const toInputEvent = (value: string, event?: any) => {
  if (event?.target) return event;
  return { target: { value } };
};

type CompatInputProps = Record<string, any> & {
  allowClear?: boolean;
  onChange?: (event: any) => void;
};

function InputComponent({ onChange, allowClear, ...rest }: CompatInputProps, ref: React.Ref<any>) {
  return (
    <SemiInput
      ref={ref}
      showClear={allowClear || rest.showClear}
      {...rest}
      onChange={(value, event) => onChange?.(toInputEvent(value, event))}
    />
  );
}

function TextAreaComponent({ onChange, allowClear, showCount, showCounter, maxLength, maxCount, ...rest }: CompatInputProps, ref: React.Ref<any>) {
  return (
    <SemiTextArea
      ref={ref}
      showClear={allowClear || rest.showClear}
      showCounter={showCounter ?? showCount}
      maxCount={maxCount ?? maxLength}
      {...rest}
      onChange={(value, event) => onChange?.(toInputEvent(value, event))}
    />
  );
}

type CompatInputComponent = React.ForwardRefExoticComponent<
  CompatInputProps & React.RefAttributes<any>
> & {
  TextArea: React.ForwardRefExoticComponent<CompatInputProps & React.RefAttributes<any>>;
};

export const Input = Object.assign(React.forwardRef(InputComponent), {
  TextArea: React.forwardRef(TextAreaComponent),
}) as CompatInputComponent;

type CompatSelectProps = Record<string, any> & {
  allowClear?: boolean;
  filterOption?: (input: any, option: any) => boolean;
  mode?: string;
  showSearch?: boolean;
  onChange?: (value: any, option?: any) => void;
};

type CompatSelectComponent = React.ForwardRefExoticComponent<
  CompatSelectProps & React.RefAttributes<any>
> & {
  Option: React.ComponentType<any>;
  OptGroup: React.ComponentType<any>;
};

export const Select = Object.assign(
  React.forwardRef<any, CompatSelectProps>(({ allowClear, filterOption, mode, showSearch, options, optionList, ...rest }, ref) => (
    <SemiSelect
      ref={ref}
      showClear={allowClear || rest.showClear}
      filter={showSearch || rest.filter || Boolean(filterOption)}
      multiple={mode === 'multiple' || rest.multiple}
      optionList={optionList ?? options}
      {...rest}
    />
  )),
  {
    Option: (SemiSelect as any).Option,
    OptGroup: (SemiSelect as any).OptGroup,
  }
) as CompatSelectComponent;

export const Tooltip = ({ title, children, ...rest }: any) => (
  <SemiTooltip content={title} {...rest}>{children}</SemiTooltip>
);

const normalizeDateValue = (value: any) => {
  if (!value) return value;
  if (dayjs.isDayjs(value)) return value.toDate();
  return value;
};

const normalizeDateChange = (value: any): Dayjs | Dayjs[] | null => {
  if (!value) return null;
  if (Array.isArray(value)) return value.map((item) => dayjs(item));
  return dayjs(value);
};

type CompatDatePickerProps = Record<string, any> & {
  showTime?: boolean;
  value?: any;
  onChange?: (value: any, dateString?: any) => void;
  disabledDate?: (current: Dayjs, info?: any) => boolean;
};

const normalizeDateFormat = (format: any) => typeof format === 'string'
  ? format.replace(/YYYY/g, 'yyyy').replace(/YY/g, 'yy').replace(/DD/g, 'dd')
  : format;

export const DatePicker = React.forwardRef<any, CompatDatePickerProps>(({ showTime, value, onChange, format, disabledDate, ...rest }, ref) => (
  <SemiDatePicker
    ref={ref}
    type={showTime ? 'dateTime' : rest.type}
    value={normalizeDateValue(value)}
    format={normalizeDateFormat(format)}
    {...rest}
    disabledDate={disabledDate
      ? (current?: Date, info?: any) => current ? disabledDate(dayjs(current), info) : false
      : undefined}
    onChange={(date, dateString) => onChange?.(normalizeDateChange(date), dateString)}
  />
));

export const Modal = Object.assign(
  ({ open, visible, destroyOnClose, destroyOnHidden, ...rest }: any) => {
    useRefreshFieldRules(!!(open ?? visible));
    return <SemiModal
      visible={open ?? visible}
      keepDOM={!(destroyOnClose || destroyOnHidden)}
      {...rest}
    />;
  },
  {
    confirm: (props: any) => SemiModal.confirm({
      ...props,
      okButtonProps: normalizeButtonProps(props.okButtonProps),
      cancelButtonProps: normalizeButtonProps(props.cancelButtonProps),
    }),
    info: SemiModal.info,
    success: SemiModal.success,
    error: SemiModal.error,
    warning: SemiModal.warning,
    destroyAll: SemiModal.destroyAll,
  }
);

const appApi = {
  modal: Modal,
  message: {
    success: (content: any) => Toast.success(content),
    warning: (content: any) => Toast.warning(content),
    error: (content: any) => Toast.error(content),
    info: (content: any) => Toast.info(content),
  },
};

export const App = {
  useApp: () => appApi,
};

export const Upload = ({ beforeUpload, children, accept, disabled }: any) => {
  const inputRef = React.useRef<HTMLInputElement>(null);
  return (
    <span
      onClick={() => {
        if (!disabled) inputRef.current?.click();
      }}
    >
      {children}
      <input
        ref={inputRef}
        type="file"
        accept={accept}
        style={{ display: 'none' }}
        onChange={(event) => {
          const file = event.target.files?.[0];
          if (file) beforeUpload?.(file);
          event.target.value = '';
        }}
      />
    </span>
  );
};

const normalizeTreeData = (nodes: any[]): any[] =>
  (nodes || []).map((node) => ({
    ...node,
    label: node.label ?? node.title,
    children: normalizeTreeData(node.children || []),
  }));

export const TreeSelect = Object.assign(
  React.forwardRef<any, any>(({
    allowClear,
    treeCheckable,
    treeData,
    treeDefaultExpandAll,
    showCheckedStrategy,
    leafOnly,
    ...rest
  }, ref) => (
    <SemiTreeSelect
      ref={ref}
      showClear={allowClear || rest.showClear}
      multiple={treeCheckable || rest.multiple}
      defaultExpandAll={treeDefaultExpandAll || rest.defaultExpandAll}
      // Ant 的 showCheckedStrategy=SHOW_CHILD 对应 Semi 的 leafOnly：勾选父节点时只返回叶子节点
      leafOnly={leafOnly ?? showCheckedStrategy === 'SHOW_CHILD'}
      treeData={normalizeTreeData(treeData || [])}
      {...rest}
    />
  )),
  { SHOW_CHILD: 'SHOW_CHILD' }
);

export const Descriptions = Object.assign(
  ({ bordered: _bordered, ...rest }: any) => <SemiDescriptions {...rest} />,
  {
    Item: ({ label, children, ...rest }: any) => (
      <SemiDescriptions.Item itemKey={label} {...rest}>{children}</SemiDescriptions.Item>
    ),
  }
);

export const Tabs = Object.assign(
  ({ items, ...rest }: any) => {
    if (!items) return <SemiTabs {...rest} />;
    return (
      <SemiTabs
        {...rest}
        tabList={items.map((item: any) => ({ itemKey: item.key, tab: item.label, disabled: item.disabled }))}
      >
        {items.map((item: any) => (
          <SemiTabs.TabPane itemKey={item.key} key={item.key}>
            {item.children}
          </SemiTabs.TabPane>
        ))}
      </SemiTabs>
    );
  },
  { TabPane: SemiTabs.TabPane }
);

export const Space = ({ direction, size, wrap, style, children, ...rest }: any) => {
  const gap = size === 'small' ? 8 : size === 'large' ? 24 : 16;
  return (
    <SemiSpace
      {...rest}
      style={{
        display: 'flex',
        flexDirection: direction === 'vertical' ? 'column' : 'row',
        flexWrap: wrap ? 'wrap' : undefined,
        gap,
        ...style,
      }}
    >
      {children}
    </SemiSpace>
  );
};

export const Tag = (props: any) => <SemiTag {...props} />;
export const Table = SemiTable as unknown as React.ComponentType<any>;

export { Card, InputNumber };
