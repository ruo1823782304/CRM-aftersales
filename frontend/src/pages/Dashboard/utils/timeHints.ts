import dayjs from 'dayjs';

/** 首页显示口径；日期按上海查看日计算，不改动统计或查询条件。 */
export function dashboardTimeHint(text: string, moduleType = '', selectedYear?: number, now = new Date()): string {
  const today = dayjs(new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(now));
  const year = selectedYear || today.year();
  const friday = today.subtract((today.day() + 2) % 7, 'day');
  const monday = today.subtract((today.day() + 6) % 7, 'day');
  const annualToday = today.year(year);
  const cutoff = annualToday.subtract((annualToday.day() + 6) % 7 + 3, 'day');
  const range = (start: dayjs.Dayjs, end: dayjs.Dayjs) => `${start.format('YYYY-MM-DD')} 至 ${end.format('YYYY-MM-DD')}`;
  const label = text.replace(/（[^（）]*）|\([^()]*\)/g, '');
  const tokens: string[] = label.match(/年度同期变化|(?:\d{4}年|去年)同期|双周|下周|本周|下月|本月|本季度|本季|本年|今年|年度|\d{4}年|90天内|60天内|2周|4周|6周|90天|已超期/g) || [];
  if (/按周[／/]月/.test(label)) tokens.push('本周', '本月', ...(/季/.test(label) ? ['本季'] : []), '本年');
  else if (/按月[／/]年/.test(label)) tokens.push('本月', '本年');
  if (/2、4、6/.test(label)) tokens.push('2周', '4周', '6周');
  return [...new Set(tokens)].map(token => {
    if (token === '年度同期变化') return cutoff.year() !== year ? '年度同期变化：尚未进入本年度比较区间'
      : `年度同期变化：${range(annualToday.startOf('year'), cutoff)}；对比 ${range(annualToday.subtract(1, 'year').startOf('year'), cutoff.year(year - 1))}`;
    if (token.endsWith('同期')) {
      const comparisonYear = Number(token.match(/\d{4}/)?.[0]) || year - 1;
      const end = (moduleType === 'bid_info' ? annualToday : cutoff).year(comparisonYear);
      return `${token}：${range(end.startOf('year'), end)}`;
    }
    if (token === '双周') return `双周：${range(friday.subtract(14, 'day'), friday.subtract(1, 'day'))}`;
    if (token === '本周') {
      const natural = moduleType === 'business_lead' && /桩|新打|具体变化|具体动作|本周采集|本周线索变化/.test(label);
      const start = natural ? monday : friday.subtract(7, 'day');
      const note = ['contract', 'invoice', 'payment'].includes(moduleType) && /已完成|签署|开票|回款/.test(label)
        ? '；按已完成数据中的“本周”性质统计，不按业务日期截取'
        : moduleType === 'issue' ? /关闭/.test(label) ? '；按当前关闭状态统计，不限关闭日期' : '；按问题留存性质“新增问题”统计，不按日期截取'
        : ['handover', 'mojiadi'].includes(moduleType) ? '；按关注标识“本周新增”统计，不按日期截取'
        : moduleType === 'bid_info' ? '；按中标时间“本周中标”统计，不按中标日期截取'
        : moduleType === 'service' ? '；应完成取周期首日提交且预计日期在周期内的快照；已完成按当前关注标识“本周新增”统计' : '';
      return `${token}${note ? '周期参考' : ''}：${range(start, start.add(6, 'day'))}${note}`;
    }
    if (token === '下周') {
      const start = moduleType === 'service' ? monday.add(7, 'day') : friday;
      return `下周：${range(start, start.add(6, 'day'))}${moduleType === 'service' ? '；按关注标识“预计下周完成”统计' : ''}`;
    }
    if (token === '本月' || token === '下月') {
      const date = token === '下月' ? today.add(1, 'month') : today;
      return `${token}：${range(date.startOf('month'), date.endOf('month'))}${moduleType === 'service' && /预测/.test(label) ? `；按关注标识“预计${token}完成”统计` : ''}`;
    }
    if (token === '本季' || token === '本季度') {
      const start = today.month(Math.floor(today.month() / 3) * 3).startOf('month');
      return `${token}：${range(start, start.add(3, 'month').subtract(1, 'day'))}${moduleType === 'service' && /预测/.test(label) ? '；按关注标识“预计本季完成”统计' : ''}`;
    }
    if (token === '已超期') return `维护开始时间：早于 ${today.format('YYYY-MM-DD')}`;
    if (['2周', '4周', '6周', '60天内', '90天内', '90天'].includes(token)) {
      const days = ({ '2周': 14, '4周': 28, '6周': 42, '60天内': 60, '90天内': 90, '90天': 90 })[token]!;
      const start = /到期应/.test(label) || token === '90天' ? 0 : ({ '2周': 0, '4周': 15, '6周': 29, '60天内': 43, '90天内': 61 })[token]!;
      return `${token}（维护开始时间）：${range(today.add(start, 'day'), today.add(days, 'day'))}`;
    }
    const targetYear = Number(token.match(/\d{4}/)?.[0]) || year;
    const date = today.year(targetYear);
    return `${token}：${range(date.startOf('year'), date.endOf('year'))}`;
  }).join('\n');
}
