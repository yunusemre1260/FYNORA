import { useState, type FormEvent } from 'react';
import { useAuth } from '../contexts/AuthContext';
import { useToast } from '../contexts/ToastContext';
import { profileApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import { ErrorBox, Field, PageHeader } from '../components/ui';

export default function ProfilePage() {
  const { session, updateName, login, logout } = useAuth();
  const { toast } = useToast();
  const [name, setName] = useState(session?.user.fullName ?? '');
  const [passwords, setPasswords] = useState({ current: '', next: '', repeat: '' });
  const [nameError, setNameError] = useState('');
  const [passwordError, setPasswordError] = useState('');
  const [busy, setBusy] = useState(false);

  const saveName = async (event: FormEvent) => {
    event.preventDefault();
    if (name.trim().length < 2) { setNameError('Ad soyad en az 2 karakter olmalı.'); return; }
    setBusy(true); setNameError('');
    try { updateName((await profileApi.update(name.trim())).fullName); toast('Adınız güncellendi.'); } catch (e) { setNameError(errorMessage(e)); } finally { setBusy(false); }
  };
  const savePassword = async (event: FormEvent) => {
    event.preventDefault();
    if (!passwords.current) { setPasswordError('Mevcut şifrenizi yazın.'); return; }
    if (passwords.next.length < 8) { setPasswordError('Yeni şifre en az 8 karakter olmalı.'); return; }
    if (passwords.next !== passwords.repeat) { setPasswordError('Yeni şifreler birbiriyle aynı değil.'); return; }
    setBusy(true); setPasswordError('');
    try { await profileApi.changePassword(passwords.current, passwords.next); setPasswords({ current: '', next: '', repeat: '' }); 
      // Sunucu eski oturumları kapatır; bu sekme yeni şifreyle açık kalır.
      try { await login(session?.user.email ?? '', passwords.next); toast('Şifreniz değiştirildi. Diğer oturumlar kapatıldı.'); } catch { toast('Şifreniz değiştirildi. Yeniden giriş yapın.'); logout(); }
    } catch (e) { setPasswordError(errorMessage(e)); } finally { setBusy(false); }
  };
  const role = session?.user.role === 'SUPER_ADMIN' ? 'Süper yönetici' : session?.user.institutionManager ? 'Kurum yöneticisi' : 'Kullanıcı';

  return (
    <div className="mx-auto max-w-xl animate-rise">
      <PageHeader eyebrow="Profil" title="Hesabınız" description={`${session?.user.email ?? ''} · ${role}`} />
      <form className="card space-y-4 p-6" onSubmit={saveName}>
        <h2 className="font-display text-lg font-semibold">Ad soyad</h2>
        <Field label="Görünen ad"><input className="input" autoComplete="name" maxLength={150} value={name} onChange={(e) => setName(e.target.value)} /></Field>
        {nameError && <ErrorBox message={nameError} />}
        <button className="btn-primary" disabled={busy}>Kaydet</button>
      </form>
      <form className="card mt-6 space-y-4 p-6" onSubmit={savePassword}>
        <h2 className="font-display text-lg font-semibold">Şifre değiştir</h2>
        <input type="hidden" autoComplete="username" value={session?.user.email ?? ''} readOnly />
        <Field label="Mevcut şifre"><input className="input" type="password" autoComplete="current-password" maxLength={72} value={passwords.current} onChange={(e) => setPasswords({ ...passwords, current: e.target.value })} /></Field>
        <Field label="Yeni şifre (en az 8 karakter)"><input className="input" type="password" autoComplete="new-password" maxLength={72} value={passwords.next} onChange={(e) => setPasswords({ ...passwords, next: e.target.value })} /></Field>
        <Field label="Yeni şifre tekrar"><input className="input" type="password" autoComplete="new-password" maxLength={72} value={passwords.repeat} onChange={(e) => setPasswords({ ...passwords, repeat: e.target.value })} /></Field>
        {passwordError && <ErrorBox message={passwordError} />}
        <button className="btn-primary" disabled={busy}>Şifreyi Değiştir</button>
      </form>
      <p className="mt-6 text-xs leading-relaxed text-ink-500">Güvenliğiniz için oturumunuz sekme kapanınca veya bir saat sonra sona erer.</p>
    </div>
  );
}
