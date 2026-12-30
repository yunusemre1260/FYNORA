import { askConfirm } from '../components/ConfirmDialog';
import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ChevronLeft, XCircle } from 'lucide-react';
import { claimApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { ClaimSummary, MyClaimDetail, Page } from '../types/api';
import { badgeForClaimStatus, claimStatusLabel, formatDate } from '../utils/format';
import { EmptyState, ErrorBox, PageHeader, Pagination, Spinner, Field, FILE_SAFETY_ERROR, FileSafetyCheck } from '../components/ui';
import { OwnerHandover } from '../components/DirectHandover';
import SecureImage from '../components/SecureImage';

export function ClaimsPage() {
  const [data, setData] = useState<Page<ClaimSummary> | null>(null);
  const [page, setPage] = useState(0);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    setLoading(true);
    claimApi.my(page).then(setData).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [page]);

  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Sahiplik Taleplerim" title="Taleplerim" description="Bulunan eşyalar için oluşturduğunuz sahiplik taleplerinin durumunu takip edin." />
      {error && <ErrorBox message={error} />}
      {loading ? <Spinner /> : !data || data.content.length === 0 ? (
        <EmptyState title="Henüz talebiniz yok" hint="Buluntu ilanı detayından sahiplik talebi oluşturabilirsiniz."
          action={<Link to="/ilanlar?type=FOUND" className="btn-primary">Buluntu ilanlarına bak</Link>} />
      ) : (
        <div className="space-y-3">
          {data.content.map((c) => (
            <Link key={c.id} to={`/panel/taleplerim/${c.id}`} className="card flex flex-col gap-2 p-5 hover:border-brand-300 sm:flex-row sm:items-center sm:justify-between">
              <div>
                <h3 className="font-display text-lg font-semibold">{c.reportTitle}</h3>
                <p className="text-xs text-ink-400">{c.institutionName ?? 'Genel'} · {formatDate(c.createdAt)}</p>
              </div>
              <span className={`badge ${badgeForClaimStatus(c.status)}`}>{claimStatusLabel[c.status]}</span>
            </Link>
          ))}
        </div>
      )}
      {data && <Pagination page={page} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}

export function ClaimDetailPage() {
  const { id } = useParams();
  const claimId = Number(id);
  const [claim, setClaim] = useState<MyClaimDetail | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [desc, setDesc] = useState('');
  const [fileSafe, setFileSafe] = useState(false);
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    claimApi.myDetail(claimId).then(setClaim).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [claimId]);
  useEffect(() => { load(); }, [load]);

  if (loading) return <Spinner />;
  if (!claim) return <div className="space-y-4"><ErrorBox message={error || 'Talep bulunamadı.'} /><Link to="/panel/taleplerim" className="link">Taleplerime dön</Link></div>;

  const cancel = async () => {
    if (!(await askConfirm('Talebi iptal etmek istiyor musunuz?'))) return;
    setBusy(true); setError('');
    try { await claimApi.cancel(claimId); load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  const uploadEvidence = async (file: File) => {
    if (!desc.trim()) { setError('Kanıt açıklaması zorunludur.'); return; }
    if (!fileSafe) { setError(FILE_SAFETY_ERROR); return; }
    setBusy(true);
    setError('');
    try { await claimApi.uploadEvidence(claimId, file, desc.trim()); setDesc(''); setFileSafe(false); load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };

  return (
    <div className="animate-rise">
      <Link to="/panel/taleplerim" className="mb-4 inline-block text-sm text-ink-400 hover:text-ink-800"><ChevronLeft className="mr-1 inline h-4 w-4" />Taleplerim</Link>
      <PageHeader eyebrow="Sahiplik Talebi" title={claim.reportTitle}
        action={(claim.status === 'PENDING' || claim.status === 'APPROVED') ? <button className="btn-danger" disabled={busy} onClick={cancel}><XCircle className="h-4 w-4" />Talebi İptal Et</button> : undefined} />
      {error && <div className="mb-4"><ErrorBox message={error} /></div>}
      <div className="grid gap-6 lg:grid-cols-3">
        <div className="space-y-6 lg:col-span-2">
          <div className="card p-6">
            <span className={`badge ${badgeForClaimStatus(claim.status)}`}>{claimStatusLabel[claim.status]}</span>
            <dl className="mt-4 grid gap-4 sm:grid-cols-2">
              <div><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">İlan</dt><dd className="mt-1 text-sm font-medium">{claim.reportTitle} (#{claim.reportId})</dd></div>
              <div><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Kurum</dt><dd className="mt-1 text-sm font-medium">{claim.institutionName ?? (claim.direct ? 'Yok, bulan kişi karar verir' : 'Genel')}</dd></div>
              <div className="sm:col-span-2"><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">{claim.direct ? 'Nerede ve ne zaman kaybettiniz' : 'Sahiplik açıklaması'}</dt><dd className="mt-1 whitespace-pre-line text-sm">{claim.justification}</dd></div>
              <div className="sm:col-span-2"><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">{claim.direct ? `Cevabınız: ${claim.direct.question ?? ''}` : 'Doğrulama bilgileri'}</dt><dd className="mt-1 whitespace-pre-line text-sm">{claim.verificationDetails}</dd></div>
              {claim.decisionNote && <div className="sm:col-span-2 rounded-xl bg-sand-50 p-3 text-sm"><b>Karar notu:</b> {claim.decisionNote}</div>}
            </dl>
          </div>
          {!claim.direct && <div className="card p-6">
            <h2 className="font-display text-xl font-semibold">Kanıtlar</h2>
            <div className="mt-4 space-y-2">
              {claim.evidences.length === 0 ? <p className="text-sm text-ink-400">Henüz kanıt eklenmedi.</p> : claim.evidences.map((ev) => (
                <div key={ev.id} className="rounded-xl border border-ink-100 p-3">
                  <span className="text-sm">{ev.description ?? 'Kanıt'}{ev.file ? ' (dosya)' : ''}</span>
                  {ev.file && ev.downloadUrl && <div className="mt-2"><SecureImage url={ev.downloadUrl} alt={ev.description ?? 'Kanıt'} className="h-40 w-full rounded-lg object-contain" linkToFull /></div>}
                </div>
              ))}
            </div>
            {claim.status === 'PENDING' && (
              <div className="mt-5 rounded-xl bg-sand-50 p-4">
                <h3 className="text-sm font-bold">Dosya kanıtı ekle</h3>
                <div className="mt-3 grid gap-3 sm:grid-cols-2">
                  <Field label="Kanıt açıklaması"><input className="input" maxLength={1000} value={desc} onChange={(e) => setDesc(e.target.value)} /></Field>
                  <label className="btn-outline mt-6 cursor-pointer justify-center">
                    Dosya Seç ve Yükle
                    <input type="file" accept="image/jpeg,image/png,image/webp" className="hidden" disabled={busy} onChange={(e) => { const f = e.target.files?.[0]; if (f) uploadEvidence(f); e.target.value = ''; }} />
                  </label>
                </div>
                <div className="mt-3"><FileSafetyCheck checked={fileSafe} onChange={setFileSafe} /></div>
                <p className="mt-2 text-[11px] text-ink-400">JPEG, PNG veya WEBP; dosya başına en fazla 5 MB, talep başına en fazla 5 kanıt. Kimlik veya sağlık belgesi yüklemeyin; belgede ad ve ürün dışındaki kişisel bilgileri kapatın.</p>
              </div>
            )}
          </div>}
        </div>
        <div className="space-y-4">
          {claim.direct && <OwnerHandover claim={claim} direct={claim.direct} reload={load} />}
          {!claim.direct && claim.status === 'APPROVED' && (
            <div className="card border-brand-200 bg-brand-50 p-6">
              <h2 className="font-display text-lg font-semibold text-brand-900">Eşyanızı teslim alın</h2>
              <p className="mt-2 whitespace-pre-line text-sm font-semibold text-brand-900">{claim.pickupAddress ?? 'Teslim noktası henüz yazılmadı. Kurumun kayıp eşya birimine başvurun.'}</p>
              <p className="mt-2 text-sm text-brand-900">Giderken kimliğinizi yanınızda götürün. Talep numaranız: <b>#{claim.id}</b></p>
            </div>
          )}
          <div className="card p-6">
            <h2 className="font-display text-lg font-semibold">Süreç</h2>
            <ol className="mt-4 space-y-3 text-sm text-ink-600">
              {(claim.direct
                ? ['Bulan kişi cevabınızı okur.', claim.direct.mode === 'IN_PERSON' ? 'Kabul ederse buluşma yeri ve saatini ayarlarsınız.' : 'Kabul ederse eşyanın bırakıldığı yer burada görünür.', claim.direct.mode === 'IN_PERSON' ? 'Eşyanızı kontrol edip teslim kodunu söylersiniz.' : 'Eşyanızı alıp “Teslim aldım” dersiniz.', 'İlan kapanır.']
                : ['Talep kurum yöneticisine iletilir.', 'Kanıtlar ve açıklama incelenir.', 'Onaylanan talebin teslimi kurumda tamamlanır.', 'Teslim sonrası süreç kapanır; ilan kapatılır.']
              ).map((text, i) => <li key={text}>{i + 1}. {text}</li>)}
            </ol>
          </div>
          {claim.handover && (
            <div className="card border-brand-200 bg-brand-50 p-6">
              <h2 className="font-display text-lg font-semibold text-brand-900">Teslim bilgisi</h2>
              <p className="mt-2 text-sm text-brand-900/80">Durum: {claim.handover.status === 'COMPLETED' ? 'Teslim edildi' : claim.handover.status}</p>
              <p className="text-sm text-brand-900/80">Tarih: {formatDate(claim.handover.handedOverAt)}</p>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
