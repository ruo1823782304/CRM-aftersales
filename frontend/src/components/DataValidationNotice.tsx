import { useCallback, useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Button } from '@douyinfe/semi-ui';
import { CloseOutlined, PushpinOutlined, PushpinFilled, DownOutlined, UpOutlined, ExclamationCircleFilled } from '@ant-design/icons';
import { clearValidationNotice, exportValidationNotice, VALIDATION_NOTICE_EVENT, type ValidationNotice } from '../utils/dataValidationNotice';
import './DataValidationNotice.css';

export default function DataValidationNotice() {
  const [notice, setNotice] = useState<ValidationNotice | null>(null);
  const [pinned, setPinned] = useState(false);
  const [expanded, setExpanded] = useState(false);
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [position, setPosition] = useState<{ left: number; top: number } | null>(null);
  const panel = useRef<HTMLElement>(null);
  const drag = useRef<{ id: number; x: number; y: number; left: number; top: number } | null>(null);
  const dismiss = useCallback(() => {
    setNotice(null); setPinned(false); setExpanded(false); setPosition(null); setHovered(false); setFocused(false);
  }, []);

  useEffect(() => {
    const receive = (event: Event) => {
      setNotice((event as CustomEvent<ValidationNotice | null>).detail);
      setExpanded(false);
      // 同页重新校验时更新固定提示，保留固定状态和位置。
      if (!(event as CustomEvent).detail) {
        setPinned(false); setPosition(null); setHovered(false); setFocused(false);
      }
    };
    window.addEventListener(VALIDATION_NOTICE_EVENT, receive);
    return () => { window.removeEventListener(VALIDATION_NOTICE_EVENT, receive); clearValidationNotice(); };
  }, []);

  useEffect(() => {
    if (!notice || pinned || hovered || focused || confirming) return;
    const timer = window.setTimeout(dismiss, 3000);
    return () => window.clearTimeout(timer);
  }, [notice, pinned, hovered, focused, confirming, dismiss]);

  const move = (left: number, top: number) => {
    const rect = panel.current?.getBoundingClientRect();
    if (!rect) return;
    setPosition({ left: Math.max(8, Math.min(left, window.innerWidth - rect.width - 8)),
      top: Math.max(8, Math.min(top, window.innerHeight - rect.height - 8)) });
  };
  useEffect(() => {
    if (!notice) return;
    const fit = () => { const rect = panel.current?.getBoundingClientRect(); if (rect && position) move(rect.left, rect.top); };
    window.addEventListener('resize', fit);
    const observer = new ResizeObserver(fit);
    if (panel.current) observer.observe(panel.current);
    return () => { window.removeEventListener('resize', fit); observer.disconnect(); };
  }, [notice, position?.left, position?.top]);

  if (!notice) return null;
  const rows = expanded ? notice.rows : notice.rows.slice(0, 3);
  return createPortal(
    <section ref={panel} className={`crm-validation-notice${notice.warning ? ' is-warning' : ''}${pinned ? ' is-pinned' : ''}${expanded ? ' is-expanded' : ''}`}
      style={position ? { left: position.left, top: position.top, transform: 'none' } : undefined}
      aria-label="数据校验提示" onMouseEnter={() => setHovered(true)} onMouseLeave={() => setHovered(false)}
      onFocusCapture={event => setFocused((event.target as HTMLElement).matches(':focus-visible'))} onBlurCapture={event => { if (!event.currentTarget.contains(event.relatedTarget)) setFocused(false); }}>
      <header className="crm-validation-notice-header" tabIndex={pinned ? 0 : undefined}
        aria-label={pinned ? '拖动标题移动提示，也可用方向键移动' : undefined}
        onKeyDown={event => {
          if (!pinned || event.target !== event.currentTarget) return;
          const delta = { ArrowLeft: [-16, 0], ArrowRight: [16, 0], ArrowUp: [0, -16], ArrowDown: [0, 16] }[event.key];
          const rect = panel.current?.getBoundingClientRect();
          if (delta && rect) { event.preventDefault(); move(rect.left + delta[0], rect.top + delta[1]); }
        }}
        onPointerDown={event => {
          if (!pinned || event.button !== 0 || (event.target as HTMLElement).closest('button')) return;
          const rect = panel.current!.getBoundingClientRect();
          drag.current = { id: event.pointerId, x: event.clientX, y: event.clientY, left: rect.left, top: rect.top };
          event.currentTarget.setPointerCapture(event.pointerId);
          event.preventDefault();
        }} onPointerMove={event => {
          const start = drag.current;
          if (start?.id === event.pointerId) move(start.left + event.clientX - start.x, start.top + event.clientY - start.y);
        }} onPointerUp={() => { drag.current = null; }} onPointerCancel={() => { drag.current = null; }}>
        <ExclamationCircleFilled className="crm-validation-notice-icon" />
        <strong role="status">{notice.title}</strong>
        <Button size="small" theme="borderless" icon={pinned ? <PushpinFilled /> : <PushpinOutlined />}
          aria-label={pinned ? '取消固定提示' : '固定提示'} title={pinned ? '取消固定，移开鼠标后 3 秒消失' : '固定在本页，可继续编辑并拖动标题移动'}
          aria-pressed={pinned} onClick={() => {
            const rect = panel.current!.getBoundingClientRect();
            setPosition({ left: rect.left, top: rect.top }); setPinned(value => !value);
          }} />
        <Button size="small" theme="borderless" icon={<CloseOutlined />} aria-label="关闭提示" onClick={dismiss} />
      </header>
      <div className="crm-validation-notice-body">
        {notice.description && <p className="crm-validation-notice-description">{notice.description}</p>}
        <ol>{rows.map((row, index) => <li key={index}>
          <strong>{index + 1}. {row.label}</strong>
          <div>{row.issues.join('；')}</div>
        </li>)}</ol>
      </div>
      <footer>
        <span>{pinned ? '已固定 · 拖动标题可移动 · 切换页面自动关闭' : '3 秒后关闭 · 鼠标移入暂停'}</span>
        {notice.rows.length > 3 && <Button size="small" theme="borderless" icon={expanded ? <UpOutlined /> : <DownOutlined />}
          aria-expanded={expanded} onClick={() => setExpanded(value => !value)}>{expanded ? '收起' : `展开（剩余${notice.rows.length - rows.length}条）`}</Button>}
        {notice.exportName && <Button size="small" theme="borderless" onClick={() => exportValidationNotice(notice)}>导出错误明细</Button>}
        {notice.confirm && <Button size="small" theme="solid" type="warning" loading={confirming} onClick={async () => {
          setConfirming(true);
          try { await notice.confirm!(); } catch { /* 请求拦截器显示失败原因，不能误报成功。 */ }
          finally { setConfirming(false); }
        }}>核对后确认提交</Button>}
      </footer>
    </section>, document.body);
}
