import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import PersonalDataSection from '../components/PersonalDataSection';
import PrivacyNoticeBanner from '../components/PrivacyNoticeBanner';
import { privacyNoticeVersion } from '../config/site';
import { AuthProvider } from '../contexts/AuthContext';
import { ToastProvider } from '../contexts/ToastContext';
import AdminPrivacyRequestsPage from '../pages/AdminPrivacyRequestsPage';
import { PrivacyPage } from '../pages/InfoPages';
import { targetOf } from '../pages/NotificationsProfilePages';
import PrivacyRequestsPage from '../pages/PrivacyRequestsPage';
import { RegisterForm, RegisterPage } from '../pages/PublicPages';
import ProtectedRoute from '../routes/ProtectedRoute';
import { api, clearSession, getStoredSession, storeSession } from '../services/api';
import { privacyApi } from '../services/endpoints';
import type { Notification, PrivacyRequest } from '../types/api';

const request: PrivacyRequest = { id: 3, type: 'ERASURE', message: 'Silin', status: 'OPEN', createdAt: '2026-12-01T10:00:00Z', dueAt: '2099-12-31T10:00:00Z' };
function signIn(user: Partial<{ role: 'USER' | 'SUPER_ADMIN'; institutionManager: boolean }> = {}) {
  storeSession({ accessToken: 't', expiresAt: Date.now() + 60000, user: { id: 1, fullName: 'Ali', email: 'a@b.c', role: 'USER', ...user } });
}
const show = (node: React.ReactNode, path = '/x') => render(<AuthProvider><ToastProvider><MemoryRouter initialEntries={[path]}><Routes><Route path="/x" element={node} /><Route path="*" element={<p>başka sayfa</p>} /></Routes></MemoryRouter></ToastProvider></AuthProvider>);

describe('personal data rights', () => {
  afterEach(() => { cleanup(); clearSession(); vi.restoreAllMocks(); });

  it('informs on registration without asking for consent and sends the notice version', async () => {
    const post = vi.spyOn(api, 'post').mockRejectedValue(new Error('dur'));
    show(<RegisterForm />);
    expect(screen.getByRole('link', { name: 'aydınlatma metnini' })).toHaveAttribute('href', '/kvkk');
    expect(screen.queryByRole('checkbox')).not.toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Ad Soyad'), 'Ali Veli');
    await userEvent.type(screen.getByLabelText('E-posta'), 'ali@example.com');
    await userEvent.type(document.querySelector('input[type=password]')!, 'Sifre12345');
    await userEvent.click(screen.getByRole('button', { name: 'Kayıt Ol' }));
    await waitFor(() => expect(post).toHaveBeenCalled());
    expect(post.mock.calls[0][1]).toEqual({ fullName: 'Ali Veli', email: 'ali@example.com', password: 'Sifre12345', privacyNoticeVersion });
  });

  it('shows no form while registration is closed', () => {
    show(<RegisterPage />);
    expect(screen.getByRole('heading', { name: 'Yeni kayıt şu an kapalı' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Kayıt Ol' })).not.toBeInTheDocument();
  });

  it('records the notice only for signed-in users', () => {
    const shown = vi.spyOn(privacyApi, 'noticeShown').mockResolvedValue(undefined);
    show(<PrivacyPage />);
    expect(shown).not.toHaveBeenCalled();
    cleanup(); signIn(); show(<PrivacyPage />);
    expect(shown).toHaveBeenCalledTimes(1);
  });

  it('announces a new notice only until it is seen', async () => {
    const overview = vi.spyOn(privacyApi, 'overview').mockResolvedValue({ noticeVersion: '2020-01-01', requests: [] });
    show(<PrivacyNoticeBanner />);
    expect(await screen.findByRole('link', { name: 'Metni oku' })).toBeInTheDocument();
    cleanup(); overview.mockResolvedValue({ noticeVersion: privacyNoticeVersion, requests: [] });
    show(<PrivacyNoticeBanner />);
    await waitFor(() => expect(overview).toHaveBeenCalledTimes(2));
    expect(screen.queryByRole('link', { name: 'Metni oku' })).not.toBeInTheDocument();
  });

  it('deletes the account only after the password and ends the session', async () => {
    signIn();
    const remove = vi.spyOn(privacyApi, 'deleteAccount').mockRejectedValueOnce(new Error('Şifre hatalı.')).mockResolvedValue(undefined);
    show(<PersonalDataSection />);
    await userEvent.click(screen.getByRole('button', { name: 'Hesabımı Sil' }));
    await userEvent.click(screen.getByRole('button', { name: 'Kalıcı Olarak Sil' }));
    expect(remove).not.toHaveBeenCalled();
    await userEvent.type(screen.getByLabelText(/şifrenizi yazın/), 'gizli');
    await userEvent.click(screen.getByRole('button', { name: 'Kalıcı Olarak Sil' }));
    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(getStoredSession()).not.toBeNull();
    await userEvent.click(screen.getByRole('button', { name: 'Kalıcı Olarak Sil' }));
    expect(await screen.findByText('başka sayfa')).toBeInTheDocument();
    expect(getStoredSession()).toBeNull();
  });

  it('downloads own data as a file', async () => {
    signIn();
    vi.spyOn(privacyApi, 'exportData').mockResolvedValue({ hesap: { eposta: 'a@b.c' } });
    URL.createObjectURL = vi.fn(() => 'blob:x'); URL.revokeObjectURL = vi.fn();
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    show(<PersonalDataSection />);
    await userEvent.click(screen.getByRole('button', { name: 'Verilerimi İndir' }));
    await waitFor(() => expect(click).toHaveBeenCalled());
  });

  it('sends a request and shows its deadline', async () => {
    const overview = vi.spyOn(privacyApi, 'overview').mockResolvedValueOnce({ requests: [] }).mockResolvedValue({ requests: [request] });
    const create = vi.spyOn(privacyApi, 'createRequest').mockResolvedValue(request);
    show(<PrivacyRequestsPage />);
    await screen.findByText('Henüz başvurunuz yok');
    await userEvent.selectOptions(screen.getByLabelText('Talebiniz'), 'ERASURE');
    await userEvent.type(screen.getByLabelText('Açıklama'), 'Silin');
    await userEvent.click(screen.getByRole('button', { name: 'Başvuruyu Gönder' }));
    expect(await screen.findByText(/En geç yanıt/)).toBeInTheDocument();
    expect(create).toHaveBeenCalledWith('ERASURE', 'Silin');
    expect(overview).toHaveBeenCalledTimes(2);
  });

  it('requires a reason before a request is rejected', async () => {
    vi.spyOn(privacyApi, 'adminList').mockResolvedValue([{ request, userId: 1, fullName: 'Ali', email: 'a@b.c' }]);
    const answer = vi.spyOn(privacyApi, 'answer').mockResolvedValue({} as never);
    show(<AdminPrivacyRequestsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Gerekçeyle Reddet' }));
    expect(await screen.findByText('Ret gerekçesini yazın.')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Yanıt'), 'Kimlik doğrulanamadı');
    await userEvent.click(screen.getByRole('button', { name: 'Gerekçeyle Reddet' }));
    expect(answer).toHaveBeenCalledWith(3, false, 'Kimlik doğrulanamadı');
  });

  it('keeps institution managers out of the requests page', () => {
    signIn({ institutionManager: true });
    render(<AuthProvider><MemoryRouter initialEntries={['/yonetim/kvkk']}><Routes><Route element={<ProtectedRoute superAdmin />}><Route path="/yonetim/kvkk" element={<p>başvurular</p>} /></Route><Route path="*" element={<p>başka sayfa</p>} /></Routes></MemoryRouter></AuthProvider>);
    expect(screen.queryByText('başvurular')).not.toBeInTheDocument();
  });

  it('opens the right page from notifications', () => {
    expect(targetOf({ referenceType: 'PrivacyRequest', referenceId: 1 } as Notification)).toBe('/yonetim/kvkk');
    expect(targetOf({ referenceType: 'PrivacyAnswer', referenceId: 1 } as Notification)).toBe('/panel/kvkk');
  });
});
