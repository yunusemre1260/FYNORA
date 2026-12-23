import { useEffect, useState } from 'react';
import { ImageOff } from 'lucide-react';
import { api } from '../services/api';

/**
 * Yetki gerektiren görseli oturum bilgisiyle indirip gösterir.
 * Düz <img> isteği oturum bilgisi taşımadığı için yayında olmayan ilan fotoğrafları ve
 * talep kanıtları yalnızca bu bileşenle görüntülenebilir.
 */
export default function SecureImage({ url, alt, className, linkToFull = false }: { url: string; alt: string; className?: string; linkToFull?: boolean }) {
  const [src, setSrc] = useState('');
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let active = true;
    let objectUrl = '';
    setSrc('');
    setFailed(false);
    api.get<Blob>(url.replace(/^\/api/, ''), { responseType: 'blob' })
      .then((res) => {
        if (!active) return;
        objectUrl = URL.createObjectURL(res.data);
        setSrc(objectUrl);
      })
      .catch(() => { if (active) setFailed(true); });
    return () => { active = false; if (objectUrl) URL.revokeObjectURL(objectUrl); };
  }, [url]);

  if (failed) return <div className={`grid place-items-center bg-ink-50 text-xs text-ink-400 ${className ?? ''}`}><span className="flex items-center gap-1"><ImageOff className="h-4 w-4" />Görsel açılamadı</span></div>;
  if (!src) return <div className={`skeleton ${className ?? ''}`} aria-label="Görsel yükleniyor" />;
  const image = <img src={src} alt={alt} className={className} />;
  return linkToFull ? <a href={src} target="_blank" rel="noreferrer" title="Büyük aç">{image}</a> : image;
}
