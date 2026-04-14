import { lazy, Suspense } from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { Spin } from 'antd';
import MainLayout from './layouts/MainLayout';

const Login = lazy(() => import('./pages/Login'));
const Dashboard = lazy(() => import('./pages/Dashboard'));
const TodoList = lazy(() => import('./pages/Todo'));

const TaskSummaryWeekly = lazy(() => import('./pages/TaskSummary/WeeklyReport'));
const TaskSummaryWeeklyAnalysis = lazy(() => import('./pages/TaskSummary/WeeklyAnalysis'));
const TaskSummaryCompleted = lazy(() => import('./pages/TaskSummary/CompletedSummary'));
const TaskSummaryCompletedAnalysis = lazy(() => import('./pages/TaskSummary/CompletedAnalysis'));

const PatchTask = lazy(() => import('./pages/Patch/PatchTask'));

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

const UserManagement = lazy(() => import('./pages/Settings/UserManagement'));
const RoleManagement = lazy(() => import('./pages/Settings/RoleManagement'));
const CustomerManagement = lazy(() => import('./pages/Settings/CustomerManagement'));

const Loading = () => (
  <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', height: '50vh' }}>
    <Spin size="large" />
  </div>
);

export default function App() {
  return (
    <Suspense fallback={<Loading />}>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="/" element={<MainLayout />}>
          <Route index element={<Navigate to="/dashboard" replace />} />
          <Route path="dashboard" element={<Dashboard />} />
          <Route path="todo" element={<TodoList />} />

          <Route path="task-summary/weekly" element={<TaskSummaryWeekly />} />
          <Route path="task-summary/weekly-analysis" element={<TaskSummaryWeeklyAnalysis />} />
          <Route path="task-summary/completed" element={<TaskSummaryCompleted />} />
          <Route path="task-summary/completed-analysis" element={<TaskSummaryCompletedAnalysis />} />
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
          <Route path="patch/task" element={<PatchTask />} />
          <Route path="care/service" element={<CareServiceList />} />
          <Route path="care/anomaly" element={<CareServiceAnomaly />} />
          <Route path="care/done" element={<CareServiceDone />} />

          <Route path="settings/users" element={<UserManagement />} />
          <Route path="settings/roles" element={<RoleManagement />} />
          <Route path="settings/customers" element={<CustomerManagement />} />
        </Route>
      </Routes>
    </Suspense>
  );
}
