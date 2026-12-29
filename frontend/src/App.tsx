import { lazy, Suspense, type ReactNode } from 'react';
import { Routes, Route, Navigate, useLocation, useParams } from 'react-router-dom';
import { Spin } from 'antd';
import MainLayout from './layouts/MainLayout';
import { usePermission, type PermissionState } from './contexts/PermissionContext';

const Login = lazy(() => import('./pages/Login'));
const Dashboard = lazy(() => import('./pages/Dashboard'));
const TodoList = lazy(() => import('./pages/Todo'));

const TaskSummaryWeekly = lazy(() => import('./pages/TaskSummary/WeeklyReport'));
const TaskSummaryCompleted = lazy(() => import('./pages/TaskSummary/CompletedSummary'));
const TaskSummaryCompletedAnalysis = lazy(() => import('./pages/TaskSummary/CompletedAnalysis'));
const TaskSummaryForecastAnalysis = lazy(() => import('./pages/TaskSummary/ForecastAnalysis'));
const TaskSummaryProjectForecast = lazy(() => import('./pages/TaskSummary/ProjectForecastTracking'));
const SignForecast = lazy(() => import('./pages/TaskSummary/SignForecast'));
const AiAgent = lazy(() => import('./pages/AiAgent'));
const DepartmentReport = lazy(() => import('./pages/AiAgent/DepartmentReport'));
const AiAgentSettings = lazy(() => import('./pages/AiAgent/Settings'));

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
const SigningChange = lazy(() => import('./pages/BusinessLead/SigningChange'));
const MarketResearch = lazy(() => import('./pages/BusinessPromotion/MarketResearch'));
const BusinessPromotionList = lazy(() => import('./pages/BusinessPromotion/List'));
const BidInfoList = lazy(() => import('./pages/BusinessPromotion/BidInfo'));
const ShortGoal = lazy(() => import('./pages/ShortGoal'));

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

function LegacyAiAuditRedirect() {
  const { sessionId } = useParams();
  const { search, hash } = useLocation();
  return <Navigate to={`/task-summary/ai-audit${sessionId ? `/${encodeURIComponent(sessionId)}` : ''}${search}${hash}`} replace />;
}

function LegacyTaskDispatchRedirect() {
  const { isLeader } = usePermission();
  const { search, hash } = useLocation();
  const view = isLeader ? 'assign' : 'mine';
  return <Navigate to={`/task-dispatch/${view}${search}${hash}`} replace />;
}

export default function App() {
  return (
    <Suspense fallback={<Loading />}>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="/" element={<MainLayout />}>
          <Route index element={<Navigate to="/dashboard" replace />} />
          <Route path="dashboard" element={<Dashboard />} />
          <Route path="todo" element={<RequirePermission allow={(p) => ['admin', 'data_entry'].includes(p.roleLevel)}><TodoList /></RequirePermission>} />

          <Route path="task-dispatch" element={<RequirePermission allow={(p) => p.loaded}><LegacyTaskDispatchRedirect /></RequirePermission>} />
          <Route path="task-dispatch/mine" element={<RequirePermission allow={(p) => p.loaded}><TaskDispatch key="mine" view="mine" /></RequirePermission>} />
          <Route path="task-dispatch/ledger" element={<RequirePermission allow={(p) => p.loaded}><TaskDispatch key="ledger" view="ledger" /></RequirePermission>} />
          <Route path="task-dispatch/assign" element={<RequirePermission allow={(p) => p.isLeader}><TaskDispatch key="assign" view="assign" /></RequirePermission>} />
          <Route path="department-report" element={<RequirePermission allow={(p) => p.isLeader && p.canDepartmentReport}><DepartmentReport /></RequirePermission>} />
          <Route path="ai-audit/:sessionId?" element={<LegacyAiAuditRedirect />} />
          <Route path="task-summary/ai-audit/:sessionId?" element={<RequirePermission allow={(p) => p.isLeader && p.canAiAgent}><AiAgent /></RequirePermission>} />

          <Route path="task-summary/weekly" element={<RequirePermission allow={(p) => p.loaded}><TaskSummaryWeekly /></RequirePermission>} />
          <Route path="data-maintenance/completed" element={<RequirePermission allow={(p) => p.loaded}><TaskSummaryCompleted /></RequirePermission>} />
          <Route path="data-maintenance/forecast" element={<RequirePermission allow={(p) => p.loaded}><TaskSummaryForecastAnalysis key="fill" mode="fill" /></RequirePermission>} />
          <Route path="data-maintenance/sign-forecast" element={<RequirePermission allow={(p) => p.loaded}><SignForecast /></RequirePermission>} />
          <Route path="data-maintenance/customers" element={<RequirePermission allow={(p) => p.isLeader}><CustomerManagement /></RequirePermission>} />
          <Route path="task-summary/completed" element={<Navigate to="/data-maintenance/completed" replace />} />
          <Route path="task-summary/completed-analysis" element={<RequirePermission allow={(p) => p.loaded}><TaskSummaryCompletedAnalysis /></RequirePermission>} />
          <Route path="task-summary/forecast-analysis" element={<RequirePermission allow={(p) => p.loaded}><TaskSummaryForecastAnalysis key="analysis" mode="analysis" /></RequirePermission>} />
          <Route path="task-summary/sign-forecast" element={<Navigate to="/data-maintenance/sign-forecast" replace />} />
          <Route path="task-summary/project-forecast" element={<Navigate to="/business-promotion/project-forecast" replace />} />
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
          <Route path="patch/task" element={<RequirePermission allow={(p) => p.isLeader}><PatchTask /></RequirePermission>} />
          <Route path="care/service" element={<CareServiceList />} />
          <Route path="care/anomaly" element={<CareServiceAnomaly />} />
          <Route path="care/done" element={<CareServiceDone />} />
          <Route path="handover/list" element={<HandoverList />} />
          <Route path="handover/anomaly" element={<HandoverAnomaly />} />
          <Route path="mojiadi/list" element={<MojiadiList />} />
          <Route path="business-promotion/market-research" element={<MarketResearch />} />
          <Route path="business-promotion/list" element={<BusinessPromotionList />} />
          <Route path="business-promotion/lead-follow-up" element={<BusinessLeadList />} />
          <Route path="business-promotion/signing-change" element={<SigningChange />} />
          <Route path="business-promotion/bid-info" element={<RequirePermission allow={(p) => p.isLeader}><BidInfoList /></RequirePermission>} />
          <Route path="business-promotion/project-forecast" element={<RequirePermission allow={(p) => p.canProjectForecast}><TaskSummaryProjectForecast /></RequirePermission>} />
          <Route path="short-goal" element={<RequirePermission allow={(p) => p.loaded}><ShortGoal /></RequirePermission>} />

          <Route path="settings/users" element={<RequirePermission allow={(p) => p.canViewUserSettings}><UserManagement /></RequirePermission>} />
          <Route path="settings/logs" element={<RequirePermission allow={(p) => p.canSystemSettings}><OperationLog /></RequirePermission>} />
          <Route path="settings/roles" element={<RequirePermission allow={(p) => p.canViewUserRoleSettings}><RoleManagement /></RequirePermission>} />
          <Route path="settings/customers" element={<Navigate to="/data-maintenance/customers" replace />} />
          <Route path="settings/ai-agent" element={<RequirePermission allow={(p) => p.canAiAgent && p.canAiAgentManage}><AiAgentSettings /></RequirePermission>} />
        </Route>
      </Routes>
    </Suspense>
  );
}
