import dayjs from 'dayjs';

const customers = ['中国银行', '工商银行', '建设银行', '农业银行', '交通银行', '招商银行', '民生银行', '光大银行', '华夏银行', '平安银行'];
const products = ['金数系统', 'East系统', '利率报盘', 'Ncell系统', '风控平台', '数据中台'];
const names = ['张伟', '李娜', '王强', '赵敏', '刘洋', '陈静', '周杰', '吴芳', '孙磊', '马丽'];
const statuses = { todo: ['待处理', '处理中', '已完成', '已关闭'] };

function rand<T>(arr: T[]): T { return arr[Math.floor(Math.random() * arr.length)]; }
function randNum(min: number, max: number) { return Math.floor(Math.random() * (max - min + 1)) + min; }
function randDate(start: string, end: string) {
  const s = new Date(start).getTime(), e = new Date(end).getTime();
  return dayjs(new Date(s + Math.random() * (e - s))).format('YYYY-MM-DD');
}

export function generateTodos(count = 30) {
  const categories = ['新签', '开票', '回款', '问题', '补丁', '回访', '巡检', '服务', '任务到期'];
  return Array.from({ length: count }, (_, i) => ({
    key: `TD-${String(i + 1).padStart(4, '0')}`,
    category: rand(categories),
    status: rand(statuses.todo),
    customer: rand(customers),
    date: randDate('2025-12-01', '2026-03-16'),
    responsible: rand(names),
  }));
}

export function generateContracts(count = 25) {
  return Array.from({ length: count }, (_, i) => {
    const customer = rand(customers);
    const productMode = rand(products);
    const estimated = randNum(50, 500) * 10000;
    const actual = randNum(40, 550) * 10000;
    const startDate = randDate('2025-01-01', '2026-03-01');
    return {
      key: `CT-${String(i + 1).padStart(4, '0')}`,
      primaryName: `${customer}-${productMode}2026签约`,
      productMode,
      focus: Math.random() > 0.7,
      customer,
      contractNo: `HT-2026-${String(randNum(1, 999)).padStart(3, '0')}`,
      signDate: randDate('2025-06-01', '2026-06-30'),
      estimatedAmount: estimated,
      actualAmount: actual,
      diffAmount: actual - estimated,
      maintainStart: startDate,
      maintainEnd: dayjs(startDate).add(randNum(12, 36), 'month').format('YYYY-MM-DD'),
      period: `${randNum(12, 36)}个月`,
      task90d: rand(['是', '否']),
      task60d: rand(['是', '否']),
      task30d: rand(['是', '否']),
      task0d: rand(['是', '否']),
      currentStatus: rand(['方案沟通中', '报价已提交', '合同审批中', '已通过标签', '待签约']),
      responsible: rand(names),
      weeklyStatus: rand(['本周已更新', '本周无新增', '未更新']),
    };
  });
}

export function generateInvoices(count = 25) {
  const types = ['维护', '项目补差', '维修', '折扣安', '其他'];
  return Array.from({ length: count }, (_, i) => {
    const customer = rand(customers);
    const round = randNum(1, 5);
    return {
      key: `INV-${String(i + 1).padStart(4, '0')}`,
      primaryName: `${customer}-${rand(products)}2026${rand(types)}-第${round}笔`,
      type: rand(types),
      focus: Math.random() > 0.7,
      invoiceDate: randDate('2025-06-01', '2026-06-30'),
      customer,
      contractNo: `HT-2026-${String(randNum(1, 999)).padStart(3, '0')}`,
      contractAmount: randNum(100, 1000) * 10000,
      paymentRound: String(round),
      paymentCondition: rand(['签约后30天', '验收后60天', '到货后90天']),
      payableAmount: randNum(10, 200) * 10000,
      invoiced: rand(['是', '否']),
      responsible: rand(names),
      weeklyStatus: rand(['本周已更新', '本周无新增', '未更新']),
    };
  });
}

export function generatePayments(count = 25) {
  const types = ['维护', '项目补差', '维修', '折扣安', '其他'];
  return Array.from({ length: count }, (_, i) => {
    const customer = rand(customers);
    const round = randNum(1, 5);
    return {
      key: `PAY-${String(i + 1).padStart(4, '0')}`,
      primaryName: `${customer}-${rand(products)}2026${rand(types)}-第${round}笔回款`,
      type: rand(types),
      focus: Math.random() > 0.7,
      paymentDate: randDate('2025-06-01', '2026-06-30'),
      customer,
      contractNo: `HT-2026-${String(randNum(1, 999)).padStart(3, '0')}`,
      contractAmount: randNum(100, 1000) * 10000,
      paymentRound: String(round),
      paymentCondition: rand(['签约后30天', '验收后60天', '到货后90天']),
      payableAmount: randNum(10, 200) * 10000,
      paid: rand(['是', '否']),
      responsible: rand(names),
      weeklyStatus: rand(['本周已更新', '本周无新增', '未更新']),
    };
  });
}

export function generateIssues(count = 25) {
  const issueStatuses = ['已解决', '待验证', '技术支持处理中', '研发处理中', '客服沟通中', '新发处理中'];
  const issueTypes = ['产品缺陷', '使用问题', '配置问题', '需求变更', '性能问题'];
  return Array.from({ length: count }, (_, i) => {
    const customer = rand(customers);
    const product = rand(products);
    const issueType = rand(issueTypes);
    return {
      key: `ISS-${String(i + 1).padStart(4, '0')}`,
      primaryName: `${customer}-${product}-${issueType}${String(i + 1).padStart(2, '0')}`,
      abnormal: Math.random() > 0.6,
      abnormalDesc: rand(['客诉问题', '过报/漏报', '补丁引发', '大批量问题', '正常']),
      issueType,
      retainTime: `${randNum(1, 90)}天`,
      retainNature: rand(['产品缺陷', '使用问题', '配置问题']),
      status: rand(issueStatuses),
      progress: rand(['已提交补丁', '等待研发排期', '沟通确认中', '已修复待验证', '方案讨论中']),
      customer,
      product,
      description: `${customer}反馈${product}${issueType}`,
      assigner: rand(names),
      responsible: rand(names),
      weeklyStatus: rand(['本周已更新', '本周无新增', '未更新']),
    };
  });
}

export function generatePatches(count = 20) {
  const versions = ['UPRR', 'UPS', 'NUPS', 'SUPS', 'SUPRR', '其他'];
  return Array.from({ length: count }, (_, i) => {
    const customer = rand(customers);
    const product = rand(products);
    const pv = `P${randNum(1, 50)}.${randNum(0, 9)}.${randNum(0, 9)}`;
    return {
      key: `PT-${String(i + 1).padStart(4, '0')}`,
      primaryName: `${product}-安全补丁${pv}-${customer}`,
      customer,
      productModule: product,
      version: rand(versions),
      patchVersion: pv,
      deliveryDate: randDate('2025-09-01', '2026-03-01'),
      deliveryTime: randDate('2025-10-01', '2026-03-16'),
      receiver: rand(names),
      deliveryConfirmed: rand(['是', '否']),
      suggestDeployDate: randDate('2026-01-01', '2026-06-30'),
      estimateDeployDate: randDate('2026-01-01', '2026-06-30'),
      completed: rand(['是', '否']),
      responsible: rand(names),
      weeklyStatus: rand(['本周已更新', '本周无新增', '未更新']),
    };
  });
}

export function generateVisits(count = 20) {
  const frequencies = ['月', '季度', '半年', '年'];
  return Array.from({ length: count }, (_, i) => {
    const customer = rand(customers);
    const quarter = `Q${randNum(1, 4)}`;
    return {
      key: `VT-${String(i + 1).padStart(4, '0')}`,
      primaryName: `${customer}-2026${quarter}${rand(frequencies)}回访`,
      customer,
      city: rand(['北京', '上海', '广州', '深圳', '成都', '杭州']),
      frequency: rand(frequencies),
      visitTime1: randDate('2025-06-01', '2026-01-31'),
      visitTime2: randDate('2026-02-01', '2026-05-31'),
      visitTime3: randDate('2026-06-01', '2026-09-30'),
      visitTime4: randDate('2026-10-01', '2026-12-31'),
      responsible: rand(names),
      weeklyStatus: rand(['本周已更新', '本周无新增', '未更新']),
    };
  });
}

export function generateInspections(count = 20) {
  const frequencies = ['月', '季度', '半年', '年'];
  const visitMethods = ['线上', '线下'];
  return Array.from({ length: count }, (_, i) => {
    const customer = rand(customers);
    const quarter = `Q${randNum(1, 4)}`;
    return {
      key: `INS-${String(i + 1).padStart(4, '0')}`,
      primaryName: `${customer}-2026${quarter}走访`,
      customer,
      city: rand(['北京', '上海', '广州', '深圳', '成都', '杭州']),
      frequency: rand(frequencies),
      visitMethod: rand(visitMethods),
      visitDate: randDate('2025-06-01', '2026-03-16'),
      contact: rand(names),
      customerSatisfied: rand(['是', '否']),
      responsible: rand(names),
      weeklyStatus: rand(['本周已更新', '本周无新增', '未更新']),
    };
  });
}

export function generateOtherServices(count = 20) {
  const serviceTypes = ['产品满意度', '追踪/回访记录', '问卷调查'];
  const methods = ['线下', '远程'];
  return Array.from({ length: count }, (_, i) => {
    const customer = rand(customers);
    const st = rand(serviceTypes);
    return {
      key: `SV-${String(i + 1).padStart(4, '0')}`,
      primaryName: `${customer}-${st}`,
      customer,
      city: rand(['北京', '上海', '广州', '深圳', '成都', '杭州']),
      serviceType: st,
      method: rand(methods),
      contractDate: randDate('2025-06-01', '2026-03-16'),
      contact: rand(names),
      responsible: rand(names),
      weeklyStatus: rand(['本周已更新', '本周无新增', '未更新']),
    };
  });
}

export function generateUsers(count = 15) {
  const depts = ['销售一部', '销售二部', '技术服务部'];
  const groups = ['一组', '二组', '三组'];
  const roles = ['总监', '经理', '组长', '员工'];
  return Array.from({ length: count }, (_, i) => ({
    key: `U-${String(i + 1).padStart(3, '0')}`,
    dept: rand(depts),
    group: rand(groups),
    loginName: `user${i + 1}`,
    name: names[i % names.length],
    role: roles[Math.min(i < 1 ? 0 : i < 3 ? 1 : i < 6 ? 2 : 3, 3)],
    active: Math.random() > 0.1,
    phone: `138${String(randNum(10000000, 99999999))}`,
  }));
}

export function generateCustomers(count = 15) {
  const types = ['A类', 'B类', 'C类'];
  const industries = ['金融', '制造', '能源', '医疗', '教育', '互联网'];
  return Array.from({ length: count }, (_, i) => ({
    key: `C-${String(i + 1).padStart(3, '0')}`,
    id: `CUS-${String(i + 1).padStart(4, '0')}`,
    name: customers[i % customers.length],
    type: rand(types),
    industry: rand(industries),
    contact: rand(names),
    phone: `010-${String(randNum(10000000, 99999999))}`,
    responsible: rand(names),
    active: Math.random() > 0.1,
  }));
}

export function generateAnomalies(module: string, count = 15) {
  const levels = module === '新签' ? ['一类', '二类', '三类'] : ['一级', '二级'];
  const anomalyStatuses = ['待处理', '已关闭'];
  return Array.from({ length: count }, (_, i) => ({
    key: `AN-${module}-${String(i + 1).padStart(3, '0')}`,
    customer: rand(customers),
    product: rand(products),
    level: rand(levels),
    status: rand(anomalyStatuses),
    description: `${rand(customers)}${module}逾期未完成`,
    responsible: rand(names),
    createDate: randDate('2025-09-01', '2026-03-16'),
    deadline: randDate('2025-08-01', '2026-02-28'),
    overdueDays: randNum(1, 45),
    taskType: module,
    note: Math.random() > 0.6 ? '已知悉，持续跟进' : '',
  }));
}

export function generateWeeklySummary() {
  const modules = ['合同新签', '开票管理', '回款管理', '售后问题', '补丁推送', '客户回访', '客户巡检', '其他服务'];
  const people = names.slice(0, 6);
  return {
    matrix: people.map(name => ({
      name,
      modules: Object.fromEntries(modules.map(m => [m, rand(['submitted_changed', 'submitted_unchanged', 'not_submitted'])])),
      status: rand(['已提交', '部分未提交', '未提交']),
    })),
    moduleSummary: modules.map(m => ({
      module: m,
      stock: randNum(50, 200),
      increment: randNum(0, 15),
      added: randNum(0, 8),
      changed: randNum(0, 7),
      ratio: `${rand(['↑', '↓', '—'])}${randNum(0, 200)}%`,
      submittedCount: randNum(2, 6),
      totalCount: 6,
    })),
    trendData: Array.from({ length: 12 }, (_, i) => ({
      week: `第${i + 1}周`,
      合同新签: randNum(0, 10),
      开票管理: randNum(0, 8),
      回款管理: randNum(0, 6),
      售后问题: randNum(2, 15),
      补丁推送: randNum(0, 5),
      客户回访: randNum(0, 4),
      客户巡检: randNum(0, 3),
      其他服务: randNum(0, 4),
    })),
  };
}

export function generateCompletedSummary() {
  const modules = ['新签', '开票', '回款'] as const;
  const detail = modules.map(m => {
    const yearStart = randNum(80, 150);
    const weeklyAdded = randNum(5, 25);
    const completed = randNum(20, 80);
    const pending = yearStart + weeklyAdded - completed;
    const todo = Math.min(randNum(5, 20), pending);
    return {
      module: m,
      yearStart,
      weeklyAdded,
      completed,
      completedAmount: randNum(1000, 8000),
      pending,
      todo,
      dormant: pending - todo,
    };
  });

  const records = Array.from({ length: 30 }, (_, i) => {
    const m = rand([...modules]);
    const customer = rand(customers);
    return {
      key: `CP-${String(i + 1).padStart(4, '0')}`,
      module: m,
      primaryName: `${customer}-${rand(products)}2026${m === '新签' ? '维护' : m === '开票' ? '开票' : '回款'}`,
      customer,
      contractNo: `HT-2026-${String(randNum(1, 999)).padStart(3, '0')}`,
      completedAmount: randNum(10, 500) * 10000,
      completeDate: randDate('2026-01-01', '2026-03-16'),
      responsible: rand(names),
    };
  });

  const personDetail = names.slice(0, 6).map(name => ({
    name,
    modules: Object.fromEntries(modules.map(m => {
      const c = randNum(3, 15);
      const p = randNum(5, 25);
      return [m, { completed: c, pending: p, todo: Math.min(randNum(1, 5), p) }];
    })),
  }));

  return { detail, records, personDetail };
}

export function generateDashboardByModule(module: string, months: number) {
  return {
    anomalyTrend: Array.from({ length: months }, (_, i) => ({
      period: `${i + 1}月`,
      异常数: randNum(1, 20),
      已处理: randNum(0, 15),
    })),
    invoicePayment: Array.from({ length: months }, (_, i) => ({
      period: `${i + 1}月`,
      开票金额: randNum(100, 800),
      回款金额: randNum(80, 600),
    })),
    detailData: Array.from({ length: 20 }, (_, i) => ({
      key: `D-${String(i + 1).padStart(3, '0')}`,
      primaryName: `${rand(customers)}-${rand(products)}${module}`,
      customer: rand(customers),
      amount: randNum(10, 500) * 10000,
      status: rand(['已完成', '进行中', '待处理', '已超期']),
      responsible: rand(names),
      date: randDate('2026-01-01', '2026-03-16'),
    })),
  };
}

export const dashboardData = {
  kpiCards: [
    { title: '我的待办', value: 12, change: 3, trend: 'up' as const },
    { title: '异常总数', value: 28, change: -5, trend: 'down' as const },
    { title: '本月新签金额', value: 3280, unit: '万', change: 15.2, trend: 'up' as const },
    { title: '开票完成率', value: 87.5, unit: '%', change: 2.3, trend: 'up' as const },
    { title: '回款率', value: 72.8, unit: '%', change: -1.2, trend: 'down' as const },
    { title: '问题解决率', value: 91.3, unit: '%', change: 4.1, trend: 'up' as const },
  ],
  anomalyTrend: Array.from({ length: 12 }, (_, i) => ({
    month: `${i + 1}月`,
    新签: randNum(2, 15),
    开票: randNum(3, 12),
    回款: randNum(2, 10),
    问题: randNum(5, 20),
    补丁: randNum(1, 8),
    回访: randNum(1, 6),
  })),
  invoicePayment: Array.from({ length: 6 }, (_, i) => ({
    month: `${i + 7}月`,
    开票金额: randNum(200, 800),
    回款金额: randNum(150, 600),
  })),
  anomalyDistribution: [
    { name: '新签', value: randNum(5, 15) },
    { name: '开票', value: randNum(3, 12) },
    { name: '回款', value: randNum(4, 10) },
    { name: '问题', value: randNum(8, 20) },
    { name: '补丁', value: randNum(2, 8) },
    { name: '回访', value: randNum(1, 6) },
    { name: '巡检', value: randNum(1, 5) },
    { name: '服务', value: randNum(1, 4) },
  ],
  moduleCompletion: [
    { name: '回访完成率', value: randNum(70, 98) },
    { name: '巡检完成率', value: randNum(65, 95) },
    { name: '补丁推送率', value: randNum(80, 99) },
    { name: '问题解决率', value: randNum(75, 95) },
    { name: '开票完成率', value: randNum(80, 98) },
    { name: '回款率', value: randNum(60, 90) },
  ],
};
