import { useState, useEffect, useRef, useMemo } from 'react';
import { Outlet, useNavigate, useLocation } from 'react-router-dom';
import { Layout, Menu, Badge, Avatar, Dropdown, Space, Typography, App } from 'antd';
import {
  HomeOutlined, UnorderedListOutlined, FileTextOutlined, FileProtectOutlined,
  DollarOutlined, ToolOutlined, BuildOutlined, HeartOutlined,
  SettingOutlined, UserOutlined, BellOutlined,
  MenuFoldOutlined, MenuUnfoldOutlined, LogoutOutlined, TeamOutlined,
  BarChartOutlined, CameraOutlined, SolutionOutlined, DatabaseOutlined,
  ThunderboltOutlined, FileSearchOutlined, RiseOutlined,
} from '@ant-design/icons';
import type { MenuProps } from 'antd';
import { getInfo } from '../api/auth';
import { listTodos } from '../api/todo';
import request from '../utils/request';
import { PermissionProvider, usePermission, type PermissionState } from '../contexts/PermissionContext';
import OverdueAlert from '../pages/TaskDispatch/OverdueAlert';

const { Header, Sider, Content } = Layout;
const { Text } = Typography;

type MenuItem = Required<MenuProps>['items'][number];

function getItem(label: string, key: string, icon?: React.ReactNode, children?: MenuItem[]): MenuItem {
  return { key, icon, children, label } as MenuItem;
}

function buildMenuItems(permission: PermissionState): MenuItem[] {
  const settingsChildren: MenuItem[] = [];
  if (permission.canViewUserSettings) {
    settingsChildren.push(getItem('用户管理', '/settings/users', <UserOutlined />));
  }
  if (permission.canSystemSettings) {
    settingsChildren.push(getItem('日志查询', '/settings/logs', <FileSearchOutlined />));
  }
  if (permission.canViewUserRoleSettings) {
    settingsChildren.push(getItem('角色管理', '/settings/roles', <TeamOutlined />));
  }
  if (permission.canSystemSettings) {
    settingsChildren.push(getItem('客户管理', '/settings/customers', <TeamOutlined />));
  }

  return [
    getItem('首页看板', '/dashboard', <HomeOutlined />),
    getItem('我的待办', '/todo', <UnorderedListOutlined />),
    getItem('任务处理', '/task-dispatch', <ThunderboltOutlined />),
    permission.isLeader && getItem('汇总分析', '/task-summary', <BarChartOutlined />, [
      getItem('周报进度监控', '/task-summary/weekly'),
      getItem('周报分析', '/task-summary/weekly-analysis'),
      getItem('已完成数据填报', '/task-summary/completed'),
      getItem('已完成分析', '/task-summary/completed-analysis'),
      getItem('预测分析', '/task-summary/forecast-analysis'),
      getItem('数据查询', '/task-summary/data-query'),
    ]),
    getItem('合同新签', '/contract', <FileTextOutlined />, [
      getItem('新签信息', '/contract/list'),
      getItem('新签异常', '/contract/anomaly'),
    ]),
    getItem('开票管理', '/invoice', <FileProtectOutlined />, [
      getItem('开票信息', '/invoice/list'),
      getItem('开票异常', '/invoice/anomaly'),
      getItem('开票变更', '/invoice/change'),
    ]),
    getItem('回款管理', '/payment', <DollarOutlined />, [
      getItem('回款信息', '/payment/list'),
      getItem('回款异常', '/payment/anomaly'),
      getItem('回款变更', '/payment/change'),
    ]),
    getItem('售后问题', '/issue', <ToolOutlined />, [
      getItem('问题清单', '/issue/list'),
      getItem('问题异常', '/issue/anomaly'),
    ]),
    getItem('补丁推送', '/patch', <BuildOutlined />, [
      getItem('补丁信息', '/patch/list'),
      getItem('补丁异常', '/patch/anomaly'),
    ]),
    getItem('客户关怀', '/care', <HeartOutlined />, [
      getItem('客户服务', '/care/service'),
      getItem('客户服务异常', '/care/anomaly'),
      getItem('客户服务已完成', '/care/done'),
    ]),
    getItem('结项转售后', '/handover', <SolutionOutlined />, [
      getItem('结项转售后信息', '/handover/list'),
      getItem('结项转售后异常', '/handover/anomaly'),
    ]),
    getItem('摸家底', '/mojiadi', <DatabaseOutlined />, [
      getItem('摸家底信息', '/mojiadi/list'),
    ]),
    getItem('商务推广', '/business-promotion', <RiseOutlined />, [
      getItem('商务推广信息', '/business-promotion/list'),
      getItem('线索跟进', '/business-promotion/lead-follow-up'),
    ]),
    settingsChildren.length > 0 && getItem('系统设置', '/settings', <SettingOutlined />, settingsChildren),
  ].filter(Boolean) as MenuItem[];
}

export default function MainLayout() {
  return (
    <PermissionProvider>
      <MainLayoutContent />
    </PermissionProvider>
  );
}

function MainLayoutContent() {
  const { message } = App.useApp();
  const permission = usePermission();
  const [collapsed, setCollapsed] = useState(false);
  const navigate = useNavigate();
  const location = useLocation();
  const fileInputRef = useRef<HTMLInputElement>(null);

  const [nickName, setNickName] = useState('');
  const [avatarUrl, setAvatarUrl] = useState('');
  const [todoCount, setTodoCount] = useState(0);
  const menuItems = useMemo(() => buildMenuItems(permission), [permission]);

  useEffect(() => {
    getInfo().then(res => {
      const u = res.user;
      setNickName(u?.nickName || u?.userName || '');
      if (u?.avatar) setAvatarUrl('/api' + u.avatar);
    }).catch(() => {});
    listTodos({ todoStatus: '待处理', pageNum: 1, pageSize: 1 }).then(res => {
      setTodoCount(res.total || 0);
    }).catch(() => {});
  }, []);

  const handleAvatarUpload = () => {
    fileInputRef.current?.click();
  };

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (file.size > 1024 * 1024) {
      message.error('头像文件不能超过 1MB');
      e.target.value = '';
      return;
    }
    if (!/^image\/(jpeg|png|gif|bmp|webp)$/.test(file.type)) {
      message.error('请上传图片文件（jpg/png/gif/bmp/webp）');
      e.target.value = '';
      return;
    }
    const formData = new FormData();
    formData.append('avatarfile', file);
    try {
      const res: any = await request.post('/system/user/profile/avatar', formData);
      const imgUrl = res.imgUrl;
      if (imgUrl) {
        setAvatarUrl('/api' + imgUrl);
        message.success('头像上传成功');
      }
    } catch {
      // 拦截器已处理错误
    }
    e.target.value = '';
  };

  const selectedKeys = [location.pathname];
  const pathParts = location.pathname.split('/');
  const openKeys = pathParts.length >= 2 ? ['/' + pathParts[1] + (pathParts[1] === 'task' && pathParts[2] ? '-' + pathParts[2] : '')] : [];
  const computedOpenKeys = location.pathname.startsWith('/task-summary')
    ? ['/task-summary']
    : ['/' + pathParts[1]];

  const userMenu: MenuProps['items'] = [
    { key: 'avatar', label: '上传头像', icon: <CameraOutlined />, onClick: handleAvatarUpload },
    { type: 'divider' },
    { key: 'logout', label: '退出登录', icon: <LogoutOutlined />, onClick: () => { localStorage.removeItem('token'); navigate('/login'); } },
  ];

  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Sider
        collapsible
        collapsed={collapsed}
        onCollapse={setCollapsed}
        trigger={null}
        width={220}
        style={{
          overflow: 'auto',
          height: '100vh',
          position: 'fixed',
          left: 0,
          top: 0,
          bottom: 0,
          background: 'linear-gradient(180deg, #001529 0%, #002140 100%)',
        }}
      >
        <div style={{
          height: 64,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          borderBottom: '1px solid rgba(255,255,255,0.1)',
        }}>
          <Text strong style={{ color: '#fff', fontSize: collapsed ? 14 : 16, whiteSpace: 'nowrap' }}>
            {collapsed ? 'CRM' : '客服看板系统'}
          </Text>
        </div>
        <Menu
          theme="dark"
          mode="inline"
          selectedKeys={selectedKeys}
          defaultOpenKeys={computedOpenKeys}
          items={menuItems}
          onClick={({ key }) => navigate(key)}
          style={{ borderRight: 0 }}
        />
      </Sider>
      <Layout style={{ marginLeft: collapsed ? 80 : 220, transition: 'margin-left 0.2s', height: '100vh' }}>
        <Header style={{
          padding: '0 24px',
          background: 'rgba(255, 255, 255, 0.85)',
          backdropFilter: 'blur(12px)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          boxShadow: '0 1px 3px rgba(0, 0, 0, 0.04)',
          zIndex: 10,
          borderBottom: '1px solid rgba(0, 0, 0, 0.04)',
          flexShrink: 0,
        }}>
          <Space>
            {collapsed
              ? <MenuUnfoldOutlined onClick={() => setCollapsed(false)} style={{ fontSize: 18, cursor: 'pointer' }} />
              : <MenuFoldOutlined onClick={() => setCollapsed(true)} style={{ fontSize: 18, cursor: 'pointer' }} />
            }
          </Space>
          <Space size={24}>
            <Badge count={todoCount} size="small" overflowCount={99}>
              <BellOutlined style={{ fontSize: 18, cursor: 'pointer' }} onClick={() => navigate('/todo')} />
            </Badge>
            <Dropdown menu={{ items: userMenu }} placement="bottomRight">
              <Space style={{ cursor: 'pointer' }}>
                {avatarUrl
                  ? <Avatar size="small" src={avatarUrl} />
                  : <Avatar size="small" icon={<UserOutlined />} style={{ backgroundColor: '#1890FF' }} />}
                <Text>{nickName}</Text>
              </Space>
            </Dropdown>
            <input
              ref={fileInputRef}
              type="file"
              accept="image/*"
              style={{ display: 'none' }}
              onChange={handleFileChange}
            />
          </Space>
        </Header>
        <Content style={{ margin: '0 16px 0', padding: 20, background: '#f5f7fa', borderRadius: '0 0 10px 10px', flex: 1, overflowY: 'auto' }}>
          <OverdueAlert />
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  );
}
