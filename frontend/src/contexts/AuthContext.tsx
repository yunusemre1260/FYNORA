import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { clearSession, getStoredSession, storeSession, type StoredSession } from '../services/api';
import { authApi } from '../services/endpoints';

interface AuthContextValue {
  session: StoredSession | null;
  login: (email: string, password: string) => Promise<void>;
  register: (fullName: string, email: string, password: string) => Promise<void>;
  logout: () => void;
  isSuperAdmin: boolean;
  /** Yönetim paneline girebilir mi (süper yönetici veya kurum yöneticisi). */
  canManage: boolean;
}
const AuthContext = createContext<AuthContextValue | null>(null);

function persist(data: Awaited<ReturnType<typeof authApi.login>>) {
  const session: StoredSession = {
    accessToken: data.accessToken,
    expiresAt: Date.now() + data.expiresInSeconds * 1000,
    user: { id: data.id, fullName: data.fullName, email: data.email, role: data.role, institutionManager: data.institutionManager },
  };
  storeSession(session);
  return session;
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<StoredSession | null>(() => getStoredSession());

  useEffect(() => {
    const onUnauthorized = () => setSession(null);
    window.addEventListener('fynora:unauthorized', onUnauthorized);
    const timer = window.setInterval(() => {
      const current = getStoredSession();
      if (!current && session) setSession(null);
    }, 30000);
    return () => { window.removeEventListener('fynora:unauthorized', onUnauthorized); window.clearInterval(timer); };
  }, [session]);

  const login = useCallback(async (email: string, password: string) => {
    const data = await authApi.login(email, password);
    setSession(persist(data));
  }, []);
  const register = useCallback(async (fullName: string, email: string, password: string) => {
    const data = await authApi.register(fullName, email, password);
    setSession(persist(data));
  }, []);
  const logout = useCallback(() => { clearSession(); setSession(null); }, []);

  const value = useMemo(() => ({ session, login, register, logout, isSuperAdmin: session?.user.role === 'SUPER_ADMIN', canManage: session?.user.role === 'SUPER_ADMIN' || session?.user.institutionManager === true }), [session, login, register, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth must be used within AuthProvider');
  return context;
}
