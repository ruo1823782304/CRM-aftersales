import React, { useEffect, useState } from 'react';

type ImeSafeTextareaProps = {
  value?: string;
  onChange?: (value: string) => void;
  rows?: number;
  maxLength?: number;
  placeholder?: string;
  style?: React.CSSProperties;
};

const baseStyle: React.CSSProperties = {
  width: '100%',
  minWidth: 0,
  padding: '6px 8px',
  border: '1px solid #d0d7de',
  borderRadius: 6,
  boxSizing: 'border-box',
  resize: 'vertical',
  lineHeight: 1.5,
  fontSize: 13,
  fontFamily: 'inherit',
  color: 'inherit',
  background: '#fff',
};

export default function ImeSafeTextarea({
  value = '',
  onChange,
  rows = 2,
  maxLength,
  placeholder,
  style,
}: ImeSafeTextareaProps) {
  const [draftValue, setDraftValue] = useState(value);
  const [isComposing, setIsComposing] = useState(false);

  useEffect(() => {
    if (!isComposing) {
      setDraftValue(value);
    }
  }, [isComposing, value]);

  return (
    <textarea
      rows={rows}
      maxLength={maxLength}
      value={draftValue}
      placeholder={placeholder}
      style={{ ...baseStyle, ...style }}
      onChange={(event) => {
        const nextValue = event.target.value;
        setDraftValue(nextValue);
        if (!isComposing) {
          onChange?.(nextValue);
        }
      }}
      onCompositionStart={() => setIsComposing(true)}
      onCompositionEnd={(event) => {
        const nextValue = event.currentTarget.value;
        setIsComposing(false);
        setDraftValue(nextValue);
        onChange?.(nextValue);
      }}
    />
  );
}
