import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ArrowRight, Check, ChevronLeft, PackageSearch, Search, Upload, X } from 'lucide-react';
import { categoryApi, institutionApi, reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { ListingAllowance, Category, InstitutionOption, ReportPayload } from '../types/api';
import VerifyEmailNotice from '../components/VerifyEmailNotice';
import { formatDate, fromLocalInput, toLocalInput } from '../utils/format';
import { cannotHandOver, handoverErrors, handoverModeLabel, HandoverPlanFields } from '../components/DirectHandover';
import { ErrorBox, Field, FILE_SAFETY_ERROR, FileSafetyCheck, PageHeader, Spinner } from '../components/ui';

/** Backend'deki otomatik ön inceleme kurallarıyla aynı eşikler (ReportModerationService). */
const MIN_TITLE = 5;
const MIN_DESCRIPTION = 20;

const STEPS = ['Eşya', 'Yer ve zaman', 'Ayrıntı ve fotoğraf', 'Kontrol'];
/** Her hatanın düzeltileceği adım. */
const FIELD_STEP: Record<string, number> = { title: 1, categoryId: 1, incidentAt: 2, location: 2, handoverMode: 2, dropOffPlace: 2, noValuables: 2, ownerQuestion: 2, description: 3, files: 3 };

function SummaryGroup({ title, onEdit, rows }: { title: string; onEdit: () => void; rows: [string, string | null | undefined][] }) {
  return (
    <section className="rounded-2xl border border-ink-100 p-5">
      <div className="flex items-center justify-between gap-3"><h3 className="font-semibold text-ink-900">{title}</h3><button type="button" className="link text-sm underline" onClick={onEdit} aria-label={`${title}: düzenle`}>Düzenle</button></div>
      <dl className="mt-3 space-y-2 text-sm">
        {rows.filter(([, value]) => value).map(([label, value]) => (
          <div key={label} className="grid gap-0.5 sm:grid-cols-[9rem_1fr] sm:gap-3"><dt className="text-ink-500">{label}</dt><dd className="whitespace-pre-line break-words font-medium text-ink-900">{value}</dd></div>
        ))}
      </dl>
    </section>
  );
}

/** Seçilen fotoğrafların küçük görünümü; yanlış seçilen yüklenmeden çıkarılabilir. */
function PhotoPicks({ files, onRemove }: { files: File[]; onRemove: (index: number) => void }) {
  const [urls, setUrls] = useState<string[]>([]);
  useEffect(() => {
    const created = files.map((f) => URL.createObjectURL(f));
    setUrls(created);
    return () => created.forEach((u) => URL.revokeObjectURL(u));
  }, [files]);
  return (
    <ul className="flex flex-wrap gap-3">
      {files.map((f, i) => (
        <li key={`${f.name}-${i}`} className="relative">
          {urls[i] && <img src={urls[i]} alt={f.name} className="h-24 w-24 rounded-xl border border-ink-100 object-cover" />}
          <button type="button" className="absolute -right-2 -top-2 rounded-full bg-ink-900 p-1.5 text-white" onClick={() => onRemove(i)} aria-label={`${f.name} fotoğrafını çıkar`}><X className="h-3.5 w-3.5" /></button>
        </li>
      ))}
    </ul>
  );
}

export default function ReportFormPage() {
  const { id } = useParams();
  const editing = Boolean(id);
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const presetInstitution = params.get('kurum');
  const [categories, setCategories] = useState<Category[]>([]);
  const [institutions, setInstitutions] = useState<InstitutionOption[]>([]);
  const [files, setFiles] = useState<File[]>([]);
  const [filesSafe, setFilesSafe] = useState(false);
  const [form, setForm] = useState<ReportPayload>({
    title: '', description: '', categoryId: 0, subCategoryId: null,
    type: params.get('type') === 'FOUND' ? 'FOUND' : 'LOST',
    incidentAt: fromLocalInput(toLocalInput()), location: '',
    brand: '', color: '', model: '', distinguishingFeatures: '', institutionId: null,
    handoverMode: null, dropOffPlace: '', ownerQuestion: '', noValuables: false,
  });
  const [loading, setLoading] = useState(editing);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [allowance, setAllowance] = useState<ListingAllowance | null>(null);
  // Form boşuna doldurulmasın diye baştan sorulur; yanıt alınamazsa kuralı yine sunucu uygular.
  useEffect(() => { if (!editing) reportApi.allowance().then(setAllowance).catch(() => undefined); }, [editing]);
  const [hadPlan, setHadPlan] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  // Adım adreste tutulur: telefonun geri tuşu formu kapatmak yerine önceki adıma döner.
  // Sayfa yenilenirse yazılanlar kaybolduğu için ilk adımdan başlanır.
  const [reached, setReached] = useState(1);
  const step = Math.min(Math.max(Number(params.get('adim')) || 1, 1), reached);
  const stepHeading = useRef<HTMLHeadingElement>(null);
  const shownStep = useRef(step);
  useEffect(() => {
    if (shownStep.current === step) return;
    shownStep.current = step;
    window.scrollTo({ top: 0, behavior: 'instant' });
    stepHeading.current?.focus({ preventScroll: true });
  }, [step]);

  useEffect(() => { if (!editing) institutionApi.list().then((list) => {
    setInstitutions(list);
    // Afişteki QR kod kurumu adreste taşır.
    const preset = list.find((i) => String(i.id) === presetInstitution);
    if (preset) setForm((f) => ({ ...f, institutionId: f.institutionId ?? preset.id }));
  }).catch((e) => setError(errorMessage(e))); }, [editing, presetInstitution]);
  useEffect(() => { categoryApi.list().then(setCategories).catch((e) => setError(errorMessage(e))); }, []);
  useEffect(() => {
    if (!id) return;
    reportApi.myDetail(Number(id)).then((d) => {
      const x = d.details;
      setForm({
        title: x.title, description: x.description, categoryId: x.categoryId,
        subCategoryId: x.subCategoryId ?? null, type: x.type,
        incidentAt: fromLocalInput(toLocalInput(x.incidentAt)), location: x.location,
        brand: x.brand ?? '', color: x.color ?? '', model: x.model ?? '',
        distinguishingFeatures: x.distinguishingFeatures ?? '', institutionId: x.institutionId ?? null,
        handoverMode: x.handoverMode ?? null, dropOffPlace: d.dropOffPlace ?? '', ownerQuestion: x.ownerQuestion ?? '',
        noValuables: x.handoverMode === 'IN_PERSON',
      });
      setHadPlan(Boolean(x.handoverMode));
    }).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [id]);

  const selectedCategory = categories.find((c) => c.id === Number(form.categoryId));
  const selectedSubCategory = selectedCategory?.children.find((c) => c.id === form.subCategoryId);
  const restricted = cannotHandOver(selectedCategory?.name, selectedSubCategory?.name);
  // Kurumlu ilanda teslimi kurum yapar; düzenlemede yalnızca baştan seçilmiş yol değiştirilebilir.
  const planned = form.type === 'FOUND' && !form.institutionId && (editing ? hadPlan : Boolean(allowance?.directHandover));
  const titleLength = form.title.trim().length;
  const descriptionLength = form.description.trim().length;
  const update = (patch: Partial<ReportPayload>) => setForm((f) => ({ ...f, ...patch }));

  const goTo = (next: number) => {
    setReached((r) => Math.max(r, next));
    const query = new URLSearchParams(params);
    query.set('adim', String(next));
    setParams(query);
  };

  const validate = () => {
    const errs: Record<string, string> = {};
    if (!form.title.trim()) errs.title = 'Başlık zorunludur.';
    else if (form.title.length > 200) errs.title = 'Başlık en fazla 200 karakter olabilir.';
    if (!form.description.trim()) errs.description = 'Açıklama zorunludur.';
    if (!form.categoryId) errs.categoryId = 'Kategori seçin.';
    if (!form.location.trim()) errs.location = 'Konum zorunludur.';
    if (!form.incidentAt || Number.isNaN(new Date(form.incidentAt).getTime())) errs.incidentAt = 'Geçerli bir tarih girin.';
    else if (new Date(form.incidentAt).getTime() > Date.now() + 5 * 60000) errs.incidentAt = 'Olay tarihi gelecekte olamaz (5 dk tolerans).';
    if (planned) Object.assign(errs, handoverErrors(form, restricted));
    if (files.length > 0 && !filesSafe) errs.files = FILE_SAFETY_ERROR;
    return errs;
  };

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (saving) return;
    setError('');
    const errs = validate();
    const wizardStep = editing ? STEPS.length : step;
    const blocking = Object.fromEntries(Object.entries(errs).filter(([field]) => FIELD_STEP[field] <= wizardStep));
    setFieldErrors(blocking);
    if (Object.keys(blocking).length) {
      const first = Math.min(...Object.keys(blocking).map((field) => FIELD_STEP[field]));
      if (!editing && first !== step) goTo(first);
      return;
    }
    if (!editing && step < STEPS.length) { goTo(step + 1); return; }
    setSaving(true);
    try {
      const payload: ReportPayload = {
        ...form,
        incidentAt: new Date(form.incidentAt).toISOString(),
        brand: form.brand?.trim() || null,
        color: form.color?.trim() || null,
        model: form.model?.trim() || null,
        distinguishingFeatures: form.distinguishingFeatures?.trim() || null,
        subCategoryId: form.subCategoryId || null,
        institutionId: editing ? undefined : (form.institutionId || null),
        handoverMode: planned ? form.handoverMode : null,
        dropOffPlace: planned && form.handoverMode === 'SECURITY_DESK' ? form.dropOffPlace?.trim() : null,
        ownerQuestion: planned ? form.ownerQuestion?.trim() : null,
        noValuables: planned && form.handoverMode === 'IN_PERSON' ? form.noValuables : null,
      };
      const report = editing ? await reportApi.update(Number(id), payload) : await reportApi.create(payload);
      // İlan bu noktada kayıtlıdır: fotoğraf hatası formda kalıp ikinci kez ilan oluşturulmasına yol açmamalı.
      const failed: string[] = [];
      for (const file of files) {
        try { await reportApi.uploadPhoto(report.id, file); } catch (e) { failed.push(`${file.name}: ${errorMessage(e)}`); }
      }
      navigate(`/panel/ilanlarim/${report.id}`, failed.length
        ? { state: { notice: `İlanınız kaydedildi ancak ${failed.length} fotoğraf yüklenemedi (${failed.join(' ')}) Aşağıdaki "Fotoğraf Ekle" düğmesiyle tekrar deneyebilirsiniz.` } }
        : undefined);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setSaving(false);
    }
  };

  if (allowance?.emailVerificationNeeded || allowance?.nextAt) {
    return (
      <div className="mx-auto max-w-3xl animate-rise">
        <PageHeader eyebrow="Yeni İlan" title={allowance.emailVerificationNeeded ? 'Önce e-postanızı doğrulayın' : 'Bugünkü ilan sınırına ulaştınız'} />
        {allowance.emailVerificationNeeded
          ? <><p className="mb-5 text-ink-600">Yalan ilanları önlemek için ilan vermeden önce e-posta adresinizi bir kez doğrulamanız gerekiyor.</p><VerifyEmailNotice /></>
          : <p className="card p-6 text-ink-600">Bir kişi 24 saatte en fazla {allowance.dailyLimit} ilan verebilir. Yeni ilanı {formatDate(allowance.nextAt)} sonrasında verebilirsiniz. Mevcut ilanlarınızı <Link className="link underline" to="/panel/ilanlarim">İlanlarım</Link> sayfasından düzenleyebilirsiniz.</p>}
      </div>
    );
  }

  const visible = (n: number) => editing || step === n;
  const lost = form.type === 'LOST';
  const institutionName = institutions.find((i) => i.id === form.institutionId)?.name;
  const subCategoryName = selectedSubCategory?.name;

  if (loading) return <Spinner />;
  return (
    <div className="mx-auto max-w-3xl animate-rise">
      <PageHeader
        eyebrow={editing ? 'İlan Düzenle' : 'Yeni İlan'}
        title={editing ? 'İlanı düzenle' : lost ? 'Kayıp ilanı oluştur' : 'Buluntu ilanı oluştur'}
        description={editing ? 'İlanınız temel doğrulamadan geçerse yayınlanır; şüpheli görülen ilanlar yönetici incelemesine düşer.' : undefined}
      />
      {!editing && (
        <ol className="mb-5 grid grid-cols-4 items-start gap-2" aria-label="İlan adımları">
          {STEPS.map((label, i) => {
            const n = i + 1;
            const done = n < step;
            return (
              <li key={label} aria-current={n === step ? 'step' : undefined}>
                <button type="button" className="group block w-full text-left disabled:cursor-default" disabled={!done} onClick={() => goTo(n)}>
                  <span className={`block h-1.5 rounded-full transition-colors duration-300 ${n <= step ? 'bg-brand-600' : 'bg-ink-100'}`} />
                  <span className={`mt-2 flex items-center gap-1 text-xs font-semibold ${n === step ? 'text-ink-900' : done ? 'text-brand-700 group-hover:underline' : 'text-ink-400'}`}>{done && <Check className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />}<span className={n === step ? '' : 'sr-only sm:not-sr-only'}>{label}</span></span>
                </button>
              </li>
            );
          })}
        </ol>
      )}
      <form className="card p-6 sm:p-8" onSubmit={submit} noValidate>
        {error && <div className="mb-5"><ErrorBox message={error} /></div>}
        {!editing && (
          <h2 ref={stepHeading} tabIndex={-1} className="mb-5 font-display text-2xl font-semibold outline-none focus-visible:ring-0 focus-visible:ring-offset-0">
            <span className="sr-only">Adım {step} / {STEPS.length}: </span>
            {[lost ? 'Ne kaybettiniz?' : 'Ne buldunuz?', lost ? 'Nerede ve ne zaman kaybettiniz?' : 'Nerede ve ne zaman buldunuz?', 'Eşyayı biraz anlatın', 'Her şey doğru mu?'][step - 1]}
          </h2>
        )}

        <div className="space-y-5" hidden={!visible(1)}>
          <fieldset>
            <legend className="label">İlan türü</legend>
            <div className="grid gap-3 sm:grid-cols-2">
              {([['LOST', 'Eşyamı kaybettim', Search], ['FOUND', 'Bir eşya buldum', PackageSearch]] as const).map(([value, label, Icon]) => (
                <label key={value} className={`flex cursor-pointer items-center gap-3 rounded-xl border px-4 py-3.5 text-sm font-semibold transition focus-within:ring-4 focus-within:ring-brand-100 ${form.type === value ? 'border-brand-600 bg-brand-50 text-brand-900' : 'border-ink-200 bg-white text-ink-700 hover:bg-ink-50'}`}>
                  <input type="radio" name="type" value={value} checked={form.type === value} onChange={() => update({ type: value })} className="h-4 w-4 accent-brand-700" />
                  <Icon className="h-4 w-4" aria-hidden="true" />{label}
                </label>
              ))}
            </div>
          </fieldset>
          <Field label="Başlık" error={fieldErrors.title}>
            <input className="input" maxLength={200} placeholder={lost ? 'Örn. Siyah deri cüzdan' : 'Örn. Siyah cüzdan bulundu'} value={form.title} onChange={(e) => update({ title: e.target.value })} />
            {titleLength > 0 && titleLength < MIN_TITLE && <span className="mt-1 block text-xs text-amber-700">En az {MIN_TITLE} karakter yazın; daha kısa başlıklar yönetici incelemesine düşer.</span>}
          </Field>
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Kategori" error={fieldErrors.categoryId}>
              <select className="input" value={form.categoryId || ''} onChange={(e) => update({ categoryId: Number(e.target.value), subCategoryId: null })}>
                <option value="">Seçiniz</option>
                {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
              </select>
            </Field>
            {Boolean(selectedCategory?.children.length) && (
              <Field label="Alt kategori">
                <select className="input" value={form.subCategoryId ?? ''} onChange={(e) => update({ subCategoryId: e.target.value ? Number(e.target.value) : null })}>
                  <option value="">Seçmek istemiyorum</option>
                  {selectedCategory!.children.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              </Field>
            )}
          </div>
          <div className="grid gap-4 sm:grid-cols-3">
            <Field label="Marka"><input className="input" maxLength={100} value={form.brand ?? ''} onChange={(e) => update({ brand: e.target.value })} /></Field>
            <Field label="Renk"><input className="input" maxLength={100} value={form.color ?? ''} onChange={(e) => update({ color: e.target.value })} /></Field>
            <Field label="Model"><input className="input" maxLength={100} value={form.model ?? ''} onChange={(e) => update({ model: e.target.value })} /></Field>
          </div>
          <p className="text-xs text-ink-500">Marka, renk ve modeli bilmiyorsanız boş bırakın.</p>
        </div>

        <div className={`space-y-5 ${editing ? 'mt-5' : ''}`} hidden={!visible(2)}>
          {!editing && institutions.length > 0 && (
            <Field label="Kurum">
              <select className="input" value={form.institutionId ?? ''} onChange={(e) => update({ institutionId: e.target.value ? Number(e.target.value) : null })}>
                <option value="">Kurum dışında / listede yok</option>
                {institutions.map((i) => <option key={i.id} value={i.id}>{i.name}</option>)}
              </select>
            </Field>
          )}
          <div>
            <Field label="Konum" error={fieldErrors.location}>
              <input className="input" maxLength={255} placeholder="Örn. Merkez Kütüphane, 2. kat" value={form.location} onChange={(e) => update({ location: e.target.value })} />
            </Field>
            <p className="mt-1.5 text-xs text-ink-500">Konum herkese görünür. Ev adresi, telefon veya kimlik bilgisi yazmayın.</p>
          </div>
          <Field label="Olay tarihi" error={fieldErrors.incidentAt}>
            <input className="input" type="datetime-local" value={toLocalInput(form.incidentAt)} onChange={(e) => update({ incidentAt: fromLocalInput(e.target.value) })} />
            {!editing && <span className="mt-1 block text-xs text-ink-500">Tam saati bilmiyorsanız yaklaşık yazın.</span>}
          </Field>
          {planned && <HandoverPlanFields form={form} update={update} restricted={restricted} errors={fieldErrors} />}
        </div>

        <div className={`space-y-5 ${editing ? 'mt-5' : ''}`} hidden={!visible(3)}>
          <Field label="Açıklama" error={fieldErrors.description}>
            <textarea className="input min-h-32" maxLength={5000} value={form.description} onChange={(e) => update({ description: e.target.value })} />
            {descriptionLength < MIN_DESCRIPTION
              ? <span className="mt-1 block text-xs text-amber-700">En az {MIN_DESCRIPTION} karakter yazın ({descriptionLength}/{MIN_DESCRIPTION}); daha kısa açıklamalar yönetici incelemesine düşer.</span>
              : <span className="mt-1 block text-xs text-ink-500">Açıklama herkese görünür; telefon, e-posta ve kimlik numarası yazmayın. Yalnızca gerçek sahibinin bilebileceği ayrıntıları buraya değil, aşağıdaki gizli alana yazın.</span>}
          </Field>
          <Field label="Ayırt edici özellikler (gizli)">
            <textarea className="input min-h-24" maxLength={2000} value={form.distinguishingFeatures ?? ''} onChange={(e) => update({ distinguishingFeatures: e.target.value })} />
            <span className="mt-1 block text-xs text-ink-500">Çizik, etiket, içindeki eşya gibi ayrıntılar. Yalnızca siz ve yetkili yönetici görür; eşleştirme ve sahiplik doğrulamasında kullanılır.</span>
          </Field>
          {!editing && (
            <Field label="Fotoğraflar (JPEG/PNG/WEBP, en fazla 5MB)">
              <input className="input" type="file" accept="image/jpeg,image/png,image/webp" multiple onChange={(e) => { setFiles(Array.from(e.target.files ?? [])); setFilesSafe(false); }} />
              <span className="mt-1 block text-xs text-ink-500">Yayımlanan ilanın fotoğrafları herkese görünür. Kimlik veya kart fotoğrafında ad, numara ve yüzü kapatın. Gizli tutmak istediğiniz ayrıntıyı veya kişisel bilgileri göstermeyin.</span>
            </Field>
          )}
          {files.length > 0 && <PhotoPicks files={files} onRemove={(index) => setFiles((list) => list.filter((_, i) => i !== index))} />}
          {files.length > 0 && <div><FileSafetyCheck checked={filesSafe} onChange={setFilesSafe} />{fieldErrors.files && !filesSafe && <p role="alert" className="mt-1 text-xs font-medium text-red-600">{fieldErrors.files}</p>}</div>}
        </div>

        {!editing && step === 4 && (
          <div className="space-y-4">
            <SummaryGroup title="Eşya" onEdit={() => goTo(1)} rows={[['İlan türü', lost ? 'Eşyamı kaybettim' : 'Bir eşya buldum'], ['Başlık', form.title], ['Kategori', [selectedCategory?.name, subCategoryName].filter(Boolean).join(' / ')], ['Marka', form.brand], ['Renk', form.color], ['Model', form.model]]} />
            <SummaryGroup title="Yer ve zaman" onEdit={() => goTo(2)} rows={[['Kurum', institutionName], ['Konum', form.location], ['Tarih', formatDate(form.incidentAt)], ...(planned ? [['Eşya nerede', form.handoverMode && handoverModeLabel[form.handoverMode]], ['Bırakılan yer (gizli)', form.handoverMode === 'SECURITY_DESK' ? form.dropOffPlace : null], ['Sorunuz', form.ownerQuestion]] as [string, string | null | undefined][] : [])]} />
            <SummaryGroup title="Ayrıntı ve fotoğraf" onEdit={() => goTo(3)} rows={[['Açıklama', form.description], ['Gizli özellikler', form.distinguishingFeatures], ['Fotoğraf', files.length ? `${files.length} fotoğraf` : 'Fotoğraf eklenmedi']]} />
            <p className="rounded-xl bg-brand-50 px-4 py-3 text-sm leading-relaxed text-brand-900">“Gizli” yazanlar dışındaki her şey herkese görünür. İlanınız hemen yayınlanır; şüpheli görülürse önce yetkili inceler.</p>
          </div>
        )}

        <div className="mt-7 flex flex-wrap items-center gap-3 border-t border-ink-100 pt-6">
          {!editing && step > 1 && <button type="button" className="btn-outline" onClick={() => goTo(step - 1)}><ChevronLeft className="h-4 w-4" />Geri</button>}
          {/* Çift tıklamanın ikinci tıkı, yerine gelen düğmeye basıp adım atlatmasın veya ilanı göndermesin. */}
          <button key={step} type="submit" className="btn-primary" disabled={saving} onClick={(e) => { if (e.detail > 1) e.preventDefault(); }}>
            {!editing && step < STEPS.length ? <>Devam<ArrowRight className="h-4 w-4" /></> : <><Upload className="h-4 w-4" />{saving ? 'Kaydediliyor…' : editing ? 'Güncelle' : 'İlanı Oluştur'}</>}
          </button>
          <Link to="/panel/ilanlarim" className="btn-ghost ml-auto">Vazgeç</Link>
        </div>
      </form>
    </div>
  );
}
