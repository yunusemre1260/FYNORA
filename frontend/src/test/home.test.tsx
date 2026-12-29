import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../contexts/AuthContext';
import { HomePage } from '../pages/PublicPages';

function Where() { const l = useLocation(); return <p>{l.pathname + l.search}</p>; }

describe('Ana sayfa', () => {
  const open = () => render(<MemoryRouter><AuthProvider><Routes><Route path="/" element={<HomePage />} /><Route path="/ilanlar" element={<Where />} /></Routes></AuthProvider></MemoryRouter>);

  it('yeni sloganı ve ağırlıklardan hesaplanan örnek puanı gösterir', () => {
    open();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Kaybettiyseniz arayın, bulduysanız bildirin.');
    expect(screen.getAllByText('%92')).toHaveLength(2);
  });

  it('aramayı ilanlar sayfasına taşır', async () => {
    open();
    await userEvent.type(screen.getByLabelText('Eşya ara'), 'siyah cüzdan');
    await userEvent.click(screen.getByRole('button', { name: 'Ara' }));
    expect(decodeURIComponent(screen.getByText(/^\/ilanlar/).textContent!)).toBe('/ilanlar?q=siyah+cüzdan');
  });

  it('üst menüden tıklanan bölüme kayar ve onu işaretler', async () => {
    const scroll = vi.fn();
    Element.prototype.scrollIntoView = scroll;
    open();
    for (const link of screen.getByRole('navigation', { name: 'Sayfa bölümleri' }).querySelectorAll('a')) {
      expect(document.querySelector(link.getAttribute('href')!)).not.toBeNull();
    }
    await userEvent.click(screen.getByRole('link', { name: 'Gizlilik' }));
    expect(scroll.mock.contexts[0]).toBe(document.getElementById('gizlilik'));
    expect(screen.getByRole('link', { name: 'Gizlilik' })).toHaveAttribute('aria-current', 'location');
    expect(screen.getByRole('link', { name: 'Başlangıç' })).not.toHaveAttribute('aria-current');
  });
});
