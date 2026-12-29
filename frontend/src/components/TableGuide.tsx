import { useContext, useId } from 'react';
import { useLocation } from 'react-router-dom';
import { Popover } from '@douyinfe/semi-ui';
import { IconHelpCircle } from '@douyinfe/semi-icons';
import { FieldRuleContext } from '../contexts/FieldRuleContext';
import { getTableGuide, weeklyScope, type TableGuide as Guide } from '../utils/tableGuides';

function useTableGuide(guideKey?: string) {
  const { tableKey, fields } = useContext(FieldRuleContext);
  const { pathname } = useLocation();
  return { guide: getTableGuide(guideKey || tableKey, pathname), fields };
}

export function TableGuideText({ guideKey, guide: suppliedGuide, labels = {} }: { guideKey?: string; guide?: Guide; labels?: Record<string, string> }) {
  const { guide: currentGuide, fields } = useTableGuide(guideKey);
  const guide = suppliedGuide || currentGuide;
  if (!guide) return null;
  const renamed = new Map(Object.values(fields).flatMap(field => (field.excelLabels || [])
    .filter(label => label !== field.label).map(label => [label, field.label] as const)));
  const pattern = [...renamed.keys()].filter(Boolean).sort((a, b) => b.length - a.length)
    .map(label => label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|');
  const text = (value: string) => pattern ? value.replace(new RegExp(pattern, 'g'), label => renamed.get(label)!) : value;
  return <div className="crm-table-guide-text">
    <p><strong>1、{guide.importTitle || '主键及导入规则'}：</strong>
      {guide.sheets.map((sheet, index) => <span className="crm-table-guide-key" key={sheet.name || index}>
        {sheet.name ? `${sheet.name}工作表主键为` : '本页主键为'}
        {sheet.fields.map(([key, label]) => labels[key] || fields[key]?.label || label).join('＋')}{sheet.fields.length > 1 ? '拼接。' : '。'}
      </span>)}
      {text(guide.importNotes)}
    </p>
    <p><strong>2、{guide.actionTitle || '提交本周数据条件'}：</strong>{text(guide.weekly)}
      {['contract', 'invoice', 'payment', 'issue', 'patch', 'customerServiceDone', 'projectHandover', 'mojiadi', 'businessPromotion', 'marketResearch', 'marketPromotion', 'businessLead', 'bidInfo', 'projectForecast']
        .some(key => getTableGuide(key) === guide) && <span className="crm-table-guide-key">{weeklyScope}</span>}
    </p>
  </div>;
}

export default function TableGuide({ guideKey, labels }: { guideKey?: string; labels?: Record<string, string> }) {
  const { guide } = useTableGuide(guideKey);
  const id = useId();
  if (!guide) return null;
  const description = `${guide.importTitle || '主键'}及${guide.actionTitle || '周提交'}说明`;
  return <span className="crm-table-guide-inline">
    <Popover position="bottomRight" trigger="hover" showArrow closeOnEsc
      content={<div id={id} className="crm-table-guide-popover" tabIndex={0} aria-label={description}><TableGuideText guide={guide} labels={labels} /></div>}>
      <button type="button" className="crm-table-guide-trigger" aria-label={`查看${description}`} aria-describedby={id}>
        <IconHelpCircle aria-hidden />
      </button>
    </Popover>
  </span>;
}
