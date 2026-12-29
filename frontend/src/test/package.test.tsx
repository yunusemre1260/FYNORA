import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useNavigate } from 'react-router-dom';
import { tasksFor } from '../pages/DashboardPage';
import { ReportsPage } from '../pages/PublicPages';
import ReportFormPage from '../pages/ReportFormPage';
import { categoryApi, institutionApi, reportApi } from '../services/endpoints';
import type { ClaimSummary, MyReportDetail, Page, ReportSummary } from '../types/api';

const report = (patch: Partial<ReportSummary>) => ({ id: 1, type: 'LOST', title: 'Cüzdan', categoryId: 1, categoryName: 'Çanta', location: 'Kantin', incidentAt: '2026-12-01T10:00:00Z', createdAt: '2026-12-01T10:00:00Z', status: 'PUBLISHED', ...patch }) as ReportSummary;
const claim = (patch: Partial<ClaimSummary>) => ({ id: 1, status: 'PENDING', reportTitle: 'Cüzdan', ...patch }) as ClaimSummary;
function BackButton() { const navigate = useNavigate(); return <button onClick={() => navigate(-1)}>telefon geri</button>; }

describe('adımlı ilan formu', () => {
  afterEach(() => { cleanup(); vi.restoreAllMocks(); });

  it('geri tuşu yazılanları silmeden önceki adıma döner', async () => {
    vi.spyOn(categoryApi, 'list').mockResolvedValue([{ id: 1, name: 'Çanta', active: true, children: [] }]);
    vi.spyOn(institutionApi, 'list').mockResolvedValue([]);
    render(<MemoryRouter initialEntries={['/yeni?type=LOST']}><Routes><Route path="/yeni" element={<><ReportFormPage /><BackButton /></>} /></Routes></MemoryRouter>);
    await screen.findByRole('option', { name: 'Çanta' });
    fireEvent.change(screen.getByLabelText('Başlık'), { target: { value: 'Siyah cüzdan' } });
    fireEvent.change(screen.getByLabelText('Kategori'), { target: { value: '1' } });
    await userEvent.click(screen.getByRole('button', { name: 'Devam' }));
    expect(screen.getByRole('heading', { name: /Nerede ve ne zaman kaybettiniz/ })).toHaveFocus();
    await userEvent.click(screen.getByRole('button', { name: 'telefon geri' }));
    expect(screen.getByRole('heading', { name: /Ne kaybettiniz/ })).toBeInTheDocument();
    expect(screen.getByLabelText('Başlık')).toHaveValue('Siyah cüzdan');
  });

  it('adresle ileri adıma atlanamaz', () => {
    vi.spyOn(categoryApi, 'list').mockResolvedValue([]);
    vi.spyOn(institutionApi, 'list').mockResolvedValue([]);
    render(<MemoryRouter initialEntries={['/yeni?adim=4']}><ReportFormPage /></MemoryRouter>);
    expect(screen.getByRole('button', { name: 'Devam' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'İlanı Oluştur' })).not.toBeInTheDocument();
  });

  it('düzenlerken bütün alanları tek sayfada gösterir', async () => {
    vi.spyOn(categoryApi, 'list').mockResolvedValue([{ id: 1, name: 'Çanta', active: true, children: [] }]);
    vi.spyOn(reportApi, 'myDetail').mockResolvedValue({ details: { ...report({ id: 8 }), description: 'Kütüphanede kaybettim.', photos: [] } } as unknown as MyReportDetail);
    const update = vi.spyOn(reportApi, 'update').mockResolvedValue({ id: 8 } as never);
    render(<MemoryRouter initialEntries={['/i/8']}><Routes><Route path="/i/:id" element={<ReportFormPage />} /><Route path="*" element={<p>kaydedildi</p>} /></Routes></MemoryRouter>);
    expect(await screen.findByLabelText('Başlık')).toBeVisible();
    expect(screen.getByLabelText('Konum')).toBeVisible();
    expect(screen.getByLabelText(/^Açıklama/)).toBeVisible();
    await userEvent.click(screen.getByRole('button', { name: 'Güncelle' }));
    expect(await screen.findByText('kaydedildi')).toBeInTheDocument();
    expect(update).toHaveBeenCalledTimes(1);
  });
});

describe('panel ve ilan listesi', () => {
  afterEach(() => { cleanup(); vi.restoreAllMocks(); });

  it('yalnızca kullanıcının yapacağı işleri, önem sırasıyla listeler', () => {
    const tasks = tasksFor([report({ id: 3, status: 'REJECTED' }), report({ id: 4 })], [claim({ id: 5, status: 'APPROVED' }), claim({ id: 6 }), claim({ id: 7, status: 'COMPLETED' })], 2);
    expect(tasks.map((t) => t.to)).toEqual(['/panel/taleplerim/5', '/panel/ilanlarim/3', '/panel/bildirimler']);
    expect(tasksFor([report({})], [claim({})], 0)).toEqual([]);
  });

  it('listede fotoğrafı istemez, bulanık önizlemeyi gösterir', async () => {
    const page: Page<ReportSummary> = { content: [report({ previewImage: 'data:image/jpeg;base64,AA' }), report({ id: 2 })], totalElements: 2, totalPages: 1, number: 0, size: 9, first: true, last: true };
    vi.spyOn(reportApi, 'search').mockResolvedValue(page);
    vi.spyOn(categoryApi, 'list').mockResolvedValue([]);
    const { container } = render(<MemoryRouter><ReportsPage /></MemoryRouter>);
    expect(await screen.findByText('Bulanık önizleme')).toBeInTheDocument();
    expect([...container.querySelectorAll('img')].map((i) => i.getAttribute('src'))).toEqual(['data:image/jpeg;base64,AA']);
  });
});
