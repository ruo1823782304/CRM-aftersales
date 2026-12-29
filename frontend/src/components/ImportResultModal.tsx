import React from 'react';
import { Modal, Table, Space } from './SemiAntCompat';
import { IconAlertTriangle, IconCheckCircleStroked } from '@douyinfe/semi-icons';

export interface ImportResult {
  /** 数据校验已由公共可固定提示展示。 */
  dataNoticeHandled?: boolean;
  successCount: number;
  failCount: number;
  failDetails: { row: number; msg: string }[];
  /** 命中已保留异常行而被跳过的问题编号（可选，仅问题清单导入使用） */
  skipCount?: number;
  skipDetails?: string[];
  /** 跳过原因汇总文案（可选，模块 G 源数据导入用：如「非当年 A 条 / 责任人非客服二部 B 条」） */
  skipSummary?: string;
}

interface ImportResultModalProps {
  open: boolean;
  result: ImportResult | null;
  onClose: () => void;
}

const failColumns = [
  {
    title: '行号',
    dataIndex: 'row',
    key: 'row',
    width: 80,
  },
  {
    title: '失败原因',
    dataIndex: 'msg',
    key: 'msg',
    render: (value: string) => <div style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>{value}</div>,
  },
];

export default function ImportResultModal({ open, result, onClose }: ImportResultModalProps) {
  if (!result || result.dataNoticeHandled) return null;

  const { successCount, failCount, failDetails } = result;
  const skipCount = result.skipCount ?? 0;
  const skipDetails = result.skipDetails ?? [];
  const allSuccess = failCount === 0;

  return (
    <Modal
      title="导入结果"
      open={open}
      onCancel={onClose}
      onOk={onClose}
      cancelButtonProps={{ style: { display: 'none' } }}
      okText="关闭"
      width={failCount > 0 || skipCount > 0 ? 640 : 420}
      destroyOnHidden
    >
      <Space direction="vertical" style={{ width: '100%' }} size="middle">
        <div style={{ textAlign: 'center', padding: '12px 0' }}>
          {allSuccess ? (
            <IconCheckCircleStroked style={{ fontSize: 48, color: '#52c41a' }} />
          ) : (
            <IconAlertTriangle style={{ fontSize: 48, color: '#faad14' }} />
          )}
          <div style={{ marginTop: 12, fontSize: 16 }}>
            {allSuccess
              ? `全部导入成功，共 ${successCount} 条`
              : `成功 ${successCount} 条，失败 ${failCount} 条`}
          </div>
          {skipCount > 0 && (
            <div style={{ marginTop: 6, fontSize: 13, color: '#667085' }}>
              {result.skipSummary
                ? `跳过 ${skipCount} 条（${result.skipSummary}）`
                : `另有 ${skipCount} 条问题已在异常流程中，已保留原数据并跳过`}
            </div>
          )}
        </div>

        {skipCount > 0 && (
          <div>
            <span style={{ marginBottom: 8, display: 'block', color: '#667085' }}>
              跳过明细（已存在异常流程，保留库中数据，未覆盖）：
            </span>
            <div
              style={{
                maxHeight: 160,
                overflowY: 'auto',
                background: '#fafafa',
                border: '1px solid #f0f0f0',
                borderRadius: 4,
                padding: '8px 12px',
                fontSize: 13,
                lineHeight: 1.8,
              }}
            >
              {skipDetails.slice(0, 200).map((no, i) => (
                <span key={i} style={{ marginRight: 12, display: 'inline-block' }}>{no}</span>
              ))}
            </div>
          </div>
        )}

        {failCount > 0 && (
          <div>
            <span style={{ marginBottom: 8, display: 'block', color: '#667085' }}>
              失败明细（仅显示前 100 条）：
            </span>
            <Table
              columns={failColumns}
              dataSource={failDetails.slice(0, 100).map((d, i) => ({ ...d, _key: i }))}
              rowKey="_key"
              size="small"
              bordered
              pagination={false}
              scroll={{ y: 300 }}
            />
          </div>
        )}
      </Space>
    </Modal>
  );
}
