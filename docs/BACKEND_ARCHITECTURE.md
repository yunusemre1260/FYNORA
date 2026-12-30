# FYNORA Backend Mimarisi

## Genel Bakış
FYNORA, çok kurumlu kayıp/buluntu yönetimi için Java 21 + Spring Boot 4 tabanlı modüler monolit
bir REST API'dir. Paket kökü `com.fynora`; her modül kendi `controller / service / repository /
entity / dto` katmanlarını içerir. Katmanlar arası iletişim servis arayüzleriyle yapılır, entity'ler
doğrudan API'den döndürülmez.

## Modüller ve Sorumluluklar
| Modül | Sorumluluk |
|---|---|
| `user` | Kayıt, giriş, JWT üretimi, kullanıcı durumu |
| `security` | JWT (HS256, issuer `fynora`) doğrulama, 401/403 JSON yanıtları, güncel kullanıcı çözümü |
| `institution` | Kurum, üyelik rolleri (`INSTITUTION_MANAGER`, `STAFF`, `MEMBER`), kurum erişim servisi |
| `category` | Merkezi kategori/alt kategori yönetimi, idempotent seed |
| `report` | Kayıp/buluntu ilanları, hibrit moderasyon, fotoğraf yükleme, arama/filtreleme |
| `storage` | `StorageService` soyutlaması; S3 uyumlu depo ve yerel disk |
| `matching` | Deterministik puanlama, eşleşme önerileri, eşzamanlı oluşturma/güncelleme, retry |
| `claim` | Sahiplik talepleri, kanıtlar, yönetici onay/ret/iptal akışı |
| `handover` | Teslim tamamlama, ilan kapatma, eşleşme/talep durum güncellemeleri |
| `notification` | Uygulama içi bildirimler, DB seviyesinde tekilleştirme, alıcı güvenliği |
| `common` | `ApiResponse`, `ErrorResponse`, `ErrorCode`, `ApiException`, global hata yönetimi |
| `config` | JPA auditing ve genel yapılandırmalar |

## Kimlik Doğrulama ve Yetkilendirme
- Access token: HS256, `iss=fynora`, `sub=userId`, `role=USER|SUPER_ADMIN`, `exp` (varsayılan 60 dk).
- `SecurityConfig`: stateless, CSRF kapalı; herkese açık uç noktalar health/auth/categories ve
  yayınlanmış ilan okumalarıdır. `/api/admin/**` SUPER_ADMIN veya INSTITUTION_MANAGER,
  `/api/admin/categories/**` yalnızca SUPER_ADMIN.
- Kurum kapsamı controller'da değil servislerde (`InstitutionAccessService`, `ClaimAccessService`)
  doğrulanır; başka kurum yöneticisi 403 alır.
- `CurrentUserService` her istekte kullanıcıyı DB'den çözer ve yalnızca `ACTIVE` hesapları kabul eder;
  `SUSPENDED` kullanıcı geçerli token taşısa bile korumalı işlemlerde 401 alır.
- Şifreler BCrypt ile saklanır. Kullanıcılar arası iletişim bilgisi paylaşımı yoktur.

## Transaction ve Eşzamanlılık
- Yazma servisleri `@Transactional`; kilit sırası daima `ItemReport` (`PESSIMISTIC_WRITE`) →
  `OwnershipClaim`/`MatchSuggestion`. Hibernate 7 kısıtı nedeniyle kilitli `ItemReport` okumalarında
  `@EntityGraph` kullanılmaz; stale entity riskine karşı kilit öncesi scalar projection kullanılır.
- `MatchSuggestion` ve `OwnershipClaim` üzerinde `@Version` iyimser kilitleme vardır; çakışmalar
  kullanıcı akışlarında 409'a, matching dispatcher'ında kontrollü retry'a çevrilir.
- Eşleştirme, ilan işlemi commit edildikten sonra `MatchDispatcher` üzerinden `REQUIRES_NEW`
  transaction'da çalışır; yalnızca `uk_matches_lost_found` (23505) ve optimistic conflict retry edilir.
- Bildirimler ilgili iş transaction'ı içinde native `INSERT ... ON CONFLICT DO NOTHING` ile yazılır;
  `uk_notifications_event` kısmi unique index'i eşzamanlı duplicate'leri engeller. Bildirim hatası
  iş transaction'ını geri alır; matching'de hata rapor ID'leriyle loglanır ve retry edilmez.

## Veritabanı ve Migration
PostgreSQL 18, JPA/Hibernate `ddl-auto: update` (geliştirme). Mevcut veritabanında migration'lar
sırasıyla uygulanır (tümü idempotent):
1. `docs/migrations/2026-12-20_report_module.sql`
2. `docs/migrations/2026-12-20_matching_module.sql`
3. `docs/migrations/2026-12-20_claim_module.sql`
4. `docs/migrations/2026-12-20_notification_module.sql`
5. `docs/migrations/2026-12-21_notification_reliability.sql`
6. `docs/migrations/2026-12-21_performance_index_cleanup.sql`
7. `docs/migrations/2026-12-28_privacy_module.sql`
8. `docs/migrations/2026-12-29_drop_user_phone.sql`
9. `docs/migrations/2026-12-29_report_photo_preview.sql`
10. `docs/migrations/2026-12-30_report_flags.sql`
11. `docs/migrations/2026-12-30_direct_handover.sql`

Mevcut CHECK/FK/UNIQUE kısıtları korunur; canlı veri silinmez.

## Doğrudan teslim (kurumsuz ilan)
Kurumu olmayan buluntu ilanında bulan kişi `handoverMode` seçer: `SECURITY_DESK` (güvenliğe bıraktım) veya `IN_PERSON`
(elden vereceğim). Cevabı bulan kişi değerlendirir (`DirectClaimService`); elden teslimde yer ve saat iki tarafça
kabul edilince sahibine 4 haneli kod gösterilir. `handoverMode` boş olan veya kurumu olan ilanlar yönetici onaylı akışta
kalır. `FYNORA_DIRECT_HANDOVER=false` seçeneği yeni ilanlarda kapatır; açılmış ilanlar kendi yolunda tamamlanır.
Buluşma olmazsa bulan kişi `drop-off` ile ilanı `SECURITY_DESK` yoluna çevirir; kabul edilmiş cevap geçerli kalır.
Kategori adında kimlik, belge, kart veya takı geçen eşya elden verilemez.

## Yapılandırma ve Ortam Değişkenleri
- `JWT_SECRET`: en az 32 bayt HS256 anahtarı (zorunlu, koda/yaml'a yazılmaz).
- `DB_PASSWORD`: PostgreSQL parolası (zorunlu).
- `FYNORA_STORAGE_PATH`: fotoğraf/kanıt depolama dizini (opsiyonel, yapılandırılabilir).
- `fynora.matching.*`: `min-score`, `max-date-window-days`, `candidate-limit`, `cross-institution-allowed`.

## Test Mimarisi
- Unit/MockMvc testleri DB gerektirmez; gerçek entegrasyon testleri yerel PostgreSQL (`fynora_db`)
  üzerinde çalışır ve `JWT_SECRET` gerektirir.
- `@Transactional` testler geri alınır; gerçek commit/rollback ve eşzamanlılık testleri
  `TransactionTemplate` + `@AfterEach` temizliği kullanır.
- Kapsam ayrıntıları: `docs/TEST_RELIABILITY_REPORT.md`, modül dokümanları ve `docs/API_ENDPOINTS.md`.

## Bilinen Sınırlamalar / Teknik Borç
- Bildirimler uygulama içindedir; kayıp ilanına eşleşme, talep kararı ve ilan incelemesi ayrıca e-postayla
  gönderilir (`NotificationMailer`, commit sonrası, yalnızca doğrulanmış adrese,
  eşleşmede kişi başına saatte 1). Günlük e-posta payları `MailQuota` içindedir; `AccountMailer` doğrulama ve
  "şifren değişti" e-postalarını gönderir.
  Saklama/arşivleme politikası yoktur.
- E-postalar bellekteki kuyruktan gider: gönderim anında sunucu kapanırsa o e-posta kaybolur, site içi bildirim
  kalır. Kayıp kabul edilemez hale gelirse transactional outbox mimarisine geçilmelidir.
- Offset tabanlı sayfalama büyük tablolarda derin sayfalarda yavaşlayabilir.
- Şifre değişince eski token'lar reddedilir (`users.sessions_valid_from`); tekil token iptali yoktur. Kullanıcı `SUSPENDED` yapıldığında yeni istekler `CurrentUserService`
  kontrolüyle reddedilir, ancak token'ın kendisi `exp` süresine kadar teknik olarak geçerlidir.
- Production profili, sürümlü migration aracı (Flyway/Liquibase) ve rate limiting henüz yoktur.
