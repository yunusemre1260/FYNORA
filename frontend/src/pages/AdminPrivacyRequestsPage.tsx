import { useCallback, useEffect, useState } from 'react';
import { privacyApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import { useToast } from '../contexts/ToastContext';
import type { AdminPrivacyRequest } from '../types/api';
import { formatDate, privacyRequestTypes } from '../utils/format';
import { EmptyState, ErrorBox, Field, PageHeader, Spinner } from '../components/ui';
import { privacyStatus } from './PrivacyRequestsPage';

/** KVKK başvurularının yanıtlandığı ekran; yalnızca süper yönetici. */
export default function AdminPrivacyRequestsPage() {
  const { toast } = useToast();
  const [open, setOpen] = useState(true);
  const [items, setItems] = useState<AdminPrivacyRequest[] | null>(null);
  const [answers, setAnswers] = useState<Record<number, string>>({});
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => privacyApi.adminList(open).then(setItems).catch((e) => setError(errorMessage(e))), [open]);
  useEffect(() => { setItems(null); void load(); }, [load]);

  const answer = async (id: number, accepted: boolean) => {
    const text = (answers[id] ?? '').trim();
    if (!text) { setError(accepted ? 'Başvurana iletilecek yanıtı yazın.' : 'Ret gerekçesini yazın.'); return; }
    setBusy(true); setError('');
    try { await privacyApi.answer(id, accepted, text); toast('Yanıt başvurana iletildi.'); await load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };

  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Kişisel veriler" title="KVKK başvuruları" description="Her başvuru en geç 30 gün içinde gerekçesiyle yanıtlanmalıdır."
        action={<div className="flex gap-2">{[true, false].map((value) => <button key={String(value)} aria-pressed={open === value} className={open === value ? 'btn-primary' : 'btn-outline'} onClick={() => setOpen(value)}>{value ? 'Bekleyen' : 'Sonuçlanan'}</button>)}</div>} />
      {error && <div className="mb-4"><ErrorBox message={error} /></div>}
      <div className="space-y-4">
        {!items ? (!error && <Spinner />) : items.length === 0 ? <EmptyState title={open ? 'Bekleyen başvuru yok' : 'Sonuçlanan başvuru yok'} /> : items.map(({ request: r, fullName, email }) => {
          const late = r.status === 'OPEN' && new Date(r.dueAt).getTime() < Date.now();
          return (
            <article key={r.id} className="card space-y-3 p-6">
              <div className="flex flex-wrap items-center justify-between gap-2"><h2 className="font-display text-lg font-semibold">{privacyRequestTypes[r.type]}</h2><span className={`badge ${late ? 'bg-red-100 text-red-800' : privacyStatus[r.status].style}`}>{late ? 'Süresi geçti' : privacyStatus[r.status].label}</span></div>
              <p className="break-all text-sm text-ink-500">{fullName} · {email}</p>
              <p className="whitespace-pre-line break-words text-sm">{r.message}</p>
              <p className="text-xs text-ink-500">Başvuru: {formatDate(r.createdAt)} · Son yanıt tarihi: {formatDate(r.dueAt)}</p>
              {r.status === 'OPEN' ? (<>
                <Field label="Yanıt"><textarea className="input min-h-24" maxLength={4000} value={answers[r.id] ?? ''} onChange={(e) => setAnswers({ ...answers, [r.id]: e.target.value })} /></Field>
                <p className="text-xs text-ink-500">Kabul etmek işlemi kendiliğinden yapmaz; düzeltme veya silme gerekiyorsa önce onu tamamlayın.</p>
                <div className="flex flex-wrap gap-2"><button className="btn-primary" disabled={busy} onClick={() => void answer(r.id, true)}>Kabul Et ve Yanıtla</button><button className="btn-outline" disabled={busy} onClick={() => void answer(r.id, false)}>Gerekçeyle Reddet</button></div>
              </>) : r.answer && <p className="whitespace-pre-line break-words rounded-xl bg-ink-50 p-4 text-sm">{r.answer}</p>}
            </article>
          );
        })}
      </div>
    </div>
  );
}
