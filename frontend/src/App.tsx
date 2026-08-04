import { lazy, Suspense, type ReactNode } from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { Spin } from 'antd';
import MainLayout from './layouts/MainLayout';
import { usePermission, type PermissionState } from './contexts/PermissionContext';

const Login = lazy(() => import('./pages/Login'));
const Dashboard = lazy(() => import('./pages/Dashboard'));
const TodoList = lazy(() => import('./pages/Todo'));

const TaskSummaryWeekly = lazy(() => import('./pages/TaskSummary/WeeklyReport'));
const TaskSummaryWeeklyAnalysis = lazy(() => import('./pages/TaskSummary/WeeklyAnalysis'));
const TaskSummaryCompleted = lazy(() => import('./pages/TaskSummary/CompletedSummary'));
const TaskSummaryCompletedAnalysis = lazy(() => import('./pages/TaskSummary/CompletedAnalysis'));
const TaskSummaryForecastAnalysis = lazy(() => import('./pages/TaskSummary/ForecastAnalysis'));
const TaskSummaryDataQuery = lazy(() => import('./pages/TaskSummary/DataQuery'));

const PatchTask = lazy(() => import('./pages/Patch/PatchTask'));
const TaskDispatch = lazy(() => import('./pages/TaskDispatch'));

const ContractList = lazy(() => import('./pages/Contract/List'));
const ContractAnomaly = lazy(() => import('./pages/Contract/Anomaly'));
const InvoiceList = lazy(() => import('./pages/Invoice/List'));
const InvoiceAnomaly = lazy(() => import('./pages/Invoice/Anomaly'));
const PaymentList = lazy(() => import('./pages/Payment/List'));
const PaymentAnomaly = lazy(() => import('./pages/Payment/Anomaly'));
const InvoiceChange = lazy(() => import('./pages/Invoice/Change'));
const PaymentChange = lazy(() => import('./pages/Payment/Change'));
const IssueList = lazy(() => import('./pages/Issue/List'));
const IssueAnomaly = lazy(() => import('./pages/Issue/Anomaly'));
const PatchList = lazy(() => import('./pages/Patch/List'));
const PatchAnomaly = lazy(() => import('./pages/Patch/Anomaly'));
const CareServiceList = lazy(() => import('./pages/CustomerCare/ServiceList'));
const CareServiceAnomaly = lazy(() => import('./pages/CustomerCare/ServiceAnomaly'));
const CareServiceDone = lazy(() => import('./pages/CustomerCare/ServiceDone'));
const HandoverList = lazy(() => import('./pages/ProjectHandover/List'));
const HandoverAnomaly = lazy(() => import('./pages/ProjectHandover/Anomaly'));
const MojiadiList = lazy(() => import('./pages/Mojiadi/List'));
const BusinessLeadList = lazy(() => import('./pages/BusinessLead/List'));
const BusinessPromotionList = lazy(() => import('./pages/BusinessPromotion/List'));

const UserManagement = lazy(() => import('./pages/Settings/UserManagement'));
const OperationLog = lazy(() => import('./pages/Settings/OperationLog'));
const RoleManagement = lazy(() => import('./pages/Settings/RoleManagement'));
const CustomerManagement = lazy(() => import('./pages/Settings/CustomerManagement'));

const Loading = () => (
  <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', height: '50vh' }}>
    <Spin size="large" />
  </div>
);

function RequirePermission({
  allow,
  children,
}: {
  allow: (permission: PermissionState) => boolean;
  children: ReactNode;
}) {
  const permission = usePermission();
  if (!permission.loaded) return <Loading />;
  return allow(permission) ? <>{children}</> : <Navigate to="/dashboard" replace />;
}

export default function App() {
  return (
    <Suspense fallback={<Loading />}>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="/" element={<MainLayout />}>
          <Route index element={<Navigate to="/dashboard" replace />} />
          <Route path="dashboard" element={<Dashboard />} />
          <Route path="todo" element={<TodoList />} />

          <Route path="task-dispatch" element={<TaskDispatch />} />

          <Route path="task-summary/weekly" element={<RequirePermission allow={(p) => p.isLeader}><TaskSummaryWeekly /></RequirePermission>} />
          <Route path="task-summary/weekly-analysis" element={<RequirePermission allow={(p) => p.isLeader}><TaskSummaryWeeklyAnalysis /></RequirePermission>} />
          <Route path="task-summary/completed" element={<RequirePermission allow={(p) => p.isLeader}><TaskSummaryCompleted /></RequirePermission>} />
          <Route path="task-summary/completed-analysis" element={<RequirePermission allow={(p) => p.isLeader}><TaskSummaryCompletedAnalysis /></RequirePermission>} />
          <Route path="task-summary/forecast-analysis" element={<RequirePermission allow={(p) => p.isLeader}><TaskSummaryForecastAnalysis /></RequirePermission>} />
          <Route path="task-summary/data-query" element={<RequirePermission allow={(p) => p.isLeader}><TaskSummaryDataQuery /></RequirePermission>} />
          <Route path="task-summary/personal" element={<Navigate to="/task-summary/weekly" replace />} />
          <Route path="task-summary/superior" element={<Navigate to="/task-summary/weekly" replace />} />



          <Route path="contract/list" element={<ContractList />} />
          <Route path="contract/anomaly" element={<ContractAnomaly />} />
          <Route path="invoice/list" element={<InvoiceList />} />
          <Route path="invoice/anomaly" element={<InvoiceAnomaly />} />
          <Route path="invoice/change" element={<InvoiceChange />} />
          <Route path="payment/list" element={<PaymentList />} />
          <Route path="payment/anomaly" element={<PaymentAnomaly />} />
          <Route path="payment/change" element={<PaymentChange />} />
          <Route path="issue/list" element={<IssueList />} />
          <Route path="issue/anomaly" element={<IssueAnomaly />} />
          <Route path="patch/list" element={<PatchList />} />
          <Route path="patch/anomaly" element={<PatchAnomaly />} />
          {/* 已从侧边菜单移除「补丁任务」，但保留路由供首页看板/待办的深链下钻使用；V5.4：仅 admin 可见 */}
          <Route path="patch/task" element={<RequirePermission allow={(p) => p.canSystemSettings}><PatchTask /></RequirePermission>} />
          <Route path="care/service" element={<CareServiceList />} />
          <Route path="care/anomaly" element={<CareServiceAnomaly />} />
          <Route path="care/done" element={<CareServiceDone />} />
          <Route path="handover/list" element={<HandoverList />} />
          <Route path="handover/anomaly" element={<HandoverAnomaly />} />
          <Route path="mojiadi/list" element={<MojiadiList />} />
          <Route path="business-promotion/list" element={<BusinessPromotionList />} />
          <Route path="business-promotion/lead-follow-up" element={<BusinessLeadList />} />

          <Route path="settings/users" element={<RequirePermission allow={(p) => p.canViewUserSettings}><UserManagement /></RequirePermission>} />
          <Route path="settings/logs" element={<RequirePermission allow={(p) => p.canSystemSettings}><OperationLog /></RequirePermission>} />
          <Route path="settings/roles" element={<RequirePermission allow={(p) => p.canViewUserRoleSettings}><RoleManagement /></RequirePermission>} />
          <Route path="settings/customers" element={<RequirePermission allow={(p) => p.canSystemSettings}><CustomerManagement /></RequirePermission>} />
        </Route>
      </Routes>
    </Suspense>
  );
}
