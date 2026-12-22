# İlan Yönetimi Modülü (Report)

## Amaç
Kayıp (`LOST`) ve buluntu (`FOUND`) eşya ilanlarının oluşturulması, hibrit moderasyonu, aranması,
güncellenmesi, kapatılması ve kurum bazlı yetkilendirmesi. Otomatik eşleştirme, sahiplik talebi ve teslimat
bu modülün dışındadır; ilerideki görevler bu modüle bağlanacaktır.

## Entity değişiklikleri (`ItemReport`)
| Alan | Tip | Not |
|---|---|---|
| `status` | `ReportStatus` | `PENDING_REVIEW, PUBLISHED, REJECTED, CLOSED, ARCHIVED` (eski `OPEN/MATCHED/RESOLVED/CANCELLED` yerine) |
| `institution` | `@ManyToOne` (opsiyonel) | Kurum seçmek zorunlu değildir; kurum üyeliği olmayan kullanıcı genel ilan açabilir |
| `subCategory` | `@ManyToOne` (opsiyonel) | Seçilen `category`'nin alt kategorisi olmak zorundadır |
| `brand`, `color`, `model` | varchar(100) | Opsiyonel, aramada kullanılır |
| `distinguishingFeatures` | text | Herkese açık ayırt edici özellikler (gizli kanıtlar `ItemPrivateDetail`'da kalır) |
| `publishedAt` | Instant | İlanın yayına alındığı an |
| `moderationNote` | text | Kurum içi inceleme notu; herkese açık yanıtlarda yer almaz |

Mevcut `ItemPrivateDetail`, `ReportPhoto`, `BaseEntity` ilişkileri değiştirilmedi. `ItemReport`'ta
`CascadeType.REMOVE` yalnızca kendi alt varlıkları (`privateDetail`, `photos`) için mevcuttur; kurum/kullanıcı/kategori
gibi paylaşılan varlıklara cascade yoktur.

### Veritabanı geçişi
`ddl-auto: update` yeni kolonları ekler ancak mevcut CHECK kısıtlarını ve NOT NULL'ı güncellemez.
Bu nedenle `docs/migrations/2026-12-20_report_module.sql` dosyasındaki ALTER ifadeleri mevcut veritabanına
uygulanmalıdır (veri silinmez):

- `item_reports_status_check` yeni enum değerleriyle değiştirilir
- `item_reports.institution_id` NOT NULL kaldırılır
- `institution_memberships_role_check` (`INSTITUTION_MANAGER, STAFF, MEMBER`) güncellenir

## Durum yaşam döngüsü
```
oluşturma ──(normal içerik)──▶ PUBLISHED
oluşturma ──(şüpheli içerik)─▶ PENDING_REVIEW ──onay (yönetici)──▶ PUBLISHED
                                               └──red  (yönetici)──▶ REJECTED
PENDING_REVIEW / PUBLISHED ──kapat (sahibi/yönetici)──▶ CLOSED
PUBLISHED / CLOSED / REJECTED ──arşivle (yönetici)──▶ ARCHIVED
```
- `REJECTED`, `CLOSED`, `ARCHIVED` durumundaki ilanlar düzenlenemez (409). Reddedilen ilan normal kullanıcı
  tarafından yeniden yayına alınamaz.
- Durum alanı hiçbir istek DTO'sunda yer almaz; yalnızca yukarıdaki geçişlerle değişir.

## Hibrit moderasyon
`ReportModerationService` kural tabanlı ön inceleme yapar. İlk ihlal `moderationNote`'a yazılır ve ilan
`PENDING_REVIEW` durumuna alınır:
1. Başlık 5 karakterden kısa
2. Açıklama 20 karakterden kısa
3. Harici bağlantı (URL) içeriyor
4. Aşırı tekrar (aynı karakter 8+ kez veya aynı sözcük 4+ kez art arda)
5. Metinde harf oranı çok düşük (başlık < %50, açıklama < %40)

Kurallar deterministik ve tek giriş noktasındadır; ileride ML/dış servis moderasyonu eklenebilir.
Sahibi veya yönetici içeriği güncellediğinde yayın/inceleme durumundaki ilan yeniden ön incelemeden geçirilir.

## Yetkilendirme
| İşlem | Sahibi | Kurum yöneticisi (kendi kurumu) | SUPER_ADMIN | Diğer kullanıcı | Anonim |
|---|---|---|---|---|---|
| Genel arama / yayınlanmış detay | ✓ | ✓ | ✓ | ✓ | ✓ |
| Yayınlanmamış ilan detayı | ✓ | ✓ (kurumu eşleşirse) | ✓ | 404 | 404 |
| İlan oluşturma | ✓ (kendisi adına) | ✓ | ✓ | ✓ | 401 |
| İlan güncelleme / kapatma | ✓ | ✓ | ✓ | 403 | 401 |
| `GET /api/reports/my` | ✓ (yalnızca kendi) | ✓ (kendi ilanları) | ✓ (kendi ilanları) | ✓ (kendi ilanları) | 401 |
| `GET /api/institutions/{id}/reports` | ✗ | ✓ (yalnızca kendi kurumu) | ✓ | 403 | 401 |
| İnceleme kuyruğu, onay, red, arşiv | ✗ | ✓ (yalnızca kendi kurumu) | ✓ (tüm kurumlar) | 403 | 401 |

- Global rol (`USER`/`SUPER_ADMIN`) JWT'den gelir; kurum rolleri her istekte `institution_memberships`
  tablosundan okunur (`InstitutionAccessService`).
- İstek gövdesindeki `reporterId`, `status`, `institutionId` (güncellemede), `role` gibi alanlar yok sayılır.
- İlan sahibi ve ilanın kurumu güncelleme ile değiştirilemez.
- `login`/kayıt akışında kullanıcı kendi kaydında rol seçemez (mevcut `AuthService` korunmuştur).

## Arama / listeleme
`GET /api/reports` — yalnızca `PUBLISHED` ilanlar. `JpaSpecificationExecutor` + `@EntityGraph` (category,
subCategory, institution) ile N+1 önlenir; `Pageable` sıralama alanları allowlist ile sınırlıdır
(`id, createdAt, updatedAt, incidentAt, publishedAt, title, status`), sayfa boyutu en fazla 100'dür.

Filtreler: `type`, `categoryId` (üst kategori seçildiğinde altındaki kategoriler de dahil), `subCategoryId`,
`institutionId`, `location` (içerik, büyük/küçük harf duyarsız), `brand`, `color`, `incidentFrom`, `incidentTo`,
`status` (PUBLISHED dışı verilirse boş sayfa), `q` (title/description/brand içinde arama).

## Güvenlik
- Herkese açık DTO'larda e-posta, telefon, şifre özeti, `privateDetail`, modereasyon notu yoktur.
- Gizli detay yalnızca `GET /api/reports/my/{id}` (sahibi) ve `GET /api/admin/reports/{id}` (yönetici) döner.
- Olay tarihi 5 dakikalık toleransla gelecekte olamaz (400).
- Metin alanları trim edilir; Bean Validation ile uzunluk ve zorunluluk kontrolü yapılır.

## Test kapsamı
- `ReportServiceTest` (32 test) — oluşturma (LOST/FOUND, şüpheli→PENDING, gelecek tarih, tolerans, yanlış alt kategori,
  pasif kategori, pasif kurum), güncelleme/kapatma yetkileri, durum geçişleri, onay/red/arşiv, kurum kapsamı, listeleme.
- `ReportModerationServiceTest` (7 test) — tüm şüphe kuralları ve normal içerik.
- `ReportPhotoServiceTest` (15 test) — bkz. `FILE_STORAGE.md`.
- `ReportControllerTest` (20 test) — MockMvc ile güvenlik kuralları (401/403), doğrulama hataları (400),
  hassas alan sızıntısı kontrolleri, çok parçalı yükleme, 413, fotoğraf indirme başlıkları.
- `ReportModuleIntegrationTest` — gerçek PostgreSQL üzerinde (transaction rollback) uçtan uca oluşturma, arama
  filtreleri, yetkilendirme, fotoğraf yükleme/silme.

## Bilinen sınırlamalar
- Token iptali yoktur; hesap askıya alınsa bile token 60 dk geçerlidir (Görev 3.1 raporundaki eksik).
- İlan durumu değişiklikleri ayrı bir denetim kaydı (audit log) tutmaz.
- Otomatik eşleştirme, sahiplik talepleri, ihbar/şikayet ve e-posta bildirimleri sonraki görevler kapsamındadır.
- `ddl-auto: update` yalnızca geliştirme içindir; üretimde sürümlü migrasyon (ör. Flyway) önerilir.
