import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Flag } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';
import { errorMessage } from '../services/api';
import { reportApi } from '../services/endpoints';
import type { FlagReason } from '../types/api';
import { flagReasonLabel } from '../utils/format';
import { ErrorBox } from './ui';

/** Yayındaki ilanı bildirme alanı. Tek bir bildirim ilanı kaldırmaz; kurallar sunucudadır. */
export default function ReportFlagBox({ reportId }: { reportId: number }) {
  const { session } = useAuth();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState<FlagReason | null>(null);
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);
  const [error, setError] = useState('');

  const send = async () => {
    if (!reason) { setError('Bir sebep seçin.'); return; }
    setBusy(true); setError('');
    try { await reportApi.flag(reportId, reason); setSent(true); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };

  if (sent) return <p role="status" className="rounded-2xl border border-ink-100 p-5 text-sm text-ink-600">Bildiriminiz kaydedildi. Birkaç farklı kişi aynı ilanı bildirirse yetkili inceler.</p>;
  if (!open) return <button type="button" className="btn-ghost w-full text-sm" onClick={() => setOpen(true)}><Flag className="h-4 w-4" />Bu ilanı bildir</button>;
  return (
    <section aria-label="İlanı bildir" className="rounded-2xl border border-ink-100 p-5">
      <h3 className="font-display text-lg font-semibold">Bu ilanda ne sorun var?</h3>
      {!session ? <Link to="/giris" state={{ from: `/ilanlar/${reportId}` }} className="btn-primary mt-4 w-full">Bildirmek için giriş yapın</Link> : (
        <div className="mt-3 space-y-3">
          <fieldset className="space-y-1">
            <legend className="sr-only">Sebep</legend>
            {(Object.keys(flagReasonLabel) as FlagReason[]).map((value) => (
              <label key={value} className="flex cursor-pointer items-center gap-3 rounded-xl px-3 py-2.5 text-sm hover:bg-ink-50">
                <input type="radio" name="flag" className="h-4 w-4 accent-brand-700" checked={reason === value} onChange={() => setReason(value)} />{flagReasonLabel[value]}
              </label>
            ))}
          </fieldset>
          <p className="text-xs leading-relaxed text-ink-500">Kim olduğunuzu ilan sahibi görmez, yalnızca yetkili görür. Haksız bildirimleri tekrarlayanların bildirimleri dikkate alınmaz.</p>
          {error && <ErrorBox message={error} />}
          <div className="flex gap-2"><button type="button" className="btn-primary" disabled={busy} onClick={() => void send()}>{busy ? 'Gönderiliyor...' : 'Bildir'}</button><button type="button" className="btn-ghost" onClick={() => { setOpen(false); setError(''); }}>Vazgeç</button></div>
        </div>
      )}
    </section>
  );
}
