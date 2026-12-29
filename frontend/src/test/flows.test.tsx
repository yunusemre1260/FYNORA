import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import ReportFormPage from '../pages/ReportFormPage';
import { AdminClaimDetailPage } from '../pages/AdminPages';
import { ClaimDetailPage } from '../pages/ClaimPages';
import { ReportsPage } from '../pages/PublicPages';
import ScoreBreakdown from '../components/ScoreBreakdown';
import { api } from '../services/api';
import { categoryApi, claimApi, institutionApi, reportApi } from '../services/endpoints';
import type { AdminClaimDetail, MyClaimDetail, Page, ReportDetail, ReportSummary } from '../types/api';

const claimBase = { id: 5, reportId: 1, reportTitle: 'Bulunan cüzdan', reportType: 'FOUND' as const, reportStatus: 'PUBLISHED' as const, justification: 'benim', verificationDetails: 'özel', evidences: [], createdAt: '2026-12-01T10:00:00Z', updatedAt: '2026-12-01T10:00:00Z' };
function Location() { const l = useLocation(); return <p data-testid="loc">{l.pathname}{l.search}|{(l.state as { notice?: string } | null)?.notice}</p>; }

describe('fixed user flows', () => {
  beforeEach(() => { URL.createObjectURL = vi.fn(() => 'blob:test'); URL.revokeObjectURL = vi.fn(); });
  afterEach(() => { cleanup(); vi.restoreAllMocks(); });

  it('searches the typed text when the search button is clicked', async () => {
    const empty: Page<ReportSummary> = { content: [], totalElements: 0, totalPages: 0, number: 0, size: 9, first: true, last: true };
    const search = vi.spyOn(reportApi, 'search').mockResolvedValue(empty);
    vi.spyOn(categoryApi, 'list').mockResolvedValue([]);
    render(<MemoryRouter initialEntries={['/ilanlar']}><ReportsPage /></MemoryRouter>);
    await userEvent.type(screen.getByLabelText('İlanlarda ara'), 'siyah cüzdan');
    await userEvent.click(screen.getByRole('button', { name: 'Ara' }));
    await waitFor(() => expect(search).toHaveBeenLastCalledWith(expect.objectContaining({ q: 'siyah cüzdan' })));
  });

  it('creates the report once and moves on when a photo fails', async () => {
    vi.spyOn(categoryApi, 'list').mockResolvedValue([{ id: 1, name: 'Çanta', active: true, children: [] }]);
    vi.spyOn(institutionApi, 'list').mockResolvedValue([]);
    const create = vi.spyOn(reportApi, 'create').mockResolvedValue({ id: 42 } as ReportDetail);
    const upload = vi.spyOn(reportApi, 'uploadPhoto').mockRejectedValueOnce(new Error('Dosya çok büyük.')).mockResolvedValue({ id: 1, url: '' } as never);
    render(<MemoryRouter initialEntries={['/yeni']}><Routes><Route path="/yeni" element={<ReportFormPage />} /><Route path="/panel/ilanlarim/:id" element={<Location />} /></Routes></MemoryRouter>);
    await screen.findByRole('option', { name: 'Çanta' });
    fireEvent.change(screen.getByLabelText('Başlık'), { target: { value: 'Siyah cüzdan' } });
    const next = () => userEvent.click(screen.getByRole('button', { name: 'Devam' }));
    await next();
    expect(screen.getByText('Kategori seçin.')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/^Kategori/), { target: { value: '1' } });
    await next();
    fireEvent.change(screen.getByLabelText('Konum'), { target: { value: 'Kütüphane' } });
    await next();
    fireEvent.change(screen.getByLabelText(/^Açıklama/), { target: { value: 'Kütüphanenin ikinci katında kayboldu.' } });
    fireEvent.change(screen.getByLabelText(/^Fotoğraflar/), { target: { files: [new File(['a'], 'a.png', { type: 'image/png' }), new File(['b'], 'b.png', { type: 'image/png' })] } });
    await next();
    expect(screen.getByText(/kişisel bilgi görünmediğini işaretleyin/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('checkbox', { name: /kimlik numarası/ }));
    await next();
    expect(screen.getByText('2 fotoğraf')).toBeInTheDocument();
    expect(create).not.toHaveBeenCalled();
    await userEvent.click(screen.getByRole('button', { name: 'İlanı Oluştur' }));
    expect(await screen.findByTestId('loc')).toHaveTextContent('/panel/ilanlarim/42|İlanınız kaydedildi ancak 1 fotoğraf yüklenemedi');
    expect(create).toHaveBeenCalledTimes(1);
    expect(upload).toHaveBeenCalledTimes(2);
  });

  it('shows evidence photos to the manager and lets an approval be revoked', async () => {
    const claim: AdminClaimDetail = { ...claimBase, status: 'APPROVED', claimantId: 7, claimantFullName: 'Ali Veli', evidences: [{ id: 9, description: 'Fatura', file: true, downloadUrl: '/api/claims/5/evidences/9' }] };
    vi.spyOn(claimApi, 'adminDetail').mockResolvedValue(claim);
    const get = vi.spyOn(api, 'get').mockResolvedValue({ data: new Blob(['x']) });
    const revoke = vi.spyOn(claimApi, 'revoke').mockResolvedValue({ ...claim, status: 'REJECTED' });
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    render(<MemoryRouter initialEntries={['/t/5']}><Routes><Route path="/t/:id" element={<AdminClaimDetailPage />} /></Routes></MemoryRouter>);
    expect(await screen.findByAltText('Fatura')).toHaveAttribute('src', 'blob:test');
    expect(get).toHaveBeenCalledWith('/claims/5/evidences/9', { responseType: 'blob' });
    await userEvent.click(screen.getByRole('button', { name: 'Onayı Geri Al' }));
    expect(revoke).toHaveBeenCalledWith(5, undefined);
    expect(await screen.findByText('Reddedildi')).toBeInTheDocument();
  });

  it('offers evidence upload only while pending and keeps the page on errors', async () => {
    const detail = vi.spyOn(claimApi, 'myDetail').mockResolvedValue({ ...claimBase, status: 'APPROVED' } as MyClaimDetail);
    const page = () => render(<MemoryRouter initialEntries={['/c/5']}><Routes><Route path="/c/:id" element={<ClaimDetailPage />} /></Routes></MemoryRouter>);
    page();
    await screen.findByText('Kanıtlar');
    expect(screen.queryByText('Dosya kanıtı ekle')).not.toBeInTheDocument();
    cleanup();
    detail.mockResolvedValue({ ...claimBase, status: 'PENDING' } as MyClaimDetail);
    page();
    fireEvent.change(await screen.findByLabelText('Dosya Seç ve Yükle'), { target: { files: [new File(['a'], 'a.png', { type: 'image/png' })] } });
    expect(await screen.findByText('Kanıt açıklaması zorunludur.')).toBeInTheDocument();
    expect(screen.getByText('Kanıtlar')).toBeInTheDocument();
    const upload = vi.spyOn(claimApi, 'uploadEvidence').mockResolvedValue({} as never);
    const choose = () => fireEvent.change(screen.getByLabelText('Dosya Seç ve Yükle'), { target: { files: [new File(['a'], 'a.png', { type: 'image/png' })] } });
    await userEvent.type(screen.getByLabelText('Kanıt açıklaması'), 'Fatura');
    choose();
    expect(await screen.findByText(/kişisel bilgi görünmediğini işaretleyin/)).toBeInTheDocument();
    expect(upload).not.toHaveBeenCalled();
    await userEvent.click(screen.getByRole('checkbox', { name: /kimlik numarası/ }));
    choose();
    await waitFor(() => expect(upload).toHaveBeenCalledTimes(1));
  });

  it('draws score bars from the criterion score, in Turkish', () => {
    const { container } = render(<ScoreBreakdown items={[{ criterion: 'BRAND', weight: 15, score: 40, available: true }]} />);
    expect(screen.getByText('Marka')).toBeInTheDocument();
    expect(container.querySelector('.bg-brand-500')).toHaveStyle({ width: '40%' });
  });
});
