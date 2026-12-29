import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import ReportFlagBox from '../components/ReportFlagBox';
import { AdminPendingReportsPage, AdminReportDetailPage } from '../pages/AdminPages';
import { targetOf } from '../pages/NotificationsProfilePages';
import ReportFormPage from '../pages/ReportFormPage';
import { categoryApi, institutionApi, reportApi } from '../services/endpoints';
import type { MyReportDetail, Notification, ReportFlag, ReportSummary } from '../types/api';

let session: unknown = null;
vi.mock('../contexts/AuthContext', () => ({ useAuth: () => ({ session }) }));

const report = { id: 7, type: 'FOUND', title: 'Mavi termos', categoryId: 1, categoryName: 'Diğer', location: 'Kantin', incidentAt: '2026-12-01T10:00:00Z', createdAt: '2026-12-01T10:00:00Z', status: 'PUBLISHED' } as ReportSummary;
const flag: ReportFlag = { reason: 'FAKE', status: 'OPEN', flaggedBy: 'Veli Demir', counted: true, createdAt: '2026-12-02T10:00:00Z' };

afterEach(() => { cleanup(); vi.restoreAllMocks(); session = null; });

describe('ilan bildirme', () => {
  it('giriş yapmamış ziyaretçiyi girişe yönlendirir', async () => {
    render(<MemoryRouter><ReportFlagBox reportId={7} /></MemoryRouter>);
    await userEvent.click(screen.getByRole('button', { name: 'Bu ilanı bildir' }));
    expect(screen.getByRole('link', { name: 'Bildirmek için giriş yapın' })).toHaveAttribute('href', '/giris');
  });

  it('sebep seçilmeden göndermez, seçilince bir kez gönderir', async () => {
    session = { user: {} };
    const send = vi.spyOn(reportApi, 'flag').mockResolvedValue(undefined);
    render(<MemoryRouter><ReportFlagBox reportId={7} /></MemoryRouter>);
    await userEvent.click(screen.getByRole('button', { name: 'Bu ilanı bildir' }));
    await userEvent.click(screen.getByRole('button', { name: 'Bildir' }));
    expect(screen.getByText('Bir sebep seçin.')).toBeInTheDocument();
    expect(send).not.toHaveBeenCalled();
    await userEvent.click(screen.getByRole('radio', { name: 'İlan gerçek değil' }));
    await userEvent.click(screen.getByRole('button', { name: 'Bildir' }));
    expect(send).toHaveBeenCalledWith(7, 'FAKE');
    expect(await screen.findByRole('status')).toHaveTextContent('Bildiriminiz kaydedildi');
  });
});

describe('ilan verme sınırları', () => {
  const open = async (allowance: Awaited<ReturnType<typeof reportApi.allowance>>) => {
    vi.spyOn(categoryApi, 'list').mockResolvedValue([]);
    vi.spyOn(institutionApi, 'list').mockResolvedValue([]);
    vi.spyOn(reportApi, 'allowance').mockResolvedValue(allowance);
    render(<MemoryRouter><ReportFormPage /></MemoryRouter>);
  };

  it('doğrulanmamış kişiye formu değil doğrulama adımını gösterir', async () => {
    await open({ emailVerificationNeeded: true, dailyLimit: 3, nextAt: null });
    expect(await screen.findByRole('button', { name: 'Doğrulama e-postası gönder' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Başlık')).not.toBeInTheDocument();
  });

  it('sınır dolunca ne zaman ilan verilebileceğini yazar', async () => {
    await open({ emailVerificationNeeded: false, dailyLimit: 3, nextAt: '2026-12-31T09:30:00Z' });
    expect(await screen.findByText(/en fazla 3 ilan/)).toHaveTextContent('31 Ara 2026');
  });
});

describe('yönetici kararı', () => {
  it('bildirilen ilanları ayrı listeler ve bildirim ilana götürür', async () => {
    vi.spyOn(reportApi, 'adminPending').mockResolvedValue({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 10, first: true, last: true });
    vi.spyOn(reportApi, 'adminFlagged').mockResolvedValue([{ report, flagCount: 3 }]);
    render(<MemoryRouter><AdminPendingReportsPage /></MemoryRouter>);
    expect(await screen.findByText('3 kişi bildirdi')).toBeInTheDocument();
    expect(targetOf({ referenceType: 'FlaggedReport', referenceId: 7 } as Notification)).toBe('/yonetim/ilanlar/7');
  });

  it('yayındaki ilanda düğmeler yalnızca bekleyen bildirim varken açılır', async () => {
    const detail = { details: { ...report, description: 'Açıklama', photos: [] }, moderationNote: null } as unknown as MyReportDetail;
    vi.spyOn(reportApi, 'adminDetail').mockResolvedValue(detail);
    vi.spyOn(reportApi, 'adminFlags').mockResolvedValueOnce([flag]).mockResolvedValue([{ ...flag, status: 'DISMISSED' }]);
    const moderate = vi.spyOn(reportApi, 'moderate').mockResolvedValue(detail);
    render(<MemoryRouter initialEntries={['/y/7']}><Routes><Route path="/y/:id" element={<AdminReportDetailPage />} /></Routes></MemoryRouter>);
    expect(await screen.findByText(/Veli Demir/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Yayından kaldır' })).toBeEnabled();
    await userEvent.click(screen.getByRole('button', { name: 'Sorun yok' }));
    expect(moderate).toHaveBeenCalledWith(7, 'approve', undefined);
    expect(await screen.findByText('Haksız bulundu')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Onayla' })).toBeDisabled();
  });
});
