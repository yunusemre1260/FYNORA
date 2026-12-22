# Merkezi Bildirim Sistemi (Notification)

## Amaç
Kullanıcıları ve kurum yöneticilerini sistemdeki önemli olaylardan uygulama içi bildirimlerle haberdar eder.
Harici e-posta/SMS/push entegrasyonu yoktur; tüm bildirimler `notifications` tablosunda saklanır.
Kullanıcılar arasında doğrudan mesajlaşma yoktur; bildirim içerikleri sabit, güvenli metinlerden oluşur.

## Bildirim türleri
| Tür | Alıcı | Tetikleyici |
|---|---|---|
| `MATCH_SUGGESTED` | Yeni önerinin LOST ve FOUND ilan sahipleri | Otomatik eşleştirme yeni bir `PENDING` öneri oluşturduğunda |
| `CLAIM_CREATED` | Talebin kurumunun aktif `INSTITUTION_MANAGER`'ları; kurum yoksa aktif `SUPER_ADMIN`'ler | Kullanıcı yeni sahiplik talebi oluşturduğunda |
| `CLAIM_APPROVED` | Talep sahibi | Yönetici talebi onayladığında (içerik "Teslim henüz tamamlanmadı" ifadesini içerir) |
| `CLAIM_REJECTED` | Talep sahibi | Yönetici talebi reddettiğinde veya aynı ilan için başka bir talep onaylanınca/teslim tamamlanınca talep otomatik reddedildiğinde (güvenli sabit açıklama; karar notu içeriğe yazılmaz) |
| `CLAIM_CANCELLED` | Talebin ilgili kurum yöneticileri / `SUPER_ADMIN` | Talep sahibi talebini iptal ettiğinde |
| `HANDOVER_COMPLETED` | Talep sahibi | Teslim tamamlandığında (tek bildirim; aynı olay için ayrıca `CLAIM_COMPLETED` üretilmez) |
| `CLAIM_COMPLETED` | — | Enum'da desteklenir; mevcut teslim akışında duplicate önlemek için ayrıca üretilmez |
| `CLAIM_SUBMITTED`, `SYSTEM` | — | Mevcut enum değerleri korunur |

### Alıcı seçimi (aktiflik kuralları)
- Alıcılar daima sunucu tarafında belirlenir; istemciden `userId`/`recipient` kabul edilmez.
- Kurumsal bildirimlerde yalnızca **aktif kurumun** (`InstitutionStatus.ACTIVE`) **aktif kullanıcı** (`UserStatus.ACTIVE`)
  `INSTITUTION_MANAGER` üyeleri hedeflenir (`InstitutionMembershipRepository.findActiveManagersByInstitutionId`).
- Kurumsuz (genel) ilanlarda kurum yöneticileri hedeflenmez; yalnızca aktif `SUPER_ADMIN` hesapları hedeflenir
  (`UserRepository.findByGlobalRoleAndStatus`).
- `SUSPENDED` kullanıcılar, `INACTIVE` kurum yöneticileri, `STAFF`/`MEMBER` veya yetkisiz kullanıcılar ve başka
  kurumların yöneticileri hedeflenmez.
- Kurum/muhatap filtreleri veritabanı sorgusunda uygulanır; alıcı başına ek sorgu (N+1) oluşturulmaz.

### Tekilleştirme (DB garantili)
- Aynı olay aynı alıcıya bir kez bildirilir; anahtar `(recipient_id, type, reference_type, reference_id)`'dir.
- PostgreSQL kısmi unique index ile güvence altındadır:
  `uk_notifications_event ON notifications (recipient_id, type, reference_type, reference_id)
  WHERE reference_type IS NOT NULL AND reference_id IS NOT NULL`.
  (Referanssız genel bildirimler kısmi index kapsamı dışındadır.)
- `NotificationRepository.insertIfAbsent` native `INSERT ... ON CONFLICT DO NOTHING` kullanır; eşzamanlı iki
  transaction'dan yalnızca biri kaydı oluşturur, diğeri hata almadan 0 satır etkilenmiş olarak devam eder.
  Böylece unique ihlalinin PostgreSQL transaction'ını abort edip ana iş işlemini geri alması engellenir.
- Eşleştirme akışında `MatchOrchestrationService` yalnızca **yeni oluşturulan** öneriler için bildirim tetikler;
  mevcut `PENDING` güncellemeleri/`ACCEPTED`/`REJECTED` kayıtları yeni bildirim üretmez. Dispatcher retry'ında rollback
  olan denemenin bildirimleri de geri alınır; ikinci denemede öneri mevcut bulunduğu için yeni bildirim üretilmez.
- Tracked entity eklenmediği için (native insert) bildirim oluşturma talep sahibi/muhatap entity grafiğini değiştirmez.

## Transaction davranışı
- Bildirimler, ilgili iş işleminin (`NotificationService` çağrısının) **aynı transaction'ı içinde** oluşturulur:
  talep oluşturma/onay/ret/iptal, otomatik retler, teslim tamamlama ve eşleştirme önerisi oluşturma.
- İş işlemi rollback olursa bildirim de oluşmaz (örn. onay flush sırasında çakışırsa `CLAIM_APPROVED` ve varsa
  otomatik ret bildirimleri yazılmaz).
- Bildirim oluşturma hatası ana iş işlemini geri alır (güçlü tutarlılık tercih edildi; bildirimler iş sürecinin
  parçasıdır, sessizce kaybolmaz). Harici kanal entegrasyonu eklenirse outbox desenine geçilmelidir.
- **Eşleştirme güvenilirliği:** `NotificationService.createIfAbsent` DB hatasını `NotificationCreationException`
  olarak sarar (`notificationType`, `referenceType`, `referenceId` içerir; e-posta/isim gibi kullanıcı verisi içermez).
  `MatchOrchestrationService` bu hatada ilgili `suggestionId`, `lostReportId` ve `foundReportId` bilgilerini
  `ERROR` seviyesinde loglar ve hatayı yükselterek eşleştirme transaction'ının rollback'ini sağlar; böylece öneri
  oluşmadığı durum operasyonel loglarda görünür olur. `MatchDispatcher` bu hata türünü tanır, retry etmez (sonsuz
  döngü/ gereksiz tekrar yok) ve `ERROR` loglayarak işlemi sonlandırır; ana ilan işleminin başarısını etkilemez.

## API
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/notifications?page=&size=&sort=` | Kimlik doğrulamalı | Yalnızca oturum açmış kullanıcının bildirimleri (sayfalı, varsayılan en yeni önce; sıralama allowlist: `id, createdAt, readAt, type, isRead`, sayfa boyutu ≤ 100) |
| GET | `/api/notifications/unread-count` | Kimlik doğrulamalı | `COUNT` sorgusuyla okunmamış sayısı |
| PATCH | `/api/notifications/{id}/read` | Bildirim sahibi | Bildirimi okundu işaretler; başka kullanıcı için 403 |
| PATCH | `/api/notifications/read-all` | Kimlik doğrulamalı | Kullanıcının tüm okunmamış bildirimlerini tek UPDATE ile okundu yapar; başka kullanıcıların kayıtlarına dokunmaz |

Yanıt DTO'su `NotificationResponse`: `id, type, title, content, read, readAt, referenceType, referenceId, createdAt`.
Alıcı bilgisi veya hassas alan içermez. Silme endpoint'i yoktur.

## Entity / veritabanı
- Mevcut `Notification` entity'si korundu: `NotificationType` enum'una `CLAIM_CREATED, CLAIM_CANCELLED, CLAIM_COMPLETED`
  eklendi. Görev 9 ile gereksiz legacy `ix_notifications_recipient` ve `ix_notifications_is_read`
  indexleri kaldırıldı (`docs/migrations/2026-12-21_performance_index_cleanup.sql`); kalan indexler:
  `ix_notifications_recipient_created (recipient_id, created_at)`, `ix_notifications_recipient_is_read
  (recipient_id, is_read)` ve `uk_notifications_event`.
- `docs/migrations/2026-12-20_notification_module.sql` (idempotent): `notifications_type_check` yeni türlerle güncellenir,
  bileşik index `IF NOT EXISTS` ile eklenir; mevcut index/FK korunur.
- `docs/migrations/2026-12-21_notification_reliability.sql` (idempotent):
  1. `uk_notifications_event` kısmi unique index'ini oluşturmadan önce `(recipient_id, type, reference_type,
     reference_id)` referanslı kayıtlar arasında mükerrer olup olmadığını kontrol eder; mükerrer varsa otomatik silme
     yapmaz, `EXCEPTION` ile uygulamayı durdurur ve manuel çözüm için yönerge verir.
  2. `CREATE UNIQUE INDEX IF NOT EXISTS uk_notifications_event ... WHERE reference_type IS NOT NULL AND reference_id
     IS NOT NULL`.
  3. `CREATE INDEX IF NOT EXISTS ix_notifications_recipient_is_read ON notifications (recipient_id, is_read)`.
  Yerel test veritabanında iki kez çalıştırılarak idempotentliği doğrulanmıştır.

## Test kapsamı
- `NotificationServiceTest` (17) — her olay için doğru alıcı, aktif yönetici/SUPER_ADMIN sorgusu, native dedupe
  (`insertIfAbsent`), duplicate'te hata oluşmaması, güvenli içerik, otomatik ret içerikleri, düzeltilmiş iptal metni,
  bildirim hatasının `NotificationCreationException`'a sarılması, listeleme kapsamı/sıralama allowlist, okundu
  işaretleme/IDOR, unread-count, read-all.
- `NotificationControllerTest` (6) — 401, sayfalı liste, hassas alan yokluğu, unread-count, read, read-all, 400.
- `NotificationAuthorizationTest` (1, gerçek PostgreSQL) — kullanıcı başkasının bildirimini listeleyemez/okundu yapamaz;
  read-all yalnızca kendi bildirimlerini günceller.
- `NotificationRecipientIntegrationTest` (3, gerçek PostgreSQL) — aktif/SUSPENDED yönetici, STAFF/MEMBER hariç,
  başka kurum ve INACTIVE kurum yöneticisi hariç, aktif/SUSPENDED SUPER_ADMIN genel ilan hedeflemesi.
- `NotificationModuleIntegrationTest` (6, gerçek PostgreSQL, gerçek commit) — uçtan uca bildirim akışı, dedupe,
  ret/iptal/genel ilan hedeflemesi, transaction rollback'inde bildirimlerin kalmaması, onay/teslimde otomatik
  reddedilen taleplerin sahiplerine tek bildirim ve rollback, eşzamanlı iki transaction'da tek bildirim ve ham SQL
  duplicate denemesinin DB unique index ile reddedilmesi.
- `ClaimServiceTest` (24) ve `HandoverServiceTest` (8) — onay/teslimde otomatik reddedilen talepler için bildirim
  çağrılarının doğrulanması.
- `MatchOrchestrationServiceTest` (20) ve `MatchDispatcherTest` (12) — bildirim hatasında LOST/FOUND rapor id'leriyle
  loglama, rollback'e yükseltme, dispatcher'ın retry etmeden sonlandırması ve hata yaymaması.

## Görev 7.1 denetim bulguları durumu (Görev 7.2)
| Bulgu | Durum | Açıklama |
|---|---|---|
| B1 DB seviye dedupe | Çözüldü | Kısmi unique index `uk_notifications_event` + native `INSERT ... ON CONFLICT DO NOTHING` + mükerrer ön kontrol migration'ı. |
| B2 Pasif kullanıcı hedeflemesi | Çözüldü | Yalnızca `ACTIVE` kullanıcı/kurum/`SUPER_ADMIN` hedeflenir; filtreler DB sorgusunda. |
| B3 Otomatik ret bildirimleri | Çözüldü | Onay ve teslimde otomatik `REJECTED` yapılan her talep sahibine tek güvenli `CLAIM_REJECTED` bildirimi; zaten `REJECTED` olanlara tekrar gönderilmez. |
| B4 Bildirim hatası / matching | Kısmen (bilinçli karar korundu) | Claim/Handover'da aynı transaction güçlü tutarlılık korundu; matching'de bildirim hatası `NotificationCreationException` ile rapor id'leri loglanıp rollback edilir, retry genişletilmedi, outbox'a geçilmedi. |
| B5 Index / performans | Çözüldü (arşivleme ertelendi) | `ix_notifications_recipient_is_read` eklendi; unique index aynı dedupe alanlarını kapsadığı için ikinci index oluşturulmadı. Bildirim tablosu büyümesi/arşivleme aşağıda teknik borç. |
| B6 Metin düzeltmesi | Çözüldü | `CLAIM_CANCELLED_CONTENT` dilbilgisi düzeltildi: "Bir sahiplik talebi, talep sahibi tarafından iptal edildi." |

## Bilinen sınırlamalar / teknik borçlar
- Bildirimler yalnızca uygulama içidir; okunmamış/toplu silme veya bildirim tercihleri yoktur.
- `CLAIM_COMPLETED` türü mevcut teslim akışında `HANDOVER_COMPLETED` ile çoğaltılmamak için üretilmez.
- Bildirim tablosu için otomatik silme/arşivleme veya saklama (retention) politikası yoktur; büyük tablolarda
  arşivleme/partitioning ileride değerlendirilmelidir.
- Harici kanal (e-posta/SMS/push) eklenirse güçlü tutarlılık yerine transactional outbox/async yayın desenine geçilmelidir.
- Native insert `created_at/updated_at` değerlerini `now()` ile yazar; entity üzerinden oluşturma yapılmadığı için
  JPA audit otomatik doldurması devre dışıdır (bilinçli tercih).
- Kurum yöneticisi hedeflemesi aynı kurumda birden fazla aktif yönetici varsa her birine birer kayıt oluşturur
  (alıcı başına tek kayıt; küçük yönetici sayıları için kabul edilebilir).
