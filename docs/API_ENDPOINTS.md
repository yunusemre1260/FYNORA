# FYNORA API Uç Noktaları

Tüm yanıtlar standart zarfları kullanır:
- Başarı: `ApiResponse` → `{ "success": true, "message": "...", "data": ..., "timestamp": "..." }`
- Hata: `ErrorResponse` → `{ "success": false, "code": "ERROR_CODE", "message": "...", "fieldErrors": {...}, "path": "...", "timestamp": "..." }`

Kimlik doğrulama: `Authorization: Bearer <accessToken>`. Erişim olmadan korumalı uç nokta 401 + `WWW-Authenticate: Bearer`,
yetki yetersizliği 403 (`code=FORBIDDEN`) döner.

## Genel / Auth
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/health` | Herkese açık | Sağlık kontrolü |
| POST | `/api/auth/register` | Herkese açık | Kayıt (rol alanları yok sayılır, daima `USER`); `fynora.registration-open=false` iken 403 |
| POST | `/api/auth/login` | Herkese açık | Giriş, JWT döner |
| POST | `/api/auth/verify-email` | Herkese açık | `{token}`; e-posta sahipliğini doğrular, imzalı kod 24 saat geçerli |
| POST | `/api/auth/password-reset` | Herkese açık | Şifre yenileme bağlantısı yollar; hesap yoksa da aynı yanıt. E-posta ayarı yoksa 503 |
| POST | `/api/auth/password-reset/confirm` | Herkese açık | `{token, newPassword}`; kod 2 dk geçerli ve tek kullanımlık. Eski oturumlar kapanır |

## Kategoriler
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/categories` | Herkese açık | Aktif kategoriler ağaç yapısında |
| GET | `/api/categories/{id}` | Herkese açık | Aktif kategori detayı |
| GET | `/api/admin/categories` | SUPER_ADMIN | Tüm kategoriler (aktif + pasif) |
| POST | `/api/admin/categories` | SUPER_ADMIN | Oluşturur — `{name, description?, parentId?}` |
| PUT | `/api/admin/categories/{id}` | SUPER_ADMIN | Günceller — `{name, description?, parentId?}` |
| PATCH | `/api/admin/categories/{id}/status` | SUPER_ADMIN | `{active: boolean}` ile pasifleştirir/aktifleştirir |

## İlanlar
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/reports` | Herkese açık | Yayınlanmış ilan arama/listeleme (yalnızca `PUBLISHED`) |
| GET | `/api/reports/{id}` | Herkese açık* | İlan detayı (gizli bilgiler yok) |
| POST | `/api/reports` | Kimlik doğrulamalı | İlan oluşturur (201) |
| PUT | `/api/reports/{id}` | Sahibi / kurum yöneticisi / SUPER_ADMIN | İlanı günceller |
| PATCH | `/api/reports/{id}/close` | Sahibi / kurum yöneticisi / SUPER_ADMIN | İlanı kapatır (`CLOSED`) |
| GET | `/api/reports/my` | Kimlik doğrulamalı | Kendi ilanları (tüm durumlar, sayfalı) |
| GET | `/api/reports/my/{id}` | İlan sahibi | Kendi ilan detayı (gizli detay + modereasyon notu dahil) |
| GET | `/api/institutions/{institutionId}/reports` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | Kurumun tüm ilanları (sayfalı) |

\* Yayında olmayan ilan yalnızca sahibi veya yetkili yöneticiye görünür; diğerlerine 404.

### `GET /api/reports` parametreleri
| Parametre | Tip | Açıklama |
|---|---|---|
| `type` | `LOST` / `FOUND` | Rapor türü |
| `categoryId` | long | Kategori (üst kategori verilirse alt kategorileri de kapsar) |
| `subCategoryId` | long | Alt kategori |
| `institutionId` | long | Kurum |
| `location` | string | Konumda içerik araması |
| `brand`, `color` | string | Marka / renk araması |
| `incidentFrom`, `incidentTo` | ISO-8601 Instant | Olay tarihi aralığı |
| `status` | enum | `PUBLISHED` dışı değer boş sayfa döner |
| `q` | string | Başlık, açıklama, marka içinde arama |
| `page`, `size`, `sort` | Pageable | `size` en fazla 100; `sort` alanları: `id, createdAt, updatedAt, incidentAt, publishedAt, title, status` (varsayılan `createdAt,DESC`) |

### İlan oluşturma gövdesi (`POST /api/reports`)
```json
{
  "title": "Kayıp siyah deri cüzdan",
  "description": "Kütüphane ikinci kattaki masada unutuldu, içinde öğrenci kartı vardı.",
  "categoryId": 1,
  "subCategoryId": 3,
  "type": "LOST",
  "incidentAt": "2026-12-01T10:00:00Z",
  "location": "Merkez Kütüphane",
  "brand": "Derimod",
  "color": "Siyah",
  "model": null,
  "distinguishingFeatures": "İç dikişi kırmızı",
  "institutionId": null
}
```
Zorunlu: `title` (≤200), `description` (≤5000), `categoryId`, `type`, `incidentAt`, `location` (≤255).
Opsiyonel: `subCategoryId`, `brand`, `color`, `model` (≤100), `distinguishingFeatures` (≤2000), `institutionId`.
`incidentAt` en fazla 5 dakika ileri olabilir. `reporterId`, `status`, rol alanları kabul edilmez.
Güncelleme (`PUT`) gövdesi aynıdır ancak `institutionId` içermez.

## Fotoğraflar
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| POST | `/api/reports/{id}/photos` | Sahibi / yetkili yönetici | `multipart/form-data`: `file` (JPEG/PNG/WEBP, ≤5MB), opsiyonel `caption` (≤255) → 201 |
| GET | `/api/reports/{id}/photos/{photoId}` | Herkese açık (yayınlanmış ilan) | Görsel içeriği |
| DELETE | `/api/reports/{id}/photos/{photoId}` | Sahibi / yetkili yönetici | Fotoğrafı siler |

## Yönetim / Moderasyon
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/reports/my/allowance` | Giriş yapmış kullanıcı | Şu an ilan verebilir mi (e-posta doğrulaması, günlük sınır) |
| POST | `/api/reports/{id}/flags` | E-postası doğrulanmış kullanıcı | İlanı bildirir: `{reason: FAKE \| PERSONAL_DATA \| INAPPROPRIATE}` |
| GET | `/api/admin/reports/flagged` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | En az 3 kişinin bildirdiği, yayındaki ilanlar |
| GET | `/api/admin/reports/{id}/flags` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | İlanın bildirimleri ve bildirenler |
| GET | `/api/admin/reports/pending` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | `PENDING_REVIEW` kuyruğu (sayfalı) |
| GET | `/api/admin/reports/{id}` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | Detay (gizli detay ve modereasyon notu dahil) |
| PATCH | `/api/admin/reports/{id}/approve` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | Onay → `PUBLISHED`; bildirilen yayındaki ilanda bildirimleri kapatır; opsiyonel `{note}` |
| PATCH | `/api/admin/reports/{id}/reject` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | Red → `REJECTED`; bildirilen yayındaki ilanda da çalışır; opsiyonel `{note}` |
| PATCH | `/api/admin/reports/{id}/archive` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | Arşivle → `ARCHIVED` |

## Bildirimler
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/notifications` | Kimlik doğrulamalı | Kendi bildirimleri (sayfalı, en yeni önce; `sort` allowlist) |
| GET | `/api/notifications/unread-count` | Kimlik doğrulamalı | Okunmamış bildirim sayısı |
| PATCH | `/api/notifications/{id}/read` | Bildirim sahibi | Bildirimi okundu işaretler |
| PATCH | `/api/notifications/read-all` | Kimlik doğrulamalı | Kendi tüm bildirimlerini okundu işaretler |

## Sahiplik Talepleri ve Teslim
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| POST | `/api/claims` | Kimlik doğrulamalı | Buluntu ilanına sahiplik talebi oluşturur (201) |
| GET | `/api/claims/my` | Kimlik doğrulamalı | Kendi talepleri (sayfalı) |
| GET | `/api/claims/my/{id}` | Talep sahibi | Kendi talep detayı (özel doğrulama bilgileri ve kanıtlar dahil) |
| PATCH | `/api/claims/{id}/cancel` | Talep sahibi | Talebi iptal eder (`PENDING`/`APPROVED` → `CANCELLED`) |
| POST | `/api/claims/{id}/evidences` | Talep sahibi | Dosya kanıtı ekler (`multipart`: `file`, `description`) |
| GET | `/api/claims/{id}/evidences/{evidenceId}` | Sahip / yönetici / SUPER_ADMIN | Kanıt dosyasını indirir |
| GET | `/api/reports/my/{id}/claims` | İlan sahibi | Kurumsuz ilana gelen cevaplar (ad ve teslim kodu yok) |
| PATCH | `/api/reports/my/{id}/drop-off` | İlan sahibi | Elden teslimden vazgeçip bırakılan yeri yazar (`{place}`); buluşma silinir, talep sahibine bildirilir |
| PATCH | `/api/claims/{id}/finder/accept`, `/reject`, `/revoke` | Bulan kişi | Cevabı kabul eder, reddeder veya kabulü geri alır |
| PUT | `/api/claims/{id}/meeting` | Bulan kişi / talep sahibi | Buluşma önerir (`{place, meetingAt}`); 14 gün içinde, 08.00–20.00 |
| PATCH | `/api/claims/{id}/meeting/accept` | Öneriyi alan taraf | Görülen yer ve saati kabul eder; öneri değiştiyse 409 |
| POST | `/api/claims/{id}/finder/complete` | Bulan kişi | Sahibin söylediği kodla teslimi tamamlar (`{code}`, 15 dakikada 5 deneme) |
| POST | `/api/claims/{id}/received` | Talep sahibi | Teslim aldığını bildirir |
| POST | `/api/claims/{id}/problem` | Bulan kişi / talep sahibi | Sorunu SUPER_ADMIN'e iletir (`{note}`) |
| GET | `/api/admin/claims` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | Talep listesi (`status`, `institutionId`, `reportId`, `page`, `size`, `sort`) |
| GET | `/api/admin/claims/{id}` | Kurum yöneticisi (ilgili kurum) / SUPER_ADMIN | Talep detayı (kanıtlar, karar, teslim ve onay kodu) |
| PATCH | `/api/admin/claims/{id}/approve` | Kurum yöneticisi (ilgili kurum) / SUPER_ADMIN | Talebi onaylar (`PENDING → APPROVED`, opsiyonel `{note}`) |
| PATCH | `/api/admin/claims/{id}/reject` | Kurum yöneticisi (ilgili kurum) / SUPER_ADMIN | Talebi reddeder (`PENDING → REJECTED`, opsiyonel `{note}`) |
| PATCH | `/api/admin/claims/{id}/revoke` | Kurum yöneticisi (ilgili kurum) / SUPER_ADMIN | Teslim edilmemiş onayı geri alır (`APPROVED → REJECTED`); otomatik reddedilen diğer talepler `PENDING` olur |
| POST | `/api/admin/claims/{id}/handover` | Kurum yöneticisi (ilgili kurum) / SUPER_ADMIN | Onaylı talebin teslimini tamamlar (`APPROVED → COMPLETED`, opsiyonel `{notes}`); buluntu ilanı ve talep sahibinin eşleşen kayıp ilanı `CLOSED` olur |

## Eşleşmeler
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/reports/my/{reportId}/matches` | İlan sahibi | İlanın eşleşme önerileri (`PENDING`/`ACCEPTED`, puan azalan) |
| GET | `/api/reports/my/{reportId}/matches/{matchId}` | İlan sahibi | Öneri detayı + karşı ilanın herkese açık detayı + puan dökümü |
| GET | `/api/admin/matches` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | Yönetim listesi (`status`, `institutionId`, `page`, `size`, `sort`) |
| GET | `/api/admin/matches/{id}` | Kurum yöneticisi (ilgili kurum) / SUPER_ADMIN | Öneri detayı (iki ilan özeti, puan dökümü, karar bilgisi) |
| PATCH | `/api/admin/matches/{id}/dismiss` | Kurum yöneticisi (ilgili kurum) / SUPER_ADMIN | `PENDING` öneriyi reddeder (`REJECTED`); opsiyonel `{note}` |

## Hesap ve istatistik
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| POST | `/api/users/me/verification-email` | Kimlik doğrulamalı | Doğrulama e-postasını yeniden yollar (saatte 3) |
| GET | `/api/users/me` | Kimlik doğrulamalı | Hesap bilgileri `emailNotifications` tercihi ve `emailVerified` |
| PUT | `/api/users/me/email-notifications` | Kimlik doğrulamalı | Bildirim e-postalarını açar/kapatır — `{enabled}` |
| PUT | `/api/users/me` | Kimlik doğrulamalı | Kendi adını günceller — `{fullName}` |
| PUT | `/api/users/me/password` | Kimlik doğrulamalı | Şifre değiştirir — `{currentPassword, newPassword}`; girişle aynı deneme sınırı |
| GET | `/api/users/me/privacy` | Kimlik doğrulamalı | Görülen aydınlatma metni sürümü ve kendi KVKK başvuruları |
| POST | `/api/users/me/privacy/notice` | Kimlik doğrulamalı | Metnin gösterildiğini kaydeder — `{version}` |
| POST | `/api/users/me/privacy/requests` | Kimlik doğrulamalı | KVKK başvurusu açar — `{type, message}` → 201 (en fazla 5 açık) |
| GET | `/api/users/me/privacy/export` | Kimlik doğrulamalı | Kendi verilerinin dökümü (saatte 5) |
| POST | `/api/users/me/delete` | Kimlik doğrulamalı | Hesabı ve verileri kalıcı siler — `{password}` |
| GET | `/api/admin/privacy-requests?open=` | SUPER_ADMIN | KVKK başvuruları |
| POST | `/api/admin/privacy-requests/{id}/answer` | SUPER_ADMIN | Başvuruyu yanıtlar — `{accepted, answer}` |
| GET | `/api/admin/stats` | Kurum yöneticisi (kendi kurumu) / SUPER_ADMIN | Panel özet sayıları |

Kurum isteğindeki `address` teslim noktasıdır; yalnızca talebi onaylanan kişiye `pickupAddress` olarak döner.
Yüklenen görsellerin EXIF/GPS/XMP verisi saklanmadan önce silinir.

## Hata kodları
| HTTP | `code` | Durum |
|---|---|---|
| 400 | `VALIDATION_ERROR` | Geçersiz alan, geçersiz tarih/kategori/alt kategori/kurum, boş veya desteklenmeyen dosya, geçersiz sıralama alanı |
| 401 | `UNAUTHORIZED` | Token yok/geçersiz/süresi dolmuş (`WWW-Authenticate: Bearer`) |
| 403 | `FORBIDDEN` | Kimlik doğrulanmış ama yetkisiz (başka kullanıcının ilanı, başka kurumun yöneticisi, rol yetersizliği) |
| 404 | `RESOURCE_NOT_FOUND` | İlan/kategori/kurum/fotoğraf/dosya bulunamadı (veya yayınlanmamış ilan gizlenir) |
| 409 | `DUPLICATE_RESOURCE` | Mükerrer kategori adı |
| 409 | `BUSINESS_RULE_VIOLATION` | Geçersiz durum geçişi (ör. kapalı ilanı düzenleme, reddedilmiş ilanı onaylama) |
| 413 | `PAYLOAD_TOO_LARGE` | Dosya boyutu sınırı aşıldı |
| 500 | `INTERNAL_ERROR` | Beklenmeyen hata (teknik detay istemciye dönmez) |

> Bildirim notları (Görev 7.2): alıcılar sunucu tarafında yalnızca aktif kullanıcılar arasından seçilir
> (SUSPENDED kullanıcılar ve INACTIVE kurum yöneticileri hariç; genel ilanlarda aktif SUPER_ADMIN'ler).
> Aynı olay aynı alıcıya `(recipient_id, type, reference_type, reference_id)` kısmi unique index'i ile en fazla
> bir kez yazılır. Talep onayı/tesliminde otomatik reddedilen diğer taleplerin sahiplerine de güvenli
> `CLAIM_REJECTED` bildirimi oluşturulur. Bildirimler ilgili iş transaction'ı ile aynı transaction'dadır.

## Kurumlar
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/institutions` | Herkese açık | Aktif kurumlar (yalnızca kimlik ve ad) |
| GET | `/api/admin/institutions` | SUPER_ADMIN | Tüm kurumlar ve yöneticileri |
| POST | `/api/admin/institutions` | SUPER_ADMIN | Kurum oluşturur → 201 |
| PUT | `/api/admin/institutions/{id}` | SUPER_ADMIN | Ad, kod ve iletişim e-postasını günceller |
| PATCH | `/api/admin/institutions/{id}/status` | SUPER_ADMIN | Aktif/pasif yapar (kurum silinmez) |
| POST | `/api/admin/institutions/{id}/managers` | SUPER_ADMIN | Kayıtlı kullanıcıyı e-postayla yönetici yapar |
| DELETE | `/api/admin/institutions/{id}/managers/{userId}` | SUPER_ADMIN | Yöneticiliği kaldırır (üyelik `MEMBER` olur) |
