import '@douyinfe/semi-ui/react19-adapter';
import React from 'react';
import ReactDOM from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';
import { ConfigProvider, App as AntdApp } from 'antd';
import zhCN from 'antd/locale/zh_CN';
import UserApp from './App';
import TablePresentation from './components/TablePresentation';
import './global.css';

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <ConfigProvider
      locale={zhCN}
      theme={{
        token: {
          colorPrimary: '#1890FF',
          borderRadius: 8,
          fontFamily: '"PingFang SC", "Microsoft YaHei", -apple-system, BlinkMacSystemFont, sans-serif',
          colorBgContainer: '#ffffff',
          colorBgLayout: '#f5f7fa',
          colorBorderSecondary: '#edf2f7',
          boxShadow: '0 1px 3px rgba(0, 0, 0, 0.04), 0 1px 2px rgba(0, 0, 0, 0.06)',
          boxShadowSecondary: '0 4px 12px rgba(0, 0, 0, 0.08)',
        },
        components: {
          Table: {
            headerBg: '#fafbfc',
            headerColor: '#4a5568',
            headerSplitColor: '#edf2f7',
            rowHoverBg: '#f0f7ff',
            borderColor: '#f0f3f8',
          },
          Card: {
            paddingLG: 20,
          },
          Menu: {
            itemBorderRadius: 6,
            darkSubMenuItemBg: 'transparent',
          },
        },
      }}
    >
      <AntdApp>
        <TablePresentation />
        <BrowserRouter>
          <UserApp />
        </BrowserRouter>
      </AntdApp>
    </ConfigProvider>
  </React.StrictMode>,
);
