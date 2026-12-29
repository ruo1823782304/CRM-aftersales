/**
 * 统一的时间口径与日期范围标签工具
 * 口径定义：
 *   本周 = 自然周（周一至周日）
 *   双周 = 最近周五之前14天（周五至周四，每周五滚动）
 *   本月 = 自然月
 *   本年 = 自然年
 * 标签格式：如「本周（6.23-6.29）」，消除歧义。
 */

/** 格式化为 M.D，如 6.23 */
function md(d: Date): string {
  return `${d.getMonth() + 1}.${d.getDate()}`;
}

/** 格式化为 YYYY.M.D，如 2026.6.22 */
function ymd(d: Date): string {
  return `${d.getFullYear()}.${d.getMonth() + 1}.${d.getDate()}`;
}

/** 本周一（自然周，周一为周首） */
function mondayOf(now: Date): Date {
  const d = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const day = d.getDay(); // 0=周日,1=周一...
  const diff = day === 0 ? 6 : day - 1; // 距本周一的天数
  d.setDate(d.getDate() - diff);
  return d;
}

/** 本周日期范围，如「6.23-6.29」 */
export function getWeekRange(now: Date = new Date()): string {
  const mon = mondayOf(now);
  const sun = new Date(mon);
  sun.setDate(mon.getDate() + 6);
  return `${md(mon)}-${md(sun)}`;
}

/** 双周与首页共用周五口径，如 2026-12-14 取「2026.11.27-2026.12.10」。 */
export function getBiWeekRange(now: Date = new Date()): string {
  return getDashboardBiWeekRange(now);
}

/** 首页双周：最近周五之前14天，周五切换；2026-12-14 取 11.27-12.10。 */
export function getDashboardBiWeekRange(now: Date = new Date()): string {
  const friday = new Date(`${new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(now)}T00:00:00`);
  friday.setDate(friday.getDate() - (friday.getDay() + 2) % 7);
  const start = new Date(friday);
  start.setDate(start.getDate() - 14);
  const end = new Date(friday);
  end.setDate(end.getDate() - 1);
  return `${ymd(start)}-${ymd(end)}`;
}

/** 本月日期范围，如「6.1-6.30」 */
export function getMonthRange(now: Date = new Date()): string {
  const first = new Date(now.getFullYear(), now.getMonth(), 1);
  const last = new Date(now.getFullYear(), now.getMonth() + 1, 0);
  return `${md(first)}-${md(last)}`;
}

/** 本年标签，如「2026年」 */
export function getYearLabel(now: Date = new Date()): string {
  return `${now.getFullYear()}年`;
}

/** 判断某日期是否落在最近周五之前14天内，含首尾两天。 */
export function isInBiWeek(date: Date, now: Date = new Date()): boolean {
  const friday = new Date(`${new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(now)}T00:00:00`);
  friday.setDate(friday.getDate() - (friday.getDay() + 2) % 7);
  const start = new Date(friday);
  start.setDate(start.getDate() - 14);
  return date >= start && date < friday;
}

/** 上周五（相对今天）：本周一往前推 3 天 = 上一周的周五，如今天 6.29(周一) → 6.26 */
export function lastFridayOf(now: Date): Date {
  const mon = mondayOf(now);
  const fri = new Date(mon);
  fri.setDate(mon.getDate() - 3);
  return fri;
}

/** 去年同期截止日：去年(now.year-1)的「上周五同月日」，如今天 2026-06-29 → 2025-06-26 */
export function getLastYearSamePeriodEnd(now: Date = new Date()): Date {
  const fri = lastFridayOf(now);
  return new Date(now.getFullYear() - 1, fri.getMonth(), fri.getDate());
}

/** 去年同期列标签，如「2025年同期（2025.1.1-2025.6.26）」 */
export function getLastYearSamePeriodLabel(now: Date = new Date()): string {
  const end = getLastYearSamePeriodEnd(now);
  const y = now.getFullYear() - 1;
  return `${y}年同期（${y}.1.1-${md(end)}）`;
}

/** 首页看板去年同期截止日：去年与今天相同月日；闰年 2.29 对应非闰年 2.28。 */
export function getDashboardLastYearSamePeriodEnd(now: Date = new Date()): Date {
  const y = now.getFullYear() - 1;
  const lastDay = new Date(y, now.getMonth() + 1, 0).getDate();
  return new Date(y, now.getMonth(), Math.min(now.getDate(), lastDay));
}

/** 首页看板专用同期列标签，不影响“已完成分析”截止上周五的既有口径。 */
export function getDashboardLastYearSamePeriodLabel(now: Date = new Date()): string {
  const end = getDashboardLastYearSamePeriodEnd(now);
  const y = now.getFullYear() - 1;
  return `${y}年同期（${y}.1.1-${md(end)}）`;
}

/** 判断日期是否落在「去年同期」[去年1.1 ~ 去年上周五同月日] 内 */
export function isInLastYearSamePeriod(date: Date, now: Date = new Date()): boolean {
  if (date.getFullYear() !== now.getFullYear() - 1) return false;
  const end = getLastYearSamePeriodEnd(now);
  end.setHours(23, 59, 59, 999);
  return date <= end;
}
