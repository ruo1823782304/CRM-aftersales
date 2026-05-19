export const ISSUE_ANOMALY_OPTIONS = [
  '补丁未推送导致',
  '补丁引发问题',
  '补丁未按期提供',
  '大批量问题（同客户同产品一周内问题≥5个）',
  '售后解决的需求',
  '一级故障（宕机等）',
  '迟报漏报错报',
  '客诉问题',
  '超期30天未解决',
  '问题挂起',
  '验证中问题过多（单人≥10条）',
] as const;

export const ISSUE_ANOMALY_OPTIONS_WITH_NONE = ['无', ...ISSUE_ANOMALY_OPTIONS] as const;

export const ISSUE_ANOMALY_COLOR_MAP: Record<string, string> = {
  补丁未推送导致: 'red',
  补丁引发问题: 'volcano',
  补丁未按期提供: 'gold',
  '大批量问题（同客户同产品一周内问题≥5个）': 'red',
  售后解决的需求: 'orange',
  '一级故障（宕机等）': 'red',
  迟报漏报错报: 'purple',
  客诉问题: 'magenta',
  超期30天未解决: 'orange',
  问题挂起: 'default',
  '验证中问题过多（单人≥10条）': 'cyan',
  无: 'green',
};
