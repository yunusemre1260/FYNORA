import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import ConfirmHost, { askConfirm } from '../components/ConfirmDialog';
import { FinderClaims } from '../components/DirectHandover';
import { claimApi } from '../services/endpoints';

describe('sayfa içi onay ve güvenliğe bırakma', () => {
  afterEach(() => { cleanup(); vi.restoreAllMocks(); });

  it('Evet, Vazgeç ve Escape doğru cevabı verir; tarayıcı penceresi kullanılmaz', async () => {
    const native = vi.spyOn(window, 'confirm').mockReturnValue(true);
    render(<ConfirmHost />);
    let answer = askConfirm('Emin misiniz?');
    await userEvent.click(await screen.findByRole('button', { name: 'Evet' }));
    expect(await answer).toBe(true);
    answer = askConfirm('Emin misiniz?');
    expect(await screen.findByRole('button', { name: 'Vazgeç' })).toHaveFocus();
    await userEvent.keyboard('{Escape}');
    expect(await answer).toBe(false);
    await waitFor(() => expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument());
    expect(native).not.toHaveBeenCalled();
  });

  it('bulan kişi buluşamayınca bıraktığı yeri yazar', async () => {
    vi.spyOn(claimApi, 'forMyReport').mockResolvedValue([]);
    const dropOff = vi.spyOn(claimApi, 'dropOff').mockResolvedValue(undefined);
    const changed = vi.fn();
    render(<MemoryRouter><FinderClaims reportId={3} mode="IN_PERSON" question="?" open onChange={changed} /></MemoryRouter>);
    await userEvent.click(screen.getByRole('button', { name: /güvenliğe bıraktım/ }));
    await userEvent.type(screen.getByLabelText('Nereye bıraktınız?'), 'A Blok');
    await userEvent.click(screen.getByRole('button', { name: 'Kaydet' }));
    expect(dropOff).toHaveBeenCalledWith(3, 'A Blok');
    await waitFor(() => expect(changed).toHaveBeenCalled());
  });

  it('güvenliğe bırakılmış veya kapanmış ilanda düğme çıkmaz', async () => {
    vi.spyOn(claimApi, 'forMyReport').mockResolvedValue([]);
    const { rerender } = render(<FinderClaims reportId={3} mode="SECURITY_DESK" question="?" open onChange={() => undefined} />);
    await screen.findByText(/Henüz cevap yok/);
    expect(screen.queryByRole('button', { name: /güvenliğe bıraktım/ })).not.toBeInTheDocument();
    rerender(<FinderClaims reportId={3} mode="IN_PERSON" question="?" open={false} onChange={() => undefined} />);
    expect(screen.queryByRole('button', { name: /güvenliğe bıraktım/ })).not.toBeInTheDocument();
  });
});
