import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import MyReportDetailPage from '../pages/MyReportDetailPage';
import ProfilePage from '../pages/ProfilePage';
import ReportFormPage from '../pages/ReportFormPage';
import { ClaimDetailPage } from '../pages/ClaimPages';
import { targetOf } from '../pages/NotificationsProfilePages';
import { AuthProvider } from '../contexts/AuthContext';
import { ToastProvider } from '../contexts/ToastContext';
import { ForgotPasswordPage, ResetPasswordPage, VerifyEmailPage } from '../pages/PasswordResetPages';
import { authApi, categoryApi, claimApi, institutionApi, profileApi, reportApi } from '../services/endpoints';
import { clearSession, getStoredSession, storeSession } from '../services/api';
import type { MyClaimDetail, MyReportDetail, Notification } from '../types/api';

describe('account and campus features', () => {
  afterEach(() => { cleanup(); clearSession(); vi.restoreAllMocks(); });

  it('updates the name and checks new passwords before sending', async () => {
    storeSession({ accessToken: 't', expiresAt: Date.now() + 60000, user: { id: 1, fullName: 'Ali', email: 'a@b.c', role: 'USER' } });
    vi.spyOn(profileApi, 'get').mockResolvedValue({ id: 1, fullName: 'Ali', email: 'a@b.c', emailNotifications: true, emailVerified: true });
    vi.spyOn(profileApi, 'update').mockResolvedValue({ id: 1, fullName: 'Ali Veli', email: 'a@b.c', emailNotifications: true, emailVerified: true });
    const change = vi.spyOn(profileApi, 'changePassword').mockResolvedValue(undefined);
    const login = vi.spyOn(authApi, 'login').mockResolvedValue({ id: 1, fullName: 'Ali Veli', email: 'a@b.c', role: 'USER', institutionManager: false, accessToken: 'yeni', tokenType: 'Bearer', expiresInSeconds: 3600 });
    render(<AuthProvider><ToastProvider><ProfilePage /></ToastProvider></AuthProvider>);
    await userEvent.type(screen.getByLabelText('Görünen ad'), ' Veli');
    await userEvent.click(screen.getByRole('button', { name: 'Kaydet' }));
    await waitFor(() => expect(getStoredSession()?.user.fullName).toBe('Ali Veli'));
    await userEvent.type(screen.getByLabelText('Mevcut şifre'), 'EskiSifre1');
    await userEvent.type(screen.getByLabelText(/^Yeni şifre \(/), 'YeniSifre1');
    await userEvent.type(screen.getByLabelText('Yeni şifre tekrar'), 'YeniSifre2');
    await userEvent.click(screen.getByRole('button', { name: 'Şifreyi Değiştir' }));
    expect(change).not.toHaveBeenCalled();
    await userEvent.type(screen.getByLabelText('Yeni şifre tekrar'), '{Backspace}1');
    await userEvent.click(screen.getByRole('button', { name: 'Şifreyi Değiştir' }));
    await waitFor(() => expect(change).toHaveBeenCalledWith('EskiSifre1', 'YeniSifre1'));
    await waitFor(() => expect(getStoredSession()?.accessToken).toBe('yeni'));
    expect(login).toHaveBeenCalledWith('a@b.c', 'YeniSifre1');
  });

  it('turns notification e-mails off from the profile page', async () => {
    storeSession({ accessToken: 't', expiresAt: Date.now() + 60000, user: { id: 1, fullName: 'Ali', email: 'a@b.c', role: 'USER' } });
    vi.spyOn(profileApi, 'get').mockResolvedValue({ id: 1, fullName: 'Ali', email: 'a@b.c', emailNotifications: true, emailVerified: true });
    const set = vi.spyOn(profileApi, 'setEmailNotifications').mockResolvedValue({ id: 1, fullName: 'Ali', email: 'a@b.c', emailNotifications: false, emailVerified: true });
    render(<AuthProvider><ToastProvider><ProfilePage /></ToastProvider></AuthProvider>);
    const box = screen.getByRole('checkbox');
    await waitFor(() => expect(box).toBeChecked());
    await userEvent.click(box);
    expect(set).toHaveBeenCalledWith(false);
    await waitFor(() => expect(box).not.toBeChecked());
  });

  it('offers a verification mail to an unverified user', async () => {
    storeSession({ accessToken: 't', expiresAt: Date.now() + 60000, user: { id: 1, fullName: 'Ali', email: 'a@b.c', role: 'USER' } });
    vi.spyOn(profileApi, 'get').mockResolvedValue({ id: 1, fullName: 'Ali', email: 'a@b.c', emailNotifications: true, emailVerified: false });
    const resend = vi.spyOn(profileApi, 'resendVerification').mockResolvedValue(undefined);
    render(<AuthProvider><ToastProvider><ProfilePage /></ToastProvider></AuthProvider>);
    await userEvent.click(await screen.findByRole('button', { name: 'Doğrulama e-postası gönder' }));
    expect(await screen.findByText(/Doğrulama e-postası yolda/)).toBeInTheDocument();
    expect(resend).toHaveBeenCalledOnce();
  });

  it('verifies the address only after the user presses the button', async () => {
    const verify = vi.spyOn(authApi, 'verifyEmail').mockResolvedValue(undefined);
    window.history.replaceState(null, '', '/e-posta-dogrula#kod=1.2.x');
    render(<MemoryRouter><VerifyEmailPage /></MemoryRouter>);
    expect(window.location.hash).toBe('');
    expect(verify).not.toHaveBeenCalled();
    await userEvent.click(screen.getByRole('button', { name: 'E-postamı Doğrula' }));
    expect(await screen.findByText('E-postanız doğrulandı')).toBeInTheDocument();
    expect(verify).toHaveBeenCalledWith('1.2.x');
  });

  it('asks for a reset link without revealing whether the account exists', async () => {
    const request = vi.spyOn(authApi, 'requestPasswordReset').mockResolvedValue(undefined);
    render(<MemoryRouter><ForgotPasswordPage /></MemoryRouter>);
    await userEvent.type(screen.getByLabelText('E-posta'), 'ali@example.com');
    await userEvent.click(screen.getByRole('button', { name: 'Bağlantı Gönder' }));
    expect(await screen.findByRole('status')).toHaveTextContent('bir hesap varsa');
    expect(request).toHaveBeenCalledWith('ali@example.com');
  });

  it('takes the reset code from the link, hides it and sets the new password', async () => {
    const confirm = vi.spyOn(authApi, 'confirmPasswordReset').mockResolvedValue(undefined);
    window.history.replaceState(null, '', '/sifre-yenile#kod=abc-123');
    render(<MemoryRouter><ResetPasswordPage /></MemoryRouter>);
    expect(window.location.hash).toBe('');
    await userEvent.type(screen.getByLabelText(/^Yeni şifre \(/), 'YeniSifre1');
    await userEvent.type(screen.getByLabelText('Yeni şifre tekrar'), 'YeniSifre1');
    await userEvent.click(screen.getByRole('button', { name: 'Şifreyi Yenile' }));
    expect(await screen.findByText('Şifreniz yenilendi')).toBeInTheDocument();
    expect(confirm).toHaveBeenCalledWith('abc-123', 'YeniSifre1');
  });

  it('preselects the institution from a poster QR code', async () => {
    vi.spyOn(categoryApi, 'list').mockResolvedValue([]);
    vi.spyOn(institutionApi, 'list').mockResolvedValue([{ id: 7, name: 'Tarsus Üniversitesi' }]);
    render(<MemoryRouter initialEntries={['/panel/ilan/yeni?type=FOUND&kurum=7']}><ReportFormPage /></MemoryRouter>);
    await waitFor(() => expect(screen.getByLabelText('Kurum')).toHaveValue('7'));
    expect(screen.getByRole('radio', { name: 'Bir eşya buldum' })).toBeChecked();
  });

  it('tells an approved claimant where to collect the item', async () => {
    vi.spyOn(claimApi, 'myDetail').mockResolvedValue({ id: 5, status: 'APPROVED', pickupAddress: 'Güvenlik ofisi', reportId: 1, reportTitle: 'Cüzdan', reportType: 'FOUND', reportStatus: 'PUBLISHED', justification: 'a', verificationDetails: 'b', evidences: [], createdAt: '', updatedAt: '' } as MyClaimDetail);
    render(<MemoryRouter initialEntries={['/c/5']}><Routes><Route path="/c/:id" element={<ClaimDetailPage />} /></Routes></MemoryRouter>);
    expect(await screen.findByText('Güvenlik ofisi')).toBeInTheDocument();
  });

  it('lets the owner fix a rejected report but not close it', async () => {
    vi.spyOn(reportApi, 'myDetail').mockResolvedValue({ moderationNote: 'Fotoğraf uygun değil', details: { id: 8, type: 'LOST', status: 'REJECTED', title: 'Siyah cüzdan', description: 'x', categoryName: 'Çanta', location: 'Kantin', incidentAt: '2026-12-01T10:00:00Z', photos: [] } } as unknown as MyReportDetail);
    render(<MemoryRouter initialEntries={['/i/8']}><Routes><Route path="/i/:id" element={<MyReportDetailPage />} /></Routes></MemoryRouter>);
    expect(await screen.findByRole('link', { name: 'Düzelt ve yeniden gönder' })).toHaveAttribute('href', '/panel/ilanlarim/8/duzenle');
    expect(screen.getByText('Fotoğraf uygun değil')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'İlanı Kapat' })).not.toBeInTheDocument();
  });

  it('opens notifications on the page that belongs to the reader', () => {
    const n = (type: string, referenceType: string) => ({ type, referenceType, referenceId: 5 }) as Notification;
    expect(targetOf(n('CLAIM_CREATED', 'OwnershipClaim'))).toBe('/yonetim/talepler/5');
    expect(targetOf(n('CLAIM_APPROVED', 'OwnershipClaim'))).toBe('/panel/taleplerim/5');
    expect(targetOf(n('MATCH_SUGGESTED', 'MatchSuggestion'))).toBe('/panel/ilanlarim');
    expect(targetOf(n('SYSTEM', 'ItemReport'))).toBe('/panel/ilanlarim/5');
  });
});
