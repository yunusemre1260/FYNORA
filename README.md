# FYNORA – Kayıp ve Buluntu Eşya Yönetim Platformu (Backend)

FYNORA, kayıp ve bulunan eşyaların dijital ortamda yönetilmesini, olası eşleşmelerin tespit edilmesini,
gerçek sahiplerin doğrulanmasını ve eşya teslimatını güvenli biçimde yönetmeyi amaçlayan **çok kurumlu**
bir web platformudur. Üniversiteler, hastaneler, havalimanları, oteller, alışveriş merkezleri, kütüphaneler,
belediyeler ve özel işletmeler gibi farklı kurumlarda kullanılabilecek şekilde modüler monolit olarak
tasarlanmıştır.

Bu depo, platformun **Spring Boot backend** uygulamasını içerir (`backend/`).

## Teknolojiler
- Java 21, Spring Boot 4.0.11, Maven
- Spring Web MVC, Spring Data JPA (Hibernate 7), PostgreSQL 18
- Spring Security + OAuth2 Resource Server (JWT, HS256)
- Bean Validation, JUnit 5, Mockito, Spring Boot Test (MockMvc)

## Mevcut Özellikler
- **Kimlik doğrulama:** Kayıt/giriş (`/api/auth/**`), BCrypt parola özeti, HS256 JWT (issuer doğrulamalı),
  stateless güvenlik zinciri, standart JSON 401/403 yanıtları (`WWW-Authenticate: Bearer` dahil).
- **Kategori yönetimi:** Hiyerarşik kategoriler, idempotent başlangıç seed'i (10 üst + 13 alt kategori),
  yalnızca SUPER_ADMIN yönetimi, pasifleştirme. → [docs/CATEGORY_MODULE.md](docs/CATEGORY_MODULE.md)
- **İlan yönetimi:** LOST/FOUND ilanları, hibrit moderasyon (kural tabanlı şüphe tespiti → PENDING_REVIEW),
  yönetici onay/red/arşiv, kapatma, gelişmiş arama/filtreleme/sayfalama, kurum bazlı yetkilendirme.
  → [docs/REPORT_MODULE.md](docs/REPORT_MODULE.md)
- **Fotoğraf depolama:** Yapılandırılabilir yerel depolama (proje klasörü dışında), magic-byte tür doğrulaması
  (JPEG/PNG/WEBP), boyut/sayı sınırı, yetkili erişim; ileride S3'e geçişe uygun `StorageService` soyutlaması.
  → [docs/FILE_STORAGE.md](docs/FILE_STORAGE.md)
- **Otomatik eşleştirme:** Deterministik, yerel puanlama (kategori, marka, renk, model, ayırt edici özellikler,
  tarih, kurum/konum, metin benzerliği; ağırlık toplamı 100), eşik 65, hibrit tetikleme (commit sonrası) ve
  eşzamanlı çift oluşturmaya karşı unique-constraint + retry koruması; ilan sahibi ve kurum yöneticisi uçları.
  → [docs/MATCHING_MODULE.md](docs/MATCHING_MODULE.md)
- **Sahiplik talebi ve teslim:** Buluntu ilanlarına sahiplik talebi oluşturma, özel doğrulama bilgileri ve
  kanıtlar (metin + dosya), kurum yöneticisi onay/ret, onay sonrası teslim tamamlama (talep `COMPLETED`, ilan
  `CLOSED`, eşleşme `ACCEPTED`), eşzamanlı onay/teslim koruması ve kurum bazlı yetkilendirme.
  → [docs/CLAIM_MODULE.md](docs/CLAIM_MODULE.md)
- **Merkezi bildirim sistemi:** Eşleşme önerisi, talep oluşturma/onay/ret/iptal ve teslim tamamlama olaylarında
  ilgili kullanıcı veya kurum yöneticisine uygulama içi bildirim; dedupe, kullanıcıya özel listeleme/okundu işaretleme,
  okunmamış sayacı. → [docs/NOTIFICATION_MODULE.md](docs/NOTIFICATION_MODULE.md)
- **Ortak altyapı:** `ApiResponse` / `ErrorResponse`, `GlobalExceptionHandler`, JPA auditing (`BaseEntity`),
  sağlık uç noktası (`/api/health`).

Tüm uç noktalar ve hata kodları: [docs/API_ENDPOINTS.md](docs/API_ENDPOINTS.md)

## Kurulum ve Çalıştırma
### Gereksinimler
- JDK 21
- PostgreSQL 18 (veritabanı: `fynora_db`)
- Maven Wrapper (`mvnw` / `mvnw.cmd`) yeterlidir

### Ortam değişkenleri (kaynak koda yazılmaz)
| Değişken | Zorunlu | Açıklama |
|---|---|---|
| `DB_PASSWORD` | Evet | PostgreSQL `postgres` kullanıcısının parolası (`application.yaml` içinde `${DB_PASSWORD}`) |
| `JWT_SECRET` | Evet | HS256 imzalama anahtarı; en az 32 bayt. Tanımlı değilse/kısaysa uygulama başlamaz |
| `FYNORA_STORAGE_PATH` | Hayır | Fotoğraf depolama kökü (varsayılan `${user.home}/fynora/uploads`) |

PowerShell örneği:
```powershell
$env:DB_PASSWORD = "<postgres-parolasi>"
$env:JWT_SECRET = "<en-az-32-bayt-rastgele-anahtar>"
$env:FYNORA_STORAGE_PATH = "D:\fynora\uploads"
cd backend
.\mvnw.cmd spring-boot:run
```

> Geliştirmede `application.yaml` içindeki `ddl-auto: update` şemayı otomatik günceller. Mevcut bir
> veritabanında Görev 4 geçişi için `docs/migrations/2026-12-20_report_module.sql` ve Görev 5.2 için
> `docs/migrations/2026-12-20_matching_module.sql` çalıştırılmalıdır (eski enum CHECK kısıtları Hibernate
> tarafından otomatik düzeltilmez).
>
> Eşleştirme ayarları `fynora.matching.*` altındadır (`min-score: 65`, `max-date-window-days: 30`,
> `candidate-limit: 200`, `cross-institution-allowed: true`).
>
> Görev 6 için mevcut bir veritabanında `docs/migrations/2026-12-20_claim_module.sql`, Görev 7 için
> `docs/migrations/2026-12-20_notification_module.sql` ve Görev 7.2 güvenilirlik/index değişiklikleri için
> `docs/migrations/2026-12-21_notification_reliability.sql` ve Görev 9 index temizliği için
> `docs/migrations/2026-12-21_performance_index_cleanup.sql` de çalıştırılmalıdır.

### Testler
```powershell
$env:JWT_SECRET = "<en-az-32-bayt>"
# DB_PASSWORD zaten ayarlıysa:
cd backend
.\mvnw.cmd test
```
- `FynoraBackendApplicationTests.contextLoads` ve `ReportModuleIntegrationTest` gerçek PostgreSQL ve
  `JWT_SECRET` gerektirir (integration test transaction içinde çalışır ve geri alınır).
- Diğer tüm testler veritabanı bağlantısı olmadan çalışır.

## Proje Yapısı
```
backend/src/main/java/com/fynora/
├── common/       # ApiResponse, ErrorResponse, hata yönetimi, BaseEntity, /api/health
├── config/       # JPA auditing
├── security/     # SecurityConfig, JwtService, JwtProperties, 401/403 handler'ları
├── storage/      # StorageService soyutlaması ve yerel depolama
├── user/         # Kullanıcı entity, kayıt/giriş
├── institution/  # Kurum, üyelik, kurum bazlı yetkilendirme
├── category/     # Kategori modülü
├── report/       # İlan ve fotoğraf modülü
├── matching/     # Otomatik eşleştirme modülü
├── claim/        # Sahiplik talebi modülü
├── handover/     # Teslim modülü
├── notification/ # Merkezi bildirim sistemi
docs/             # Modül ve API dokümantasyonu, veritabanı geçiş scriptleri
```

## Dokümantasyon
- [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) — Railway + Vercel bulut yayınlama rehberi
- [docs/API_ENDPOINTS.md](docs/API_ENDPOINTS.md) — uç noktalar, yetkiler, hata kodları
- [docs/REPORT_MODULE.md](docs/REPORT_MODULE.md) — ilan modülü
- [docs/MATCHING_MODULE.md](docs/MATCHING_MODULE.md) — otomatik eşleştirme modülü
- [docs/CLAIM_MODULE.md](docs/CLAIM_MODULE.md) — sahiplik talebi ve teslim modülü
- [docs/NOTIFICATION_MODULE.md](docs/NOTIFICATION_MODULE.md) — merkezi bildirim sistemi
- [docs/CATEGORY_MODULE.md](docs/CATEGORY_MODULE.md) — kategori modülü
- [docs/FILE_STORAGE.md](docs/FILE_STORAGE.md) — fotoğraf depolama
