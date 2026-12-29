import { useState, useEffect, useRef, useMemo } from 'react';
import { Outlet, useNavigate, useLocation } from 'react-router-dom';
import { Layout, Menu, Badge, Avatar, Dropdown, Space, Typography, App, ConfigProvider } from 'antd';
import {
  HomeOutlined, UnorderedListOutlined, FileTextOutlined, FileProtectOutlined,
  DollarOutlined, ToolOutlined, BuildOutlined, HeartOutlined,
  SettingOutlined, UserOutlined, BellOutlined,
  MenuFoldOutlined, MenuUnfoldOutlined, LogoutOutlined, TeamOutlined,
  BarChartOutlined, CameraOutlined, SolutionOutlined, DatabaseOutlined,
  ThunderboltOutlined, FileSearchOutlined, RiseOutlined, BgColorsOutlined,
} from '@ant-design/icons';
import type { MenuProps } from 'antd';
import { getInfo } from '../api/auth';
import { listTodos } from '../api/todo';
import request from '../utils/request';
import { PermissionProvider, usePermission, type PermissionState } from '../contexts/PermissionContext';
import OverdueAlert from '../pages/TaskDispatch/OverdueAlert';
import { FieldRulesBoundary } from '../contexts/FieldRuleContext';
import DataValidationNotice from '../components/DataValidationNotice';
import { getSidebarTheme, saveSidebarTheme, type SidebarTheme } from '../api/appearance';

const { Header, Sider, Content } = Layout;
const { Text } = Typography;

const sidebarThemes = {
  original: { label: '原版' },
  blue: { label: '浅雾蓝', background: '#ffffff', color: '#4b5563', line: '#edf2f7', hover: '#f5f7fa', accent: '#1890ff', selected: '#edf5ff' },
  graphite: { label: '石墨灰', background: '#232b39', color: '#d4dce9', line: '#394253', hover: '#303b4e', accent: '#b4d2ff', selected: '#344862' },
};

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
  if (permission.canAiAgent && permission.canAiAgentManage) {
    settingsChildren.push(getItem('AI 模型与技能', '/settings/ai-agent', <SettingOutlined />));
  }

  return [
    getItem('首页看板', '/dashboard', <HomeOutlined />),
    ['admin', 'data_entry'].includes(permission.roleLevel) && getItem('我的待办', '/todo', <UnorderedListOutlined />),
    getItem('任务处理', '/task-dispatch', <ThunderboltOutlined />, [
      getItem('我的任务', '/task-dispatch/mine'),
      getItem('任务台账', '/task-dispatch/ledger'),
      permission.isLeader && getItem('任务下发', '/task-dispatch/assign'),
    ].filter(Boolean) as MenuItem[]),
    permission.isLeader && permission.canDepartmentReport && getItem('部门汇报', '/department-report', <FileSearchOutlined />),
    getItem('数据分析', '/task-summary', <BarChartOutlined />, [
      getItem('周报进度监控', '/task-summary/weekly'),
      getItem('已完成分析', '/task-summary/completed-analysis'),
      getItem('预测分析', '/task-summary/forecast-analysis'),
      permission.isLeader && permission.canAiAgent && getItem('AI 数据核查', '/task-summary/ai-audit'),
    ].filter(Boolean) as MenuItem[]),
    getItem('数据维护', '/data-maintenance', <DatabaseOutlined />, [
      getItem('已完成填报', '/data-maintenance/completed'),
      getItem('预测填报', '/data-maintenance/forecast'),
      getItem('新签预测', '/data-maintenance/sign-forecast'),
      permission.isLeader && getItem('客户管理', '/data-maintenance/customers'),
    ].filter(Boolean) as MenuItem[]),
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
      getItem('客户服务总览', '/care/service'),
      getItem('客户服务异常', '/care/anomaly'),
      getItem('客户服务情况', '/care/done'),
    ]),
    getItem('结项转售后', '/handover', <SolutionOutlined />, [
      getItem('结项转售后信息', '/handover/list'),
      getItem('结项转售后异常', '/handover/anomaly'),
    ]),
    getItem('摸家底', '/mojiadi', <DatabaseOutlined />, [
      getItem('摸家底信息', '/mojiadi/list'),
    ]),
    getItem('商务推广', '/business-promotion', <RiseOutlined />, [
      getItem('制度升级推广', '/business-promotion/list'),
      getItem('市场调研推广', '/business-promotion/market-research'),
      getItem('线索跟进', '/business-promotion/lead-follow-up'),
      getItem('线索变更', '/business-promotion/signing-change'),
      permission.isLeader && getItem('中标信息', '/business-promotion/bid-info'),
      permission.canProjectForecast && getItem('线索动作预测', '/business-promotion/project-forecast'),
    ].filter(Boolean) as MenuItem[]),
    getItem('短目标', '/short-goal', <UnorderedListOutlined />),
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
  const location = useLocation();
  const [collapsed, setCollapsed] = useState(false);
  const [sidebarTheme, setSidebarTheme] = useState<SidebarTheme>('original');
  const [sidebarThemeSaving, setSidebarThemeSaving] = useState(false);
  const sidebarRequest = useRef(0);
  const sidebarSaving = useRef(false);
  const sidebarPalette = sidebarTheme === 'original' ? null : sidebarThemes[sidebarTheme];

  useEffect(() => {
    if (!permission.loaded) return;
    let pending = false;
    const refresh = () => {
      if (document.hidden || sidebarSaving.current || pending) return;
      pending = true;
      const version = ++sidebarRequest.current;
      getSidebarTheme().then(res => {
        if (version === sidebarRequest.current) setSidebarTheme(res.data === 'blue' || res.data === 'graphite' ? res.data : 'original');
      }).catch(() => { /* 请求拦截器提示失败，保留当前配色。 */ }).finally(() => { pending = false; });
    };
    refresh();
    window.addEventListener('focus', refresh);
    document.addEventListener('visibilitychange', refresh);
    return () => {
      ++sidebarRequest.current;
      window.removeEventListener('focus', refresh);
      document.removeEventListener('visibilitychange', refresh);
    };
  }, [permission.loaded, location.pathname]);

  const changeSidebarTheme: MenuProps['onClick'] = async ({ key }) => {
    if (permission.roleLevel !== 'admin' || sidebarSaving.current || (key !== 'original' && key !== 'blue' && key !== 'graphite')) return;
    sidebarSaving.current = true;
    setSidebarThemeSaving(true);
    ++sidebarRequest.current;
    try {
      await saveSidebarTheme(key);
      setSidebarTheme(key);
    } catch {
      // 请求拦截器提示失败；保存成功后才应用新配色。
    } finally {
      sidebarSaving.current = false;
      setSidebarThemeSaving(false);
    }
  };
  const navigate = useNavigate();
  const filteredWorkspace = ['/data-maintenance/completed', '/data-maintenance/forecast', '/todo', '/task-dispatch/mine', '/task-dispatch/ledger', '/settings/roles'].includes(location.pathname)
    || location.pathname === '/settings/users' && permission.roleLevel !== 'staff';
  const recordWorkspace = ['/data-maintenance/sign-forecast', '/data-maintenance/customers', '/short-goal', '/settings/logs', '/task-dispatch/assign'].includes(location.pathname)
    || /^\/(contract|invoice|payment|issue|patch|care|handover|mojiadi|business-promotion)(\/|$)/.test(location.pathname);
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
  }, []);

  useEffect(() => {
    if (!['admin', 'data_entry'].includes(permission.roleLevel)) return;
    listTodos({ todoStatus: '待处理', pageNum: 1, pageSize: 1 }).then(res => {
      setTodoCount(res.total || 0);
    }).catch(() => {});
  }, [permission.roleLevel]);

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

  const selectedKeys = [location.pathname.startsWith('/task-summary/ai-audit/') ? '/task-summary/ai-audit' : location.pathname];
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
      <ConfigProvider theme={sidebarPalette ? { components: { Menu: {
        darkItemBg: sidebarPalette.background,
        darkSubMenuItemBg: 'transparent',
        darkPopupBg: sidebarPalette.background,
        darkItemColor: sidebarPalette.color,
        darkItemHoverColor: sidebarTheme === 'blue' ? sidebarPalette.color : sidebarPalette.accent,
        darkItemHoverBg: sidebarPalette.hover,
        darkItemSelectedColor: sidebarPalette.accent,
        darkItemSelectedBg: sidebarPalette.selected,
      } } } : undefined}>
      <Sider
        className="crm-sidebar"
        data-sidebar-theme={sidebarTheme}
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
          background: sidebarPalette?.background ?? 'linear-gradient(180deg, #001529 0%, #002140 100%)',
        }}
      >
        <div style={{
          height: 64,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          borderBottom: `1px solid ${sidebarPalette?.line ?? 'rgba(255,255,255,0.1)'}`,
        }}>
          <Text strong style={{ color: sidebarTheme === 'blue' ? '#1f2933' : sidebarPalette?.color ?? '#fff', fontSize: collapsed ? 14 : 16, whiteSpace: 'nowrap' }}>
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
        {permission.roleLevel === 'admin' && (
          <div className="crm-sidebar-theme-picker" style={{
            background: sidebarPalette?.background ?? '#002140',
            borderTop: `1px solid ${sidebarPalette?.line ?? 'rgba(255,255,255,0.1)'}`,
          }}>
            <Dropdown trigger={['click']} placement="topRight" menu={{
              items: Object.entries(sidebarThemes).map(([key, theme]) => ({ key, label: theme.label })),
              selectable: true,
              selectedKeys: [sidebarTheme],
              onClick: changeSidebarTheme,
            }}>
              <button type="button" disabled={sidebarThemeSaving} aria-label={`侧栏配色：${sidebarThemes[sidebarTheme].label}`} title="切换全系统侧栏配色"
                style={{ color: sidebarTheme === 'blue' ? '#667085' : sidebarPalette?.color ?? 'rgba(255,255,255,0.65)' }}>
                <BgColorsOutlined />
                {!collapsed && <span>侧栏配色 · {sidebarThemes[sidebarTheme].label}</span>}
              </button>
            </Dropdown>
          </div>
        )}
      </Sider>
      </ConfigProvider>
      <Layout style={{ marginLeft: collapsed ? 80 : 220, transition: 'margin-left 0.2s', height: '100vh' }}>
        <Header style={{
          height: 48,
          lineHeight: '48px',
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
            {['admin', 'data_entry'].includes(permission.roleLevel) && (
              <Badge count={todoCount} size="small" overflowCount={99}>
                <BellOutlined style={{ fontSize: 18, cursor: 'pointer' }} onClick={() => navigate('/todo')} />
              </Badge>
            )}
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
        <Content className={filteredWorkspace ? 'crm-filtered-workspace' : location.pathname === '/task-dispatch/assign' ? 'crm-record-workspace crm-dispatch-workspace' : recordWorkspace ? 'crm-record-workspace' : undefined} style={{ margin: '0 16px 0', padding: ['/data-maintenance/completed', '/data-maintenance/forecast'].includes(location.pathname) ? '0 20px' : 20, background: '#f5f7fa', borderRadius: '0 0 10px 10px', flex: 1, overflowY: 'auto' }}>
          {permission.isLeader && <OverdueAlert />}
          <FieldRulesBoundary>{permission.loaded && <Outlet />}</FieldRulesBoundary>
          <DataValidationNotice key={location.key} />
        </Content>
      </Layout>
    </Layout>
  );
}
