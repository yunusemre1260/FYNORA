import type { ScoreBreakdownItem } from '../types/api';

const labels: Record<string, string> = {
  CATEGORY: 'Kategori', BRAND: 'Marka', COLOR: 'Renk', MODEL: 'Model',
  DISTINGUISHING_FEATURES: 'Ayırt edici özellikler', DATE: 'Tarih yakınlığı',
  INSTITUTION_LOCATION: 'Kurum ve konum', TITLE_DESCRIPTION: 'Başlık ve açıklama',
};

/** Her kriterin kendi uyum puanı (0–100) ve toplam puandaki ağırlığı. */
export default function ScoreBreakdown({ items }: { items: ScoreBreakdownItem[] }) {
  return (
    <div className="mt-4 space-y-3">
      {items.map((b) => (
        <div key={b.criterion}>
          <div className="flex justify-between gap-2 text-xs"><span className="font-semibold">{labels[b.criterion] ?? b.criterion}</span><span className="text-ink-400">{b.available ? `%${Math.round(b.score)} · ağırlık ${b.weight}` : 'Veri yok'}</span></div>
          <div className="mt-1 h-2 overflow-hidden rounded-full bg-ink-100"><div className="h-full rounded-full bg-brand-500" style={{ width: `${b.available ? Math.min(100, b.score) : 0}%` }} /></div>
        </div>
      ))}
      <p className="text-xs text-ink-400">Alt kategori veya model numarası farklıysa ya da az bilgi varsa toplam puan ayrıca düşürülür.</p>
    </div>
  );
}
