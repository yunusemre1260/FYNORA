import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';

export default function ProtectedRoute({ admin = false }: { admin?: boolean }) {
  const { session } = useAuth();
  const location = useLocation();
  if (!session) return <Navigate to="/giris" replace state={{ from: location.pathname }} />;
  if (admin && session.user.role !== 'SUPER_ADMIN') {
    return <Navigate to="/panel" replace />;
  }
  return <Outlet />;
}
