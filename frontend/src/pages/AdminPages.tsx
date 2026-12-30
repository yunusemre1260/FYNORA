import { askConfirm } from '../components/ConfirmDialog';
import { useCallback, useEffect, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { ArrowLeftRight, ArrowRight, Check, CheckCircle2, ChevronLeft, Flag, FolderTree, Plus, Printer, Sparkles, XCircle } from 'lucide-react';
import { categoryApi, claimApi, matchApi, reportApi, statsApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { AdminClaimDetail, AdminMatch, AdminStats, Category, ClaimSummary, FlaggedReport, MyReportDetail, Page, ReportFlag, ReportSummary } from '../types/api';
import { badgeForClaimStatus, badgeForMatchStatus, badgeForReportStatus, claimStatusLabel, confidenceText, flagReasonLabel, formatDate, formatDay, handoverStatusLabel, matchStatusLabel, reportStatusLabel, reportTypeLabel } from '../utils/format';
import { EmptyState, ErrorBox, Field, PageHeader, Pagination, Spinner } from '../components/ui';
import ScoreBreakdown from '../components/ScoreBreakdown';
import { handoverModeLabel } from '../components/DirectHandover';
import SecureImage from '../components/SecureImage';

export function AdminDashboardPage() {
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [matches, setMatches] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    Promise.all([statsApi.get(), matchApi.adminList({ page: 0, size: 1, status: 'PENDING' })])
      .then(([s, m]) => { setStats(s); setMatches(m.totalElements); }).catch((e) => setError(errorMessage(e)));
  }, []);
  const cards = [
    { to: '/yonetim/ilanlar', label: 'İnceleme bekleyen ilan', value: stats?.pendingReview, hint: 'Moderasyona git' },
    { to: '/yonetim/talepler?status=PENDING', label: 'Karar bekleyen talep', value: stats?.pendingClaims, hint: 'Talepleri incele' },
    { to: '/yonetim/talepler?status=APPROVED', label: 'Teslim bekleyen eşya', value: stats?.awaitingHandover, hint: 'Teslimleri tamamla' },
    { to: '/yonetim/eslesmeler?status=PENDING', label: 'Açık eşleşme önerisi', value: matches, hint: 'Eşleşmelere bak' },
  ];
  const largest = Math.max(1, ...(stats?.topLostCategories ?? []).map((c) => c.count));
  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Yönetim Paneli" title="Kurum yönetimi" description="Bekleyen işler ve genel durum. Kurum yöneticileri yalnızca kendi kurumlarını görür."
        action={<Link to="/yonetim/afis" className="btn-outline"><Printer className="h-4 w-4" />QR Afiş</Link>} />
      {error && <div className="mb-4"><ErrorBox message={error} /></div>}
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {cards.map((c) => (
          <Link key={c.to} to={c.to} className="card p-6 hover:border-brand-300">
            <p className="text-sm font-semibold text-ink-600">{c.label}</p>
            <p className="mt-3 font-display text-4xl font-semibold">{c.value ?? '—'}</p>
            <p className="mt-1 text-xs font-semibold text-brand-700">{c.hint}</p>
          </Link>
        ))}
      </div>
      {stats && stats.flaggedReports > 0 && <Link to="/yonetim/ilanlar" className="mt-4 flex items-center justify-between gap-3 rounded-2xl border border-amber-200 bg-amber-50 p-5 text-sm font-semibold text-amber-900 hover:border-amber-300"><span className="flex items-center gap-3"><Flag className="h-5 w-5 shrink-0" />Kullanıcıların bildirdiği {stats.flaggedReports} ilan kararınızı bekliyor.</span><ArrowRight className="h-4 w-4 shrink-0" /></Link>}
      {stats && (
        <>
          <dl className="card mt-6 grid gap-5 p-6 sm:grid-cols-4">
            {[['Yayındaki kayıp ilanı', stats.publishedLost], ['Yayındaki buluntu ilanı', stats.publishedFound], ['Sahibine teslim edilen', stats.returnedItems], ['Teslim oranı', stats.returnRatePercent == null ? '—' : `%${stats.returnRatePercent}`]].map(([k, v]) => <div key={k}><dt className="text-xs text-ink-500">{k}</dt><dd className="mt-1 text-2xl font-semibold">{v}</dd></div>)}
          </dl>
          <div className="mt-6 grid gap-6 lg:grid-cols-2">
            <section className="card p-6">
              <h2 className="font-display text-xl font-semibold">En uzun bekleyen buluntular</h2>
              {stats.longestWaiting.length === 0 ? <p className="mt-3 text-sm text-ink-500">Bekleyen buluntu yok.</p> : <ul className="mt-3 divide-y divide-ink-100">{stats.longestWaiting.map((w) => <li key={w.reportId}><Link to={`/yonetim/ilanlar/${w.reportId}`} className="flex items-center justify-between gap-3 py-3 hover:text-brand-700"><span className="min-w-0"><span className="block truncate text-sm font-semibold">{w.title}</span><span className="block truncate text-xs text-ink-500">{w.location}</span></span><span className="shrink-0 text-sm font-semibold">{daysSince(w.publishedAt)} gün</span></Link></li>)}</ul>}
            </section>
            <section className="card p-6">
              <h2 className="font-display text-xl font-semibold">En çok kaybedilenler</h2>
              {stats.topLostCategories.length === 0 ? <p className="mt-3 text-sm text-ink-500">Henüz kayıp ilanı yok.</p> : <ul className="mt-4 space-y-3">{stats.topLostCategories.map((c) => <li key={c.name}><div className="flex justify-between text-sm"><span>{c.name}</span><b>{c.count}</b></div><div className="mt-1 h-2 rounded-full bg-ink-100"><div className="h-full rounded-full bg-brand-500" style={{ width: `${(c.count / largest) * 100}%` }} /></div></li>)}</ul>}
            </section>
          </div>
        </>
      )}
    </div>
  );
}

function daysSince(iso: string): number {
  return Math.max(0, Math.floor((Date.now() - new Date(iso).getTime()) / 86400000));
}

export function AdminPendingReportsPage() {
  const [data, setData] = useState<Page<ReportSummary> | null>(null);
  const [page, setPage] = useState(0);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [flagged, setFlagged] = useState<FlaggedReport[]>([]);
  useEffect(() => { reportApi.adminFlagged().then(setFlagged).catch((e) => setError(errorMessage(e))); }, []);
  useEffect(() => {
    setLoading(true);
    reportApi.adminPending(page).then(setData).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [page]);
  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Moderasyon" title="Kararınızı bekleyen ilanlar" description="Yalnızca otomatik kurallara takılan veya birden fazla kişinin bildirdiği ilanlar buraya düşer." />
      {error && <ErrorBox message={error} />}
      {flagged.length > 0 && (
        <section className="mb-9">
          <h2 className="mb-3 font-display text-xl font-semibold">Kullanıcıların bildirdikleri</h2>
          <div className="space-y-3">
            {flagged.map(({ report: r, flagCount }) => (
              <Link key={r.id} to={`/yonetim/ilanlar/${r.id}`} className="card flex flex-col gap-2 p-5 hover:border-brand-300 sm:flex-row sm:items-center sm:justify-between">
                <div>
                  <div className="mb-1 flex gap-2"><span className="badge bg-ink-100 text-ink-600">{reportTypeLabel(r.type)}</span><span className="badge bg-amber-100 text-amber-900">{flagCount} kişi bildirdi</span></div>
                  <h3 className="font-display text-lg font-semibold">{r.title}</h3>
                  <p className="text-xs text-ink-500">Karar verene kadar yayında kalır · {r.location}</p>
                </div>
                <span className="text-sm font-semibold text-brand-700">İncele <ArrowRight className="inline h-3.5 w-3.5" /></span>
              </Link>
            ))}
          </div>
        </section>
      )}
      {flagged.length > 0 && <h2 className="mb-3 font-display text-xl font-semibold">İncelemede bekleyenler</h2>}
      {loading ? <Spinner /> : !data || data.content.length === 0 ? <EmptyState title="Bekleyen ilan yok" /> : (
        <div className="space-y-3">
          {data.content.map((r) => (
            <Link key={r.id} to={`/yonetim/ilanlar/${r.id}`} className="card flex flex-col gap-2 p-5 hover:border-brand-300 sm:flex-row sm:items-center sm:justify-between">
              <div>
                <div className="mb-1 flex gap-2"><span className="badge bg-ink-100 text-ink-600">{reportTypeLabel(r.type)}</span><span className={`badge ${badgeForReportStatus(r.status)}`}>{reportStatusLabel[r.status]}</span></div>
                <h3 className="font-display text-lg font-semibold">{r.title}</h3>
                <p className="text-xs text-ink-400">{r.categoryName} · {r.location} · {formatDay(r.incidentAt)}</p>
              </div>
              <span className="text-sm font-semibold text-brand-700">İncele <ArrowRight className="inline h-3.5 w-3.5" /></span>
            </Link>
          ))}
        </div>
      )}
      {data && <Pagination page={page} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}

export function AdminReportDetailPage() {
  const { id } = useParams();
  const reportId = Number(id);
  const [detail, setDetail] = useState<MyReportDetail | null>(null);
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [flags, setFlags] = useState<ReportFlag[]>([]);
  const load = useCallback(() => {
    Promise.all([reportApi.adminDetail(reportId), reportApi.adminFlags(reportId)])
      .then(([d, f]) => { setDetail(d); setFlags(f); }).catch((e) => setError(errorMessage(e)));
  }, [reportId]);
  useEffect(() => { load(); }, [load]);
  const moderate = async (action: 'approve' | 'reject' | 'archive') => {
    setBusy(true); setError('');
    try { setDetail(await reportApi.moderate(reportId, action, note.trim() || undefined)); setNote(''); setFlags(await reportApi.adminFlags(reportId)); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  if (!detail) return error ? <ErrorBox message={error} /> : <Spinner />;
  const r = detail.details;
  const flagged = r.status === 'PUBLISHED' && flags.some((f) => f.status === 'OPEN');
  const decidable = r.status === 'PENDING_REVIEW' || flagged;
  return (
    <div className="animate-rise">
      <Link to="/yonetim/ilanlar" className="mb-4 inline-block text-sm text-ink-400 hover:text-ink-800"><ChevronLeft className="mr-1 inline h-4 w-4" />Moderasyon kuyruğu</Link>
      <PageHeader eyebrow={`İlan #${r.id}`} title={r.title} />
      {error && <ErrorBox message={error} />}
      <div className="grid gap-6 lg:grid-cols-3">
        <div className="card space-y-4 p-6 lg:col-span-2">
          <div className="flex flex-wrap gap-2"><span className="badge bg-ink-100 text-ink-600">{reportTypeLabel(r.type)}</span><span className={`badge ${badgeForReportStatus(r.status)}`}>{reportStatusLabel[r.status]}</span>{r.institutionName && <span className="badge bg-brand-100 text-brand-900">{r.institutionName}</span>}</div>
          <p className="whitespace-pre-line leading-relaxed text-ink-600">{r.description}</p>
          <dl className="grid gap-3 rounded-2xl bg-sand-50 p-4 sm:grid-cols-2">{[['Kategori', `${r.categoryName}${r.subCategoryName ? ` / ${r.subCategoryName}` : ''}`], ['Konum', r.location], ['Olay tarihi', formatDay(r.incidentAt)], ['Marka', r.brand ?? '—'], ['Renk', r.color ?? '—'], ['Model', r.model ?? '—'], ['Ayırt edici özellik (gizli)', r.distinguishingFeatures ?? '—'], ['İnceleme notu', detail.moderationNote ?? '—']].map(([k, v]) => <div key={k}><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">{k}</dt><dd className="text-sm font-medium">{v}</dd></div>)}</dl>
          {detail.privateDetails && <div className="rounded-xl border border-ink-100 p-4 text-sm"><b>Gizli detay:</b> {detail.privateDetails.secretDetails ?? '—'}<br /><b>Doğrulama ipucu:</b> {detail.privateDetails.verificationHint ?? '—'}</div>}
          {r.photos.length > 0 && <div className="grid gap-3 sm:grid-cols-3">{r.photos.map((p) => <SecureImage key={p.id} url={p.url} alt={p.caption ?? r.title} className="h-32 w-full rounded-xl object-cover" linkToFull />)}</div>}
        </div>
        <div className="card h-fit space-y-4 p-6">
          {flags.length > 0 && (
            <section>
              <h2 className="font-display text-lg font-semibold">Kullanıcı bildirimleri</h2>
              <ul className="mt-2 divide-y divide-ink-100 text-sm">
                {flags.map((f, i) => <li key={i} className="py-2.5"><p className="font-semibold">{flagReasonLabel[f.reason]}</p><p className="text-xs text-ink-500">{f.flaggedBy} · {formatDate(f.createdAt)}</p><p className="text-xs text-ink-500">{f.status === 'OPEN' ? 'Karar bekliyor' : f.status === 'UPHELD' ? 'Haklı bulundu' : 'Haksız bulundu'}{!f.counted && ' · Önceki bildirimleri haksız çıktığı için sayılmadı'}</p></li>)}
              </ul>
              <p className="mt-1 text-xs leading-relaxed text-ink-500">Sorun yok derseniz bekleyen bildirimler haksız sayılır ve ilan yayında kalır.</p>
            </section>
          )}
          <h2 className="font-display text-lg font-semibold">Moderasyon kararı</h2>
          <Field label="İnceleme notu (isteğe bağlı)"><textarea className="input min-h-24" maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} /></Field>
          <div className="flex flex-wrap gap-2">
            <button className="btn-primary" disabled={busy || !decidable} onClick={() => moderate('approve')}><Check className="h-4 w-4" />{flagged ? 'Sorun yok' : 'Onayla'}</button>
            <button className="btn-danger" disabled={busy || !decidable} onClick={() => moderate('reject')}><XCircle className="h-4 w-4" />{flagged ? 'Yayından kaldır' : 'Reddet'}</button>
            <button className="btn-outline" disabled={busy || r.status === 'ARCHIVED'} onClick={() => moderate('archive')}>Arşivle</button>
          </div>
        </div>
      </div>
    </div>
  );
}

export function AdminClaimsPage() {
  const [params, setParams] = useSearchParams();
  const status = params.get('status') ?? '';
  const setStatus = (value: string) => setParams(value ? { status: value } : {}, { replace: true });
  const [page, setPage] = useState(0);
  const [data, setData] = useState<Page<ClaimSummary & { claimantFullName: string; direct?: boolean }> | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  useEffect(() => {
    setLoading(true);
    claimApi.adminList({ status, page, size: 10, sort: 'createdAt,DESC' }).then(setData).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [status, page]);
  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Sahiplik Yönetimi" title="Sahiplik talepleri" description="Talepleri inceleyin, onaylayın/reddedin ve onaylanan teslimleri tamamlayın." />
      <div className="card mb-4 p-4"><select aria-label="Duruma göre filtrele" className="input max-w-xs" value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}><option value="">Tüm durumlar</option><option value="PENDING">Bekliyor</option><option value="APPROVED">Onaylandı</option><option value="COMPLETED">Tamamlandı</option><option value="REJECTED">Reddedildi</option><option value="CANCELLED">İptal edildi</option></select></div>
      {error && <ErrorBox message={error} />}
      {loading ? <Spinner /> : !data || data.content.length === 0 ? <EmptyState title="Talep bulunamadı" /> : (
        <div className="space-y-3">
          {data.content.map((c) => (
            <Link key={c.id} to={`/yonetim/talepler/${c.id}`} className="card flex flex-col gap-2 p-5 hover:border-brand-300 sm:flex-row sm:items-center sm:justify-between">
              <div><h3 className="font-display text-lg font-semibold">{c.reportTitle}</h3><p className="text-xs text-ink-400">{c.claimantFullName} · {c.direct ? 'Bulan kişi karar verir' : c.institutionName ?? 'Genel'} · {formatDate(c.createdAt)}</p></div>
              <span className={`badge ${badgeForClaimStatus(c.status)}`}>{claimStatusLabel[c.status]}</span>
            </Link>
          ))}
        </div>
      )}
      {data && <Pagination page={page} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}

export function AdminClaimDetailPage() {
  const { id } = useParams();
  const claimId = Number(id);
  const [claim, setClaim] = useState<AdminClaimDetail | null>(null);
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const load = useCallback(() => { claimApi.adminDetail(claimId).then(setClaim).catch((e) => setError(errorMessage(e))); }, [claimId]);
  useEffect(() => { load(); }, [load]);
  const act = async (action: 'approve' | 'reject' | 'handover' | 'revoke') => {
    if (action === 'revoke' && !(await askConfirm('Onay geri alınsın mı? Bu talep reddedilir; bu onay yüzünden otomatik reddedilen diğer talepler yeniden incelemeye döner.'))) return;
    if (action === 'handover' && !(await askConfirm('Teslimi tamamlamak istediğinize emin misiniz? Bu işlem ilanı kapatır ve geri alınamaz.'))) return;
    setBusy(true); setError('');
    try {
      if (action === 'approve') setClaim(await claimApi.approve(claimId, note.trim() || undefined));
      else if (action === 'reject') setClaim(await claimApi.reject(claimId, note.trim() || undefined));
      else if (action === 'revoke') setClaim(await claimApi.revoke(claimId, note.trim() || undefined));
      else setClaim(await claimApi.handover(claimId, note.trim() || undefined));
      setNote('');
    } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  if (!claim) return error ? <ErrorBox message={error} /> : <Spinner />;
  return (
    <div className="animate-rise">
      <Link to="/yonetim/talepler" className="mb-4 inline-block text-sm text-ink-400 hover:text-ink-800"><ChevronLeft className="mr-1 inline h-4 w-4" />Talepler</Link>
      <PageHeader eyebrow={`Talep #${claim.id}`} title={claim.reportTitle} />
      {error && <ErrorBox message={error} />}
      <div className="grid gap-6 lg:grid-cols-3">
        <div className="card space-y-4 p-6 lg:col-span-2">
          <span className={`badge ${badgeForClaimStatus(claim.status)}`}>{claimStatusLabel[claim.status]}</span>
          <dl className="grid gap-4 sm:grid-cols-2">
            <div><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Talep sahibi</dt><dd className="text-sm font-medium">{claim.claimantFullName} (#{claim.claimantId})</dd></div>
            <div><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">İlan</dt><dd className="text-sm font-medium">{claim.reportTitle} (#{claim.reportId}) · {reportStatusLabel[claim.reportStatus]}<Link to={`/yonetim/ilanlar/${claim.reportId}`} className="link mt-1 block">İlanı ve gizli özelliğini gör</Link></dd></div>
            <div><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Kurum</dt><dd className="text-sm font-medium">{claim.institutionName ?? 'Genel'}</dd></div>
            <div><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Eşleşme benzerliği</dt><dd className="text-sm font-medium">{claim.matchSimilarityScore != null ? `${Math.round(claim.matchSimilarityScore * 100)}%` : '—'}</dd></div>
            <div className="sm:col-span-2"><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Sahiplik açıklaması</dt><dd className="mt-1 whitespace-pre-line text-sm">{claim.justification}</dd></div>
            <div className="sm:col-span-2"><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Özel doğrulama bilgileri</dt><dd className="mt-1 whitespace-pre-line rounded-xl bg-amber-50 p-3 text-sm">{claim.verificationDetails}</dd></div>
            {claim.direct && <div className="space-y-1 rounded-xl border border-ink-100 p-4 text-sm sm:col-span-2">
              <p><b>Teslim yolu:</b> {handoverModeLabel[claim.direct.mode]}{claim.direct.dropOffPlace ? ` (${claim.direct.dropOffPlace})` : ''}</p>
              <p><b>Gizli soru:</b> {claim.direct.question}</p>
              {claim.direct.place && <p><b>Buluşma:</b> {claim.direct.place}, {formatDate(claim.direct.meetingAt)}{claim.direct.accepted ? '' : ' (kabul bekliyor)'}</p>}
              {claim.direct.finderProblem && <p className="text-red-700"><b>Bulan kişinin bildirdiği sorun:</b> {claim.direct.finderProblem}</p>}
              {claim.direct.claimantProblem && <p className="text-red-700"><b>Talep sahibinin bildirdiği sorun:</b> {claim.direct.claimantProblem}</p>}
              <p className="pt-1 text-xs text-ink-500">Bu talebi eşyayı bulan kişi yürütür. Yalnızca sorun bildirildiyse karışmanız gerekir.</p>
            </div>}
            {claim.decisionNote && <div className="sm:col-span-2 rounded-xl bg-sand-50 p-3 text-sm"><b>Karar notu:</b> {claim.decisionNote}</div>}
          </dl>
          <div>
            <h2 className="font-display text-xl font-semibold">Kanıtlar</h2>
            <div className="mt-2 space-y-2">{claim.evidences.length === 0 ? <p className="text-sm text-ink-400">Kanıt yok.</p> : claim.evidences.map((ev) => <div key={ev.id} className="rounded-xl border border-ink-100 p-3 text-sm">{ev.description ?? 'Kanıt'}{ev.file ? ' · Dosya kanıtı' : ' · Metin kanıtı'}{ev.file && ev.downloadUrl && <div className="mt-2"><SecureImage url={ev.downloadUrl} alt={ev.description ?? 'Kanıt'} className="h-48 w-full rounded-lg object-contain" linkToFull /></div>}</div>)}</div>
          </div>
          {claim.handover && (
            <div className="rounded-xl border border-brand-200 bg-brand-50 p-4 text-sm text-brand-900">
              <b>Teslim:</b> {handoverStatusLabel(claim.handover.status)} · {formatDate(claim.handover.handedOverAt)}<br />
              Not: {claim.handover.notes ?? '—'}<br />
              Onay kodu: <span className="font-mono font-bold">{claim.handover.confirmationCode ?? '—'}</span>
            </div>
          )}
        </div>
        <div className="card h-fit space-y-4 p-6">
          <h2 className="font-display text-lg font-semibold">Karar ve teslim</h2>
          <Field label="Not (isteğe bağlı)"><textarea className="input min-h-24" maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} /></Field>
          {claim.status === 'PENDING' && (
            <div className="flex flex-wrap gap-2">
              <button className="btn-primary" disabled={busy} onClick={() => act('approve')}><CheckCircle2 className="h-4 w-4" />Onayla</button>
              <button className="btn-danger" disabled={busy} onClick={() => act('reject')}><XCircle className="h-4 w-4" />Reddet</button>
            </div>
          )}
          {(claim.status === 'APPROVED' || claim.status === 'COMPLETED') && <Link to={`/yonetim/talepler/${claim.id}/tutanak`} className="btn-outline w-full"><Printer className="h-4 w-4" />Teslim Tutanağı</Link>}
          {claim.status === 'APPROVED' && (
            <div className="space-y-2">
              <button className="btn-primary w-full" disabled={busy} onClick={() => act('handover')}><CheckCircle2 className="h-4 w-4" />Teslimi Tamamla</button>
              <button className="btn-danger w-full" disabled={busy} onClick={() => act('revoke')}><XCircle className="h-4 w-4" />Onayı Geri Al</button>
            </div>
          )}
          <p className="text-xs leading-relaxed text-ink-400">Teslim tamamlandığında talep tamamlanır, buluntu ilanı kapanır ve bağlantılı eşleşme kabul edilir. Onay kodu yalnızca yöneticiye gösterilir.</p>
        </div>
      </div>
    </div>
  );
}

export function AdminMatchesPage() {
  const [params, setParams] = useSearchParams();
  const status = params.get('status') ?? '';
  const setStatus = (value: string) => setParams(value ? { status: value } : {}, { replace: true });
  const [page, setPage] = useState(0);
  const [data, setData] = useState<Page<AdminMatch> | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  useEffect(() => {
    setLoading(true);
    matchApi.adminList({ status, page, size: 10, sort: 'createdAt,DESC' }).then(setData).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [status, page]);
  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Eşleşme Yönetimi" title="Eşleşme önerileri" description="Önerileri inceleyin ve uygun olmayanları reddedin. Puan sahiplik kanıtı değildir." />
      <div className="card mb-4 p-4"><select aria-label="Duruma göre filtrele" className="input max-w-xs" value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}><option value="">Tüm durumlar</option><option value="PENDING">Öneri</option><option value="ACCEPTED">Kabul edildi</option><option value="REJECTED">Reddedildi</option><option value="EXPIRED">Süresi doldu</option></select></div>
      {error && <ErrorBox message={error} />}
      {loading ? <Spinner /> : !data || data.content.length === 0 ? <EmptyState title="Eşleşme bulunamadı" /> : (
        <div className="space-y-3">
          {data.content.map((m) => (
            <Link key={m.id} to={`/yonetim/eslesmeler/${m.id}`} className="card flex flex-col gap-2 p-5 hover:border-brand-300 sm:flex-row sm:items-center sm:justify-between">
              <div>
                <div className="mb-1 flex flex-wrap items-center gap-2"><span className="badge bg-brand-100 text-brand-900">{m.scorePercent}%</span><span className={`badge ${badgeForMatchStatus(m.status)}`}>{matchStatusLabel[m.status]}</span></div>
                <h3 className="font-display text-lg font-semibold">{m.lostReport.title} <ArrowLeftRight className="inline h-3.5 w-3.5 text-ink-400" /> {m.foundReport.title}</h3>
                <p className="text-xs text-ink-400">{formatDate(m.createdAt)} · {confidenceText(m.scorePercent)}</p>
              </div>
              <span className="text-sm font-semibold text-brand-700">İncele <ArrowRight className="inline h-3.5 w-3.5" /></span>
            </Link>
          ))}
        </div>
      )}
      {data && <Pagination page={page} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}

export function AdminMatchDetailPage() {
  const { id } = useParams();
  const matchId = Number(id);
  const [match, setMatch] = useState<AdminMatch | null>(null);
  const [note, setNote] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const load = useCallback(() => { matchApi.adminDetail(matchId).then(setMatch).catch((e) => setError(errorMessage(e))); }, [matchId]);
  useEffect(() => { load(); }, [load]);
  const dismiss = async () => {
    setBusy(true); setError('');
    try { setMatch(await matchApi.dismiss(matchId, note.trim() || undefined)); setNote(''); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  if (!match) return error ? <ErrorBox message={error} /> : <Spinner />;
  return (
    <div className="animate-rise">
      <Link to="/yonetim/eslesmeler" className="mb-4 inline-block text-sm text-ink-400 hover:text-ink-800"><ChevronLeft className="mr-1 inline h-4 w-4" />Eşleşmeler</Link>
      <PageHeader eyebrow={`Eşleşme #${match.id}`} title={`${match.scorePercent}% benzerlik`} />
      {error && <ErrorBox message={error} />}
      <div className="grid gap-6 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          <div className="grid gap-4 sm:grid-cols-2">
            {[match.lostReport, match.foundReport].map((r) => (
              <div key={r.id} className="card p-5">
                <span className="badge bg-ink-100 text-ink-600">{reportTypeLabel(r.type)}</span>
                <h3 className="mt-2 font-display text-xl font-semibold">{r.title}</h3>
                <p className="mt-1 text-xs text-ink-400">{r.categoryName} · {r.location}</p>
                <p className="text-xs text-ink-400">{formatDay(r.incidentAt)} · {reportStatusLabel[r.status]}</p>
              </div>
            ))}
          </div>
          <div className="card p-6">
            <h2 className="flex items-center gap-2 font-display text-xl font-semibold"><Sparkles className="h-5 w-5 text-brand-600" />Puan dökümü</h2>
            <ScoreBreakdown items={match.breakdown} />
          </div>
        </div>
        <div className="card h-fit space-y-4 p-6">
          <span className={`badge ${badgeForMatchStatus(match.status)}`}>{matchStatusLabel[match.status]}</span>
          {match.decidedAt && <p className="text-xs text-ink-400">Karar: {formatDate(match.decidedAt)}{match.decisionNote ? ` · ${match.decisionNote}` : ''}</p>}
          {match.status === 'PENDING' && (
            <>
              <Field label="Ret notu (isteğe bağlı)"><textarea className="input min-h-24" maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} /></Field>
              <button className="btn-danger w-full" disabled={busy} onClick={dismiss}><XCircle className="h-4 w-4" />Öneriyi Reddet</button>
            </>
          )}
          <p className="text-xs leading-relaxed text-ink-400">Kabul işlemi sahiplik talebi ve teslim süreciyle yönetilir; bu ekrandan doğrudan kabul edilemez.</p>
        </div>
      </div>
    </div>
  );
}

export function AdminCategoriesPage() {
  const [categories, setCategories] = useState<Category[]>([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [form, setForm] = useState({ name: '', description: '', parentId: '' });
  const load = useCallback(() => { categoryApi.adminList().then(setCategories).catch((e) => setError(errorMessage(e))); }, []);
  useEffect(() => { load(); }, [load]);
  const create = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!form.name.trim()) { setError('Kategori adı zorunludur.'); return; }
    setBusy(true); setError('');
    try { await categoryApi.create({ name: form.name.trim(), description: form.description.trim() || undefined, parentId: form.parentId ? Number(form.parentId) : null }); setForm({ name: '', description: '', parentId: '' }); load(); }
    catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  const toggle = async (c: Category) => {
    setBusy(true); setError('');
    try { await categoryApi.setStatus(c.id, !c.active); load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  const flatten = (list: Category[], depth = 0): (Category & { depth: number })[] => list.flatMap((c) => [{ ...c, depth }, ...flatten(c.children, depth + 1)]);
  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Kategori Yönetimi" title="Kategoriler" description="Merkezi kategori ağacını yönetin. Pasif kategoriler yeni ilanlarda kullanılamaz." />
      {error && <ErrorBox message={error} />}
      <div className="grid gap-6 lg:grid-cols-3">
        <form className="card space-y-4 p-6 lg:col-span-1" onSubmit={create}>
          <h2 className="flex items-center gap-2 font-display text-lg font-semibold"><Plus className="h-4 w-4" />Yeni kategori</h2>
          <Field label="Ad"><input className="input" maxLength={100} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
          <Field label="Açıklama"><textarea className="input min-h-20" maxLength={1000} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></Field>
          <Field label="Üst kategori"><select className="input" value={form.parentId} onChange={(e) => setForm({ ...form, parentId: e.target.value })}><option value="">Kök kategori</option>{categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</select></Field>
          <button className="btn-primary w-full" disabled={busy}>Kategori Oluştur</button>
        </form>
        <div className="card p-6 lg:col-span-2">
          <h2 className="flex items-center gap-2 font-display text-lg font-semibold"><FolderTree className="h-4 w-4" />Kategori ağacı</h2>
          <div className="mt-4 space-y-2">
            {flatten(categories).map((c) => (
              <div key={c.id} style={{ marginLeft: `${c.depth * 20}px` }} className="flex items-center justify-between gap-3 rounded-xl border border-ink-100 px-3 py-2">
                <div><span className="text-sm font-semibold">{c.name}</span>{c.description && <span className="ml-2 text-xs text-ink-400">{c.description}</span>}</div>
                <button className={`badge ${c.active ? 'bg-brand-100 text-brand-900' : 'bg-ink-100 text-ink-600'}`} disabled={busy} onClick={() => toggle(c)}>{c.active ? 'Aktif' : 'Pasif'}</button>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
