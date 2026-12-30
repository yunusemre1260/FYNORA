import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { CheckCheck } from 'lucide-react';
import { notificationApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import { useToast } from '../contexts/ToastContext';
import type { Notification, Page } from '../types/api';
import { formatDate } from '../utils/format';
import { EmptyState, ErrorBox, PageHeader, Pagination, Spinner } from '../components/ui';

/** Bildirimin ilgili sayfası: yöneticiye giden bildirimler yönetim ekranına, diğerleri kullanıcı paneline açılır. */
export function targetOf(n: Notification): string | null {
  if (n.referenceType === 'PrivacyRequest') return '/yonetim/kvkk';
  if (n.referenceType === 'PrivacyAnswer') return '/panel/kvkk';
  if (n.referenceType === 'MatchSuggestion') return '/panel/ilanlarim';
  if (n.referenceType === 'FlaggedReport') return n.referenceId ? `/yonetim/ilanlar/${n.referenceId}` : null;
  if (n.referenceType === 'DirectProblem') return n.referenceId ? `/yonetim/talepler/${n.referenceId}` : null;
  if (n.referenceType === 'ItemReport' || n.referenceType === 'FoundReport') return n.referenceId ? `/panel/ilanlarim/${n.referenceId}` : null;
  if (n.referenceType !== 'OwnershipClaim' || !n.referenceId) return null;
  const forManager = n.type === 'CLAIM_CREATED' || n.type === 'CLAIM_SUBMITTED' || n.type === 'CLAIM_CANCELLED';
  return `${forManager ? '/yonetim/talepler' : '/panel/taleplerim'}/${n.referenceId}`;
}

export function NotificationsPage() {
  const [data, setData] = useState<Page<Notification> | null>(null);
  const [page, setPage] = useState(0);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const { toast } = useToast();
  const navigate = useNavigate();

  const load = useCallback(() => {
    setLoading(true);
    notificationApi.list(page).then(setData).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [page]);
  useEffect(() => { load(); }, [load]);

  const open = async (n: Notification) => {
    if (!n.read) {
      try { await notificationApi.markRead(n.id); } catch (e) { setError(errorMessage(e)); return; }
    }
    const target = targetOf(n);
    if (target) navigate(target); else load();
  };
  const readAll = async () => {
    try { const res = await notificationApi.readAll(); load(); toast(res.updatedCount > 0 ? `${res.updatedCount} bildirim okundu olarak işaretlendi.` : 'Okunmamış bildirim yok.'); } catch (e) { setError(errorMessage(e)); }
  };

  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Bildirimler" title="Bildirimleriniz" description="Eşleşme, sahiplik talebi ve teslim süreçlerine dair güncellemeler."
        action={<button className="btn-outline" onClick={readAll}><CheckCheck className="h-4 w-4" />Tümünü Okundu İşaretle</button>} />
      {error && <ErrorBox message={error} />}
      {loading ? <Spinner /> : !data || data.content.length === 0 ? (
        <EmptyState title="Bildiriminiz yok" />
      ) : (
        <div className="space-y-2">
          {data.content.map((n) => (
            <button key={n.id} onClick={() => open(n)} className={`card flex w-full flex-col gap-1 p-4 text-left transition hover:border-brand-300 ${n.read ? 'opacity-60' : 'border-brand-200 bg-brand-50/40'}`}>
              <div className="flex items-center justify-between gap-2"><span className="font-semibold">{n.title}</span>{!n.read && <span className="badge bg-coral text-white">Yeni</span>}</div>
              <p className="text-sm text-ink-600">{n.content}</p>
              <p className="text-[11px] text-ink-400">{formatDate(n.createdAt)}</p>
            </button>
          ))}
        </div>
      )}
      {data && <Pagination page={page} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}
