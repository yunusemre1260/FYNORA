import { describe, expect, it } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { render, screen } from '@testing-library/react';
import ProtectedRoute from '../routes/ProtectedRoute';
import { AuthProvider } from '../contexts/AuthContext';

function renderProtected(admin = false) {
  return render(
    <AuthProvider>
      <MemoryRouter initialEntries={['/gizli']}>
        <Routes>
          <Route element={<ProtectedRoute admin={admin} />}><Route path="/gizli" element={<div>gizli icerik</div>} /></Route>
          <Route path="/giris" element={<div>giris sayfasi</div>} />
        </Routes>
      </MemoryRouter>
    </AuthProvider>,
  );
}

describe('protected routes', () => {
  it('redirects anonymous users to login', () => {
    renderProtected();
    expect(screen.getByText('giris sayfasi')).toBeInTheDocument();
  });
});
