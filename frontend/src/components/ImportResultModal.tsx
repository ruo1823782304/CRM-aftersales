import React from 'react';
import { Modal, Table, Tag, Space, Typography } from 'antd';
import { CheckCircleOutlined, CloseCircleOutlined } from '@ant-design/icons';

const { Text } = Typography;

export interface ImportResult {
  successCount: number;
  failCount: number;
  failDetails: { row: number; msg: string }[];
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
    ellipsis: true,
  },
];

export default function ImportResultModal({ open, result, onClose }: ImportResultModalProps) {
  if (!result) return null;

  const { successCount, failCount, failDetails } = result;
  const allSuccess = failCount === 0;

  return (
    <Modal
      title="导入结果"
      open={open}
      onCancel={onClose}
      onOk={onClose}
      cancelButtonProps={{ style: { display: 'none' } }}
      okText="关闭"
      width={failCount > 0 ? 640 : 420}
      destroyOnHidden
    >
      <Space direction="vertical" style={{ width: '100%' }} size="middle">
        <div style={{ textAlign: 'center', padding: '12px 0' }}>
          {allSuccess ? (
            <CheckCircleOutlined style={{ fontSize: 48, color: '#52c41a' }} />
          ) : (
            <CloseCircleOutlined style={{ fontSize: 48, color: '#faad14' }} />
          )}
          <div style={{ marginTop: 12, fontSize: 16 }}>
            {allSuccess
              ? `全部导入成功，共 ${successCount} 条`
              : `成功 ${successCount} 条，失败 ${failCount} 条`}
          </div>
        </div>

        {failCount > 0 && (
          <div>
            <Text type="secondary" style={{ marginBottom: 8, display: 'block' }}>
              失败明细（仅显示前 100 条）：
            </Text>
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
