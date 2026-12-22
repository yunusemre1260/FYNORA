import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import ReportFormPage from '../pages/ReportFormPage';
import { ReportDetailPage } from '../pages/PublicPages';
import { AuthProvider } from '../contexts/AuthContext';
import { categoryApi, institutionApi, reportApi } from '../services/endpoints';
import type { ReportDetail } from '../types/api';

describe('report privacy and moderation hints', () => {
  afterEach(() => { cleanup(); vi.restoreAllMocks(); });

  it('never renders distinguishing features on the public page', async () => {
    const report: ReportDetail = { id: 1, type: 'FOUND', title: 'Bulunan cüzdan', description: 'Kütüphanede bulundu.', categoryId: 1, categoryName: 'Çanta', location: 'Kütüphane', incidentAt: '2026-12-01T10:00:00Z', status: 'PUBLISHED', createdAt: '2026-12-01T10:00:00Z', photos: [], distinguishingFeatures: 'İç dikişi kırmızı' };
    vi.spyOn(reportApi, 'detail').mockResolvedValue(report);
    render(<AuthProvider><MemoryRouter initialEntries={['/ilanlar/1']}><Routes><Route path="/ilanlar/:id" element={<ReportDetailPage />} /></Routes></MemoryRouter></AuthProvider>);
    expect(await screen.findByText('Bulunan cüzdan')).toBeInTheDocument();
    expect(screen.queryByText('İç dikişi kırmızı')).not.toBeInTheDocument();
  });

  it('warns about short descriptions until twenty characters are typed', async () => {
    vi.spyOn(categoryApi, 'list').mockResolvedValue([]);
    vi.spyOn(institutionApi, 'list').mockResolvedValue([]);
    render(<MemoryRouter><ReportFormPage /></MemoryRouter>);
    const description = screen.getByLabelText(/^Açıklama/);
    await userEvent.type(description, 'Kayboldu');
    expect(screen.getByText(/daha kısa açıklamalar/)).toHaveTextContent("8/20");
    await userEvent.type(description, ' kütüphanenin ikinci katında');
    expect(screen.queryByText(/daha kısa açıklamalar/)).not.toBeInTheDocument();
  });
});
