import { afterEach, describe, expect, it } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { render, screen } from '@testing-library/react';
import ProtectedRoute from '../routes/ProtectedRoute';
import { AuthProvider } from '../contexts/AuthContext';
import { clearSession, storeSession } from '../services/api';

function renderProtected(admin = false) {
  return render(
    <AuthProvider>
      <MemoryRouter initialEntries={['/gizli']}>
        <Routes>
          <Route element={<ProtectedRoute admin={admin} />}><Route path="/gizli" element={<div>gizli icerik</div>} /></Route>
          <Route path="/panel" element={<div>kullanici paneli</div>} />
          <Route path="/giris" element={<div>giris sayfasi</div>} />
        </Routes>
      </MemoryRouter>
    </AuthProvider>,
  );
}

function signIn(institutionManager: boolean) {
  storeSession({ accessToken: 't', expiresAt: Date.now() + 60000, user: { id: 1, fullName: 'Test', email: 't@example.com', role: 'USER', institutionManager } });
}

describe('protected routes', () => {
  afterEach(() => clearSession());
  it('redirects anonymous users to login', () => {
    renderProtected();
    expect(screen.getByText('giris sayfasi')).toBeInTheDocument();
  });
  it('lets an institution manager into the admin area', () => {
    signIn(true);
    renderProtected(true);
    expect(screen.getByText('gizli icerik')).toBeInTheDocument();
  });
  it('keeps an ordinary user out of the admin area', () => {
    signIn(false);
    renderProtected(true);
    expect(screen.getByText('kullanici paneli')).toBeInTheDocument();
  });
});
