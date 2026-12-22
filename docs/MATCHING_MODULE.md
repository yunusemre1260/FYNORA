# Otomatik Eşleştirme Modülü (Matching)

## Amaç
Yayındaki kayıp (`LOST`) ve buluntu (`FOUND`) ilanları arasında olası eşleşmeleri deterministik, yerel ve
test edilebilir bir puanlama ile tespit eder; ilan sahiplerine ve yetkili kurum yöneticilerine öneri olarak sunar.
**Eşleşme önerisi sahipliğin kanıtı değildir**; sahiplik/teslimat akışlarında yalnızca referans olarak kullanılır.

## Yapılandırma (`application.yaml` → `fynora.matching`)
| Özellik | Varsayılan | Doğrulama | Açıklama |
|---|---:|---|---|
| `min-score` | 65 | 0–100 | Öneri oluşturma eşiği |
| `max-date-window-days` | 30 | > 0 | Aday penceresi ve tarih puanındaki azalma süresi |
| `candidate-limit` | 200 | > 0 | Bir ilan için değerlendirilen en fazla aday |
| `cross-institution-allowed` | true | — | Farklı kurum ilanları arası eşleşmeye izin |

`MatchingProperties` record'u `@EnableConfigurationProperties` ile `MatchingConfig` üzerinden kaydedilir;
geçersiz değerler uygulama başlangıcında açıklayıcı `IllegalArgumentException` ile reddedilir.

## Puanlama algoritması (`MatchScoringService`)
Tamamen saf, deterministik, harici servis/bağımlılık gerektirmeyen motor. Gizli sahiplik kanıtları
(`ItemPrivateDetail`) asla kullanılmaz.

| Kriter | Ağırlık | Puanlama |
|---|---:|---|
| Kategori | 25 | Aynı id = 100; üst↔alt ilişki = 80; aynı kök farklı dal = 40; farklı köklerde biri "Diğer" = 50; **aksi hâlde diskalifiye** (hard gate) |
| Marka | 15 | Birebir = 100; biri diğerini içeriyor = 70; token Dice ≥ 0.5 = 60; aksi 0 |
| Renk | 15 | Eş anlamlı sözlüğüyle (`siyah↔black` vb.) token kümesi aynı = 100; Dice ≥ 0.5 = 70; aksi 0 |
| Model | 10 | Birebir = 100; Dice ≥ 0.6 = 70; içerme = 50; aksi 0 |
| Ayırt edici özellikler | 10 | Token Dice × 100 (iki tarafta da en az 2 anlamlı token gerekir) |
| Tarih | 10 | `found.incidentAt - lost.incidentAt`: −1 saat..24 saat = 100; 24 saat..`max-date-window-days` doğrusal düşüş; dışı 0; buluntu kayıptan 1 saatten fazla önceyse 0 |
| Kurum ve konum | 10 | İki kurum da doluysa: konum Dice × 0.5 + (aynı kurum ? 50 : 0); en az biri boşsa: konum Dice × 100 |
| Başlık ve açıklama | 5 | Token Dice × 100 |

**Metin normalizasyonu:** Türkçe locale (`tr-TR`) ile küçük harf → diakritik katlama (`ı→i, ğ→g, ü→u, ş→s, ö→o, ç→c`) → tokenizasyon (`\p{L}\p{N}+`, stopword ve tek harfliler atılır) → Dice katsayısı (`2·|A∩B|/(|A|+|B|)`).

**Eksik veri ve normalizasyon:**
- Erişilemeyen kriterlerin (iki tarafta da boş) ağırlığı paydadan düşülür: `normalized = Σ(w·s) / Σ(w_available)`.
- Coverage factor: `min(1, W_available / 60)` — seyrek ilanlar cezalandırılır (yalnız zorunlu alanlar → 50/60).
- Minimum kanıt kapısı: isteğe bağlı dört alandan (marka, renk, model, ayırt edici özellik) hiçbiri erişilebilir
  değilse ve başlık+açıklama benzerliği < 60 ise öneri üretilmez (`INSUFFICIENT_EVIDENCE`).
- Sonuç her zaman `[0, 100]` aralığına kırpılır; `similarityScore = totalScore / 100` olarak 4 ondalık
  `BigDecimal` (0.0000–1.0000) saklanır; kullanıcıya `Math.round(totalScore)` (0–100) gösterilir.
- Kullanıcı arayüzü için `confidenceLabel`: ≥80 `HIGH`, ≥65 `MEDIUM`, altı `LOW`.

## Entity ve veritabanı
`MatchSuggestion` mevcut alanları korunarak genişletildi:
- Yeni: `decidedBy` (User, nullable), `decidedAt`, `decisionNote` (1000), `scoreBreakdown` (text),
  `version` (`@Version`, iyimser kilitleme; varsayılan 0).
- Yeni indexler: `ix_matches_lost_report`, `ix_matches_found_report`.
- Korunanlar: `similarityScore numeric(5,4)`, `status`, `lostReport`, `foundReport`, `uk_matches_lost_found`,
  `match_suggestions_status_check` (`PENDING, ACCEPTED, REJECTED, EXPIRED`).

`docs/migrations/2026-12-20_matching_module.sql` artık kendi başına uygulanabilir ve **idempotent**tir:
yeni kolonlar (`ADD COLUMN IF NOT EXISTS`), `version`, indexler (`CREATE INDEX IF NOT EXISTS`),
`decided_by` yabancı anahtarı (koşullu DO bloğu) ve eski `users_global_role_check` kısıtının düzeltilmesi
(`SYSTEM_ADMIN` → `SUPER_ADMIN`) tek script'te yer alır. CHECK ve UNIQUE kısıtlarına dokunulmaz.

`scoreBreakdown` biçimi: `CATEGORY=100.0/25;BRAND=NA/15;...` (`NA` = erişilemeyen kriter).

## İş kuralları
1. Yalnızca `PUBLISHED` ilanlar aday olur/üretilir.
2. Yalnızca `LOST ↔ FOUND`; `lostReport` daima LOST, `foundReport` daima FOUND.
3. Aynı ilan kendisiyle eşleşmez.
4. Aynı kullanıcının ilanları otomatik eşleşmez.
5. Farklı kurumlar arası eşleşme varsayılan olarak açıktır (`cross-institution-allowed`).
6. Çift başına tek kayıt (`uk_matches_lost_found`); mevcut `PENDING` güncellenir, `ACCEPTED`/`REJECTED`
   otomatik değiştirilmez, geçersizleşen `PENDING` → `EXPIRED`; `EXPIRED` çift yeniden geçerli olursa `PENDING`'e canlanır.
7. İlan güncellemesi: yayındaysa yeniden puanlanır; incelemeye düşerse/artık aday değilse bekleyen öneriler `EXPIRED`.
8. İlan kapanınca/reddedilince/arşivlenince ilgili `PENDING` öneriler `EXPIRED`; `ACCEPTED` korunur.
9. `PENDING` öneri yönetici tarafından reddedilebilir (`REJECTED` + üç karar alanı); diğer durumlarda 409.

## Tetikleme ve transaction/eşzamanlılık
- `ReportService` ilan oluşturma/onay/güncelleme/kapatma/red/arşivleme akışlarında `MatchDispatcher` çağırır.
- `MatchDispatcher` işlemi **transaction commit sonrası** (`TransactionSynchronization.afterCommit`) ayrı bir
  `REQUIRES_NEW` transaction'da çalıştırır; eşleştirme hatası ilan API yanıtını etkilemez (kullanıcıya 500 yansımaz).
  Bu zincir gerçek PostgreSQL ve gerçek Spring transaction yöneticisiyle `MatchAfterCommitIntegrationTest` içinde
  uçtan uca doğrulanır (`ReportService.create → commit → afterCommit → REQUIRES_NEW → MatchSuggestion`).
- **Yarış durumu 1 (yeni çift):** İşlem A (LOST) ve İşlem B (FOUND) aynı anda aynı çifti oluşturmaya çalışabilir.
  1. İşlenen ilan satırı `PESSIMISTIC_WRITE` (`findForMatchingById`) ile kilitlenir.
  2. Farklı ilanlardan gelen yarışta `uk_matches_lost_found` (SQLState 23505 + kısıt adı) ihlali oluşursa dispatcher
     bunu yutar ve yeni transaction'da (en fazla 3 deneme) yeniden çalıştırır; ikinci denemede mevcut `PENDING` kayıt
     bulunup güncellenir. Yalnızca bu unique kısıt ve iyimser kilit çakışmaları retry edilir; CHECK/NOT NULL/FK gibi
     diğer hatalar retry edilmez, rapor kimliği ve istisna ile `ERROR` seviyesinde loglanır.
- **Yarış durumu 2 (yönetici kararı vs otomatik güncelleme):**
  1. `MatchSuggestion` üzerinde `@Version` iyimser kilitleme vardır; otomatik eşleştirme eski sürüme dayanan
     güncelleme denediğinde Hibernate optimistic-lock hatası verir. Dispatcher `OptimisticLockingFailureException`'ı
     da retry eder; yeni denemede güncel satır (`REJECTED`/`ACCEPTED`) okunur ve dokunulmaz.
  2. `dismiss` öneriyi `findForUpdateById` ile `PESSIMISTIC_WRITE` kilidi altında yükler; eşzamanlı dismiss'ler
     sıraya girer, otomatik güncelleme kilit bırakılana kadar bekler. Beklenmeyen bir iyimser çakışmada 409 döner.
  Bu davranış `MatchConcurrencyIntegrationTest` (gerçek iki thread, dismiss + otomatik yeniden puanlama) ile doğrulanır.
- **Aday limiti ve mevcut öneriler:** Aday sorgusu `candidate-limit` ile sınırlıdır; ancak mevcut önerilerin karşı
  ilanları limit dışında kalmışsa ayrı bir toplu sorguyla (`findDetailsForIds`) her zaman değerlendirilir. Sırf
  limit dışında kaldığı için geçerli `PENDING` öneri `EXPIRED` yapılmaz; yalnızca gerçekten değerlendirilip kural/eşik
  dışı kalan öneriler `EXPIRED` olur. Bu davranış `MatchCandidateLimitIntegrationTest` ile doğrulanır.
- Performans: adaylar tek sorguda `@EntityGraph` ile toplu yüklenir (N+1 yok); mevcut öneriler tek sorguda çekilip
  bellekte haritalanır; kategoriler eşleştirme başında bir kez yüklenip `CategoryCatalog` olarak kullanılır.

## Repository sorguları
- `ItemReportRepository.findForMatchingById` — `PESSIMISTIC_WRITE` kilitli okuma (EntityGraph kullanılmaz;
  Hibernate 7'de kilit + dış birleştirme uyumsuzluğu nedeniyle).
- `ItemReportRepository.findMatchingCandidates` — karşı tür, PUBLISHED, farklı ilan/kullanıcı, tarih penceresi,
  opsiyonel aynı kurum filtresi; `@EntityGraph` ile toplu.
- `MatchSuggestionRepository` — çift sorgusu, ilan bazlı PENDING/expire sorguları, `EntityGraph`'lı liste/detay ve
  `JpaSpecificationExecutor` ile yönetim listesi.

## API
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/reports/my/{reportId}/matches` | İlan sahibi | İlanın `PENDING`/`ACCEPTED` önerileri (puan azalan) |
| GET | `/api/reports/my/{reportId}/matches/{matchId}` | İlan sahibi | Özet + karşı ilanın herkese açık detayı + puan dökümü |
| GET | `/api/admin/matches?status=&institutionId=&page=&size=&sort=` | SUPER_ADMIN / kurum yöneticisi (kendi kurumu) | Yönetim listesi |
| GET | `/api/admin/matches/{id}` | SUPER_ADMIN / ilgili kurum yöneticisi | Detay (iki ilan özeti + döküm + karar bilgisi) |
| PATCH | `/api/admin/matches/{id}/dismiss` | SUPER_ADMIN / ilgili kurum yöneticisi | `PENDING → REJECTED`, opsiyonel `{note}` (en fazla 1000 karakter; controller ve servis katmanında doğrulanır) |

Kullanıcı DTO'larında karşı ilanın sahibinin kimliği/e-postası/telefonu, `privateDetail` veya `moderationNote` yer almaz.

## Test kapsamı
- `MatchScoringServiceTest` (21) — tüm kriterler, kapılar, normalizasyon, coverage factor, tarih sınırları,
  Türkçe locale/katlama, determinizm, 0–100 sınırı, ağırlık toplamı, yapılandırma doğrulaması.
- `MatchOrchestrationServiceTest` (19) — aday kuralları, yönlendirme, upsert/güncelleme/expire/canlandırma,
  ACCEPTED/REJECTED korunması, aday limiti dışındaki mevcut PENDING'lerin korunması/geçersizleşmesi.
- `MatchDispatcherTest` (11) — afterCommit ertesi, REQUIRES_NEW yürütme, yalnızca `uk_matches_lost_found` (23505)
  ve iyimser kilit çakışmasında retry, farklı unique/CHECK ihlallerinde retry yok, kalıcı hatada yutma.
- `MatchQueryServiceTest` (16) — sahip/yabancı/müdür/süper yönetici yetkileri, görünürlük durumları, dismiss,
  servis katmanı not uzunluğu doğrulaması (1000 karakter sınırı).
- `MatchControllerTest` (9) — 401/403/400, filtreler, hassas alan yokluğu, doğrulama.
- `MatchModuleIntegrationTest` (6) — gerçek PostgreSQL ile uçtan uca akışlar (transaction rollback).
- `MatchConcurrencyIntegrationTest` (2) — eşzamanlı karşılıklı yayın (tek öneri) ve eşzamanlı dismiss + otomatik
  yeniden puanlama (REJECTED kararı korunur); gerçek iki thread.
- `MatchAfterCommitIntegrationTest` (1) — `ReportService.create/close` gerçek commit → afterCommit → REQUIRES_NEW zinciri.
- `MatchCrossInstitutionRestrictionIntegrationTest` (4) — `cross-institution-allowed=false` gerçek DB davranışı.
- `MatchCandidateLimitIntegrationTest` (1) — `candidate-limit=1` iken mevcut geçerli PENDING önerinin korunması.

## Bilinen sınırlamalar
- Yönetici `ACCEPTED` geçişini tetiklemez; sahiplik/teslimat akışına bırakılmıştır.
- `EXPIRED` öneriler kullanıcıya/yöneticiye listelenmez (kayıt olarak kalır).
- İleri ölçek için eşleştirme async kuyruğa taşınabilir (tek giriş noktası orkestrasyon servisidir).
- `distinguishingFeatures` alanı henüz `ReportModerationService` tarafından taranmıyor (önceki görevden devam eden not).
