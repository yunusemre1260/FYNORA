import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { useToast } from '../contexts/ToastContext';
import { privacyApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { PrivacyRequest, PrivacyRequestType } from '../types/api';
import { formatDate, privacyRequestTypes } from '../utils/format';
import { EmptyState, ErrorBox, Field, PageHeader, Spinner } from '../components/ui';

export const privacyStatus: Record<PrivacyRequest['status'], { label: string; style: string }> = {
  OPEN: { label: 'Yanıt bekliyor', style: 'bg-amber-100 text-amber-900' },
  ACCEPTED: { label: 'Kabul edildi', style: 'bg-brand-100 text-brand-900' },
  REJECTED: { label: 'Reddedildi', style: 'bg-red-100 text-red-800' },
  WITHDRAWN: { label: 'Geri çekildi', style: 'bg-ink-100 text-ink-600' },
};

/** Kullanıcının Kanun m. 11 kapsamındaki başvuruları. */
export default function PrivacyRequestsPage() {
  const { toast } = useToast();
  const [requests, setRequests] = useState<PrivacyRequest[] | null>(null);
  const [type, setType] = useState<PrivacyRequestType>('INFORMATION');
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => privacyApi.overview().then((p) => setRequests(p.requests)).catch((e) => setError(errorMessage(e))), []);
  useEffect(() => { void load(); }, [load]);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!message.trim()) { setError('Talebinizi kısaca açıklayın.'); return; }
    setBusy(true); setError('');
    try { await privacyApi.createRequest(type, message.trim()); setMessage(''); toast('Başvurunuz alındı.'); await load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };

  return (
    <div className="mx-auto max-w-3xl animate-rise">
      <PageHeader eyebrow="Kişisel veriler" title="KVKK başvurularım" description="Başvurular ücretsizdir ve en geç 30 gün içinde yanıtlanır. Yanıt bu sayfada görünür." />
      <form className="card space-y-4 p-6" onSubmit={submit}>
        <Field label="Talebiniz"><select className="input" value={type} onChange={(e) => setType(e.target.value as PrivacyRequestType)}>
          {(Object.keys(privacyRequestTypes) as PrivacyRequestType[]).map((key) => <option key={key} value={key}>{privacyRequestTypes[key]}</option>)}
        </select></Field>
        <Field label="Açıklama"><textarea className="input min-h-28" maxLength={2000} value={message} onChange={(e) => setMessage(e.target.value)} /></Field>
        <p className="text-xs leading-relaxed text-ink-500">Giriş yaptığınız için kimliğiniz hesabınızdan bilinir; T.C. kimlik numarası veya belge eklemeyin. Verilerinizi hemen indirmek ya da hesabınızı silmek için <Link className="link underline" to="/panel/profil">Profil</Link> sayfasını kullanabilirsiniz.</p>
        {error && <ErrorBox message={error} />}
        <button className="btn-primary" disabled={busy}>{busy ? 'Gönderiliyor...' : 'Başvuruyu Gönder'}</button>
      </form>
      <h2 className="mt-9 font-display text-xl font-semibold">Önceki başvurular</h2>
      <div className="mt-4 space-y-3">
        {!requests ? (!error && <Spinner />) : requests.length === 0 ? <EmptyState title="Henüz başvurunuz yok" /> : requests.map((r) => (
          <article key={r.id} className="card space-y-3 p-5">
            <div className="flex flex-wrap items-center justify-between gap-2"><h3 className="font-semibold">{privacyRequestTypes[r.type]}</h3><span className={`badge ${privacyStatus[r.status].style}`}>{privacyStatus[r.status].label}</span></div>
            <p className="whitespace-pre-line break-words text-sm text-ink-600">{r.message}</p>
            <p className="text-xs text-ink-500">Başvuru: {formatDate(r.createdAt)}{r.status === 'OPEN' ? ` · En geç yanıt: ${formatDate(r.dueAt)}` : ''}</p>
            {r.answer && <div className="rounded-xl bg-ink-50 p-4 text-sm"><p className="font-semibold">Yanıt{r.answeredAt ? ` · ${formatDate(r.answeredAt)}` : ''}</p><p className="mt-1 whitespace-pre-line break-words text-ink-600">{r.answer}</p></div>}
          </article>
        ))}
      </div>
      <p className="mt-6 text-xs leading-relaxed text-ink-500">Başvurunuz reddedilirse, yanıtı yetersiz bulursanız veya süresinde yanıt alamazsanız Kişisel Verileri Koruma Kurulu'na şikâyette bulunabilirsiniz.</p>
    </div>
  );
}
