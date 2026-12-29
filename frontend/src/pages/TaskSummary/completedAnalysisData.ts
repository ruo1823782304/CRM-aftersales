import { getSheetData, getUploadList } from '../../api/completed';
import { getBiWeekRange, getMonthRange, isInBiWeek, isInLastYearSamePeriod, lastFridayOf } from '../../utils/timeLabels';
import { formatBusinessDate, isBusinessDateField } from '../../utils/businessDates';

// 新签按 sheet 归类的行顺序（与首页看板同口径）
const XINQIAN_SHEETS = ['xinqian_standard', 'xinqian_product', 'xinqian_work_order', 'xinqian_commerce'];
// 各区块固定行顺序（与导出 Excel 一致）：无数据也按此顺序占位，额外大类追加在后
const XINQIAN_ROW_ORDER = ['标准维护', '制度升级', '非专职商务'];
const KAIPIAO_ROW_ORDER = ['标准维护', '制度升级', '非专职商务', '项目尾款'];
const HUIKUAN_ROW_ORDER = ['标准维护', '制度升级', '非专职商务', '项目尾款'];

export const BOSS_SECTIONS = [
  { sheet: 'xinqian', sheets: XINQIAN_SHEETS, title: '已完成新签', unitTitle: '已完成新签【单位：元】', mode: 'xinqian', rowOrder: XINQIAN_ROW_ORDER },
  { sheet: 'kaipiao', title: '已完成开票', unitTitle: '已完成开票【单位：元】', mode: 'category', rowOrder: KAIPIAO_ROW_ORDER },
  { sheet: 'huikuan', title: '已完成回款', unitTitle: '已完成回款【单位：元】', mode: 'category', rowOrder: HUIKUAN_ROW_ORDER },
];

export type BossSection = {
  sheet: string;
  sheets?: string[];
  title: string;
  unitTitle: string;
  mode: string;
  rowOrder?: string[];
};

export type BossRow = {
  key: string;
  category: string;
  thisWeek: number;
  biWeek: number;
  thisMonth: number;
  thisYear: number;
  lastYearSamePeriod: number;
  thisYearSamePeriod: number;
  hasHistory: boolean;
  isSummary?: boolean;
};

export function thisWeekLabelOf(sheet: string) {
  if (sheet === 'kaipiao') return '本周开票';
  if (sheet === 'huikuan') return '本周回款';
  return '本周签署';
}

// 把 createTime（"yyyy-MM-dd HH:mm:ss"）格式化为 M.D，如 6.1
export function formatMonthDay(createTime: any): string {
  const text = String(createTime ?? '').slice(0, 10);
  const [, m, d] = text.split('-');
  return m && d ? `${Number(m)}.${Number(d)}` : '';
}

// 当前数据始终是共享快照；组长导入直接在该快照上按主键增量更新。
export function completedDataSource(uploadInfo: any): string {
  const md = formatMonthDay(uploadInfo?.latestImport?.uploadTime ?? uploadInfo?.createTime);
  const name = uploadInfo?.latestImport?.uploader ?? uploadInfo?.uploaderName ?? '';
  return `数据来源：${md}${name}更新共享已完成数据`;
}

// 加载并合并多个 sheet 的行，给每行打上来源 sheet（__sheet），供按行归类/取值
export async function loadTaggedRows(uploadId: number, sheetTypes: string[], readSheet = getSheetData) {
  const all = await Promise.all(sheetTypes.map(async (sheetType) => {
    const res: any = await readSheet(uploadId, sheetType);
    return (res.data || []).map((row: any) => {
      let parsed: any = {};
      try {
        parsed = row.dataJson ? JSON.parse(row.dataJson) : {};
      } catch {
        parsed = {};
      }
      parsed.__sheet = sheetType;
      parsed.__year = row.params?.businessYear;
      return parsed;
    });
  }));
  return all.flat();
}

export function buildBossRows(section: BossSection, currentRows: any[], lastYearRows: any[], manager: string | string[], customerName: string, now: Date = new Date()) {
  const cutoff = lastFridayOf(now);
  cutoff.setHours(23, 59, 59, 999);
  const hasHistory = lastYearRows.some(row => {
    const date = dateOf(row.__sheet || section.sheet, row);
    return date?.getFullYear() === now.getFullYear() - 1;
  });
  const groups: Record<string, BossRow> = {};
  const ensureRow = (category: string) => {
    groups[category] ||= {
      key: category,
      category,
      thisWeek: 0,
      biWeek: 0,
      thisMonth: 0,
      thisYear: 0,
      lastYearSamePeriod: 0,
      thisYearSamePeriod: 0,
      hasHistory,
    };
    return groups[category];
  };

  // 按区块固定行顺序占位（无数据也显示），额外大类在累加时按出现顺序追加在后
  (section.rowOrder || []).forEach(ensureRow);

  currentRows.forEach(row => {
    const sheet = row.__sheet || section.sheet;
    if (!matchesFilters(sheet, row, manager, customerName)) return;
    const category = categoryOf(section, sheet, row);
    if (!category) return;
    const target = ensureRow(category);
    const amount = amountOf(sheet, row);
    const date = dateOf(sheet, row);
    if ((!row.__year || row.__year === now.getFullYear()) && isThisWeekByNature(sheet, row)) target.thisWeek += amount; // 本周：性质含"本周"
    if (date) {
      if (isInBiWeek(date, now)) target.biWeek += amount;
      if (date.getFullYear() === now.getFullYear() && date.getMonth() === now.getMonth()) target.thisMonth += amount;
      if (date.getFullYear() === now.getFullYear()) {
        target.thisYear += amount;
        if (date <= cutoff) target.thisYearSamePeriod += amount;
      }
    } else if (!row.__year || row.__year === now.getFullYear()) {
      target.thisYear += amount;
    }
  });

  lastYearRows.forEach(row => {
    const sheet = row.__sheet || section.sheet;
    if (!matchesFilters(sheet, row, manager, customerName)) return;
    const date = dateOf(sheet, row);
    // 去年同期：去年年初 ~ 去年「上周五同月日」（相对今天）
    if (!date || !isInLastYearSamePeriod(date, now)) return;
    const category = categoryOf(section, sheet, row);
    if (!category) return;
    ensureRow(category).lastYearSamePeriod += amountOf(sheet, row);
  });

  const rows = Object.values(groups);
  const total = rows.reduce<BossRow>((sum, row) => ({
    key: 'total',
    category: '小计(元)',
    thisWeek: sum.thisWeek + row.thisWeek,
    biWeek: sum.biWeek + row.biWeek,
    thisMonth: sum.thisMonth + row.thisMonth,
    thisYear: sum.thisYear + row.thisYear,
    lastYearSamePeriod: sum.lastYearSamePeriod + row.lastYearSamePeriod,
    thisYearSamePeriod: sum.thisYearSamePeriod + row.thisYearSamePeriod,
    hasHistory,
    isSummary: true,
  }), {
    key: 'total',
    category: '小计(元)',
    thisWeek: 0,
    biWeek: 0,
    thisMonth: 0,
    thisYear: 0,
    lastYearSamePeriod: 0,
    thisYearSamePeriod: 0,
    hasHistory,
    isSummary: true,
  });
  return [...rows, total];
}

function matchesFilters(sheet: string, row: any, manager: string | string[], customerName: string) {
  const customerText = customerName.trim();
  const person = personOf(sheet, row);
  const customer = customerOf(sheet, row);
  return (Array.isArray(manager) ? manager.includes(person) : !manager.trim() || person.includes(manager.trim()))
    && (!customerText || customer.includes(customerText));
}

function categoryOf(section: BossSection, sheet: string, row: any) {
  if (section.mode === 'xinqian') {
    if (sheet === 'xinqian_standard') return '标准维护';
    if (sheet === 'xinqian_product') return '制度升级';
    return '非专职商务'; // xinqian_work_order / xinqian_commerce
  }
  if (sheet === 'kaipiao') return mapCategory(row['开票大类'], section.mode === 'dashboardCategory');
  if (sheet === 'huikuan') return mapCategory(row['回款大类'], section.mode === 'dashboardCategory');
  return section.title.replace(/^已完成/, '');
}

function mapCategory(raw: string | undefined, dashboard = false) {
  if (dashboard) {
    const value = raw?.trim();
    if (value === '文件交换') return '标准维护';
    if (value === '商务款项') return '商务款';
    return ['标准维护', '制度升级', '项目尾款'].includes(value || '') ? value! : `异常分类：${value || '未填写'}`;
  }
  if (!raw) return null;
  return raw === '商务款项' || raw === '文件交换' ? '非专职商务' : raw;
}

function amountOf(sheet: string, row: any) {
  const raw = sheet === 'xinqian_standard'
    ? row['维护金额']
    : sheet === 'kaipiao'
      ? row['开票金额']
      : sheet === 'huikuan'
        ? row['回款金额']
        : row['售卖金额'];
  return Number(String(raw ?? '').replace(/,/g, '')) || 0;
}

function dateOf(sheet: string, row: any) {
  const raw = sheet === 'kaipiao'
    ? row['实开票时间']
    : sheet === 'huikuan'
      ? row['实回款时间']
      : row['合同签署时间'] || row['签署时间'];
  if (!raw) return null;
  const text = String(raw).replace(/\//g, '-').slice(0, 10);
  const date = new Date(`${text}T00:00:00`);
  return Number.isNaN(date.getTime()) ? null : date;
}

function personOf(sheet: string, row: any) {
  if (sheet === 'kaipiao') return String(row['开票责任人'] || '');
  if (sheet === 'huikuan') return String(row['回款责任人'] || '');
  return String(row['客服专员'] || '');
}

function customerOf(sheet: string, row: any) {
  if (sheet === 'xinqian_product' || sheet === 'xinqian_commerce') return String(row['客户名称'] || row['实际客户名称'] || '');
  return String(row['客户名称'] || '');
}

// 本周改为按已完成数据的"性质"字段判定：性质值含"本周"即计入（本周签署/本周开票/本周回款）
// 注意排除"本月签署（非本周）"——它也含子串"本周"（在"非本周"中），不能计入本周
function isThisWeekByNature(sheet: string, row: any) {
  const field = sheet === 'kaipiao' ? '开票性质' : sheet === 'huikuan' ? '回款性质' : '新签性质';
  const nature = String(row[field] ?? '');
  return nature.includes('本周') && !nature.includes('非本周');
}

export type DrillPeriod = 'thisWeek' | 'biWeek' | 'thisMonth' | 'thisYear';

export const completedPeriods = (sheet: string, now: Date = new Date()): { key: DrillPeriod; title: string }[] => [
  { key: 'thisWeek', title: thisWeekLabelOf(sheet) },
  { key: 'biWeek', title: `双周（${getBiWeekRange(now)}）` },
  { key: 'thisMonth', title: `本月（${getMonthRange(now)}）` },
  { key: 'thisYear', title: `本年（${now.getFullYear()}年）` },
];

export async function getCompletedHistoryUpload(now: Date = new Date(), readUploads = getUploadList) {
  const { data } = await readUploads();
  return (data || []).find(item => item.status === `历史导入-${now.getFullYear() - 1}`)
    || (data || []).find(item => !String(item.status || '').startsWith('历史导入-')
      && Number(String(item.updateTime || item.createTime || '').slice(0, 4)) === now.getFullYear() - 1);
}

export function filterCompletedDrillRows(section: BossSection, rows: any[], category: string,
  period: DrillPeriod, manager: string | string[], customerName: string, now: Date = new Date()) {
  return rows.filter(row => {
    const sheet = row.__sheet || section.sheet;
    if (!matchesFilters(sheet, row, manager, customerName)) return false;
    if (categoryOf(section, sheet, row) !== category) return false;
    if (period === 'thisWeek') return (!row.__year || row.__year === now.getFullYear()) && isThisWeekByNature(sheet, row);
    const date = dateOf(sheet, row);
    if (!date) return period === 'thisYear' && (!row.__year || row.__year === now.getFullYear());
    if (period === 'biWeek') return isInBiWeek(date, now);
    if (period === 'thisMonth') return date.getFullYear() === now.getFullYear() && date.getMonth() === now.getMonth();
    return date.getFullYear() === now.getFullYear();
  }).sort((a, b) => (dateOf(b.__sheet || section.sheet, b)?.getTime() ?? -Infinity)
    - (dateOf(a.__sheet || section.sheet, a)?.getTime() ?? -Infinity));
}

export function getCompletedDetailValue(row: Record<string, unknown>, key: string, sheet: string) {
  if (sheet.startsWith('xinqian')) {
    if (key === '客户名称') return row['客户名称'] || row['实际客户名称'];
    if (key === '实际客户名称') return row['实际客户名称'] || row['客户名称'];
    if (key === '签署时间' || key === '合同签署时间') return formatBusinessDate(row['合同签署时间'] || row['签署时间']);
  }
  return isBusinessDateField(key) ? formatBusinessDate(row[key]) : row[key];
}

export function getCompletedDetailColumns(rows: Record<string, unknown>[], sheet: string) {
  // 保留原始字段，指定业务字段前置；兼容新签各模板中的同义表头。
  const keys = Array.from(new Set(rows.flatMap(r => Object.keys(r || {})))).filter(k => k !== '__sheet' && k !== '__year');
  const priority = sheet === 'kaipiao'
    ? ['开票性质', '开票大类', '开票类型', '客户名称', '合同编号', '合同名称', '合同金额', '开票金额', '实开票时间', '开票责任人']
    : sheet === 'huikuan'
      ? ['回款性质', '回款大类', '回款类型', '客户名称', '合同编号', '合同名称', '合同金额', '回款金额', '实回款时间', '回款责任人']
      : ['新签性质', '客户名称', '产品编码', '产品名称', '合同编号', '维护金额', '签署时间', '客户经理'];
  const aliases: Record<string, string> = sheet.startsWith('xinqian')
    ? { 客户名称: '实际客户名称', 签署时间: '合同签署时间', 客户经理: '客服专员' } : {};
  const leading = priority.map(title => ({ title, key: keys.includes(title) ? title : aliases[title] }))
    .filter(column => keys.includes(column.key));
  return [...leading, ...keys.filter(key => !leading.some(column => column.key === key)).map(key => ({
    title: key === '回款笔次' && sheet === 'kaipiao' ? '开票笔次' : key,
    key,
  }))];
}
