import { lazy } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider } from './contexts/AuthContext';
import { ToastProvider } from './contexts/ToastContext';
import AppLayout from './layouts/AppLayout';
import ProtectedRoute from './routes/ProtectedRoute';
import { ForgotPasswordPage, ResetPasswordPage, VerifyEmailPage } from './pages/PasswordResetPages';
import { HomePage, LoginPage, RegisterPage, ReportDetailPage, ReportsPage } from './pages/PublicPages';
import DashboardPage from './pages/DashboardPage';
import ReportFormPage from './pages/ReportFormPage';
import MyReportsPage from './pages/MyReportsPage';
import MyReportDetailPage from './pages/MyReportDetailPage';
import { ClaimDetailPage, ClaimsPage } from './pages/ClaimPages';
import { NotificationsPage } from './pages/NotificationsProfilePages';
import ProfilePage from './pages/ProfilePage';
import PrivacyRequestsPage from './pages/PrivacyRequestsPage';
import { HelpPage, PrivacyPage } from './pages/InfoPages';
import PersonalDataSection from './components/PersonalDataSection';
import ErrorBoundary from './components/ErrorBoundary';
import RouteEffects from './components/RouteEffects';
import ConfirmHost from './components/ConfirmDialog';

// Yönetim ekranları ayrı dosyada tutulur; normal ziyaretçi bunları indirmez.
const AdminCategoriesPage = lazy(() => import('./pages/AdminPages').then((m) => ({ default: m.AdminCategoriesPage })));
const AdminClaimDetailPage = lazy(() => import('./pages/AdminPages').then((m) => ({ default: m.AdminClaimDetailPage })));
const AdminClaimsPage = lazy(() => import('./pages/AdminPages').then((m) => ({ default: m.AdminClaimsPage })));
const AdminDashboardPage = lazy(() => import('./pages/AdminPages').then((m) => ({ default: m.AdminDashboardPage })));
const AdminMatchDetailPage = lazy(() => import('./pages/AdminPages').then((m) => ({ default: m.AdminMatchDetailPage })));
const AdminMatchesPage = lazy(() => import('./pages/AdminPages').then((m) => ({ default: m.AdminMatchesPage })));
const AdminPendingReportsPage = lazy(() => import('./pages/AdminPages').then((m) => ({ default: m.AdminPendingReportsPage })));
const AdminReportDetailPage = lazy(() => import('./pages/AdminPages').then((m) => ({ default: m.AdminReportDetailPage })));
const AdminInstitutionsPage = lazy(() => import('./pages/AdminInstitutionsPage'));
const AdminPrivacyRequestsPage = lazy(() => import('./pages/AdminPrivacyRequestsPage'));
const HandoverSlipPage = lazy(() => import('./pages/PrintPages').then((m) => ({ default: m.HandoverSlipPage })));
const PosterPage = lazy(() => import('./pages/PrintPages').then((m) => ({ default: m.PosterPage })));

export default function App() {
  return (
    <ErrorBoundary>
    <AuthProvider>
      <ToastProvider>
      <BrowserRouter>
        <RouteEffects />
        <ConfirmHost />
        <Routes>
          <Route element={<AppLayout />}>
            <Route index element={<HomePage />} />
            <Route path="ilanlar" element={<ReportsPage />} />
            <Route path="ilanlar/:id" element={<ReportDetailPage />} />
            <Route path="giris" element={<LoginPage />} />
            <Route path="kayit" element={<RegisterPage />} />
            <Route path="sifremi-unuttum" element={<ForgotPasswordPage />} />
            <Route path="e-posta-dogrula" element={<VerifyEmailPage />} />
            <Route path="sifre-yenile" element={<ResetPasswordPage />} />
            <Route path="kvkk" element={<PrivacyPage />} />
            <Route path="yardim" element={<HelpPage />} />
            <Route element={<ProtectedRoute />}>
              <Route path="panel" element={<DashboardPage />} />
              <Route path="panel/ilan/yeni" element={<ReportFormPage />} />
              <Route path="panel/ilanlarim" element={<MyReportsPage />} />
              <Route path="panel/ilanlarim/:id" element={<MyReportDetailPage />} />
              <Route path="panel/ilanlarim/:id/duzenle" element={<ReportFormPage />} />
              <Route path="panel/taleplerim" element={<ClaimsPage />} />
              <Route path="panel/taleplerim/:id" element={<ClaimDetailPage />} />
              <Route path="panel/bildirimler" element={<NotificationsPage />} />
              <Route path="panel/profil" element={<><ProfilePage /><PersonalDataSection /></>} />
              <Route path="panel/kvkk" element={<PrivacyRequestsPage />} />
            </Route>
            <Route element={<ProtectedRoute admin />}>
              <Route path="yonetim" element={<AdminDashboardPage />} />
              <Route path="yonetim/ilanlar" element={<AdminPendingReportsPage />} />
              <Route path="yonetim/ilanlar/:id" element={<AdminReportDetailPage />} />
              <Route path="yonetim/talepler" element={<AdminClaimsPage />} />
              <Route path="yonetim/talepler/:id" element={<AdminClaimDetailPage />} />
              <Route path="yonetim/talepler/:id/tutanak" element={<HandoverSlipPage />} />
              <Route path="yonetim/afis" element={<PosterPage />} />
              <Route path="yonetim/eslesmeler" element={<AdminMatchesPage />} />
              <Route path="yonetim/eslesmeler/:id" element={<AdminMatchDetailPage />} />
            </Route>
            <Route element={<ProtectedRoute superAdmin />}>
              <Route path="yonetim/kurumlar" element={<AdminInstitutionsPage />} />
              <Route path="yonetim/kvkk" element={<AdminPrivacyRequestsPage />} />
              <Route path="yonetim/kategoriler" element={<AdminCategoriesPage />} />
            </Route>
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
      </ToastProvider>
    </AuthProvider>
    </ErrorBoundary>
  );
}
