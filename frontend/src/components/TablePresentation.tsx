import { useEffect } from 'react';

const tables = '.ant-table table, table.semi-table, table.split-freeze-pane-table, table.ai-agent-report-table';
const numberText = /^\s*[↑↓↗↘]?\s*[+−-]?\s*(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?(?:\s*(?:%|元|万元|个|条|份|笔|次|天))?\s*$/;
const emptyText = /^\s*[-—–]?\s*$/;

// Measure rendered text, including bold totals, without changing React's cell contents.
function textWidth(cell: HTMLTableCellElement, prefixOnly = false) {
  const walker = document.createTreeWalker(cell, NodeFilter.SHOW_TEXT);
  const range = document.createRange();
  let width = 0;
  let node: Node | null;
  while ((node = walker.nextNode())) {
    const text = node.textContent || '';
    const digit = text.search(/\d/);
    range.selectNodeContents(node);
    if (prefixOnly && digit >= 0) range.setEnd(node, digit);
    width += range.getBoundingClientRect().width;
    if (prefixOnly && digit >= 0) break;
  }
  return width;
}

export function alignTableNumbers(table: HTMLTableElement) {
  if (!table.clientWidth) return;
  const columns: HTMLTableCellElement[][] = [];
  // Keep logical column positions through merged category and summary cells.
  for (const section of [...Array.from(table.tBodies), ...(table.tFoot ? [table.tFoot] : [])]) {
    const occupied: number[] = [];
    Array.from(section.rows).forEach((row, rowIndex) => {
      if (!row.clientHeight) return;
      let index = 0;
      for (const cell of Array.from(row.cells)) {
        cell.removeAttribute('data-crm-number');
        while ((occupied[index] || 0) > rowIndex) index++;
        for (let span = 0; span < cell.colSpan; span++) occupied[index + span] = rowIndex + (cell.rowSpan || section.rows.length - rowIndex);
        if (cell.colSpan === 1) (columns[index] ||= []).push(cell);
        index += cell.colSpan;
      }
    });
  }
  for (const cells of columns) {
    if (!cells) continue;
    const values = cells.filter(cell => !emptyText.test(cell.textContent || ''));
    if (!values.length || values.some(cell => !numberText.test(cell.textContent || '')
      || cell.querySelector('input, select, textarea, [contenteditable], table, [data-crm-number-badge]'))) continue;
    const measured = values.map(cell => ({ cell, width: textWidth(cell), prefix: textWidth(cell, true) }));
    const prefix = Math.max(...measured.map(value => value.prefix));
    const width = prefix + Math.max(...measured.map(value => value.width - value.prefix));
    for (const value of measured) {
      const style = getComputedStyle(value.cell);
      const available = value.cell.clientWidth - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight);
      const indent = Math.max(0, (available - width) / 2) + prefix - value.prefix;
      value.cell.setAttribute('data-crm-number', '');
      value.cell.style.setProperty('--crm-number-indent', `${indent}px`);
    }
  }
}

export function observeTablePresentation() {
  let frame = 0;
  const pending = new Set<HTMLTableElement>();
  const observed = new Set<HTMLTableElement>();
  const queue = (table: HTMLTableElement) => {
    pending.add(table);
    if (!frame) frame = requestAnimationFrame(() => {
      frame = 0;
      pending.forEach(item => { if (item.isConnected) alignTableNumbers(item); });
      pending.clear();
    });
  };
  const resize = new ResizeObserver(entries => entries.forEach(entry => queue(entry.target as HTMLTableElement)));
  const discover = () => {
    observed.forEach(table => {
      if (!table.isConnected) { resize.unobserve(table); observed.delete(table); }
    });
    document.querySelectorAll<HTMLTableElement>(tables).forEach(table => {
      if (!observed.has(table)) { observed.add(table); resize.observe(table); queue(table); }
    });
  };
  const mutations = new MutationObserver(entries => {
    discover();
    entries.forEach(entry => {
      if (entry.type === 'attributes' && entry.attributeName === 'style'
        && entry.target instanceof Element && entry.target.hasAttribute('data-crm-number')) return;
      const element = entry.target instanceof Element ? entry.target : entry.target.parentElement;
      const table = element?.closest<HTMLTableElement>(tables);
      if (table) queue(table);
    });
  });
  // Observe column resizing and tab changes, but ignore our own numeric-cell style writes.
  mutations.observe(document.body, { childList: true, characterData: true, subtree: true,
    attributes: true, attributeFilter: ['class', 'style', 'colspan', 'rowspan'] });
  const refresh = () => observed.forEach(queue);
  document.fonts.addEventListener('loadingdone', refresh);
  discover();
  return () => {
    cancelAnimationFrame(frame);
    mutations.disconnect();
    resize.disconnect();
    document.fonts.removeEventListener('loadingdone', refresh);
  };
}

export default function TablePresentation() {
  useEffect(observeTablePresentation, []);
  return null;
}
