import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { cannotHandOver, FinderClaims, handoverErrors, OwnerHandover } from '../components/DirectHandover';
import ReportFormPage from '../pages/ReportFormPage';
import { targetOf } from '../pages/NotificationsProfilePages';
import { categoryApi, claimApi, institutionApi, reportApi } from '../services/endpoints';
import type { DirectInfo, FinderClaim, MyClaimDetail, Notification, ReportPayload } from '../types/api';

const meeting = { place: 'Kantin', meetingAt: '2027-01-05T09:30:00Z', proposedByMe: false, accepted: false };
const finderClaim = (patch: Partial<FinderClaim>): FinderClaim => ({ id: 5, status: 'PENDING', answer: 'Mavi defter', lostInfo: 'Dün kantinde', createdAt: '2026-12-30T09:00:00Z', problemReported: false, ...patch });

describe('elden teslim', () => {
  beforeEach(() => { vi.spyOn(window, 'confirm').mockReturnValue(true); });
  afterEach(() => { cleanup(); vi.restoreAllMocks(); });

  it('kimlik, kart ve takı için elden teslim kapalıdır', () => {
    expect(cannotHandOver('Belgeler ve Kartlar')).toBe(true);
    expect(cannotHandOver('Takı ve Aksesuar', undefined)).toBe(true);
    expect(cannotHandOver('Çanta ve Cüzdan')).toBe(false);
    const form = { handoverMode: 'IN_PERSON', ownerQuestion: 'Rengi ne?', noValuables: true } as ReportPayload;
    expect(Object.keys(handoverErrors(form, true))).toEqual(['handoverMode']);
    expect(handoverErrors(form, false)).toEqual({});
    expect(Object.keys(handoverErrors({ ...form, noValuables: false, ownerQuestion: ' ' }, false))).toEqual(['noValuables', 'ownerQuestion']);
  });

  it('kurumsuz buluntu ilanında teslim yolu seçilmeden ilerlenmez', async () => {
    vi.spyOn(categoryApi, 'list').mockResolvedValue([{ id: 1, name: 'Çanta', active: true, children: [] }]);
    vi.spyOn(institutionApi, 'list').mockResolvedValue([]);
    vi.spyOn(reportApi, 'allowance').mockResolvedValue({ emailVerificationNeeded: false, dailyLimit: 3, nextAt: null, directHandover: true });
    render(<MemoryRouter initialEntries={['/yeni?type=FOUND']}><ReportFormPage /></MemoryRouter>);
    await screen.findByRole('option', { name: 'Çanta' });
    fireEvent.change(screen.getByLabelText('Başlık'), { target: { value: 'Siyah çanta' } });
    fireEvent.change(screen.getByLabelText('Kategori'), { target: { value: '1' } });
    await userEvent.click(screen.getByRole('button', { name: 'Devam' }));
    fireEvent.change(screen.getByLabelText('Konum'), { target: { value: 'Kantin' } });
    await userEvent.click(screen.getByRole('button', { name: 'Devam' }));
    expect(screen.getByText('Eşyanın nerede olduğunu seçin.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('radio', { name: /elden vereceğim/ }));
    fireEvent.change(screen.getByLabelText('Yalnızca sahibinin bileceği bir soru'), { target: { value: 'İçinde ne vardı?' } });
    await userEvent.click(screen.getByRole('checkbox', { name: /banka kartı/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Devam' }));
    expect(screen.getByRole('heading', { name: /Eşyayı biraz anlatın/ })).toBeInTheDocument();
  });

  it('bulan kişi cevabı okuyup kabul eder', async () => {
    const list = vi.spyOn(claimApi, 'forMyReport').mockResolvedValueOnce([finderClaim({})]).mockResolvedValue([finderClaim({ status: 'APPROVED' })]);
    const accept = vi.spyOn(claimApi, 'finderAccept').mockResolvedValue(finderClaim({ status: 'APPROVED' }));
    render(<FinderClaims reportId={3} mode="IN_PERSON" question="İçinde ne vardı?" onChange={() => undefined} />);
    expect(await screen.findByText('Mavi defter')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Evet, onun' }));
    expect(accept).toHaveBeenCalledWith(5);
    expect(await screen.findByRole('button', { name: 'Bu yeri ve saati öner' })).toBeInTheDocument();
    expect(list).toHaveBeenCalledTimes(2);
  });

  it('öneriyi yalnızca karşı taraf kabul eder; kod alanı buluşma kesinleşince açılır', async () => {
    const list = vi.spyOn(claimApi, 'forMyReport').mockResolvedValue([finderClaim({ status: 'APPROVED', meeting: { ...meeting, proposedByMe: true } })]);
    const { unmount } = render(<FinderClaims reportId={3} mode="IN_PERSON" question="?" onChange={() => undefined} />);
    expect(await screen.findByText(/cevap bekleniyor/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Kabul et' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/4 rakam/)).not.toBeInTheDocument();
    unmount();
    list.mockResolvedValue([finderClaim({ status: 'APPROVED', meeting: { ...meeting, accepted: true } })]);
    const complete = vi.spyOn(claimApi, 'finderComplete').mockResolvedValue(finderClaim({ status: 'COMPLETED' }));
    render(<FinderClaims reportId={3} mode="IN_PERSON" question="?" onChange={() => undefined} />);
    await userEvent.type(await screen.findByLabelText(/4 rakam/), '12a34');
    await userEvent.click(screen.getByRole('button', { name: /teslim ettim/ }));
    expect(complete).toHaveBeenCalledWith(5, '1234');
  });

  it('eşya sahibi güvenlikten aldığını bildirir, kodu yalnızca buluşmada görür', async () => {
    const claim = { id: 9, status: 'APPROVED' } as MyClaimDetail;
    const received = vi.spyOn(claimApi, 'received').mockResolvedValue(claim);
    const desk: DirectInfo = { mode: 'SECURITY_DESK', dropOffPlace: 'A Blok', problemReported: false };
    const { rerender } = render(<OwnerHandover claim={claim} direct={desk} reload={() => undefined} />);
    expect(screen.getByText('A Blok')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Teslim aldım' }));
    expect(received).toHaveBeenCalledWith(9);
    rerender(<OwnerHandover claim={claim} direct={{ mode: 'IN_PERSON', problemReported: false, meeting: { ...meeting, accepted: true, code: '4821' } }} reload={() => undefined} />);
    expect(screen.getByText('4821')).toBeInTheDocument();
  });

  it('bildirimler doğru sayfayı açar', () => {
    const n = (referenceType: string) => ({ type: 'SYSTEM', referenceType, referenceId: 4 }) as Notification;
    expect(targetOf(n('FoundReport'))).toBe('/panel/ilanlarim/4');
    expect(targetOf(n('DirectProblem'))).toBe('/yonetim/talepler/4');
    expect(targetOf(n('OwnershipClaim'))).toBe('/panel/taleplerim/4');
  });
});
