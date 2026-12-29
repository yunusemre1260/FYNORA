# Dosya Depolama (İlan Fotoğrafları)

## Amaç
İlan fotoğraflarının güvenli biçimde yüklenmesi, saklanması, servis edilmesi ve silinmesi.
Canlıda S3 uyumlu dosya deposu (Railway Bucket), geliştirmede yerel disk kullanılır; uygulama kodu yalnızca `StorageService` soyutlamasına bağlıdır.

## Mimari
- **`com.fynora.storage.StorageService`** — `store(byte[], extension)`, `load(key)`, `delete(key)`.
  Dosya adı, yükleme zamanı, güvenlik kontrolü gibi iş kuralları bu arayüzün üzerinde, `ReportPhotoService`'tedir.
- **`LocalFileStorageService`** — yerel disk implementasyonu:
  - Kök dizin `fynora.storage.base-path` özelliğinden gelir (varsayılan `${user.home}/fynora/uploads`,
    `FYNORA_STORAGE_PATH` ortam değişkeniyle değiştirilebilir). **Proje klasörü içine yazılmaz.**
  - Anahtar biçimi: `yyyy/MM/<UUID>.<uzantı>`. Kullanıcının gönderdiği dosya adı hiçbir zaman kullanılmaz.
  - Her yolda `..` ve kök dışına çıkma (path traversal) kontrolü yapılır.
- **`S3StorageService` / `S3Client`** — S3 uyumlu depo. Yalnızca JDK ile yazılmıştır (küçük sunucuda bellek için
  AWS SDK yok). Depo dışarıya kapalıdır; dosyalar her zaman backend'in yetki denetiminden geçerek okunur. Depoya
  ulaşılamazsa 503 döner. `fynora.storage.s3.*` ayarları (`FYNORA_S3_*`) doluysa bu, boşsa yerel disk seçilir;
  yarım ayarla uygulama başlamaz.
- **`StorageConfig` / `StorageProperties`** — `@ConfigurationProperties("fynora.storage")`:
  - `base-path`
  - `max-file-size` (varsayılan 5MB)
  - `max-photos-per-report` (varsayılan 5)
- **`ImageTypeDetector`** — "magic bytes" ile gerçek tür tespiti:
  - JPEG: `FF D8 FF`
  - PNG: `89 50 4E 47 0D 0A 1A 0A`
  - WEBP: `RIFF....WEBP`
- **`ReportPhotoService`** — yükleme/silme yetkisi, doğrulama, sıra numarası, DB ↔ depolama tutarlılığı.
- **`ReportPhotoController`** — HTTP uç noktaları.

## Yükleme doğrulamaları (sırasıyla)
1. İlan mevcut ve kullanıcı ilan sahibi veya yetkili yönetici (aksi hâlde 403)
2. İlan düzenlenebilir durumda (`REJECTED/CLOSED/ARCHIVED` değil; aksi hâlde 409)
3. Dosya boş değil (400)
4. Boyut `fynora.storage.max-file-size` sınırını aşmıyor (413 `PAYLOAD_TOO_LARGE`); Spring multipart sınırı
   aşılırsa `MaxUploadSizeExceededException` merkezi handler'da yine 413'e çevrilir
5. Bildirilen MIME türü `image/jpeg`, `image/png`, `image/webp` içinde (400)
6. İçerik imzası bu türlerden biriyle eşleşiyor ve bildirilen MIME ile tutarlı (400)
   — uzantıya veya yalnızca istemci MIME'ına güvenilmez
7. İlan başına fotoğraf sayısı `max-photos-per-report` altında (400)

## Tutarlılık
- **Yükleme:** Dosya depolanır, ardından kayıt `saveAndFlush` ile veritabanına yazılır. Veritabanı hatası olursa
  depolama anahtarı silinir.
- **Silme:** Önce veritabanı kaydı silinip flush edilir; başarılıysa depolama dosyası silinir. Dosya silme hatası
  ise loglanır (yetim dosya riski, veri tutarlılığı korunur).

## Servis etme
- Yayınlanmış ilanın fotoğrafı herkese açıktır.
- Herkese açık ilan listesinde fotoğrafın kendisi değil, yüklemede üretilen en fazla 20 piksellik önizleme döner
  (`previewImage`). Ayrıntı içermez, fotoğraf kaydıyla birlikte silinir. WEBP ve eski fotoğraflarda boştur.
- Yayında olmayan ilanın fotoğrafı yalnızca ilan sahibi veya yetkili yöneticiye açıktır; diğerleri 404 alır.
- Yanıtlarda `Content-Type`, `X-Content-Type-Options: nosniff`, `Content-Disposition: inline` ve
  kısa süreli özel önbellek (`Cache-Control: private, max-age=600`) başlıkları gönderilir; dosya içeriği
  istemcinin belirleyeceği bir türle değil, kayıtlı türle servis edilir.

## Endpoint'ler
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| POST | `/api/reports/{id}/photos` | Sahibi / yetkili yönetici | `multipart/form-data`, parça adı `file`, isteğe bağlı `caption` (en fazla 255 karakter) → 201 |
| GET | `/api/reports/{id}/photos/{photoId}` | Herkese açık (yalnızca yayınlanmış ilan) | Ham görsel baytları |
| DELETE | `/api/reports/{id}/photos/{photoId}` | Sahibi / yetkili yönetici | Kaydı ve dosyayı siler |

## Test senaryoları
- `ImageTypeDetectorTest` — JPEG/PNG/WEBP tanıma, sahte içerik (HTML, çalıştırılabilir) reddi
- `LocalFileStorageServiceTest` — rastgele anahtar, gidiş-dönüş, benzersizlik, silme, 404, path traversal
- `S3StorageServiceTest` — kaydet/oku/sil, sayfalı liste, yeniden deneme, depo hatası (503), imza doğruluğu, ayar seçimi
- `ReportPhotoServiceTest` — geçerli yükleme, geçersiz MIME, yanlış uzantı/içerik uyuşmazlığı, boş dosya,
  boyut aşımı (413), fotoğraf limiti, başka kullanıcının yükleme/silme girişimi, başka ilana ait fotoğraf (404),
  yayında olmayan fotoğrafın anonime gizlenmesi, silme sırası
- `ReportControllerTest` — multipart yükleme, 413, indirme başlıkları, silme yetkisi (401/403)
- `ReportModuleIntegrationTest` — gerçek depolama + PostgreSQL ile uçtan uca yükleme/okuma/silme

## Bilinen sınırlamalar
- Yerel depolama tek sunucu içindir.
- Saklanan görsel küçültülmez; konum gibi gizli fotoğraf bilgileri (EXIF) yüklemede temizlenir.
- Yetim dosya temizleme için periyodik bir görev yoktur.
