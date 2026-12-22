import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ChevronLeft, Paperclip, XCircle } from 'lucide-react';
import { claimApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { ClaimSummary, MyClaimDetail, Page } from '../types/api';
import { badgeForClaimStatus, claimStatusLabel, formatDate } from '../utils/format';
import { EmptyState, ErrorBox, PageHeader, Pagination, Spinner, Field } from '../components/ui';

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
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    setLoading(true);
    claimApi.myDetail(claimId).then(setClaim).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [claimId]);
  useEffect(() => { load(); }, [load]);

  if (loading) return <Spinner />;
  if (error || !claim) return <div className="space-y-4"><ErrorBox message={error || 'Talep bulunamadı.'} /><Link to="/panel/taleplerim" className="link">Taleplerime dön</Link></div>;

  const cancel = async () => {
    if (!window.confirm('Talebi iptal etmek istiyor musunuz?')) return;
    setBusy(true);
    try { await claimApi.cancel(claimId); load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  const uploadEvidence = async (file: File) => {
    if (!desc.trim()) { setError('Kanıt açıklaması zorunludur.'); return; }
    setBusy(true);
    setError('');
    try { await claimApi.uploadEvidence(claimId, file, desc.trim()); setDesc(''); load(); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  const download = async (evidenceId: number) => {
    try {
      const res = await claimApi.downloadEvidence(claimId, evidenceId);
      const url = URL.createObjectURL(res.data);
      window.open(url, '_blank');
      window.setTimeout(() => URL.revokeObjectURL(url), 10000);
    } catch (e) { setError(errorMessage(e)); }
  };

  return (
    <div className="animate-rise">
      <Link to="/panel/taleplerim" className="mb-4 inline-block text-sm text-ink-400 hover:text-ink-800"><ChevronLeft className="mr-1 inline h-4 w-4" />Taleplerim</Link>
      <PageHeader eyebrow="Sahiplik Talebi" title={claim.reportTitle}
        action={(claim.status === 'PENDING' || claim.status === 'APPROVED') ? <button className="btn-danger" disabled={busy} onClick={cancel}><XCircle className="h-4 w-4" />Talebi İptal Et</button> : undefined} />
      {error && <ErrorBox message={error} />}
      <div className="grid gap-6 lg:grid-cols-3">
        <div className="space-y-6 lg:col-span-2">
          <div className="card p-6">
            <span className={`badge ${badgeForClaimStatus(claim.status)}`}>{claimStatusLabel[claim.status]}</span>
            <dl className="mt-4 grid gap-4 sm:grid-cols-2">
              <div><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">İlan</dt><dd className="mt-1 text-sm font-medium">{claim.reportTitle} (#{claim.reportId})</dd></div>
              <div><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Kurum</dt><dd className="mt-1 text-sm font-medium">{claim.institutionName ?? 'Genel'}</dd></div>
              <div className="sm:col-span-2"><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Sahiplik açıklaması</dt><dd className="mt-1 whitespace-pre-line text-sm">{claim.justification}</dd></div>
              <div className="sm:col-span-2"><dt className="text-[11px] font-bold uppercase tracking-wider text-ink-400">Doğrulama bilgileri</dt><dd className="mt-1 whitespace-pre-line text-sm">{claim.verificationDetails}</dd></div>
              {claim.decisionNote && <div className="sm:col-span-2 rounded-xl bg-sand-50 p-3 text-sm"><b>Karar notu:</b> {claim.decisionNote}</div>}
            </dl>
          </div>
          <div className="card p-6">
            <h2 className="font-display text-xl font-semibold">Kanıtlar</h2>
            <div className="mt-4 space-y-2">
              {claim.evidences.length === 0 ? <p className="text-sm text-ink-400">Henüz kanıt eklenmedi.</p> : claim.evidences.map((ev) => (
                <div key={ev.id} className="flex items-center justify-between rounded-xl border border-ink-100 p-3">
                  <span className="text-sm">{ev.description ?? 'Kanıt'}{ev.file ? ' (dosya)' : ''}</span>
                  {ev.file && ev.downloadUrl && <button className="link text-sm" onClick={() => download(ev.id)}><Paperclip className="mr-1 inline h-3.5 w-3.5" />Görüntüle</button>}
                </div>
              ))}
            </div>
            {(claim.status === 'PENDING' || claim.status === 'APPROVED') && (
              <div className="mt-5 rounded-xl bg-sand-50 p-4">
                <h3 className="text-sm font-bold">Dosya kanıtı ekle</h3>
                <div className="mt-3 grid gap-3 sm:grid-cols-2">
                  <Field label="Kanıt açıklaması"><input className="input" maxLength={1000} value={desc} onChange={(e) => setDesc(e.target.value)} /></Field>
                  <label className="btn-outline mt-6 cursor-pointer justify-center">
                    Dosya Seç ve Yükle
                    <input type="file" className="hidden" disabled={busy} onChange={(e) => { const f = e.target.files?.[0]; if (f) uploadEvidence(f); e.target.value = ''; }} />
                  </label>
                </div>
                <p className="mt-2 text-[11px] text-ink-400">Desteklenen türler ve boyut sınırı backend tarafından doğrulanır.</p>
              </div>
            )}
          </div>
        </div>
        <div className="space-y-4">
          <div className="card p-6">
            <h2 className="font-display text-lg font-semibold">Süreç</h2>
            <ol className="mt-4 space-y-3 text-sm text-ink-600">
              <li>1. Talep kurum yöneticisine iletilir.</li>
              <li>2. Kanıtlar ve açıklama incelenir.</li>
              <li>3. Onaylanan talebin teslimi kurumda tamamlanır.</li>
              <li>4. Teslim sonrası süreç kapanır; ilan kapatılır.</li>
            </ol>
          </div>
          {claim.handover && (
            <div className="card border-brand-200 bg-brand-50 p-6">
              <h2 className="font-display text-lg font-semibold text-brand-900">Teslim bilgisi</h2>
              <p className="mt-2 text-sm text-brand-900/80">Durum: {claim.handover.status}</p>
              <p className="text-sm text-brand-900/80">Tarih: {formatDate(claim.handover.handedOverAt)}</p>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
