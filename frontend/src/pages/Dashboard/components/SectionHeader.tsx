import React from 'react';
import { Button } from 'antd';

interface SectionHeaderProps {
  title: string;
  /** 提供则在标题右侧显示"导出"按钮 */
  onExport?: () => void;
}

/** 区块标题 + 可选导出按钮（看板各块复用） */
const SectionHeader: React.FC<SectionHeaderProps> = ({ title, onExport }) => (
  <div
    className="chart-title"
    style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}
  >
    <span>{title}</span>
    {onExport && (
      <Button type="link" size="small" onClick={onExport} style={{ padding: 0 }}>
        导出
      </Button>
    )}
  </div>
);

export default SectionHeader;
