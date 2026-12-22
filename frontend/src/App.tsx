import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider } from './contexts/AuthContext';
import { ToastProvider } from './contexts/ToastContext';
import AppLayout from './layouts/AppLayout';
import ProtectedRoute from './routes/ProtectedRoute';
import { HomePage, LoginPage, RegisterPage, ReportDetailPage, ReportsPage } from './pages/PublicPages';
import DashboardPage from './pages/DashboardPage';
import ReportFormPage from './pages/ReportFormPage';
import MyReportsPage from './pages/MyReportsPage';
import MyReportDetailPage from './pages/MyReportDetailPage';
import { ClaimDetailPage, ClaimsPage } from './pages/ClaimPages';
import { NotificationsPage, ProfilePage } from './pages/NotificationsProfilePages';
import {
  AdminCategoriesPage, AdminClaimDetailPage, AdminClaimsPage, AdminDashboardPage,
  AdminMatchDetailPage, AdminMatchesPage, AdminPendingReportsPage, AdminReportDetailPage,
} from './pages/AdminPages';
import AdminInstitutionsPage from './pages/AdminInstitutionsPage';

export default function App() {
  return (
    <AuthProvider>
      <ToastProvider>
      <BrowserRouter>
        <Routes>
          <Route element={<AppLayout />}>
            <Route index element={<HomePage />} />
            <Route path="ilanlar" element={<ReportsPage />} />
            <Route path="ilanlar/:id" element={<ReportDetailPage />} />
            <Route path="giris" element={<LoginPage />} />
            <Route path="kayit" element={<RegisterPage />} />
            <Route element={<ProtectedRoute />}>
              <Route path="panel" element={<DashboardPage />} />
              <Route path="panel/ilan/yeni" element={<ReportFormPage />} />
              <Route path="panel/ilanlarim" element={<MyReportsPage />} />
              <Route path="panel/ilanlarim/:id" element={<MyReportDetailPage />} />
              <Route path="panel/ilanlarim/:id/duzenle" element={<ReportFormPage />} />
              <Route path="panel/taleplerim" element={<ClaimsPage />} />
              <Route path="panel/taleplerim/:id" element={<ClaimDetailPage />} />
              <Route path="panel/bildirimler" element={<NotificationsPage />} />
              <Route path="panel/profil" element={<ProfilePage />} />
            </Route>
            <Route element={<ProtectedRoute admin />}>
              <Route path="yonetim" element={<AdminDashboardPage />} />
              <Route path="yonetim/ilanlar" element={<AdminPendingReportsPage />} />
              <Route path="yonetim/ilanlar/:id" element={<AdminReportDetailPage />} />
              <Route path="yonetim/talepler" element={<AdminClaimsPage />} />
              <Route path="yonetim/talepler/:id" element={<AdminClaimDetailPage />} />
              <Route path="yonetim/eslesmeler" element={<AdminMatchesPage />} />
              <Route path="yonetim/eslesmeler/:id" element={<AdminMatchDetailPage />} />
            </Route>
            <Route element={<ProtectedRoute superAdmin />}>
              <Route path="yonetim/kurumlar" element={<AdminInstitutionsPage />} />
              <Route path="yonetim/kategoriler" element={<AdminCategoriesPage />} />
            </Route>
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
      </ToastProvider>
    </AuthProvider>
  );
}
