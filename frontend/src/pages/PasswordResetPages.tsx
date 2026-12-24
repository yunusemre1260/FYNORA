import { useEffect, useState, type FormEvent, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { MailCheck, ShieldCheck } from 'lucide-react';
import { ErrorBox, Field } from '../components/ui';
import { authApi } from '../services/endpoints';
import { errorMessage } from '../services/api';

function Card({ eyebrow, title, children }: { eyebrow: string; title: string; children: ReactNode }) {
  return (
    <div className="mx-auto max-w-md animate-rise rounded-[2rem] border border-ink-100 bg-white p-7 shadow-soft sm:p-10">
      <p className="eyebrow">{eyebrow}</p><h1 className="mt-2 font-display text-3xl font-semibold">{title}</h1>
      {children}
    </div>
  );
}

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [sent, setSent] = useState(false);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!email.trim()) { setError('E-posta adresinizi yazın.'); return; }
    setBusy(true); setError('');
    try { await authApi.requestPasswordReset(email.trim()); setSent(true); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  if (sent) return (
    <Card eyebrow="E-postanızı kontrol edin" title="Bağlantı yolda">
      <div role="status" className="mt-5 flex gap-3 rounded-xl bg-brand-50 p-4 text-sm leading-relaxed text-ink-700"><MailCheck className="h-5 w-5 shrink-0 text-brand-700" /><p><b>{email.trim()}</b> adresiyle bir hesap varsa yenileme bağlantısı birazdan gelir. Bağlantı yalnızca 2 dakika geçerlidir; e-postayı hemen açın.</p></div>
      <p className="mt-4 text-sm text-ink-500">Gelmediyse spam (gereksiz) klasörüne de bakın.</p>
      <button className="btn-outline mt-6 w-full" onClick={() => setSent(false)}>Tekrar gönder</button>
      <Link to="/giris" className="link mt-5 block text-center text-sm underline">Girişe dön</Link>
    </Card>
  );
  return (
    <Card eyebrow="Şifremi unuttum" title="Şifrenizi yenileyin">
      <p className="mt-2 text-sm text-ink-500">Kayıtlı e-postanızı yazın; yeni şifre belirlemeniz için bir bağlantı gönderelim.</p>
      <form className="mt-7 space-y-4" onSubmit={submit}>
        <Field label="E-posta"><input className="input" type="email" autoComplete="email" maxLength={255} placeholder="ornek@universite.edu.tr" value={email} onChange={(e) => setEmail(e.target.value)} /></Field>
        {error && <ErrorBox message={error} />}
        <button className="btn-primary w-full py-3" disabled={busy}>{busy ? 'Gönderiliyor...' : 'Bağlantı Gönder'}</button>
      </form>
      <Link to="/giris" className="link mt-6 block text-center text-sm underline">Girişe dön</Link>
    </Card>
  );
}

export function VerifyEmailPage() {
  const [token] = useState(() => new URLSearchParams(window.location.hash.slice(1)).get('kod') ?? '');
  const [state, setState] = useState<'idle' | 'done'>('idle');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  useEffect(() => { if (window.location.hash) window.history.replaceState(window.history.state, '', window.location.pathname); }, []);
  const verify = async () => {
    setBusy(true); setError('');
    try { await authApi.verifyEmail(token); setState('done'); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  if (state === 'done') return (
    <Card eyebrow="Tamamlandı" title="E-postanız doğrulandı">
      <p role="status" className="mt-5 flex gap-3 rounded-xl bg-brand-50 p-4 text-sm text-ink-700"><ShieldCheck className="h-5 w-5 shrink-0 text-brand-700" />Artık önemli gelişmeleri e-postayla alacaksınız.</p>
      <Link to="/panel" className="btn-primary mt-6 w-full py-3">Panele git</Link>
    </Card>
  );
  return (
    <Card eyebrow="E-posta doğrulama" title={token ? 'E-postanızı doğrulayın' : 'Bağlantı eksik'}>
      <p className="mt-3 text-sm text-ink-500">{token ? 'Bu adresin size ait olduğunu onaylamak için düğmeye basın.' : 'Bu sayfayı e-postanızdaki bağlantıdan açın. Yeni bağlantıyı Profil sayfasından isteyebilirsiniz.'}</p>
      {error && <div className="mt-4"><ErrorBox message={error} /></div>}
      {token ? <button className="btn-primary mt-6 w-full py-3" disabled={busy} onClick={() => void verify()}>{busy ? 'Doğrulanıyor...' : 'E-postamı Doğrula'}</button>
        : <Link to="/panel/profil" className="btn-primary mt-6 w-full py-3">Profil sayfasına git</Link>}
    </Card>
  );
}

export function ResetPasswordPage() {
  const [token] = useState(() => new URLSearchParams(window.location.hash.slice(1)).get('kod') ?? '');
  const [passwords, setPasswords] = useState({ next: '', repeat: '' });
  const [done, setDone] = useState(false);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  // Kod adres çubuğunda ve tarayıcı geçmişinde kalmasın.
  useEffect(() => { if (window.location.hash) window.history.replaceState(window.history.state, '', window.location.pathname); }, []);
  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (passwords.next.length < 8) { setError('Yeni şifre en az 8 karakter olmalı.'); return; }
    if (passwords.next !== passwords.repeat) { setError('Şifreler birbiriyle aynı değil.'); return; }
    setBusy(true); setError('');
    try { await authApi.confirmPasswordReset(token, passwords.next); setDone(true); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  if (done) return (
    <Card eyebrow="Tamamlandı" title="Şifreniz yenilendi">
      <p role="status" className="mt-5 flex gap-3 rounded-xl bg-brand-50 p-4 text-sm text-ink-700"><ShieldCheck className="h-5 w-5 shrink-0 text-brand-700" />Güvenliğiniz için açık olan diğer oturumlar kapatıldı.</p>
      <Link to="/giris" className="btn-primary mt-6 w-full py-3">Giriş Yap</Link>
    </Card>
  );
  if (!token) return (
    <Card eyebrow="Şifre yenileme" title="Bağlantı eksik">
      <p className="mt-3 text-sm text-ink-500">Bu sayfayı e-postanızdaki bağlantıdan açın ya da yeni bir bağlantı isteyin.</p>
      <Link to="/sifremi-unuttum" className="btn-primary mt-6 w-full py-3">Yeni bağlantı iste</Link>
    </Card>
  );
  return (
    <Card eyebrow="Şifre yenileme" title="Yeni şifre belirleyin">
      <form className="mt-7 space-y-4" onSubmit={submit}>
        <Field label="Yeni şifre (en az 8 karakter)"><input className="input" type="password" autoComplete="new-password" maxLength={72} value={passwords.next} onChange={(e) => setPasswords({ ...passwords, next: e.target.value })} /></Field>
        <Field label="Yeni şifre tekrar"><input className="input" type="password" autoComplete="new-password" maxLength={72} value={passwords.repeat} onChange={(e) => setPasswords({ ...passwords, repeat: e.target.value })} /></Field>
        {error && <ErrorBox message={error} />}
        <button className="btn-primary w-full py-3" disabled={busy}>{busy ? 'Kaydediliyor...' : 'Şifreyi Yenile'}</button>
      </form>
      <Link to="/sifremi-unuttum" className="link mt-6 block text-center text-sm underline">Yeni bağlantı iste</Link>
    </Card>
  );
}
