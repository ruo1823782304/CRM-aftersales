import type { Report, ReportDetail } from './departmentReportData';

/** 历史材料仅适配显示样式，保留留档中的数据和脚本。 */
export function applyReportDrilldownWidth(html: string) {
  return html.replace(/<\/style>/i, '#drawer { width: 80%; top: 0; left: auto; right: 0; }\n#drawer .drawer { box-sizing: border-box; height: 100vh; height: 100dvh; min-height: 0; overflow: hidden; display: flex; flex-direction: column; }\n#detail, #detail .table-shell { flex: 1 1 0px; min-height: 0; overflow: hidden; display: flex; flex-direction: column; }\n#detail .scroll { flex: 1 1 0px; min-height: 0; overflow: auto; }\n#detail > p, #detail > button, #detail > .pager, #detail .table-top-scroll { flex-shrink: 0; }\nth, td, th.number, td.number, .publication-label .drill { text-align: center; vertical-align: middle; }\n.publication-label { align-items: center; justify-content: center; }\ntd:first-child { padding-inline: 12px !important; }\n.drill { text-decoration: none; }\n</style>');
}

export function buildReportHtml(template: string, report: Report, details?: Record<string, ReportDetail>) {
  const payload = JSON.stringify({ report, details }).replace(/</g, '\\u003c');
  return template.replace('<!-- REPORT_DATA -->', () => payload);
}
