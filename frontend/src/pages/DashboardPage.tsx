import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Bell, CheckCircle2, FilePenLine, Hourglass, KeyRound, PackageSearch, Search, type LucideIcon } from 'lucide-react';
import { claimApi, notificationApi, profileApi, reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import { useAuth } from '../contexts/AuthContext';
import type { ClaimSummary, Page, ReportSummary } from '../types/api';
import { badgeForClaimStatus, badgeForReportStatus, claimStatusLabel, formatDate, formatDay, reportStatusLabel, reportTypeLabel } from '../utils/format';
import PrivacyNoticeBanner from '../components/PrivacyNoticeBanner';
import VerifyEmailNotice from '../components/VerifyEmailNotice';
import { ErrorBox, Spinner } from '../components/ui';

interface Task { key: string; icon: LucideIcon; title: string; text: string; to: string; action: string }

/** Kullanıcının kendisinin yapması gereken işler, en önemlisi önce. */
export function tasksFor(reports: ReportSummary[], claims: ClaimSummary[], unread: number): Task[] {
  return [
    ...claims.filter((c) => c.status === 'APPROVED').map((c) => ({ key: `c${c.id}`, icon: KeyRound, title: `Eşyanızı teslim alın: ${c.reportTitle}`, text: c.institutionId ? 'Talebiniz onaylandı. Teslim bilgilerine bakıp kuruma gidin.' : 'Cevabınız kabul edildi. Teslim yerine ve saatine bakın.', to: `/panel/taleplerim/${c.id}`, action: 'Teslim bilgileri' })),
    ...reports.filter((r) => r.status === 'REJECTED').map((r) => ({ key: `r${r.id}`, icon: FilePenLine, title: `İlanınızı düzeltin: ${r.title}`, text: 'İlan yayınlanmadı. Nedenine bakıp düzeltirseniz yeniden incelenir.', to: `/panel/ilanlarim/${r.id}`, action: 'Nedenini gör' })),
    ...(unread > 0 ? [{ key: 'n', icon: Bell, title: `${unread} okunmamış bildiriminiz var`, text: 'Yeni eşleşme veya talep haberi olabilir.', to: '/panel/bildirimler', action: 'Bildirimleri aç' }] : []),
  ];
}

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

  const tasks = tasksFor(reports?.content ?? [], claims?.content ?? [], unread);
  const waitingClaims = claims?.content.filter((c) => c.status === 'PENDING').length ?? 0;
  const waitingReports = reports?.content.filter((r) => r.status === 'PENDING_REVIEW').length ?? 0;
  const waiting = [waitingClaims && `${waitingClaims} sahiplik talebiniz`, waitingReports && `${waitingReports} ilanınız`].filter(Boolean).join(' ve ');
  const latestReports = reports?.content.slice(0, 4) ?? [];
  const latestClaims = claims?.content.slice(0, 4) ?? [];
  const isNew = latestReports.length === 0 && latestClaims.length === 0;

  return (
    <div className="mx-auto max-w-4xl animate-rise">
      <h1 className="mb-6 font-display text-3xl font-semibold sm:text-4xl">Merhaba, {session?.user.fullName.split(' ')[0]}</h1>
      {unverified && <VerifyEmailNotice />}
      <PrivacyNoticeBanner />
      {error && <ErrorBox message={error} />}
      {loading ? <Spinner /> : !error && (
        <div className="space-y-10">
          <section aria-labelledby="simdi">
            <h2 id="simdi" className="mb-4 font-display text-xl font-semibold">{isNew && tasks.length === 0 ? 'Nereden başlamak istersiniz?' : 'Şimdi ne yapmalısınız?'}</h2>
            {tasks.length > 0 && (
              <ul className="space-y-3">
                {tasks.map((t) => (
                  <li key={t.key}>
                    <Link to={t.to} className="card-interactive group flex items-center gap-4 p-5">
                      <span className="grid h-11 w-11 shrink-0 place-items-center rounded-xl bg-ink-900 text-brand-300"><t.icon className="h-5 w-5" /></span>
                      <span className="min-w-0 flex-1"><span className="block break-words font-semibold text-ink-900">{t.title}</span><span className="mt-0.5 block text-sm text-ink-500">{t.text}</span><span className="mt-2 flex items-center gap-1 text-sm font-semibold text-brand-700 sm:hidden">{t.action}<ArrowRight className="h-4 w-4" /></span></span>
                      <span className="hidden shrink-0 items-center gap-1 text-sm font-semibold text-brand-700 sm:flex">{t.action}<ArrowRight className="h-4 w-4 transition-transform group-hover:translate-x-0.5" /></span>
                    </Link>
                  </li>
                ))}
              </ul>
            )}
            {tasks.length === 0 && !isNew && <p className="flex items-center gap-3 rounded-2xl border border-brand-100 bg-brand-50 p-5 text-sm font-medium text-brand-900"><CheckCircle2 className="h-5 w-5 shrink-0" />Şu an yapmanız gereken bir şey yok. Yeni bir gelişme olunca burada görürsünüz.</p>}
            {waiting && <p className="mt-3 flex items-center gap-3 px-1 text-sm text-ink-500"><Hourglass className="h-4 w-4 shrink-0" />{waiting} inceleme bekliyor.</p>}
            <div className={`grid gap-3 sm:grid-cols-2 ${isNew && tasks.length === 0 ? '' : 'mt-5'}`}>
              <Link to="/panel/ilan/yeni?type=LOST" className="btn-brand justify-start px-5 py-4 text-base"><Search className="h-5 w-5" />Eşyamı kaybettim</Link>
              <Link to="/panel/ilan/yeni?type=FOUND" className="btn-outline justify-start px-5 py-4 text-base"><PackageSearch className="h-5 w-5" />Bir eşya buldum</Link>
            </div>
          </section>

          {latestReports.length > 0 && (
            <section>
              <div className="mb-3 flex items-center justify-between"><h2 className="font-display text-xl font-semibold">İlanlarınız</h2><Link to="/panel/ilanlarim" className="link text-sm">{`Tümü (${reports?.totalElements ?? 0})`}</Link></div>
              <div className="card divide-y divide-ink-100 px-5">
                {latestReports.map((r) => (
                  <Link key={r.id} to={`/panel/ilanlarim/${r.id}`} className="group flex items-center justify-between gap-3 py-4">
                    <div className="min-w-0"><p className="truncate text-sm font-semibold text-ink-900 group-hover:text-brand-700">{r.title}</p><p className="mt-0.5 text-xs text-ink-500">{reportTypeLabel(r.type)} · {r.categoryName} · {formatDay(r.incidentAt)}</p></div>
                    <span className={`badge shrink-0 ${badgeForReportStatus(r.status)}`}>{reportStatusLabel[r.status]}</span>
                  </Link>
                ))}
              </div>
            </section>
          )}
          {latestClaims.length > 0 && (
            <section>
              <div className="mb-3 flex items-center justify-between"><h2 className="font-display text-xl font-semibold">Sahiplik talepleriniz</h2><Link to="/panel/taleplerim" className="link text-sm">{`Tümü (${claims?.totalElements ?? 0})`}</Link></div>
              <div className="card divide-y divide-ink-100 px-5">
                {latestClaims.map((c) => (
                  <Link key={c.id} to={`/panel/taleplerim/${c.id}`} className="group flex items-center justify-between gap-3 py-4">
                    <div className="min-w-0"><p className="truncate text-sm font-semibold text-ink-900 group-hover:text-brand-700">{c.reportTitle}</p><p className="mt-0.5 text-xs text-ink-500">{c.institutionName ?? 'Genel'} · {formatDate(c.createdAt)}</p></div>
                    <span className={`badge shrink-0 ${badgeForClaimStatus(c.status)}`}>{claimStatusLabel[c.status]}</span>
                  </Link>
                ))}
              </div>
            </section>
          )}
        </div>
      )}
    </div>
  );
}
