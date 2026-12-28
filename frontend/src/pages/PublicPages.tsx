import { registrationOpen } from '../config/site';
import { useEffect, useState } from 'react';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { useForm, type UseFormRegisterReturn } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import {
  ArrowRight, Calendar, CheckCircle2, ChevronLeft, Eye, EyeOff, Fingerprint, KeyRound,
  MapPin, PackageSearch, Search, ShieldCheck, SlidersHorizontal, Sparkles, Tag, X,
} from 'lucide-react';
import { categoryApi, claimApi, reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import { useAuth } from '../contexts/AuthContext';
import type { Category, Page, ReportDetail as ReportDetailType, ReportSummary } from '../types/api';
import { badgeForReportStatus, formatDay, reportStatusLabel, reportTypeLabel } from '../utils/format';
import { EmptyState, ErrorBox, Field, PageHeader, Pagination, Spinner } from '../components/ui';
import SecureImage from '../components/SecureImage';

const loginSchema = z.object({ email: z.string().email('Geçerli bir e-posta girin.'), password: z.string().min(1, 'Şifre zorunludur.').max(72) });
const registerSchema = z.object({ fullName: z.string().trim().min(2, 'Ad soyad en az 2 karakter.').max(120), email: z.string().email('Geçerli bir e-posta girin.'), password: z.string().min(8, 'Şifre en az 8 karakter.').max(72) });

function PasswordInput({ register, autoComplete }: { register: UseFormRegisterReturn; autoComplete: string }) {
  const [show, setShow] = useState(false);
  return (
    <div className="relative">
      <input className="input pr-11" type={show ? 'text' : 'password'} autoComplete={autoComplete} {...register} />
      <button type="button" className="absolute right-3 top-1/2 -translate-y-1/2 rounded-lg p-1 text-ink-400 hover:text-ink-900" onClick={() => setShow((v) => !v)} aria-label={show ? 'Şifreyi gizle' : 'Şifreyi göster'}>
        {show ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
      </button>
    </div>
  );
}

export function HomePage() {
  const { session } = useAuth();
  return (
    <div className="space-y-24 animate-rise">
      <section className="relative overflow-hidden rounded-[2rem] bg-ink-900 text-white shadow-soft">
        <div className="hero-grid absolute inset-0" />
        <div className="absolute -right-24 -top-32 h-[28rem] w-[28rem] rounded-full bg-brand-500/25 blur-3xl" />
        <div className="absolute -bottom-40 left-1/4 h-96 w-96 rounded-full bg-sand-400/10 blur-3xl" />
        <div className="relative grid gap-12 px-6 py-16 sm:px-12 sm:py-20 lg:grid-cols-[1.05fr_.95fr] lg:items-center lg:px-16 lg:py-24">
          <div>
            <span className="inline-flex items-center gap-2 rounded-full border border-white/10 bg-white/5 px-3 py-1 text-xs font-semibold text-brand-200"><Sparkles className="h-3.5 w-3.5" />Akıllı kayıp ve buluntu platformu</span>
            <h1 className="mt-6 font-display text-[2.6rem] font-semibold leading-[1.05] sm:text-6xl lg:text-[4.25rem]">Kaybettiğiniz eşya, <span className="text-brand-300">gerçek sahibine</span> kavuşsun.</h1>
            <p className="mt-6 max-w-xl text-base leading-relaxed text-ink-200/85 sm:text-lg">FYNORA; kayıp ve buluntu ilanlarını akıllı eşleştirmeyle bir araya getirir, sahiplik doğrulamasını güvenilir kurum yönetimine emanet eder. Doğrudan iletişim yok, kontrollü süreç var.</p>
            <div className="mt-9 flex flex-wrap gap-3">
              <Link to={session ? '/panel/ilan/yeni?type=LOST' : '/kayit'} className="btn-brand px-5 py-3"><PackageSearch className="h-4 w-4" />Eşyamı kaybettim</Link>
              <Link to={session ? '/panel/ilan/yeni?type=FOUND' : '/kayit'} className="btn border border-white/15 bg-white/5 px-5 py-3 text-white hover:bg-white/10">Bir eşya buldum<ArrowRight className="h-4 w-4" /></Link>
            </div>
            <div className="mt-10 flex flex-wrap gap-x-8 gap-y-3 text-xs text-ink-300">
              <span className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />0–100 arası açıklanabilir puan</span>
              <span className="flex items-center gap-2"><ShieldCheck className="h-4 w-4 text-brand-300" />Kurum kontrollü doğrulama</span>
              <span className="flex items-center gap-2"><Fingerprint className="h-4 w-4 text-brand-300" />Özel bilgiler yalnızca yetkililere</span>
            </div>
          </div>
          <div className="relative hidden h-[430px] lg:block">
            <div className="absolute right-4 top-2 w-[300px] animate-floaty rounded-2xl border border-white/10 bg-white/[.06] p-4 backdrop-blur-md [--r:2deg]">
              <div className="flex items-center justify-between"><span className="badge bg-coral/20 text-red-200">Kayıp</span><span className="text-[11px] text-ink-300">2 saat önce</span></div>
              <div className="mt-4 flex items-center gap-3"><span className="grid h-12 w-12 place-items-center rounded-xl bg-white/10 text-white"><Tag className="h-5 w-5" /></span><div><p className="font-semibold">Siyah deri cüzdan</p><p className="text-xs text-ink-300">Çanta ve Cüzdan</p></div></div>
              <div className="mt-4 flex items-center gap-2 text-xs text-ink-300"><MapPin className="h-3.5 w-3.5" />Merkez Kütüphane, 2. Kat</div>
            </div>
            <div className="absolute bottom-6 left-0 w-[310px] animate-floaty rounded-2xl border border-brand-300/30 bg-brand-600/25 p-4 backdrop-blur-md [animation-delay:1.2s] [--r:-2deg]">
              <div className="flex items-center justify-between"><span className="badge bg-brand-300/20 text-brand-100"><Sparkles className="h-3 w-3" />Eşleşme önerisi</span><span className="badge bg-white/10 text-white">92%</span></div>
              <p className="mt-4 font-semibold">Bulunan kablosuz kulaklık</p>
              <p className="mt-1 text-xs text-ink-200">Kategori uyumu, renk ve ayırt edici özellik benzerliği. Puan sahiplik kanıtı değildir.</p>
              <div className="mt-4 h-1.5 overflow-hidden rounded-full bg-white/15"><div className="h-full w-[92%] rounded-full bg-brand-300" /></div>
            </div>
            <div className="absolute left-16 top-36 w-[220px] rounded-2xl border border-white/10 bg-white/[.04] p-4 backdrop-blur-md">
              <div className="flex items-center gap-2 text-xs font-semibold text-brand-200"><ShieldCheck className="h-4 w-4" />Sahiplik doğrulaması</div>
              <div className="mt-3 space-y-2 text-[11px] text-ink-300"><p className="rounded-lg bg-white/5 px-3 py-2">Özel doğrulama bilgisi gönderildi</p><p className="rounded-lg bg-white/5 px-3 py-2">Kurum yöneticisi incelemede</p></div>
            </div>
          </div>
        </div>
      </section>

      <section>
        <div className="mb-10 flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
          <div><p className="eyebrow">Nasıl çalışır</p><h2 className="mt-2 font-display text-3xl font-semibold sm:text-4xl">Kayıptan teslimata üç net adım</h2></div>
          <p className="max-w-md text-sm leading-relaxed text-ink-400">Her adım kurum yönetiminin gözetiminde ve kayıt altında ilerler; kullanıcılar arasında doğrudan iletişim kurulmaz.</p>
        </div>
        <div className="grid gap-5 md:grid-cols-3">
          {[
            { icon: PackageSearch, step: '01', title: 'İlan oluşturun', text: 'Kayıp veya buluntu ilanınızı kategori, konum, tarih ve ayırt edici özelliklerle paylaşın. Temel doğrulamadan geçen ilanlar yayına alınır.' },
            { icon: Sparkles, step: '02', title: 'Eşleşme önerilerini görün', text: 'Sistem karşı türdeki yayınlanmış ilanları 0–100 arası bir puanla karşılaştırır. Puan sahiplik kanıtı değildir.' },
            { icon: ShieldCheck, step: '03', title: 'Talebinizi doğrulatın', text: 'Buluntu ilanına sahiplik talebi oluşturun, özel doğrulama bilgileri ve kanıtlar ekleyin. Kurum yöneticisi onaylarsa teslim tamamlanır.' },
          ].map((f, i) => (
            <div key={f.title} className={`card-interactive p-7 animate-rise delay-${i + 1}`}>
              <div className="flex items-center justify-between"><span className="grid h-11 w-11 place-items-center rounded-xl bg-ink-900 text-brand-300"><f.icon className="h-5 w-5" /></span><span className="font-display text-2xl text-ink-400">{f.step}</span></div>
              <h3 className="mt-6 font-display text-xl font-semibold">{f.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-ink-400">{f.text}</p>
            </div>
          ))}
        </div>
      </section>

      <section className="grid gap-5 overflow-hidden rounded-[2rem] border border-ink-100 bg-white p-7 shadow-card sm:p-10 lg:grid-cols-2 lg:items-center lg:gap-12">
        <div>
          <p className="eyebrow">Açıklanabilir eşleştirme</p>
          <h2 className="mt-3 font-display text-3xl font-semibold sm:text-4xl">Her önerinin arkasında anlaşılır bir puan var</h2>
          <p className="mt-4 text-sm leading-relaxed text-ink-500">Kategori, marka, renk, model, ayırt edici özellikler, tarih penceresi, kurum/konum ve metin benzerliği ağırlıklı olarak değerlendirilir. Eksik veride ağırlıklar yeniden normalize edilir; kategori farklı köklerdeyse eşleşme üretilmez.</p>
          <div className="mt-6 flex flex-wrap gap-2 text-xs font-semibold text-ink-600"><span className="rounded-lg bg-ink-50 px-3 py-1.5">Kategori 25</span><span className="rounded-lg bg-ink-50 px-3 py-1.5">Marka 15</span><span className="rounded-lg bg-ink-50 px-3 py-1.5">Renk 15</span><span className="rounded-lg bg-ink-50 px-3 py-1.5">Model 10</span><span className="rounded-lg bg-ink-50 px-3 py-1.5">Tarih 10</span><span className="rounded-lg bg-ink-50 px-3 py-1.5">Konum 10</span></div>
        </div>
        <div className="rounded-2xl bg-sand-50 p-5">
          {[['Kategori uyumu', 25, 100], ['Marka', 15, 100], ['Renk', 15, 100], ['Model', 10, 80], ['Ayırt edici özellikler', 10, 65], ['Başlık ve açıklama', 5, 72]].map(([label, weight, value]) => (
            <div key={String(label)} className="mb-4 last:mb-0">
              <div className="flex justify-between text-xs"><span className="font-semibold text-ink-700">{label}</span><span className="text-ink-400">%{value} · ağırlık {weight}</span></div>
              <div className="mt-1.5 h-2 overflow-hidden rounded-full bg-white"><div className="h-full rounded-full bg-brand-600" style={{ width: `${value}%` }} /></div>
            </div>
          ))}
          <div className="mt-5 flex items-center justify-between rounded-xl bg-ink-900 px-4 py-3 text-white"><span className="text-xs font-semibold text-ink-200">Toplam güven puanı</span><span className="font-display text-2xl font-semibold text-brand-300">92%</span></div>
        </div>
      </section>

      <section className="grid gap-5 md:grid-cols-3">
        {[
          { icon: ShieldCheck, title: 'Kontrollü sahiplik', text: 'Özel doğrulama bilgileri ve kanıtlar yalnızca talep sahibi ile yetkili kurum yöneticisine görünür. Herkese açık yanıtlarda yer almaz.' },
          { icon: Fingerprint, title: 'Gizlilik odaklı tasarım', text: 'E-posta, telefon ve özel detaylar kullanıcılar arasında paylaşılmaz. Süreç tamamen kurum yönetimi üzerinden yürür.' },
          { icon: KeyRound, title: 'Güvenli teslim', text: 'Teslim yalnızca onaylı taleplerde tamamlanır; ilan kapanır, eşleşme ve talep durumları tutarlı biçimde güncellenir.' },
        ].map((f) => (
          <div key={f.title} className="rounded-2xl border border-ink-100 bg-white p-6 shadow-card">
            <span className="grid h-10 w-10 place-items-center rounded-xl bg-brand-50 text-brand-700"><f.icon className="h-5 w-5" /></span>
            <h3 className="mt-5 font-display text-lg font-semibold">{f.title}</h3>
            <p className="mt-2 text-sm leading-relaxed text-ink-400">{f.text}</p>
          </div>
        ))}
      </section>

      <section className="relative overflow-hidden rounded-[2rem] bg-brand-700 px-7 py-12 text-white sm:px-12">
        <div className="absolute -right-20 -top-24 h-72 w-72 rounded-full bg-brand-300/20 blur-3xl" />
        <div className="relative flex flex-col items-start justify-between gap-6 sm:flex-row sm:items-center">
          <div><p className="text-xs font-extrabold uppercase tracking-[0.18em] text-brand-200">Hemen başlayın</p><h2 className="mt-2 font-display text-3xl font-semibold sm:text-4xl">Kayıp ilanlarınızı ve buluntu fırsatlarını keşfedin</h2><p className="mt-2 max-w-xl text-sm text-brand-50/85">Yayınlanmış tüm ilanları arayın, filtreleyin ve esas sahibi olduğunuz eşya için güvenli süreci başlatın.</p></div>
          <Link to="/ilanlar" className="btn bg-white text-ink-900 hover:bg-brand-50">İlanlara göz at<ArrowRight className="h-4 w-4" /></Link>
        </div>
      </section>
    </div>
  );
}

export function ReportsPage() {
  const [params, setParams] = useSearchParams();
  const [categories, setCategories] = useState<Category[]>([]);
  const [data, setData] = useState<Page<ReportSummary> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [filtersOpen, setFiltersOpen] = useState(false);
  const page = Number(params.get('page') ?? 0);
  const queryKey = params.toString();

  useEffect(() => { categoryApi.list().then(setCategories).catch(() => undefined); }, []);
  useEffect(() => {
    setLoading(true); setError('');
    reportApi.search({ ...Object.fromEntries(params.entries()), page, size: 9, sort: params.get('sort') || 'createdAt,DESC' })
      .then(setData).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [queryKey, page, params]);

  const update = (key: string, value: string) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value); else next.delete(key);
    next.delete('page'); setParams(next);
  };
  const setPage = (p: number) => { const next = new URLSearchParams(params); next.set('page', String(p)); setParams(next); };
  const activeType = params.get('type') ?? '';

  return (
    <div className="animate-rise">
      <div className="mb-8 flex flex-col gap-5 sm:flex-row sm:items-end sm:justify-between">
        <PageHeader eyebrow="Kayıp & Buluntu" title="İlanları keşfedin" description="Yalnızca yayında olan ilanlar listelenir. Arama ve filtrelerle size en yakın sonuçları daraltın." />
        <div className="flex rounded-xl bg-ink-50 p-1">
          {[['', 'Tümü'], ['LOST', 'Kayıp'], ['FOUND', 'Buluntu']].map(([v, l]) => <button key={v} onClick={() => update('type', v)} className={`rounded-lg px-3.5 py-2 text-xs font-bold transition ${activeType === v ? 'bg-white text-ink-900 shadow-sm' : 'text-ink-500 hover:text-ink-900'}`}>{l}</button>)}
        </div>
      </div>
      <div className="card mb-6 p-4 sm:p-5">
        <form className="flex flex-col gap-3 sm:flex-row" onSubmit={(e) => { e.preventDefault(); update('q', String(new FormData(e.currentTarget).get('q') ?? '').trim()); }}>
          <div className="relative flex-1">
            <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-ink-400" />
            <input key={params.get('q') ?? ''} name="q" aria-label="İlanlarda ara" className="input pl-10" placeholder="Başlık, açıklama veya marka ara..." defaultValue={params.get('q') ?? ''} />
          </div>
          <button type="submit" className="btn-primary sm:w-auto"><Search className="h-4 w-4" />Ara</button>
          <button type="button" className="btn-outline" onClick={() => setFiltersOpen((v) => !v)}><SlidersHorizontal className="h-4 w-4" />Filtreler</button>
        </form>
        {filtersOpen && (
          <div className="mt-4 animate-rise border-t border-ink-100 pt-4">
            <div className="grid gap-3 md:grid-cols-3 lg:grid-cols-4">
              <Field label="Kategori"><select className="input" value={params.get('categoryId') ?? ''} onChange={(e) => update('categoryId', e.target.value)}><option value="">Tüm kategoriler</option>{categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</select></Field>
              <Field label="Konum"><input className="input" placeholder="Örn. Merkez Kütüphane" defaultValue={params.get('location') ?? ''} onBlur={(e) => update('location', e.target.value.trim())} /></Field>
              <Field label="Marka"><input className="input" placeholder="Örn. Apple" defaultValue={params.get('brand') ?? ''} onBlur={(e) => update('brand', e.target.value.trim())} /></Field>
              <Field label="Renk"><input className="input" placeholder="Örn. Siyah" defaultValue={params.get('color') ?? ''} onBlur={(e) => update('color', e.target.value.trim())} /></Field>
            </div>
            <div className="mt-3 flex flex-wrap gap-2">
              {categories.filter((c) => c.children.length > 0).slice(0, 4).map((c) => <button key={c.id} className={`rounded-lg px-2.5 py-1 text-xs font-semibold transition ${params.get('categoryId') === String(c.id) ? 'bg-ink-900 text-white' : 'bg-ink-50 text-ink-600 hover:bg-ink-100'}`} onClick={() => update('categoryId', String(c.id))}>{c.name}</button>)}
              <button className="ml-auto flex items-center gap-1 text-xs font-semibold text-ink-400 hover:text-ink-900" onClick={() => setParams(new URLSearchParams())}><X className="h-3.5 w-3.5" />Filtreleri sıfırla</button>
            </div>
          </div>
        )}
      </div>
      {error && <ErrorBox message={error} />}
      {loading ? (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">{[0, 1, 2, 3, 4, 5].map((i) => <div key={i} className="card p-5"><div className="skeleton h-5 w-20" /><div className="skeleton mt-4 h-6 w-3/4" /><div className="skeleton mt-3 h-4 w-1/2" /><div className="skeleton mt-6 h-4 w-2/3" /></div>)}</div>
      ) : error ? null : !data || data.content.length === 0 ? (
        <EmptyState title="Eşleşen ilan bulunamadı" hint="Filtreleri gevşetmeyi veya farklı bir arama terimi denemeyi öneririz." action={<button className="btn-outline" onClick={() => setParams(new URLSearchParams())}>Filtreleri temizle</button>} />
      ) : (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {data.content.map((r, i) => (
            <Link key={r.id} to={`/ilanlar/${r.id}`} className={`card-interactive group flex flex-col overflow-hidden animate-rise delay-${(i % 3) + 1}`}>
              <div className={`h-1.5 w-full ${r.type === 'LOST' ? 'bg-coral' : 'bg-brand-600'}`} />
              <div className="flex flex-1 flex-col p-5">
                <div className="mb-4 flex items-center justify-between gap-2">
                  <span className={`badge ${r.type === 'LOST' ? 'bg-coral/10 text-coral' : 'bg-brand-50 text-brand-700'}`}>{reportTypeLabel(r.type)}</span>
                  <span className="text-[11px] font-medium text-ink-400">{formatDay(r.createdAt)}</span>
                </div>
                <h3 className="font-display text-[1.35rem] font-semibold leading-snug text-ink-900 transition-colors group-hover:text-brand-700">{r.title}</h3>
                <p className="mt-2.5 flex items-center gap-1.5 text-xs text-ink-400"><Tag className="h-3.5 w-3.5" />{r.categoryName}{r.subCategoryName ? ` · ${r.subCategoryName}` : ''}</p>
                <p className="mt-1.5 flex items-center gap-1.5 text-xs text-ink-400"><MapPin className="h-3.5 w-3.5" />{r.location}</p>
                <p className="mt-1.5 flex items-center gap-1.5 text-xs text-ink-400"><Calendar className="h-3.5 w-3.5" />Olay: {formatDay(r.incidentAt)}</p>
                <div className="mt-4 flex flex-wrap gap-1.5 text-[11px] text-ink-600">{[r.brand, r.color, r.institutionName].filter(Boolean).map((v) => <span key={v} className="rounded-lg bg-ink-50 px-2 py-1">{v}</span>)}</div>
                <div className="mt-5 flex items-center justify-between border-t border-ink-100 pt-4">
                  <span className={`badge ${badgeForReportStatus(r.status)}`}>{reportStatusLabel[r.status]}</span>
                  <span className="flex items-center gap-1 text-xs font-bold text-brand-700">İncele<ArrowRight className="h-3.5 w-3.5 transition-transform group-hover:translate-x-0.5" /></span>
                </div>
              </div>
            </Link>
          ))}
        </div>
      )}
      {data && <Pagination page={page} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}

export function ReportDetailPage() {
  const { id } = useParams();
  const { session } = useAuth();
  const navigate = useNavigate();
  const [report, setReport] = useState<ReportDetailType | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);
  const [claimOpen, setClaimOpen] = useState(false);
  const [justification, setJustification] = useState('');
  const [verification, setVerification] = useState('');
  const [claimBusy, setClaimBusy] = useState(false);
  const [claimError, setClaimError] = useState('');

  useEffect(() => {
    setLoading(true);
    reportApi.detail(Number(id)).then(setReport).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [id]);
  if (loading) return <Spinner />;
  if (error) return <div className="space-y-4"><ErrorBox message={error} /><Link to="/ilanlar" className="link inline-flex items-center gap-1"><ChevronLeft className="h-4 w-4" />İlanlara dön</Link></div>;
  if (!report) return null;

  return (
    <div className="mx-auto max-w-5xl animate-rise">
      <Link to="/ilanlar" className="mb-5 inline-flex items-center gap-1.5 text-sm font-semibold text-ink-500 hover:text-ink-900"><ChevronLeft className="h-4 w-4" />Tüm ilanlar</Link>
      <div className="card overflow-hidden">
        {report.photos.length > 0 && <div className="flex gap-3 overflow-x-auto bg-ink-900 p-3">{report.photos.map((p) => <SecureImage key={p.id} url={p.url} alt={p.caption ?? report.title} className="h-72 min-w-48 max-w-full rounded-xl object-contain" />)}</div>}
        <div className="grid gap-8 p-6 sm:p-9 lg:grid-cols-[1.35fr_.65fr]">
          <div>
            <div className="flex flex-wrap items-center gap-2"><span className={`badge ${report.type === 'LOST' ? 'bg-coral/10 text-coral' : 'bg-brand-50 text-brand-700'}`}>{reportTypeLabel(report.type)}</span><span className={`badge ${badgeForReportStatus(report.status)}`}>{reportStatusLabel[report.status]}</span></div>
            <h1 className="mt-4 font-display text-3xl font-semibold leading-tight sm:text-4xl">{report.title}</h1>
            <p className="mt-4 whitespace-pre-line leading-relaxed text-ink-600">{report.description}</p>
            <dl className="mt-7 grid gap-4 rounded-2xl border border-ink-100 bg-sand-50 p-5 sm:grid-cols-2">
              {[['Kategori', `${report.categoryName}${report.subCategoryName ? ` / ${report.subCategoryName}` : ''}`], ['Konum', report.location], ['Olay tarihi', formatDay(report.incidentAt)], ['Kurum', report.institutionName ?? 'Genel'], ['Marka', report.brand ?? 'Belirtilmemiş'], ['Renk', report.color ?? 'Belirtilmemiş'], ['Model', report.model ?? 'Belirtilmemiş']].map(([k, v]) => (
                <div key={k}><dt className="text-[10px] font-extrabold uppercase tracking-[0.14em] text-ink-400">{k}</dt><dd className="mt-1 text-sm font-semibold text-ink-800">{v}</dd></div>
              ))}
            </dl>
            <p className="mt-3 text-xs text-ink-400">Ayırt edici özellikler herkese açık gösterilmez; sahiplik doğrulamasında yalnızca yetkili yönetici görür.</p>
          </div>
          <aside className="space-y-4">
            <div className="rounded-2xl border border-brand-100 bg-brand-50/70 p-5">
              <h3 className="flex items-center gap-2 font-display text-lg font-semibold text-brand-900"><ShieldCheck className="h-5 w-5" />Güvenli sahiplik süreci</h3>
              <p className="mt-2 text-xs leading-relaxed text-brand-900/70">Sahip olduğunuzu düşünüyorsanız sahiplik talebi oluşturun. Kurum yöneticisi açıklama, doğrulama bilgileri ve kanıtları inceler. Kullanıcılar arasında doğrudan iletişim bilgisi paylaşılmaz.</p>
            </div>
            {report.type === 'FOUND' && report.status === 'PUBLISHED' && (
              <div className="rounded-2xl border border-ink-100 p-5">
                <h3 className="font-display text-lg font-semibold">Bu eşya sizin mi?</h3>
                {!session ? <Link to="/giris" state={{ from: `/ilanlar/${report.id}` }} className="btn-primary mt-4 w-full">Talep için giriş yapın</Link> : <button className="btn-brand mt-4 w-full" onClick={() => setClaimOpen((v) => !v)}>{claimOpen ? 'Formu kapat' : 'Sahiplik Talebi Oluştur'}</button>}
                {session && claimOpen && (
                  <div className="mt-4 space-y-3">
                    {claimError && <ErrorBox message={claimError} />}
                    <Field label="Sahiplik açıklaması"><textarea className="input min-h-20" maxLength={4000} value={justification} onChange={(e) => setJustification(e.target.value)} /></Field>
                    <Field label="Doğrulama bilgileri (yalnızca yetkililer görür)"><textarea className="input min-h-20" maxLength={4000} value={verification} onChange={(e) => setVerification(e.target.value)} /></Field>
                    <p className="text-xs leading-relaxed text-brand-900/70">Eşyayı tanıtan ayrıntıları yazın. T.C. kimlik, kart numarası veya sağlık bilgisi yazmayın.</p>
                    <button className="btn-primary w-full" disabled={claimBusy} onClick={async () => {
                      if (!justification.trim() || !verification.trim()) { setClaimError('Açıklama ve doğrulama bilgileri zorunludur.'); return; }
                      setClaimBusy(true); setClaimError('');
                      try {
                        const created = await claimApi.create({ itemReportId: report.id, justification: justification.trim(), verificationDetails: verification.trim(), evidences: [] });
                        navigate(`/panel/taleplerim/${created.id}`);
                      } catch (e) { setClaimError(errorMessage(e)); } finally { setClaimBusy(false); }
                    }}>{claimBusy ? 'Gönderiliyor...' : 'Talebi Gönder'}</button>
                  </div>
                )}
              </div>
            )}
          </aside>
        </div>
      </div>
    </div>
  );
}

export function LoginPage() {
  const { login } = useAuth(); const navigate = useNavigate(); const location = useLocation();
  const { register, handleSubmit, formState: { errors, isSubmitting }, setError } = useForm<z.infer<typeof loginSchema>>({ resolver: zodResolver(loginSchema) });
  const submit = handleSubmit(async (values) => {
    try { await login(values.email, values.password); navigate((location.state as { from?: string } | null)?.from ?? '/panel', { replace: true }); }
    catch (e) { setError('root', { message: errorMessage(e) }); }
  });
  return (
    <div className="mx-auto grid max-w-5xl animate-rise overflow-hidden rounded-[2rem] border border-ink-100 bg-white shadow-soft lg:grid-cols-2">
      <div className="relative hidden overflow-hidden bg-ink-900 p-10 text-white lg:block">
        <div className="hero-grid absolute inset-0" />
        <div className="absolute -left-16 -top-16 h-64 w-64 rounded-full bg-brand-500/25 blur-3xl" />
        <div className="relative flex h-full flex-col justify-between">
          <div><span className="inline-flex items-center gap-2 rounded-full border border-white/10 bg-white/5 px-3 py-1 text-xs font-semibold text-brand-200"><MapPin className="h-3.5 w-3.5" />FYNORA</span><h2 className="mt-8 font-display text-4xl font-semibold leading-tight">Kayıp ve buluntu süreciniz güvenle devam ediyor.</h2><p className="mt-4 text-sm leading-relaxed text-ink-200/80">İlanlarınızı, eşleşme önerilerinizi ve sahiplik taleplerinizi tek panelden takip edin.</p></div>
          <div className="space-y-3 text-sm text-ink-200/80"><p className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />Kurum kontrollü sahiplik doğrulaması</p><p className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />Açıklanabilir eşleşme puanları</p><p className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />Doğrudan iletişim bilgisi paylaşılmaz</p></div>
        </div>
      </div>
      <div className="p-7 sm:p-10">
        <p className="eyebrow">Giriş</p><h1 className="mt-2 font-display text-3xl font-semibold">Tekrar hoş geldiniz</h1><p className="mt-2 text-sm text-ink-400">İlanlarınıza ve taleplerinize erişmek için giriş yapın.</p>
        <form className="mt-7 space-y-4" onSubmit={submit}>
          <Field label="E-posta" error={errors.email?.message}><input className="input" type="email" autoComplete="email" placeholder="ornek@universite.edu.tr" {...register('email')} /></Field>
          <Field label="Şifre" error={errors.password?.message}><PasswordInput register={register('password')} autoComplete="current-password" /></Field>
          <p className="text-right text-sm"><Link to="/sifremi-unuttum" className="link underline">Şifremi unuttum</Link></p>
          {errors.root && <ErrorBox message={errors.root.message ?? ''} />}
          <button className="btn-primary w-full py-3" disabled={isSubmitting}>{isSubmitting ? 'Giriş yapılıyor...' : 'Giriş Yap'}</button>
        </form>
        <p className="mt-6 text-center text-sm text-ink-400">Hesabınız yok mu? <Link to="/kayit" state={location.state} className="link underline">Kayıt olun</Link></p>
        <p className="mt-3 text-center text-xs text-ink-500"><Link to="/kvkk" className="link underline">Aydınlatma metni</Link></p>
      </div>
    </div>
  );
}

export function RegisterPage() {
  if (registrationOpen) return <RegisterForm />;
  return (
    <div className="mx-auto max-w-xl animate-rise">
      <div className="card p-8 text-center sm:p-10">
        <p className="eyebrow">Kayıt</p>
        <h1 className="mt-2 font-display text-3xl font-semibold">Yeni kayıt şu an kapalı</h1>
        <p className="mt-3 text-sm leading-relaxed text-ink-600">FYNORA şu an deneme aşamasında, yeni kayıt alınmıyor. Yayındaki ilanlara üye olmadan bakabilirsiniz.</p>
        <div className="mt-6 flex flex-wrap justify-center gap-3"><Link to="/ilanlar" className="btn-primary">İlanlara Bak</Link><Link to="/giris" className="btn-outline">Hesabım Var</Link></div>
      </div>
    </div>
  );
}

export function RegisterForm() {
  const { register: registerUser } = useAuth(); const navigate = useNavigate(); const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from ?? '/panel';
  const { register, handleSubmit, formState: { errors, isSubmitting }, setError } = useForm<z.infer<typeof registerSchema>>({ resolver: zodResolver(registerSchema) });
  const submit = handleSubmit(async (values) => {
    try { await registerUser(values.fullName, values.email, values.password); navigate(from, { replace: true }); }
    catch (e) { setError('root', { message: errorMessage(e) }); }
  });
  return (
    <div className="mx-auto grid max-w-5xl animate-rise overflow-hidden rounded-[2rem] border border-ink-100 bg-white shadow-soft lg:grid-cols-2">
      <div className="relative hidden overflow-hidden bg-ink-900 p-10 text-white lg:block">
        <div className="hero-grid absolute inset-0" />
        <div className="absolute -left-16 -bottom-16 h-64 w-64 rounded-full bg-brand-500/25 blur-3xl" />
        <div className="relative flex h-full flex-col justify-between">
          <div><span className="inline-flex items-center gap-2 rounded-full border border-white/10 bg-white/5 px-3 py-1 text-xs font-semibold text-brand-200"><MapPin className="h-3.5 w-3.5" />FYNORA</span><h2 className="mt-8 font-display text-4xl font-semibold leading-tight">Bir ilanla başlayan güvenli buluşma.</h2><p className="mt-4 text-sm leading-relaxed text-ink-200/80">Kayıp veya buluntu ilanınızı paylaşın; sistem olası eşleşmeleri sizin için tarasın.</p></div>
          <div className="space-y-3 text-sm text-ink-200/80"><p className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />İletişim bilgileriniz ilanlarda gösterilmez</p><p className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />Şifreniz okunamayacak şekilde saklanır</p></div>
        </div>
      </div>
      <div className="p-7 sm:p-10">
        <p className="eyebrow">Kayıt</p><h1 className="mt-2 font-display text-3xl font-semibold">FYNORA'ya katılın</h1><p className="mt-2 text-sm text-ink-400">Ücretsiz hesap oluşturun; ilanlarınızı güvenle yönetin.</p>
        <form className="mt-7 space-y-4" onSubmit={submit}>
          <Field label="Ad Soyad" error={errors.fullName?.message}><input className="input" autoComplete="name" placeholder="Adınız ve soyadınız" {...register('fullName')} /></Field>
          <Field label="E-posta" error={errors.email?.message}><input className="input" type="email" autoComplete="email" placeholder="ornek@universite.edu.tr" {...register('email')} /></Field>
          <Field label="Şifre" error={errors.password?.message}><PasswordInput register={register('password')} autoComplete="new-password" /></Field>
          {errors.root && <ErrorBox message={errors.root.message ?? ''} />}
          <p className="text-xs leading-relaxed text-ink-500">Kayıt olmadan önce <Link to="/kvkk" target="_blank" className="link underline">aydınlatma metnini</Link> okuyun: hangi verinizin neden işlendiğini anlatır. Bu bir bilgilendirmedir, sizden açık rıza istenmez.</p>
          <button className="btn-primary w-full py-3" disabled={isSubmitting}>{isSubmitting ? 'Kayıt oluşturuluyor...' : 'Kayıt Ol'}</button>
        </form>
        <p className="mt-6 text-center text-sm text-ink-400">Zaten hesabınız var mı? <Link to="/giris" state={location.state} className="link underline">Giriş yapın</Link></p>
      </div>
    </div>
  );
}
