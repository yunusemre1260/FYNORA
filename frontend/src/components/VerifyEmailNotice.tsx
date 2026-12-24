import { useState } from 'react';
import { MailCheck } from 'lucide-react';
import { errorMessage } from '../services/api';
import { profileApi } from '../services/endpoints';
import { ErrorBox } from './ui';

/** E-postası doğrulanmamış kullanıcıya gösterilir. */
export default function VerifyEmailNotice() {
  const [sent, setSent] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const send = async () => {
    setBusy(true); setError('');
    try { await profileApi.resendVerification(); setSent(true); } catch (e) { setError(errorMessage(e)); } finally { setBusy(false); }
  };
  return (
    <section aria-label="E-posta doğrulama" className="mb-6 space-y-3 rounded-2xl border border-amber-200 bg-amber-50 p-5 text-sm text-amber-900">
      <p className="flex gap-3"><MailCheck className="h-5 w-5 shrink-0" />{sent
        ? 'Doğrulama e-postası yolda. Gelen kutunuzdaki bağlantıya basın; görünmüyorsa spam klasörüne bakın.'
        : 'E-posta adresiniz henüz doğrulanmadı. Doğrulayana kadar size bildirim e-postası gönderilmez.'}</p>
      {!sent && <button type="button" className="btn-outline" disabled={busy} onClick={() => void send()}>{busy ? 'Gönderiliyor...' : 'Doğrulama e-postası gönder'}</button>}
      {error && <ErrorBox message={error} />}
    </section>
  );
}
