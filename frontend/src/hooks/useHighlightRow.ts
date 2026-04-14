import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';

/* 注入高亮样式（仅注入一次） */
const STYLE_ID = 'highlight-row-style';
if (typeof document !== 'undefined' && !document.getElementById(STYLE_ID)) {
  const style = document.createElement('style');
  style.id = STYLE_ID;
  style.textContent = `
    .highlight-row td { background: #fff7e6 !important; }
    .highlight-row td { animation: highlightFade 3s ease-out forwards; }
    @keyframes highlightFade { from { background: #ffe58f !important; } to { background: transparent !important; } }
  `;
  document.head.appendChild(style);
}

/**
 * 从待办页面跳转过来时，高亮并滚动到指定行。
 * 用法：
 *   const { rowClassName } = useHighlightRow();
 *   <Table rowClassName={rowClassName} ... />
 */
export function useHighlightRow() {
  const [searchParams, setSearchParams] = useSearchParams();
  const raw = searchParams.get('highlightId');
  const [highlightId] = useState<number | null>(raw ? Number(raw) : null);

  useEffect(() => {
    if (!highlightId) return;
    // 等表格渲染后滚动到目标行
    const timer = setTimeout(() => {
      const row = document.querySelector('.highlight-row');
      if (row) {
        row.scrollIntoView({ behavior: 'smooth', block: 'center' });
      }
      // 清除 URL 参数，避免刷新后重复高亮
      searchParams.delete('highlightId');
      setSearchParams(searchParams, { replace: true });
    }, 500);
    return () => clearTimeout(timer);
  }, [highlightId]);

  const rowClassName = (record: any) =>
    record.id === highlightId ? 'highlight-row' : '';

  return { highlightId, rowClassName };
}
