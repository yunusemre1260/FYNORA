import { registrationOpen } from '../config/site';
import { useEffect, useState } from 'react';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { useForm, type UseFormRegisterReturn } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import {
  ArrowRight, Calendar, CheckCircle2, ChevronLeft, Eye, EyeOff, Fingerprint, ImageOff, KeyRound,
  MapPin, PackageSearch, Search, ShieldCheck, SlidersHorizontal, Sparkles, Tag, X,
} from 'lucide-react';
import { categoryApi, claimApi, reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import { useAuth } from '../contexts/AuthContext';
import type { Category, Page, ReportDetail as ReportDetailType, ReportSummary } from '../types/api';
import { badgeForReportStatus, formatDay, reportStatusLabel, reportTypeLabel } from '../utils/format';
import { EmptyState, ErrorBox, Field, PageHeader, Pagination, Spinner } from '../components/ui';
import ReportFlagBox from '../components/ReportFlagBox';
import SecureImage from '../components/SecureImage';
import SectionNav, { type PageSection } from '../components/SectionNav';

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

const exampleScores: [string, number, number][] = [
  ['Kategori', 25, 100], ['Marka', 15, 100], ['Renk', 15, 100], ['Model', 10, 80],
  ['Ayırt edici özellikler', 10, 60], ['Tarih', 10, 100], ['Kurum ve konum', 10, 100], ['Başlık ve açıklama', 5, 60],
];
const exampleTotal = Math.round(exampleScores.reduce((sum, [, weight, value]) => sum + weight * value, 0) / 100);

/** Ana sayfadaki temsili örnek: aynı cüzdanın kayıp ilanından teslimine giden yol. */
function ExampleJourney() {
  const stepIcon = 'relative z-10 grid h-11 w-11 shrink-0 place-items-center rounded-full border border-white/15';
  const box = 'flex-1 rounded-2xl border border-white/10 bg-white/[.06] p-4';
  return (
    <div className="relative hidden lg:block">
      <p className="mb-4 pl-[3.75rem] text-xs font-semibold text-ink-300">Örnek: bir cüzdanın dönüş yolu</p>
      <div className="absolute bottom-10 left-[1.35rem] top-14 w-px bg-brand-300/30" />
      <ol className="space-y-4">
        <li className="flex items-center gap-4">
          <span className={`${stepIcon} bg-ink-800 text-red-200`}><Search className="h-5 w-5" /></span>
          <div className={box}><p className="text-xs font-semibold text-red-200">Kayıp ilanı</p><p className="mt-1 font-semibold">Siyah deri cüzdan</p><p className="mt-1 flex items-center gap-1.5 text-xs text-ink-300"><MapPin className="h-3.5 w-3.5" />Merkez Kütüphane</p></div>
        </li>
        <li className="flex items-center gap-4">
          <span className={`${stepIcon} bg-ink-800 text-brand-200`}><PackageSearch className="h-5 w-5" /></span>
          <div className={box}><p className="text-xs font-semibold text-brand-200">Buluntu ilanı</p><p className="mt-1 font-semibold">Siyah cüzdan bulundu</p><p className="mt-1 flex items-center gap-1.5 text-xs text-ink-300"><MapPin className="h-3.5 w-3.5" />Merkez Kütüphane</p></div>
        </li>
        <li className="flex items-center gap-4">
          <span className={`${stepIcon} bg-ink-800 text-brand-200`}><Sparkles className="h-5 w-5" /></span>
          <div className={box}>
            <div className="flex items-center justify-between"><p className="font-semibold">İki ilan benziyor</p><p className="font-display text-xl font-semibold text-brand-300">%{exampleTotal}</p></div>
            <div className="mt-3 h-1.5 overflow-hidden rounded-full bg-white/15"><div className="h-full rounded-full bg-brand-300" style={{ width: `${exampleTotal}%` }} /></div>
          </div>
        </li>
        <li className="flex items-center gap-4">
          <span className={`${stepIcon} bg-brand-600 text-white`}><CheckCircle2 className="h-5 w-5" /></span>
          <div className="flex-1 rounded-2xl border border-brand-300/30 bg-brand-600/30 p-4"><p className="font-semibold">Cüzdan sahibine teslim edildi</p><p className="mt-1 text-xs text-ink-200">Sahibini kurum yetkilisi doğruladı.</p></div>
        </li>
      </ol>
    </div>
  );
}

const homeSections: PageSection[] = [
  { id: 'baslangic', label: 'Başlangıç' }, { id: 'arama', label: 'Arama' }, { id: 'adimlar', label: 'Adımlar' },
  { id: 'eslesme', label: 'Eşleşme' }, { id: 'gizlilik', label: 'Gizlilik' },
];

export function HomePage() {
  const { session } = useAuth();
  const navigate = useNavigate();
  return (
    <div className="space-y-16 animate-rise sm:space-y-20">
      <SectionNav sections={homeSections} />
      <section id="baslangic" tabIndex={-1} className="scroll-mt-36 outline-none focus-visible:ring-0 focus-visible:ring-offset-0 relative !mt-6 overflow-hidden rounded-[2rem] bg-ink-900 text-white shadow-soft">
        <div className="hero-grid absolute inset-0" />
        <div className="absolute -right-24 -top-32 h-[28rem] w-[28rem] rounded-full bg-brand-500/25 blur-3xl" />
        <div className="relative grid gap-12 px-6 py-12 sm:px-12 sm:py-16 lg:grid-cols-[1.1fr_.9fr] lg:items-center lg:px-16 lg:py-20">
          <div>
            <p className="text-sm font-semibold text-brand-200">Kampüsün kayıp eşya noktası</p>
            <h1 className="mt-4 font-display text-[2.4rem] font-semibold leading-[1.1] sm:text-5xl lg:text-[2.6rem] xl:text-[3.1rem]">Kaybettiyseniz arayın, <span className="block text-brand-300">bulduysanız bildirin.</span></h1>
            <p className="mt-6 max-w-xl text-base leading-relaxed text-ink-200/85 sm:text-lg">FYNORA kayıp ve buluntu ilanlarını karşılaştırır, birbirine benzeyenleri eşleştirir. Sahibi gizli soruyu doğru cevaplayınca eşyasına kavuşur.</p>
            <div className="mt-8 flex flex-wrap gap-3">
              <Link to={session ? '/panel/ilan/yeni?type=LOST' : '/kayit'} className="btn-brand px-5 py-3"><Search className="h-4 w-4" />Eşyamı kaybettim</Link>
              <Link to={session ? '/panel/ilan/yeni?type=FOUND' : '/kayit'} className="btn border border-white/15 bg-white/5 px-5 py-3 text-white hover:bg-white/10"><PackageSearch className="h-4 w-4" />Bir eşya buldum</Link>
            </div>
            {!session && !registrationOpen && <p className="mt-5 text-sm text-ink-300">Deneme aşamasındayız, yeni kayıt şu an kapalı. İlanlara üye olmadan bakabilirsiniz.</p>}
          </div>
          <ExampleJourney />
        </div>
      </section>

      <section id="arama" tabIndex={-1} className="scroll-mt-36 outline-none focus-visible:ring-0 focus-visible:ring-offset-0 grid gap-6 rounded-[2rem] bg-brand-700 px-6 py-9 text-white sm:px-12 lg:grid-cols-2 lg:items-center lg:gap-12">
        <div>
          <h2 className="font-display text-3xl font-semibold">Belki de çoktan bulundu</h2>
          <p className="mt-2 text-sm text-brand-50">Yayındaki ilanlarda eşyanızı arayın, üye olmanız gerekmez.</p>
        </div>
        <form className="flex flex-col gap-3 sm:flex-row" onSubmit={(e) => {
          e.preventDefault();
          const q = String(new FormData(e.currentTarget).get('q') ?? '').trim();
          navigate(q ? `/ilanlar?${new URLSearchParams({ q })}` : '/ilanlar');
        }}>
          <div className="relative flex-1">
            <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-ink-400" />
            <input name="q" aria-label="Eşya ara" className="input py-3 pl-10" placeholder="Örn. siyah cüzdan" />
          </div>
          <button type="submit" className="btn bg-white px-6 py-3 text-ink-900 hover:bg-brand-50">Ara</button>
        </form>
      </section>

      <section id="adimlar" tabIndex={-1} className="scroll-mt-36 outline-none focus-visible:ring-0 focus-visible:ring-offset-0">
        <h2 className="font-display text-3xl font-semibold sm:text-4xl">Üç adımda nasıl işliyor?</h2>
        <ol className="mt-8 grid gap-5 md:grid-cols-3">
          {[
            { icon: PackageSearch, title: 'İlan verin', text: 'Eşyanın ne olduğunu, nerede ve ne zaman kaybolduğunu veya bulunduğunu yazın. Şüpheli görünen ilanları yayından önce yetkili inceler.' },
            { icon: Sparkles, title: 'Benzer ilanları görün', text: 'FYNORA kayıp ve buluntu ilanlarını karşılaştırır, birbirine benzeyenleri size gösterir.' },
            { icon: ShieldCheck, title: 'Eşyanızı teslim alın', text: 'Eşyanın size ait olduğunu gösteren ayrıntıları yazın. Cevabınız doğruysa eşyanızı güvenlikten, kurumdan veya bulan kişiden teslim alırsınız.' },
          ].map((f, i) => (
            <li key={f.title} className="card p-7">
              <div className="flex items-center justify-between"><span className="grid h-11 w-11 place-items-center rounded-xl bg-ink-900 text-brand-300"><f.icon className="h-5 w-5" /></span><span className="font-display text-2xl text-ink-400" aria-hidden="true">{i + 1}</span></div>
              <h3 className="mt-6 font-display text-xl font-semibold">{f.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-ink-500">{f.text}</p>
            </li>
          ))}
        </ol>
      </section>

      <section id="eslesme" tabIndex={-1} className="scroll-mt-36 outline-none focus-visible:ring-0 focus-visible:ring-offset-0 grid gap-8 rounded-[2rem] border border-ink-100 bg-white p-6 shadow-card sm:p-10 lg:grid-cols-2 lg:items-center lg:gap-12">
        <div>
          <h2 className="font-display text-3xl font-semibold sm:text-4xl">İki ilanın neden eşleştiğini görürsünüz</h2>
          <p className="mt-4 leading-relaxed text-ink-500">Sistem iki ilanı sekiz başlıkta karşılaştırır ve 100 üzerinden puan verir. Boş bırakılan bilgiler puanı düşürmez, hesaba katılmaz.</p>
          <p className="mt-4 leading-relaxed text-ink-500">Yüksek puan eşyanın size ait olduğunu kanıtlamaz. Son kararı her zaman bir insan verir: kurum yetkilisi veya eşyayı bulan kişi.</p>
        </div>
        <div className="rounded-2xl bg-sand-50 p-5">
          <p className="mb-4 text-xs font-semibold text-ink-500">Örnek karşılaştırma</p>
          {exampleScores.map(([label, , value]) => (
            <div key={label} className="mb-3 grid grid-cols-[7.75rem_1fr_2.25rem] items-center gap-2 text-xs sm:grid-cols-[9.5rem_1fr_2.75rem] sm:gap-3">
              <span className="font-semibold text-ink-700">{label}</span>
              <div className="h-2 overflow-hidden rounded-full bg-white"><div className="h-full rounded-full bg-brand-600" style={{ width: `${value}%` }} /></div>
              <span className="text-right text-ink-500">%{value}</span>
            </div>
          ))}
          <div className="mt-5 flex items-center justify-between rounded-xl bg-ink-900 px-4 py-3 text-white"><span className="text-sm font-semibold">Toplam benzerlik</span><span className="font-display text-2xl font-semibold text-brand-300">%{exampleTotal}</span></div>
        </div>
      </section>

      <section id="gizlilik" tabIndex={-1} className="scroll-mt-36 outline-none focus-visible:ring-0 focus-visible:ring-offset-0">
        <h2 className="font-display text-3xl font-semibold sm:text-4xl">Bilgileriniz ortada dolaşmaz</h2>
        <div className="mt-8 grid gap-x-10 gap-y-8 md:grid-cols-3">
          {[
            { icon: Fingerprint, title: 'İletişim bilginiz gizli', text: 'E-posta adresiniz diğer kullanıcılara gösterilmez. Buluşma yeri ve saati FYNORA üzerinden ayarlanır.' },
            { icon: ShieldCheck, title: 'Kanıtınızı yalnızca yetkili görür', text: 'Eşyanın size ait olduğunu göstermek için yazdıklarınız ilanda yer almaz.' },
            { icon: KeyRound, title: 'Onay olmadan teslim olmaz', text: 'Eşya, yalnızca talebi onaylanan kişiye verilir ve teslim kaydedilir.' },
          ].map((f) => (
            <div key={f.title} className="flex gap-4">
              <span className="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-brand-100 text-brand-700"><f.icon className="h-5 w-5" /></span>
              <div><h3 className="font-semibold">{f.title}</h3><p className="mt-1.5 text-sm leading-relaxed text-ink-500">{f.text}</p></div>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
}

/** Listede fotoğrafın kendisi gelmez; sunucunun ürettiği 20 piksellik önizleme gösterilir. */
function CardPhoto({ src }: { src?: string | null }) {
  if (!src) return <div className="grid h-36 place-items-center bg-ink-50 text-ink-300"><ImageOff className="h-6 w-6" aria-hidden="true" /></div>;
  return (
    <div className="relative h-36 overflow-hidden bg-ink-50">
      <img src={src} alt="" className="h-full w-full scale-110 object-cover blur-md" />
      <span className="absolute bottom-2.5 left-2.5 rounded-lg bg-ink-900/75 px-2 py-1 text-[11px] font-semibold text-white">Bulanık önizleme</span>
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
  const hasPreview = data?.content.some((r) => r.previewImage) ?? false;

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
        ['q', 'type', 'categoryId', 'location', 'brand', 'color'].some((k) => params.get(k))
          ? <EmptyState title="Aramanıza uyan ilan yok" hint="Daha kısa bir kelime deneyin veya filtreleri kaldırın." action={<button className="btn-outline" onClick={() => setParams(new URLSearchParams())}>Filtreleri temizle</button>} />
          : <EmptyState title="Henüz yayında ilan yok" hint="Yeni bir ilan yayınlandığında burada görünecek." />
      ) : (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {data.content.map((r, i) => (
            <Link key={r.id} to={`/ilanlar/${r.id}`} className={`card-interactive group flex flex-col overflow-hidden animate-rise delay-${(i % 3) + 1}`}>
              <div className={`h-1.5 w-full ${r.type === 'LOST' ? 'bg-coral' : 'bg-brand-600'}`} />
              {hasPreview && <CardPhoto src={r.previewImage} />}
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
                <div className="mt-auto pt-5"><div className="flex items-center justify-between border-t border-ink-100 pt-4">
                  <span className={`badge ${badgeForReportStatus(r.status)}`}>{reportStatusLabel[r.status]}</span>
                  <span className="flex items-center gap-1 text-xs font-bold text-brand-700">İncele<ArrowRight className="h-3.5 w-3.5 transition-transform group-hover:translate-x-0.5" /></span>
                </div></div>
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
  const direct = Boolean(report.handoverMode);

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
            <p className="mt-3 text-xs text-ink-400">Ayırt edici özellikler herkese açık gösterilmez; yalnızca ilan sahibi ve yetkili yönetici görür.</p>
          </div>
          <aside className="space-y-4">
            <div className="rounded-2xl border border-brand-100 bg-brand-50/70 p-5">
              <h3 className="flex items-center gap-2 font-display text-lg font-semibold text-brand-900"><ShieldCheck className="h-5 w-5" />Güvenli sahiplik süreci</h3>
              {direct ? <p className="mt-2 text-sm leading-relaxed text-brand-900">Soruyu cevaplayın. Eşyayı bulan kişi cevabınızı kabul ederse {report.handoverMode === 'SECURITY_DESK' ? 'eşyanın bırakıldığı yeri görürsünüz ve oradan alırsınız' : 'kampüste kalabalık bir yerde buluşup eşyanızı alırsınız'}. Adınız, telefonunuz ve e-postanız paylaşılmaz.</p> : <p className="mt-2 text-xs leading-relaxed text-brand-900/70">Sahip olduğunuzu düşünüyorsanız sahiplik talebi oluşturun. Kurum yöneticisi açıklama, doğrulama bilgileri ve kanıtları inceler. Kullanıcılar arasında doğrudan iletişim bilgisi paylaşılmaz.</p>}
            </div>
            {report.type === 'FOUND' && report.status === 'PUBLISHED' && (
              <div className="rounded-2xl border border-ink-100 p-5">
                <h3 className="font-display text-lg font-semibold">Bu eşya sizin mi?</h3>
                {direct && <p className="mt-2 rounded-xl bg-sand-50 p-3 text-sm text-ink-800"><span className="block text-xs text-ink-500">Bulan kişinin sorusu</span><b>{report.ownerQuestion}</b></p>}
                {!session ? <Link to="/giris" state={{ from: `/ilanlar/${report.id}` }} className="btn-primary mt-4 w-full">Talep için giriş yapın</Link> : <button className="btn-brand mt-4 w-full" onClick={() => setClaimOpen((v) => !v)}>{claimOpen ? 'Formu kapat' : direct ? 'Bu benim' : 'Sahiplik Talebi Oluştur'}</button>}
                {session && claimOpen && (
                  <div className="mt-4 space-y-3">
                    {claimError && <ErrorBox message={claimError} />}
                    {direct ? <>
                      <Field label="Sorunun cevabı"><textarea className="input min-h-20" maxLength={1000} value={verification} onChange={(e) => setVerification(e.target.value)} /></Field>
                      <Field label="Nerede ve ne zaman kaybettiniz?"><textarea className="input min-h-20" maxLength={1000} value={justification} onChange={(e) => setJustification(e.target.value)} /></Field>
                      <p className="text-xs leading-relaxed text-ink-500">Yazdıklarınızı eşyayı bulan kişi okur. Bu ilana bir kez cevap verebilirsiniz; telefon, e-posta veya kimlik numarası yazmayın.</p>
                    </> : <>
                    <Field label="Sahiplik açıklaması"><textarea className="input min-h-20" maxLength={4000} value={justification} onChange={(e) => setJustification(e.target.value)} /></Field>
                    <Field label="Doğrulama bilgileri (yalnızca yetkililer görür)"><textarea className="input min-h-20" maxLength={4000} value={verification} onChange={(e) => setVerification(e.target.value)} /></Field>
                    <p className="text-xs leading-relaxed text-brand-900/70">Eşyayı tanıtan ayrıntıları yazın. T.C. kimlik, kart numarası veya sağlık bilgisi yazmayın.</p></>}
                    <button className="btn-primary w-full" disabled={claimBusy} onClick={async () => {
                      if (!justification.trim() || !verification.trim()) { setClaimError(direct ? 'İki soruyu da cevaplayın.' : 'Açıklama ve doğrulama bilgileri zorunludur.'); return; }
                      setClaimBusy(true); setClaimError('');
                      try {
                        const created = await claimApi.create({ itemReportId: report.id, justification: justification.trim(), verificationDetails: verification.trim(), evidences: [] });
                        navigate(`/panel/taleplerim/${created.id}`);
                      } catch (e) { setClaimError(errorMessage(e)); } finally { setClaimBusy(false); }
                    }}>{claimBusy ? 'Gönderiliyor...' : direct ? 'Cevabı Gönder' : 'Talebi Gönder'}</button>
                  </div>
                )}
              </div>
            )}
            {report.status === 'PUBLISHED' && <ReportFlagBox reportId={report.id} />}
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
          <div className="space-y-3 text-sm text-ink-200/80"><p className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />Gizli soruyla sahiplik doğrulaması</p><p className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />Açıklanabilir eşleşme puanları</p><p className="flex items-center gap-2"><CheckCircle2 className="h-4 w-4 text-brand-300" />Doğrudan iletişim bilgisi paylaşılmaz</p></div>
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
        <p className="mt-6 text-center text-sm text-ink-500">{registrationOpen ? <>Hesabınız yok mu? <Link to="/kayit" state={location.state} className="link underline">Kayıt olun</Link></> : 'Deneme aşamasındayız, yeni kayıt şu an kapalı.'}</p>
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
