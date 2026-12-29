import React from 'react';

const toFiniteNumber = (value: unknown) => {
  const numericValue = Number(value);
  return Number.isFinite(numericValue) ? numericValue : 0;
};

const RED_LEVELS = [
  { text: '#cf1322', background: '#fff1f0', border: '#ffa39e' },
  { text: '#cf1322', background: '#ffccc7', border: '#ff7875' },
  { text: '#a8071a', background: '#ffa39e', border: '#ff4d4f' },
  { text: '#820014', background: '#ff7875', border: '#f5222d' },
  { text: '#ffffff', background: '#f5222d', border: '#cf1322' },
  { text: '#ffffff', background: '#cf1322', border: '#820014' },
];

const GREEN_LEVELS = [
  { text: '#237804', background: '#f6ffed', border: '#b7eb8f' },
  { text: '#237804', background: '#d9f7be', border: '#95de64' },
  { text: '#237804', background: '#b7eb8f', border: '#73d13d' },
  { text: '#135200', background: '#95de64', border: '#52c41a' },
  { text: '#ffffff', background: '#52c41a', border: '#389e0d' },
  { text: '#ffffff', background: '#389e0d', border: '#237804' },
];

const pickNegativeLevel = (delta: number) => {
  const index = Math.min(Math.abs(delta), RED_LEVELS.length) - 1;
  return RED_LEVELS[Math.max(index, 0)];
};

const pickPositiveLevel = (delta: number) => {
  const index = Math.min(delta, GREEN_LEVELS.length - 1);
  return GREEN_LEVELS[Math.max(index, 0)];
};

const buildCompletionTagStyle = (expected: number, actual: number): React.CSSProperties => {
  const delta = actual - expected;
  const palette = delta < 0 ? pickNegativeLevel(delta) : pickPositiveLevel(delta);
  return {
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    minWidth: 60,
    height: 28,
    padding: '0 12px',
    borderRadius: 4,
    boxSizing: 'border-box',
    textAlign: 'center',
    fontVariantNumeric: 'tabular-nums',
    fontWeight: 600,
    lineHeight: 1,
    color: palette.text,
    backgroundColor: palette.background,
    border: `1px solid ${palette.border}`,
  };
};

export const renderCompletionCountTag = (freq: unknown, done: unknown) => {
  const expected = toFiniteNumber(freq);
  if (expected <= 0) {
    return <span style={{ color: '#999' }}>-</span>;
  }

  const actual = toFiniteNumber(done);
  return (
    <span data-crm-number-badge style={buildCompletionTagStyle(expected, actual)}>
      {actual}
    </span>
  );
};
