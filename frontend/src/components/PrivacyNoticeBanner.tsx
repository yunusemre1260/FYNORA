import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ShieldCheck } from 'lucide-react';
import { privacyNoticeVersion } from '../config/site';
import { privacyApi } from '../services/endpoints';

/** Güncel aydınlatma metnini henüz görmemiş kullanıcıya duyurur. Onay istemez; metin açılınca kaybolur. */
export default function PrivacyNoticeBanner() {
  const [show, setShow] = useState(false);
  useEffect(() => {
    let active = true;
    // Bilgi alınamazsa panel etkilenmez; duyuru bir sonraki açılışta gösterilir.
    privacyApi.overview().then((p) => { if (active) setShow(p.noticeVersion !== privacyNoticeVersion); }).catch(() => undefined);
    return () => { active = false; };
  }, []);
  if (!show) return null;
  return (
    <section aria-label="Aydınlatma metni" className="mb-6 flex flex-col gap-3 rounded-2xl border border-brand-200 bg-brand-50 p-5 text-sm text-brand-900 sm:flex-row sm:items-center sm:justify-between">
      <p className="flex gap-3"><ShieldCheck className="h-5 w-5 shrink-0" />Kişisel verilerinizin nasıl işlendiğini anlatan aydınlatma metni güncellendi.</p>
      <Link to="/kvkk" className="btn-outline shrink-0">Metni oku</Link>
    </section>
  );
}
