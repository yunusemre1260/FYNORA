import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Upload } from 'lucide-react';
import { categoryApi, institutionApi, reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { Category, InstitutionOption, ReportPayload } from '../types/api';
import { fromLocalInput, toLocalInput } from '../utils/format';
import { ErrorBox, Field, FILE_SAFETY_ERROR, FileSafetyCheck, PageHeader, Spinner } from '../components/ui';

/** Backend'deki otomatik ön inceleme kurallarıyla aynı eşikler (ReportModerationService). */
const MIN_TITLE = 5;
const MIN_DESCRIPTION = 20;

export default function ReportFormPage() {
  const { id } = useParams();
  const editing = Boolean(id);
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const [categories, setCategories] = useState<Category[]>([]);
  const [institutions, setInstitutions] = useState<InstitutionOption[]>([]);
  const [files, setFiles] = useState<File[]>([]);
  const [filesSafe, setFilesSafe] = useState(false);
  const [form, setForm] = useState<ReportPayload>({
    title: '', description: '', categoryId: 0, subCategoryId: null,
    type: params.get('type') === 'FOUND' ? 'FOUND' : 'LOST',
    incidentAt: fromLocalInput(toLocalInput()), location: '',
    brand: '', color: '', model: '', distinguishingFeatures: '', institutionId: null,
  });
  const [loading, setLoading] = useState(editing);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  useEffect(() => { if (!editing) institutionApi.list().then((list) => {
    setInstitutions(list);
    // Afişteki QR kod kurumu adreste taşır.
    const preset = list.find((i) => String(i.id) === params.get('kurum'));
    if (preset) setForm((f) => ({ ...f, institutionId: f.institutionId ?? preset.id }));
  }).catch((e) => setError(errorMessage(e))); }, [editing, params]);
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
      });
    }).catch((e) => setError(errorMessage(e))).finally(() => setLoading(false));
  }, [id]);

  const selectedCategory = categories.find((c) => c.id === Number(form.categoryId));
  const titleLength = form.title.trim().length;
  const descriptionLength = form.description.trim().length;
  const update = (patch: Partial<ReportPayload>) => setForm((f) => ({ ...f, ...patch }));

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    setError('');
    setFieldErrors({});
    const errs: Record<string, string> = {};
    if (!form.title.trim()) errs.title = 'Başlık zorunludur.';
    else if (form.title.length > 200) errs.title = 'Başlık en fazla 200 karakter olabilir.';
    if (!form.description.trim()) errs.description = 'Açıklama zorunludur.';
    if (!form.categoryId) errs.categoryId = 'Kategori seçin.';
    if (!form.location.trim()) errs.location = 'Konum zorunludur.';
    if (!form.incidentAt || Number.isNaN(new Date(form.incidentAt).getTime())) errs.incidentAt = 'Geçerli bir tarih girin.';
    else if (new Date(form.incidentAt).getTime() > Date.now() + 5 * 60000) errs.incidentAt = 'Olay tarihi gelecekte olamaz (5 dk tolerans).';
    if (files.length > 0 && !filesSafe) errs.files = FILE_SAFETY_ERROR;
    if (Object.keys(errs).length) { setFieldErrors(errs); return; }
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

  if (loading) return <Spinner />;
  return (
    <div className="mx-auto max-w-3xl animate-rise">
      <PageHeader
        eyebrow={editing ? 'İlan Düzenle' : 'Yeni İlan'}
        title={editing ? 'İlanı düzenle' : form.type === 'LOST' ? 'Kayıp ilanı oluştur' : 'Buluntu ilanı oluştur'}
        description="İlanınız temel doğrulamadan geçerse yayınlanır; şüpheli görülen ilanlar yönetici incelemesine düşer."
      />
      <form className="card space-y-5 p-6 sm:p-8" onSubmit={submit}>
        {error && <ErrorBox message={error} />}
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="İlan türü">
            <select className="input" value={form.type} onChange={(e) => update({ type: e.target.value as ReportPayload['type'] })}>
              <option value="LOST">Kayıp (ben kaybettim)</option>
              <option value="FOUND">Buluntu (ben buldum)</option>
            </select>
          </Field>
          <Field label="Olay tarihi" error={fieldErrors.incidentAt}>
            <input className="input" type="datetime-local" value={toLocalInput(form.incidentAt)} onChange={(e) => update({ incidentAt: fromLocalInput(e.target.value) })} />
          </Field>
        </div>
        <Field label="Başlık" error={fieldErrors.title}>
          <input className="input" maxLength={200} value={form.title} onChange={(e) => update({ title: e.target.value })} />
          {titleLength > 0 && titleLength < MIN_TITLE && <span className="mt-1 block text-xs text-amber-700">En az {MIN_TITLE} karakter yazın; daha kısa başlıklar yönetici incelemesine düşer.</span>}
        </Field>
        <Field label="Açıklama" error={fieldErrors.description}>
          <textarea className="input min-h-32" maxLength={5000} value={form.description} onChange={(e) => update({ description: e.target.value })} />
          {descriptionLength < MIN_DESCRIPTION
            ? <span className="mt-1 block text-xs text-amber-700">En az {MIN_DESCRIPTION} karakter yazın ({descriptionLength}/{MIN_DESCRIPTION}); daha kısa açıklamalar yönetici incelemesine düşer.</span>
            : <span className="mt-1 block text-xs text-ink-400">Açıklama herkese görünür; telefon, e-posta ve kimlik numarası yazmayın. Yalnızca gerçek sahibinin bilebileceği ayrıntıları buraya değil, aşağıdaki gizli alana yazın.</span>}
        </Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Kategori" error={fieldErrors.categoryId}>
            <select className="input" value={form.categoryId || ''} onChange={(e) => update({ categoryId: Number(e.target.value), subCategoryId: null })}>
              <option value="">Seçiniz</option>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </Field>
          <Field label="Alt kategori">
            <select className="input" value={form.subCategoryId ?? ''} onChange={(e) => update({ subCategoryId: e.target.value ? Number(e.target.value) : null })} disabled={!selectedCategory?.children.length}>
              <option value="">Yok</option>
              {(selectedCategory?.children ?? []).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </Field>
        </div>
        {!editing && institutions.length > 0 && (
          <Field label="Kurum">
            <select className="input" value={form.institutionId ?? ''} onChange={(e) => update({ institutionId: e.target.value ? Number(e.target.value) : null })}>
              <option value="">Kurum dışında / listede yok</option>
              {institutions.map((i) => <option key={i.id} value={i.id}>{i.name}</option>)}
            </select>
          </Field>
        )}
        <Field label="Konum" error={fieldErrors.location}>
          <input className="input" maxLength={255} value={form.location} onChange={(e) => update({ location: e.target.value })} />
        </Field>
        <p className="-mt-2 text-xs text-ink-400">Konum, marka, renk ve model herkese görünür. Ev adresi, telefon veya kimlik bilgisi yazmayın.</p>
        <div className="grid gap-4 sm:grid-cols-3">
          <Field label="Marka"><input className="input" maxLength={100} value={form.brand ?? ''} onChange={(e) => update({ brand: e.target.value })} /></Field>
          <Field label="Renk"><input className="input" maxLength={100} value={form.color ?? ''} onChange={(e) => update({ color: e.target.value })} /></Field>
          <Field label="Model"><input className="input" maxLength={100} value={form.model ?? ''} onChange={(e) => update({ model: e.target.value })} /></Field>
        </div>
        <Field label="Ayırt edici özellikler (gizli)">
          <textarea className="input min-h-24" maxLength={2000} value={form.distinguishingFeatures ?? ''} onChange={(e) => update({ distinguishingFeatures: e.target.value })} />
          <span className="mt-1 block text-xs text-ink-400">Çizik, etiket, içindeki eşya gibi ayrıntılar. Yalnızca siz ve yetkili yönetici görür; eşleştirme ve sahiplik doğrulamasında kullanılır.</span>
        </Field>
        {!editing && (
          <Field label="Fotoğraflar (JPEG/PNG/WEBP, en fazla 5MB)">
            <input className="input" type="file" accept="image/jpeg,image/png,image/webp" multiple onChange={(e) => { setFiles(Array.from(e.target.files ?? [])); setFilesSafe(false); }} />
            <span className="mt-1 block text-xs text-ink-400">Yayımlanan ilanın fotoğrafları herkese görünür. Kimlik veya kart fotoğrafında ad, numara ve yüzü kapatın. Gizli tutmak istediğiniz ayrıntıyı veya kişisel bilgileri göstermeyin.</span>
          </Field>
        )}
        {files.length > 0 && <div><FileSafetyCheck checked={filesSafe} onChange={setFilesSafe} />{fieldErrors.files && !filesSafe && <p role="alert" className="mt-1 text-xs font-medium text-red-600">{fieldErrors.files}</p>}</div>}
        <div className="flex flex-wrap gap-3">
          <button className="btn-primary" disabled={saving}>
            <Upload className="h-4 w-4" />{saving ? 'Kaydediliyor…' : editing ? 'Güncelle' : 'İlanı Oluştur'}
          </button>
          <Link to="/panel/ilanlarim" className="btn-outline">Vazgeç</Link>
        </div>
      </form>
    </div>
  );
}
