import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import AdminInstitutionsPage from '../pages/AdminInstitutionsPage';
import { institutionApi } from '../services/endpoints';

const institution = { id: 1, name: 'Tarsus Üniversitesi', code: 'tarsus', contactEmail: null, active: true, managers: [] };

describe('institution management', () => {
  afterEach(() => { cleanup(); vi.restoreAllMocks(); });

  it('creates an institution from the form', async () => {
    vi.spyOn(institutionApi, 'adminList').mockResolvedValue([]);
    const create = vi.spyOn(institutionApi, 'create').mockResolvedValue(institution);
    render(<AdminInstitutionsPage />);
    await userEvent.type(screen.getByLabelText('Kurum adı'), 'Tarsus Üniversitesi');
    await userEvent.type(screen.getByLabelText('Kısa kod (ör. tarsus)'), 'tarsus');
    await userEvent.click(screen.getByRole('button', { name: 'Kurum Oluştur' }));
    await waitFor(() => expect(create).toHaveBeenCalledWith({ name: 'Tarsus Üniversitesi', code: 'tarsus', contactEmail: null, address: null }));
  });

  it('assigns a manager by e-mail', async () => {
    vi.spyOn(institutionApi, 'adminList').mockResolvedValue([institution]);
    const assign = vi.spyOn(institutionApi, 'assignManager').mockResolvedValue(institution);
    render(<AdminInstitutionsPage />);
    await userEvent.type(await screen.findByLabelText('Tarsus Üniversitesi için yönetici e-postası'), 'ali@example.com');
    await userEvent.click(screen.getByRole('button', { name: 'Yönetici Ata' }));
    await waitFor(() => expect(assign).toHaveBeenCalledWith(1, 'ali@example.com'));
  });
});
