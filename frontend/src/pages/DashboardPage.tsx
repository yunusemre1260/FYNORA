import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Bell, ClipboardList, FilePlus2, FileSearch, PackageSearch, Sparkles } from 'lucide-react';
import { claimApi, notificationApi, profileApi, reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import { useAuth } from '../contexts/AuthContext';
import type { ClaimSummary, Page, ReportSummary } from '../types/api';
import { badgeForClaimStatus, badgeForReportStatus, claimStatusLabel, formatDate, formatDay, reportStatusLabel, reportTypeLabel } from '../utils/format';
import PrivacyNoticeBanner from '../components/PrivacyNoticeBanner';
import VerifyEmailNotice from '../components/VerifyEmailNotice';
import { EmptyState, ErrorBox, Spinner } from '../components/ui';

export default function DashboardPage() {
  const { session } = useAuth();
  const [reports, setReports] = useState<Page<ReportSummary> | null>(null);
  const [claims, setClaims] = useState<Page<ClaimSummary> | null>(null);
  const [unverified, setUnverified] = useState(false);
  const [unread, setUnread] = useState(0);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    Promise.all([reportApi.my(0, 100), claimApi.my(0, 100), notificationApi.unreadCount()])
      .then(([r, c, u]) => { setReports(r); setClaims(c); setUnread(u.unreadCount); })
      .catch((e) => setError(errorMessage(e)))
      .finally(() => setLoading(false));
  }, []);

  // Hatırlatma ikincil bilgidir; alınamazsa panel yine çalışır.
  useEffect(() => { profileApi.get().then((p) => setUnverified(!p.emailVerified)).catch(() => undefined); }, []);

  const activeReports = reports?.content.filter((r) => r.status === 'PUBLISHED').length ?? 0;
  const pendingClaims = claims?.content.filter((c) => c.status === 'PENDING' || c.status === 'APPROVED').length ?? 0;
  const latestReports = reports?.content.slice(0, 4) ?? [];
  const latestClaims = claims?.content.slice(0, 4) ?? [];
  const stats = [
    { label: 'Toplam ilan', value: reports?.totalElements ?? 0, hint: `${activeReports} aktif yayında`, icon: FileSearch, to: '/panel/ilanlarim', tone: 'bg-ink-900 text-brand-300' },
    { label: 'Bekleyen süreç', value: pendingClaims, hint: 'Aktif sahiplik talebi', icon: ClipboardList, to: '/panel/taleplerim', tone: 'bg-brand-50 text-brand-700' },
    { label: 'Okunmamış bildirim', value: unread, hint: 'Yeni gelişmeler', icon: Bell, to: '/panel/bildirimler', tone: 'bg-signal-50 text-signal-700' },
  ];

  return (
    <div className="animate-rise">
      <div className="relative mb-8 overflow-hidden rounded-[1.75rem] bg-ink-900 p-7 text-white sm:p-9">
        <div className="hero-grid absolute inset-0" />
        <div className="absolute -right-16 -top-20 h-64 w-64 rounded-full bg-brand-500/25 blur-3xl" />
        <div className="relative flex flex-col gap-6 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <p className="text-xs font-extrabold uppercase tracking-[0.18em] text-brand-300">Kullanıcı Paneli</p>
            <h1 className="mt-2 font-display text-3xl font-semibold sm:text-4xl">Merhaba, {session?.user.fullName.split(' ')[0]}</h1>
            <p className="mt-2 max-w-xl text-sm text-ink-200/80">İlanlarınız, sahiplik talepleriniz ve bildirimleriniz tek yerde. Yeni bir kayıp veya buluntu ilanı oluşturarak başlayın.</p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Link to="/panel/ilan/yeni?type=LOST" className="btn-brand"><FilePlus2 className="h-4 w-4" />Kayıp İlanı</Link>
            <Link to="/panel/ilan/yeni?type=FOUND" className="btn border border-white/15 bg-white/5 text-white hover:bg-white/10"><PackageSearch className="h-4 w-4" />Buluntu İlanı</Link>
          </div>
        </div>
      </div>
      {unverified && <VerifyEmailNotice />}
      <PrivacyNoticeBanner />
      {error && <ErrorBox message={error} />}
      {loading ? <Spinner /> : (
        <>
          <div className="mb-8 grid gap-4 sm:grid-cols-3">
            {stats.map((s) => (
              <Link key={s.label} to={s.to} className="card-interactive group p-5">
                <div className="flex items-start justify-between">
                  <div><p className="text-[11px] font-extrabold uppercase tracking-[0.14em] text-ink-400">{s.label}</p><p className="mt-2 font-display text-4xl font-semibold text-ink-900">{s.value}</p><p className="mt-1 text-xs text-ink-400">{s.hint}</p></div>
                  <span className={`grid h-10 w-10 place-items-center rounded-xl ${s.tone}`}><s.icon className="h-5 w-5" /></span>
                </div>
                <span className="mt-4 flex items-center gap-1 text-xs font-bold text-brand-700">Görüntüle<ArrowRight className="h-3.5 w-3.5 transition-transform group-hover:translate-x-0.5" /></span>
              </Link>
            ))}
          </div>
          <div className="grid gap-6 lg:grid-cols-[1.35fr_.65fr]">
            <div className="space-y-6">
              <section className="card p-6">
                <div className="mb-4 flex items-center justify-between"><h2 className="font-display text-xl font-semibold">Son ilanlarınız</h2><Link to="/panel/ilanlarim" className="link text-sm">Tümünü gör</Link></div>
                {latestReports.length === 0 ? <EmptyState title="Henüz ilanınız yok" hint="Eşyanızı kaybettiyseniz veya bulduysanız ilk ilanınızı oluşturun." action={<Link to="/panel/ilan/yeni" className="btn-primary">İlan oluştur</Link>} /> : (
                  <div className="divide-y divide-ink-100">
                    {latestReports.map((r) => (
                      <Link key={r.id} to={`/panel/ilanlarim/${r.id}`} className="table-row flex items-center justify-between gap-3 py-3.5 first:pt-0 last:pb-0">
                        <div className="min-w-0"><p className="truncate text-sm font-semibold text-ink-900">{r.title}</p><p className="mt-0.5 text-xs text-ink-400">{reportTypeLabel(r.type)} · {r.categoryName} · {formatDay(r.incidentAt)}</p></div>
                        <span className={`badge shrink-0 ${badgeForReportStatus(r.status)}`}>{reportStatusLabel[r.status]}</span>
                      </Link>
                    ))}
                  </div>
                )}
              </section>
              <section className="card p-6">
                <div className="mb-4 flex items-center justify-between"><h2 className="font-display text-xl font-semibold">Son sahiplik talepleriniz</h2><Link to="/panel/taleplerim" className="link text-sm">Tümünü gör</Link></div>
                {latestClaims.length === 0 ? <EmptyState title="Henüz sahiplik talebiniz yok" hint="Bulunan bir eşyanın size ait olduğunu düşünüyorsanız ilan detayından talep oluşturabilirsiniz." /> : (
                  <div className="divide-y divide-ink-100">
                    {latestClaims.map((c) => (
                      <Link key={c.id} to={`/panel/taleplerim/${c.id}`} className="table-row flex items-center justify-between gap-3 py-3.5 first:pt-0 last:pb-0">
                        <div className="min-w-0"><p className="truncate text-sm font-semibold text-ink-900">{c.reportTitle}</p><p className="mt-0.5 text-xs text-ink-400">{c.institutionName ?? 'Genel'} · {formatDate(c.createdAt)}</p></div>
                        <span className={`badge shrink-0 ${badgeForClaimStatus(c.status)}`}>{claimStatusLabel[c.status]}</span>
                      </Link>
                    ))}
                  </div>
                )}
              </section>
            </div>
            <aside className="space-y-4">
              <div className="card p-6">
                <h2 className="flex items-center gap-2 font-display text-lg font-semibold"><Sparkles className="h-4 w-4 text-brand-600" />Hızlı işlemler</h2>
                <div className="mt-4 space-y-2">
                  <Link to="/panel/ilan/yeni?type=LOST" className="flex items-center justify-between rounded-xl border border-ink-100 px-3.5 py-3 text-sm font-semibold transition hover:border-brand-200 hover:bg-brand-50/50"><span className="flex items-center gap-2.5"><PackageSearch className="h-4 w-4 text-coral" />Kayıp ilanı oluştur</span><ArrowRight className="h-4 w-4 text-ink-300" /></Link>
                  <Link to="/panel/ilan/yeni?type=FOUND" className="flex items-center justify-between rounded-xl border border-ink-100 px-3.5 py-3 text-sm font-semibold transition hover:border-brand-200 hover:bg-brand-50/50"><span className="flex items-center gap-2.5"><FilePlus2 className="h-4 w-4 text-brand-600" />Buluntu ilanı oluştur</span><ArrowRight className="h-4 w-4 text-ink-300" /></Link>
                  <Link to="/ilanlar?type=FOUND" className="flex items-center justify-between rounded-xl border border-ink-100 px-3.5 py-3 text-sm font-semibold transition hover:border-brand-200 hover:bg-brand-50/50"><span className="flex items-center gap-2.5"><FileSearch className="h-4 w-4 text-ink-500" />Buluntu ilanlarına bak</span><ArrowRight className="h-4 w-4 text-ink-300" /></Link>
                </div>
              </div>
              <div className="rounded-2xl border border-brand-100 bg-brand-50/70 p-5 text-xs leading-relaxed text-brand-900/75">
                <p className="font-bold text-brand-900">Hatırlatma</p>
                <p className="mt-1.5">Eşleşme puanı sahiplik kanıtı değildir. Sahiplik doğrulaması kurum yöneticisi tarafından kanıtlarınız incelenerek yapılır.</p>
              </div>
            </aside>
          </div>
        </>
      )}
    </div>
  );
}
