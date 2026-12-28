import { useEffect, useRef } from 'react';
import { useLocation } from 'react-router-dom';

const titles: [RegExp, string][] = [
  [/^\/$/, 'Kayıp & Buluntu'], [/^\/ilanlar$/, 'İlanlar'], [/^\/ilanlar\//, 'İlan detayı'],
  [/^\/giris/, 'Giriş'], [/^\/kayit/, 'Kayıt'], [/^\/e-posta/, 'E-posta doğrulama'], [/^\/sifre/, 'Şifre yenileme'], [/^\/kvkk/, 'Kişisel veriler'], [/^\/yardim/, 'Yardım'],
  [/^\/panel$/, 'Panel'], [/^\/panel\/ilan\/yeni/, 'Yeni ilan'], [/duzenle$/, 'İlanı düzenle'], [/^\/panel\/ilanlarim/, 'İlanlarım'],
  [/^\/panel\/taleplerim/, 'Taleplerim'], [/^\/panel\/bildirimler/, 'Bildirimler'], [/^\/panel\/profil/, 'Profil'], [/^\/panel\/kvkk/, 'KVKK başvurularım'],
  [/tutanak$/, 'Teslim tutanağı'], [/afis$/, 'Afiş'], [/^\/yonetim\/kvkk/, 'KVKK başvuruları'], [/^\/yonetim/, 'Yönetim'],
];

/** Sayfa değişince sekme başlığını günceller, en üste çıkar ve ekran okuyucu odağını içeriğe taşır. */
export default function RouteEffects() {
  const { pathname } = useLocation();
  const first = useRef(true);
  useEffect(() => {
    document.title = `${titles.find(([pattern]) => pattern.test(pathname))?.[1] ?? 'Kayıp & Buluntu'} · FYNORA`;
    if (first.current) { first.current = false; return; }
    window.scrollTo({ top: 0, behavior: 'instant' });
    document.getElementById('icerik')?.focus({ preventScroll: true });
  }, [pathname]);
  return null;
}
