import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';

export default function ProtectedRoute({ admin = false, superAdmin = false }: { admin?: boolean; superAdmin?: boolean }) {
  const { session, isSuperAdmin, canManage } = useAuth();
  const location = useLocation();
  if (!session) return <Navigate to="/giris" replace state={{ from: location.pathname + location.search }} />;
  if ((superAdmin && !isSuperAdmin) || (admin && !canManage)) {
    return <Navigate to="/panel" replace />;
  }
  return <Outlet />;
}
