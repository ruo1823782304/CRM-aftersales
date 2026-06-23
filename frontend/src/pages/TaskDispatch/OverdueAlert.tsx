import { useEffect, useState } from 'react';
import { App, Table, Select, Space, Typography } from 'antd';
import dayjs from 'dayjs';
import { getOverdueAlert, snoozeOverdueAlert } from '../../api/taskDispatch';

const { Text } = Typography;
const FLAG = 'dispatchAlertShown';

/** 弹窗内容：任务明细表 + “xx天后提醒”下拉。days 通过 onDaysChange 回传给外层。 */
function AlertBody({ tasks, onDaysChange }: { tasks: any[]; onDaysChange: (d: number) => void }) {
  const [days, setDays] = useState<number>(0);
  return (
    <div>
      <Table size="small" rowKey={(_, i) => String(i)} pagination={false} dataSource={tasks}
        columns={[
          { title: '任务名称', dataIndex: 'taskName' },
          { title: '节点', dataIndex: 'node', width: 90 },
          { title: '客户', dataIndex: 'customerName' },
          { title: '到期时间', dataIndex: 'windowEnd', width: 110, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
        ]} />
      <Space style={{ marginTop: 12 }}>
        <Text type="secondary">提醒设置：</Text>
        <Select
          style={{ width: 160 }}
          value={days}
          onChange={(v) => { setDays(v); onDaysChange(v); }}
          options={[
            { value: 0, label: '不延后（每次登录提醒）' },
            { value: 1, label: '1 天后再提醒' },
            { value: 2, label: '2 天后再提醒' },
            { value: 3, label: '3 天后再提醒' },
            { value: 4, label: '4 天后再提醒' },
            { value: 5, label: '5 天后再提醒' },
            { value: 6, label: '6 天后再提醒' },
            { value: 7, label: '7 天后再提醒' },
            { value: 30, label: '30 天后再提醒' },
          ]}
        />
      </Space>
    </div>
  );
}

/** 登录后到期弹窗触发器（挂在已登录布局内）。按来源分别弹窗，刷新不重弹。 */
export default function OverdueAlert() {
  const { modal } = App.useApp();

  useEffect(() => {
    if (sessionStorage.getItem(FLAG)) return;
    sessionStorage.setItem(FLAG, '1');
    getOverdueAlert()
      .then((res: any) => {
        const groups: any[] = res.data || res || [];
        groups.forEach((grp) => {
          const holder = { days: 0 };
          modal.confirm({
            title: `${grp.source}代办任务（${grp.count} 项到期未完成）`,
            width: 640,
            icon: null,
            content: <AlertBody tasks={grp.tasks || []} onDaysChange={(d) => { holder.days = d; }} />,
            okText: '设置提醒并关闭',
            cancelText: '知道了',
            onOk: () => {
              if (holder.days > 0) {
                return snoozeOverdueAlert(grp.source, holder.days).catch(() => {});
              }
            },
          });
        });
      })
      .catch(() => {});
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return null;
}
