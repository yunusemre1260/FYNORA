import { askConfirm } from '../components/ConfirmDialog';
import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Building2, Pencil, Plus, UserPlus, XCircle } from 'lucide-react';
import { institutionApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { AdminInstitution } from '../types/api';
import { EmptyState, ErrorBox, Field, PageHeader, Spinner } from '../components/ui';

const emptyForm = { name: '', code: '', contactEmail: '', address: '' };

export default function AdminInstitutionsPage() {
  const [items, setItems] = useState<AdminInstitution[] | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState(emptyForm);
  const [emails, setEmails] = useState<Record<number, string>>({});

  const load = useCallback(() => institutionApi.adminList().then(setItems).catch((e) => setError(errorMessage(e))), []);
  useEffect(() => { load(); }, [load]);

  const run = async (action: () => Promise<unknown>): Promise<boolean> => {
    setBusy(true); setError('');
    try { await action(); await load(); return true; } catch (e) { setError(errorMessage(e)); return false; } finally { setBusy(false); }
  };
  const resetForm = () => { setEditingId(null); setForm(emptyForm); };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!form.name.trim() || !form.code.trim()) { setError('Kurum adı ve kodu zorunludur.'); return; }
    const body = { name: form.name.trim(), code: form.code.trim(), contactEmail: form.contactEmail.trim() || null, address: form.address.trim() || null };
    if (await run(() => (editingId ? institutionApi.update(editingId, body) : institutionApi.create(body)))) resetForm();
  };
  const assign = async (event: FormEvent, id: number) => {
    event.preventDefault();
    const email = (emails[id] ?? '').trim();
    if (!email) { setError('Yönetici yapılacak kişinin e-postasını yazın.'); return; }
    if (await run(() => institutionApi.assignManager(id, email))) setEmails((current) => ({ ...current, [id]: '' }));
  };

  return (
    <div className="animate-rise">
      <PageHeader eyebrow="Kurum Yönetimi" title="Kurumlar" description="Kurum ekleyin ve her kuruma yönetici atayın. Yöneticiler yalnızca kendi kurumlarının ilan ve taleplerini görür." />
      {error && <div className="mb-4"><ErrorBox message={error} /></div>}
      <div className="grid gap-6 lg:grid-cols-3">
        <form className="card h-fit space-y-4 p-6" onSubmit={submit}>
          <h2 className="flex items-center gap-2 font-display text-lg font-semibold"><Plus className="h-4 w-4" />{editingId ? 'Kurumu düzenle' : 'Yeni kurum'}</h2>
          <Field label="Kurum adı"><input className="input" maxLength={200} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></Field>
          <Field label="Kısa kod (ör. tarsus)"><input className="input" maxLength={50} value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} /></Field>
          <Field label="İletişim e-postası (isteğe bağlı)"><input className="input" type="email" maxLength={255} value={form.contactEmail} onChange={(e) => setForm({ ...form, contactEmail: e.target.value })} /></Field>
          <Field label="Teslim noktası ve saatleri (isteğe bağlı)"><textarea className="input min-h-20" maxLength={500} placeholder="Ör. Güvenlik ofisi, hafta içi 09:00-17:00" value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} /></Field>
          <button className="btn-primary w-full" disabled={busy}>{editingId ? 'Kaydet' : 'Kurum Oluştur'}</button>
          {editingId && <button type="button" className="btn-outline w-full" onClick={resetForm}>Vazgeç</button>}
        </form>
        <div className="space-y-4 lg:col-span-2">
          {!items ? (!error && <Spinner />) : items.length === 0 ? <EmptyState title="Henüz kurum yok" hint="Soldaki formdan ilk kurumu ekleyin." /> : items.map((item) => (
            <section key={item.id} className="card space-y-4 p-6">
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div className="min-w-0">
                  <h2 className="flex items-center gap-2 font-display text-xl font-semibold"><Building2 className="h-5 w-5 shrink-0 text-brand-600" />{item.name}</h2>
                  <p className="mt-1 text-xs text-ink-400">{item.code}{item.contactEmail ? ` · ${item.contactEmail}` : ''}</p>
                  <p className="mt-1 text-xs text-ink-500">{item.address ? `Teslim noktası: ${item.address}` : 'Teslim noktası henüz yazılmadı; onaylanan kişiler nereye geleceğini göremez.'}</p>
                </div>
                <div className="flex flex-wrap gap-2">
                  <button className={`badge ${item.active ? 'bg-brand-100 text-brand-900' : 'bg-ink-100 text-ink-600'}`} title="Durumu değiştir" disabled={busy} onClick={() => run(() => institutionApi.setStatus(item.id, !item.active))}>{item.active ? 'Aktif' : 'Pasif'}</button>
                  <button className="btn-outline px-3 py-1.5" disabled={busy} onClick={() => { setEditingId(item.id); setForm({ name: item.name, code: item.code, contactEmail: item.contactEmail ?? '', address: item.address ?? '' }); }}><Pencil className="h-3.5 w-3.5" />Düzenle</button>
                </div>
              </div>
              <div>
                <h3 className="text-sm font-bold">Yöneticiler</h3>
                {item.managers.length === 0 ? <p className="mt-2 text-sm text-ink-400">Henüz yönetici yok. Bu kurumun kayıtlarını şimdilik yalnızca süper yönetici inceleyebilir.</p> : (
                  <ul className="mt-2 space-y-2">
                    {item.managers.map((m) => (
                      <li key={m.userId} className="flex items-center justify-between gap-3 rounded-xl border border-ink-100 px-3 py-2">
                        <span className="min-w-0 text-sm"><b>{m.fullName}</b> <span className="break-all text-ink-400">{m.email}</span></span>
                        <button className="flex shrink-0 items-center gap-1 text-xs font-semibold text-red-600" disabled={busy} onClick={async () => { if (await askConfirm(`${m.fullName} artık bu kurumu yönetemeyecek. Emin misiniz?`)) run(() => institutionApi.removeManager(item.id, m.userId)); }}><XCircle className="h-3.5 w-3.5" />Kaldır</button>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
              <form className="flex flex-col gap-2 sm:flex-row" onSubmit={(e) => assign(e, item.id)}>
                <input className="input" type="email" aria-label={`${item.name} için yönetici e-postası`} placeholder="Kayıtlı kullanıcının e-postası" value={emails[item.id] ?? ''} onChange={(e) => setEmails({ ...emails, [item.id]: e.target.value })} />
                <button className="btn-primary shrink-0" disabled={busy}><UserPlus className="h-4 w-4" />Yönetici Ata</button>
              </form>
            </section>
          ))}
        </div>
      </div>
    </div>
  );
}
