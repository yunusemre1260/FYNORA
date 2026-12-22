import { useCallback, useEffect, useState } from 'react';
import { CheckCheck } from 'lucide-react';
import { notificationApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import { useAuth } from '../contexts/AuthContext';
import { useToast } from '../contexts/ToastContext';
import type { Notification, Page } from '../types/api';
import { formatDate } from '../utils/format';
import { EmptyState, ErrorBox, PageHeader, Pagination, Spinner } from '../components/ui';

export function NotificationsPage() {
  const [data, setData] = useState<Page<Notification> | null>(null);
  const [page, setPage] = useState(0);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const { toast } = useToast();

  const load = useCallback(() => {
    setLoading(true);
    notificationApi.list(page).then(setData).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [page]);
  useEffect(() => { load(); }, [load]);

  const read = async (n: Notification) => {
    if (n.read) return;
    try { await notificationApi.markRead(n.id); load(); } catch (e) { setError(errorMessage(e)); }
  };
  const readAll = async () => {
    try { const res = await notificationApi.readAll(); load(); toast(res.updatedCount > 0 ? ` bildirim okundu işaretlendi.` : 'Okunmamış bildirim yok.'); } catch (e) { setError(errorMessage(e)); }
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
            <button key={n.id} onClick={() => read(n)} className={`card flex w-full flex-col gap-1 p-4 text-left transition hover:border-brand-300 ${n.read ? 'opacity-60' : 'border-brand-200 bg-brand-50/40'}`}>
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

export function ProfilePage() {
  const { session } = useAuth();
  return (
    <div className="mx-auto max-w-xl animate-rise">
      <PageHeader eyebrow="Profil" title="Hesap bilgileriniz" description="Backend’de kullanıcı profil güncelleme uç noktası bulunmadığından bu ekran salt okunurdur." />
      <div className="card space-y-4 p-6">
        <div><p className="label">Ad Soyad</p><p className="font-semibold">{session?.user.fullName}</p></div>
        <div><p className="label">E-posta</p><p className="font-semibold">{session?.user.email}</p></div>
        <div><p className="label">Global rol</p><p className="font-semibold">{session?.user.role === 'SUPER_ADMIN' ? 'Süper Yönetici' : session?.user.institutionManager ? 'Kurum Yöneticisi' : 'Kullanıcı'}</p></div>
        <p className="rounded-xl bg-sand-50 p-3 text-xs leading-relaxed text-ink-400">Oturumunuz sekme kapanınca sonlanır; token tarayıcı kalıcı depolamasına yazılmaz. Token süresi dolduğunda otomatik olarak giriş sayfasına yönlendirilirsiniz.</p>
      </div>
    </div>
  );
}
