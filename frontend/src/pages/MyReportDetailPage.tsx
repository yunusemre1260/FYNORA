import { askConfirm } from '../components/ConfirmDialog';
import { useCallback, useEffect, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { ChevronLeft, ShieldCheck, Sparkles, Trash2, Upload, XCircle } from 'lucide-react';
import { matchApi, reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { MatchDetail, MatchSummary, MyReportDetail } from '../types/api';
import { badgeForReportStatus, confidenceText, formatDay, matchStatusLabel, reportStatusLabel, reportTypeLabel } from '../utils/format';
import { ErrorBox, FILE_SAFETY_ERROR, FileSafetyCheck, PageHeader, Spinner } from '../components/ui';
import { FinderClaims, handoverModeLabel } from '../components/DirectHandover';
import ScoreBreakdown from '../components/ScoreBreakdown';
import SecureImage from '../components/SecureImage';

export default function MyReportDetailPage() {
  const { id } = useParams();
  const reportId = Number(id);
  const [detail, setDetail] = useState<MyReportDetail | null>(null);
  const [matches, setMatches] = useState<MatchSummary[]>([]);
  const [matchDetail, setMatchDetail] = useState<MatchDetail | null>(null);
  // İlan oluşturulup fotoğraf yüklenemediyse form sayfası buraya uyarı taşır.
  const notice = (useLocation().state as { notice?: string } | null)?.notice;
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [fileSafe, setFileSafe] = useState(false);

  const load = useCallback(() => {
    reportApi.myDetail(reportId)
      .then(async (d) => {
        setDetail(d);
        if (d.details.status === 'PUBLISHED') setMatches(await matchApi.forReport(reportId).catch(() => []));
      })
      .catch((e) => setError(errorMessage(e)))
      .finally(() => setLoading(false));
  }, [reportId]);
  useEffect(() => { load(); }, [load]);

  if (loading) return <Spinner />;
  if (!detail) return <div className="space-y-4"><ErrorBox message={error || 'İlan bulunamadı.'} /><Link to="/panel/ilanlarim" className="link">İlanlarıma dön</Link></div>;
  const r = detail.details;
  const closable = r.status === 'PUBLISHED' || r.status === 'PENDING_REVIEW';
  const rejected = r.status === 'REJECTED';
  const editable = closable || rejected;
  const close = async () => {
    if (!(await askConfirm('İlanı kapatmak istediğinize emin misiniz?'))) return;
    setBusy(true); setError('');
    try { await reportApi.close(reportId); load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  const upload = async (file: File) => {
    if (!fileSafe) { setError(FILE_SAFETY_ERROR); return; }
    setBusy(true); setError('');
    try { await reportApi.uploadPhoto(reportId, file); setFileSafe(false); load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  const removePhoto = async (photoId: number) => {
    if (!(await askConfirm('Fotoğrafı silmek istiyor musunuz?'))) return;
    setBusy(true); setError('');
    try { await reportApi.deletePhoto(reportId, photoId); load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };

  return (
    <div className="animate-rise">
      <Link to="/panel/ilanlarim" className="mb-4 inline-block text-sm text-ink-400 hover:text-ink-800"><ChevronLeft className="mr-1 inline h-4 w-4" />İlanlarım</Link>
      <PageHeader eyebrow={reportTypeLabel(r.type)} title={r.title}
        action={<div className="flex flex-wrap gap-2">
          {editable && <Link to={`/panel/ilanlarim/${r.id}/duzenle`} className="btn-outline">{rejected ? 'Düzelt ve yeniden gönder' : 'Düzenle'}</Link>}
          {closable && <button className="btn-danger" disabled={busy} onClick={close}><XCircle className="h-4 w-4" />İlanı Kapat</button>}
        </div>} />
      {notice && <div role="status" className="mb-4 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">{notice}</div>}
      {rejected && <div role="status" className="mb-4 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">Bu ilan yayınlanmadı. Aşağıdaki inceleme notuna göre düzeltip yeniden gönderebilirsiniz; yönetici tekrar inceler.</div>}
      {error && <div className="mb-4"><ErrorBox message={error} /></div>}
      <div className="grid gap-6 lg:grid-cols-3">
        <div className="space-y-6 lg:col-span-2">
          {r.handoverMode && <FinderClaims reportId={reportId} mode={r.handoverMode} question={r.ownerQuestion} open={closable} onChange={load} />}
          <div className="card p-6">
            <div className="mb-4 flex flex-wrap gap-2">
              <span className={`badge ${badgeForReportStatus(r.status)}`}>{reportStatusLabel[r.status]}</span>
              {r.institutionName && <span className="badge bg-ink-100 text-ink-600">{r.institutionName}</span>}
            </div>
            <p className="whitespace-pre-line leading-relaxed text-ink-600">{r.description}</p>
            <dl className="mt-5 grid gap-3 sm:grid-cols-2">
              {[['Kategori', `${r.categoryName}${r.subCategoryName ? ` / ${r.subCategoryName}` : ''}`], ['Konum', r.location], ['Olay tarihi', formatDay(r.incidentAt)], ['Marka', r.brand ?? '—'], ['Renk', r.color ?? '—'], ['Model', r.model ?? '—'], ['Ayırt edici özellik (gizli)', r.distinguishingFeatures ?? '—'], ...(r.handoverMode ? [['Eşya nerede', handoverModeLabel[r.handoverMode]]] : []), ...(detail.dropOffPlace ? [['Bırakılan yer (gizli)', detail.dropOffPlace]] : [])].map(([k, v]) => (
                <div key={k}><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">{k}</dt><dd className="text-sm font-medium">{v}</dd></div>
              ))}
            </dl>
            {detail.moderationNote && <div className="mt-4 rounded-xl bg-amber-50 p-3 text-sm text-amber-900"><b>İnceleme notu:</b> {detail.moderationNote}</div>}
          </div>
          {detail.privateDetails && (
            <div className="card p-6">
              <h2 className="font-display text-xl font-semibold">Gizli detaylar</h2>
              <p className="mt-1 text-xs text-ink-400">Yalnızca sizin ve yetkili kurum personelinin görebileceği bilgiler.</p>
              <div className="mt-4 space-y-3 text-sm"><p><b>Gizli detay:</b> {detail.privateDetails.secretDetails ?? '—'}</p><p><b>Doğrulama ipucu:</b> {detail.privateDetails.verificationHint ?? '—'}</p></div>
            </div>
          )}
          <div className="card p-6">
            <div className="flex items-center justify-between">
              <h2 className="font-display text-xl font-semibold">Fotoğraflar</h2>
              {editable && <label className="btn-outline cursor-pointer text-xs">
                <Upload className="h-3.5 w-3.5" />Fotoğraf Ekle
                <input type="file" accept="image/jpeg,image/png,image/webp" className="hidden" disabled={busy} onChange={(e) => { const f = e.target.files?.[0]; if (f) upload(f); e.target.value = ''; }} />
              </label>}
            </div>
            {editable && <div className="mt-3"><FileSafetyCheck checked={fileSafe} onChange={setFileSafe} /></div>}
            <div className="mt-4 grid gap-3 sm:grid-cols-3">
              {r.photos.length === 0 ? <p className="text-sm text-ink-400">Henüz fotoğraf yok.</p> : r.photos.map((p) => (
                <div key={p.id} className="relative overflow-hidden rounded-xl border border-ink-100">
                  <SecureImage url={p.url} alt={p.caption ?? r.title} className="h-36 w-full object-cover" linkToFull />
                  {editable && <button className="absolute right-2 top-2 rounded-lg bg-white/90 p-1.5 text-red-600" disabled={busy} onClick={() => removePhoto(p.id)} aria-label="Fotoğrafı sil"><Trash2 className="h-4 w-4" /></button>}
                </div>
              ))}
            </div>
          </div>
        </div>
        <div className="space-y-6">
          {r.status === 'PUBLISHED' && (
            <div className="card p-6">
              <h2 className="flex items-center gap-2 font-display text-xl font-semibold"><Sparkles className="h-5 w-5 text-brand-600" />Eşleşme önerileri</h2>
              <p className="mt-1 text-xs text-ink-400">Puan sahiplik kanıtı değildir; yalnızca olası benzerliği gösterir.</p>
              <div className="mt-4 space-y-3">
                {matches.length === 0 ? <p className="text-sm text-ink-400">Şu an öneri yok. İlan güncellendiğinde yeniden taranır.</p> : matches.map((m) => (
                  <button key={m.id} className="w-full rounded-xl border border-ink-100 p-3 text-left hover:border-brand-300"
                    onClick={async () => { try { setMatchDetail(await matchApi.detail(reportId, m.id)); } catch (e) { setError(errorMessage(e)); } }}>
                    <div className="flex items-center justify-between gap-2"><span className="font-semibold">{m.counterReportTitle}</span><span className="badge bg-brand-100 text-brand-900">{m.scorePercent}%</span></div>
                    <p className="mt-1 text-xs text-ink-400">{confidenceText(m.scorePercent)} · {matchStatusLabel[m.status]}</p>
                  </button>
                ))}
              </div>
            </div>
          )}
          {matchDetail && (
            <div className="card p-6">
              <div className="flex items-center justify-between">
                <h2 className="font-display text-xl font-semibold">Puan dökümü</h2>
                <button onClick={() => setMatchDetail(null)} className="text-ink-400 hover:text-ink-800" aria-label="Kapat"><XCircle className="h-5 w-5" /></button>
              </div>
              <p className="mt-2 text-sm text-ink-600"><b>{matchDetail.match.counterReportTitle}</b> · {matchDetail.match.scorePercent}% benzerlik</p>
              <ScoreBreakdown items={matchDetail.breakdown} />
              <Link to={`/ilanlar/${matchDetail.counterReport.id}`} className="btn-outline mt-4 w-full">Karşı ilanı gör: {matchDetail.counterReport.title}</Link>
            </div>
          )}
          <div className="card p-6">
            <h2 className="flex items-center gap-2 font-display text-lg font-semibold"><ShieldCheck className="h-4 w-4 text-brand-600" />Sahiplik süreci</h2>
            <p className="mt-2 text-xs leading-relaxed text-ink-400">{r.handoverMode ? 'Sorunuza gelen cevapları okuyup doğru olanı kabul edin. Adınız ve e-postanız karşı tarafa gösterilmez; anlaşmazlıkta “Sorun bildir” ile yöneticiye yazın.' : 'Buluntu ilanlarında sahiplik talebi oluşturmak için ilgili ilan detay sayfasını kullanın. Talebiniz kurum yöneticisi tarafından incelenir; kullanıcılar arasında doğrudan iletişim yoktur.'}</p>
            <Link to="/panel/taleplerim" className="link mt-3 inline-block text-sm">Taleplerimi gör</Link>
          </div>
        </div>
      </div>
    </div>
  );
}
