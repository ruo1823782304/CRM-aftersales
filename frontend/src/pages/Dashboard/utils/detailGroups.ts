import type { DashboardDetailRequest } from '../components/DashboardDetailContext';

export type DetailGroup = 'customer' | 'contract' | 'round' | 'product' | 'patch' | 'publication' | 'raw';
type Row = Record<string, any>;
export type DetailSummary = Row & { key: string; members: Row[] };
const text = (value: unknown) => String(value ?? '').trim();
const product = (row: Row) => text(row.productModule || row.productName || row.promotionProduct || row.serviceType);

export function defaultDetailGroup(request: DashboardDetailRequest): DetailGroup {
  if (['business_lead_changes', 'business_lead_activity'].includes(request.metricKey || '')) return 'raw';
  if (request.moduleType === 'contract') return request.metricKey === 'contract_completed' ? 'contract' : 'customer';
  if (['invoice', 'payment'].includes(request.moduleType)) return request.metricKey?.endsWith('_pending_approval') ? 'raw' : 'round';
  return 'raw';
}

export function detailGroupForField(field: string, request: DashboardDetailRequest): DetailGroup {
  if (field === 'customerCount') return 'customer';
  if (field === 'contractCount') return 'contract';
  if (field === 'productCount') return 'product';
  if (field === 'publicationCount') return 'publication';
  return defaultDetailGroup(request);
}

export function detailGroupLabel(group: DetailGroup, request: DashboardDetailRequest): string {
  return ({ customer: '客户', contract: '合同', round: request.moduleType === 'invoice' ? '开票笔次' : '回款笔次',
    product: request.moduleType === 'service' ? '服务类型' : '产品 / 模块', patch: '补丁版本', publication: '发文', raw: '原始明细' })[group];
}

// 合同号及缺号回退与首页 contractClassificationTotal 的计数口径一致。
function contractKey(row: Row): string {
  return text(row.contractNo) ? JSON.stringify(['NO', text(row.contractNo)])
    : JSON.stringify(['FALLBACK', row.customerName ?? '', row.category ?? '', row.date ?? '']);
}

function groupKey(row: Row, index: number, group: DetailGroup): string {
  switch (group) {
    case 'customer': return JSON.stringify([text(row.customerName)]);
    case 'contract': return contractKey(row);
    case 'round': return text(row.paymentRound) ? JSON.stringify([text(row.customerName), text(row.paymentRound)]) : JSON.stringify(['ROW', row.sourceKey ?? row.id ?? index]);
    case 'product': return JSON.stringify([product(row)]);
    case 'patch': return JSON.stringify([text(row.productModule), text(row.patchVersion)]);
    case 'publication': return JSON.stringify([text(row.publicationName)]);
    default: return JSON.stringify(['ROW', row.sourceKey ?? row.id ?? index]);
  }
}

// 按十进制累加金额，保留接口精度，避免 0.1 + 0.2 的浮点尾差；空值不冒充 0。
function sum(rows: Row[], key: string): number | null {
  let total = BigInt(0), scale = 0, found = false;
  for (const row of rows) {
    const value = row[key];
    if (value == null || value === '') continue;
    if (!Number.isFinite(Number(value))) return null;
    const [base, exponent = '0'] = String(value).toLowerCase().split('e');
    const digits = (base.split('.')[1] || '').length - Number(exponent);
    const nextScale = Math.max(scale, digits, 0);
    // ES2015 构建会把 ** 降为 Math.pow；十进制补零避免 BigInt 被转成 Number 后抛错。
    total = total * BigInt('1' + '0'.repeat(nextScale - scale))
      + BigInt(base.replace('.', '')) * BigInt('1' + '0'.repeat(nextScale - digits));
    scale = nextScale; found = true;
  }
  return found ? Number(total) / 10 ** scale : null;
}

export function summarizeDetails(rows: Row[], group: DetailGroup): DetailSummary[] {
  const groups = new Map<string, Row[]>();
  rows.forEach((row, index) => {
    const key = groupKey(row, index, group);
    const members = groups.get(key);
    if (members) members.push(row); else groups.set(key, [row]);
  });
  const values = (members: Row[], get: (row: Row) => string) => [...new Set(members.map(get).filter(Boolean))];
  return [...groups].map(([key, members]) => {
    const sources = members.flatMap(row => Array.isArray(row.balanceDetails) ? row.balanceDetails : [row]);
    const products = values(members, product);
    const common = Object.fromEntries([...new Set(members.flatMap(row => Object.keys(row)))].map(field => {
      const values = [...new Set(members.map(row => row[field]))];
      return [field, values.length === 1 ? values[0] : '多项，展开查看'];
    }));
    const summary: DetailSummary = { ...common, key, members,
      customerName: values(members, row => text(row.customerName)).join('、') || '未填写客户',
      productName: products.join('、') || '未填写模块', moduleCount: products.length || null,
      contractNo: values(members, row => text(row.contractNo)).join('、') || '未填写合同编号',
      paymentRound: values(members, row => text(row.paymentRound)).join('、') || '未填写笔次',
      customerCount: values(members, row => text(row.customerName)).length,
      contractCount: new Set(members.map(contractKey)).size, recordCount: sources.length,
      responsible: values(members, row => text(row.responsible || row.serviceManager || row.primaryResponsible || row.customerRelationOwner)).join('、'),
      label: values(members, row => text(row.issueNo || row.projectNo || row.leadNumber || row.id || row.sourceKey)).join('、') || '未填写编号',
    };
    for (const field of ['patchVersion', 'serviceType', 'publicationName', 'status', 'followStatus'])
      summary[field] = values(members, row => text(row[field])).join('、');
    for (const field of ['amount', 'estimatedAmount', 'actualAmount', 'diffAmount', 'dealPrice', 'quotation', 'bidAmount', 'outputAmount', 'followUpCount'])
      if (members.some(row => Object.prototype.hasOwnProperty.call(row, field))) summary[field] = sum(members, field);
    return members.length === 1 ? { ...summary, ...members[0], key, members: sources } : { ...summary, members: sources };
  });
}

export function detailSummaryColumns(group: DetailGroup, rows: Row[], schema: { key: string; title: string }[], request: DashboardDetailRequest) {
  const column = (key: string, title: string) => ({ key, title });
  return [...schema,
    ...(group === 'customer' || group === 'contract' ? [
      ...(rows.some(row => product(row)) ? [column('moduleCount', '模块数')] : []),
      ...(request.moduleType === 'contract' && request.metricKey === 'contract_completed' ? [column('contractCount', '合同数')] : []),
    ] : []), column('recordCount', '明细条数')];
}
