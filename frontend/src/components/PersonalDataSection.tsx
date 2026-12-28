import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Download, Trash2 } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';
import { useToast } from '../contexts/ToastContext';
import { errorMessage } from '../services/api';
import { privacyApi } from '../services/endpoints';
import { ErrorBox, Field } from './ui';

/** Profil sayfasındaki veri indirme, KVKK başvurusu ve hesap silme bölümü. */
export default function PersonalDataSection() {
  const { logout, canManage } = useAuth();
  const { toast } = useToast();
  const navigate = useNavigate();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [deleting, setDeleting] = useState(false);
  const [password, setPassword] = useState('');
  const [deleteError, setDeleteError] = useState('');

  const download = async () => {
    setBusy(true); setError('');
    try {
      const url = URL.createObjectURL(new Blob([JSON.stringify(await privacyApi.exportData(), null, 2)], { type: 'application/json' }));
      const link = document.createElement('a');
      link.href = url; link.download = 'fynora-verilerim.json'; link.click();
      URL.revokeObjectURL(url);
    } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  const remove = async (event: FormEvent) => {
    event.preventDefault();
    if (!password) { setDeleteError('Şifrenizi yazın.'); return; }
    setBusy(true); setDeleteError('');
    try { await privacyApi.deleteAccount(password); logout(); toast('Hesabınız ve kişisel verileriniz silindi.'); navigate('/', { replace: true }); } catch (e) { setDeleteError(errorMessage(e)); setBusy(false); }
  };

  return (<div className="mx-auto max-w-xl">
    <section className="card mt-6 space-y-4 p-6">
      <h2 className="font-display text-lg font-semibold">Kişisel verileriniz</h2>
      <p className="text-sm leading-relaxed text-ink-600">Hesabınız, ilanlarınız, talepleriniz ve bildirimlerinizin dökümünü indirebilir veya verilerinizle ilgili başvuru yapabilirsiniz.</p>
      <div className="flex flex-wrap gap-2">
        <button type="button" className="btn-outline" disabled={busy} onClick={() => void download()}><Download className="h-4 w-4" />Verilerimi İndir</button>
        <Link className="btn-outline" to="/panel/kvkk">KVKK Başvurularım</Link>
        <Link className="btn-outline" to="/kvkk">Aydınlatma Metni</Link>
      </div>
      {error && <ErrorBox message={error} />}
    </section>
    <section className="card mt-6 space-y-4 border-red-100 p-6">
      <h2 className="font-display text-lg font-semibold">Hesabı sil</h2>
      {canManage ? <p className="text-sm leading-relaxed text-ink-600">Yönetici hesabı buradan silinemez; önce yöneticilik görevinin devredilmesi gerekir.</p> : <>
        <p className="text-sm leading-relaxed text-ink-600">Profiliniz, ilanlarınız, fotoğraflarınız, talepleriniz ve bildirimleriniz kalıcı olarak silinir; geri alınamaz. Teslim aldığınız bir eşya varsa yalnızca teslim kaydı ve adınız, olası bir anlaşmazlık için erişime kapalı saklanır.</p>
        {!deleting ? <button type="button" className="btn-outline text-red-700" onClick={() => setDeleting(true)}><Trash2 className="h-4 w-4" />Hesabımı Sil</button> : (
          <form className="space-y-4" onSubmit={remove}>
            <Field label="Onaylamak için şifrenizi yazın"><input className="input" type="password" autoComplete="current-password" maxLength={72} value={password} onChange={(e) => setPassword(e.target.value)} /></Field>
            {deleteError && <ErrorBox message={deleteError} />}
            <div className="flex flex-wrap gap-2"><button className="btn-primary bg-red-700 hover:bg-red-800" disabled={busy}>Kalıcı Olarak Sil</button><button type="button" className="btn-outline" disabled={busy} onClick={() => { setDeleting(false); setPassword(''); setDeleteError(''); }}>Vazgeç</button></div>
          </form>
        )}
      </>}
    </section>
  </div>);
}
