import React from 'react';
import { Navigate, Route } from 'react-router';

import ErrorBoundaryRoutes from 'app/shared/error/error-boundary-routes';

import Configuration from './configuration/configuration';
import Docs from './docs/docs';
import Health from './health/health';
import Logs from './logs/logs';
import Metrics from './metrics/metrics';
import UserManagement from './user-management';
import AdminLayout from './layout/admin-layout';
import InstructorApplications from './instructor-applications/instructor-applications';
import AdminCatalog from './catalog/admin-catalog';
import AdminPremiumManagement from './premium-packages/admin-premium-management';
import AdminAuditLogs from './audit-logs/admin-audit-logs';
import TicketList from 'app/modules/support-tickets/ticket-list';
import TicketDetail from 'app/modules/support-tickets/ticket-detail';
import FeedbackAdminList from './feedback/feedback-admin-list';
import FeedbackAdminDetail from './feedback/feedback-admin-detail';
import KnowledgeGraphAdmin from './knowledge-graph/knowledge-graph';
import { CourseReviewList, CourseReviewDetail } from './reviewer';
import AdminSystemCourseList from './system-courses/system-course-list';
import { CourseBuilder } from 'app/modules/instructor/course-builder/course-builder';
import AdminFinance from 'app/modules/finance/admin-finance';

const AdminUserManagement = () => {
  return (
    <AdminLayout>
      <main className="admin-page-content">
        <UserManagement />
      </main>
    </AdminLayout>
  );
};

const AdministrationRoutes = () => (
  <div>
    <ErrorBoundaryRoutes>
      <Route path="user-management/*" element={<AdminUserManagement />} />
      <Route path="instructor-applications" element={<InstructorApplications />} />
      <Route path="course-review" element={<CourseReviewList />} />
      <Route path="course-review/:id" element={<CourseReviewDetail />} />
      <Route path="course-reviews" element={<CourseReviewList />} />
      <Route path="course-reviews/:id" element={<CourseReviewDetail />} />
      <Route path="system-courses" element={<AdminSystemCourseList />} />
      <Route element={<CourseBuilder mode="system" />}>
        <Route path="system-courses/new" element={<React.Fragment />} />
        <Route path="system-courses/:id/builder" element={<React.Fragment />} />
      </Route>
      <Route path="catalog" element={<AdminCatalog />} />
      <Route path="premium-packages" element={<AdminPremiumManagement />} />
      <Route path="premium-orders" element={<Navigate to="/admin/premium-packages#premium-orders" replace />} />
      <Route path="audit-logs" element={<AdminAuditLogs />} />
      <Route path="finance" element={<AdminFinance />} />
      <Route path="support-tickets" element={<TicketList admin />} />
      <Route path="support-tickets/:id" element={<TicketDetail admin />} />
      <Route path="feedback" element={<FeedbackAdminList />} />
      <Route path="feedback/:id" element={<FeedbackAdminDetail />} />
      <Route path="knowledge-graph" element={<KnowledgeGraphAdmin />} />
      <Route path="health" element={<Health />} />
      <Route path="metrics" element={<Metrics />} />
      <Route path="configuration" element={<Configuration />} />
      <Route path="logs" element={<Logs />} />
      <Route path="docs" element={<Docs />} />
    </ErrorBoundaryRoutes>
  </div>
);

export default AdministrationRoutes;
