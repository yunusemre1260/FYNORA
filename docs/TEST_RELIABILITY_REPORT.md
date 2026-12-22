# FYNORA – Görev 8: Test Güvenilirliği Raporu

## Amaç
Kritik iş akışlarının gerçek PostgreSQL, gerçek Spring transaction sınırları, rollback ve eşzamanlılık
koşullarında doğru çalıştığını kanıtlayan testleri tamamlamak. Bu görevde üretim kodu değiştirilmedi,
migration/şema değiştirilmedi.

## Yeni / Güncellenen Testler

| Sınıf | Metot | Tür | Gerçek PostgreSQL | Kanıtladığı davranış |
|---|---|---|---|---|
| `MatchNotificationFailureIntegrationTest` | `notificationDbFailure_rollsBackSuggestionAndNotifications_andThrowsNotificationCreationException` | Gerçek PG entegrasyon (gerçek commit/rollback) | Evet | `notifications` tablosu ayrı bağlantıda `EXCLUSIVE` kilitlenir; Hikari `lock_timeout=300ms` ile `INSERT ... ON CONFLICT DO NOTHING` gerçek PostgreSQL hatası (lock timeout) verir. `NotificationCreationException` yayılır; `match_suggestions` ve yeni `MATCH_SUGGESTED` bildirimleri rollback olur; önceden var olan `SYSTEM` bildirimi korunur. |
| `MatchNotificationFailureIntegrationTest` | `dispatcher_notificationFailure_isLoggedAsRollbackAndNotRetried_withRealPostgres` | Gerçek PG entegrasyon + Logback appender | Evet | `MatchDispatcher` bildirim hatasında retry etmez: orchestration ve dispatcher logları tam birer kez üretilir (`onReportPublished`, `raporId`), öneri ve bildirim kalmaz. |
| `HandoverMatchExpiryIntegrationTest` | `handoverCompletion_rollback_leavesNoHandoverStatusChangesOrNotifications` | Gerçek PG entegrasyon (gerçek rollback) | Evet | Teslim transaction'ında bilinçli hata sonrası handover oluşmaz; ilan `PUBLISHED`, onaylı talep `APPROVED`, diğer talep `PENDING` kalır; `HANDOVER_COMPLETED` ve otomatik `CLAIM_REJECTED` bildirimleri oluşmaz; eşleşmeler `PENDING`/`REJECTED` olarak korunur. |
| `ClaimConcurrencyIntegrationTest` | `raceApproveVsCancel_terminalStateIsCancelled_andReportStaysPublished` (güçlendirildi) | Gerçek PG, iki thread, iki ayrı transaction | Evet | `CLAIM_APPROVED` yalnızca onay başarılıysa tam 1 kez; `CLAIM_CANCELLED` iptal başarılı olduğu için tam 1 kez; duplicate yok; talep `CANCELLED`, ilan `PUBLISHED`. |
| `ClaimConcurrencyIntegrationTest` | `raceCompleteHandoverVsCancel_neverDeliversCancelledClaim` (güçlendirildi) | Gerçek PG, iki thread, iki ayrı transaction | Evet | Teslim kazanırsa tam 1 `HANDOVER_COMPLETED`, 0 `CLAIM_CANCELLED`; iptal kazanırsa 0 `HANDOVER_COMPLETED`, tam 1 `CLAIM_CANCELLED`; duplicate yok; handover/ilan/eşleşme durumları kazananla tutarlı. |

## Kapsam değerlendirmesi
- **Test A:** Gerçek PostgreSQL hatası şema değiştirilmeden kilit/timeout ile üretildi; mock kullanılmadı.
  Rollback, önceki kayıtların korunumu, hata türü ve dispatcher'ın retry etmemesi kanıtlandı.
- **Test B:** Bildirimler doğrudan `notifications` tablosundan yeni transaction'da sorgulanarak doğrulandı.
- **Test C:** Mevcut gerçek yarış testlerine eksik bildirim tutarlılığı assertion'ları eklendi; yarışlar
  `CountDownLatch` ile iki ayrı thread ve `TransactionTemplate` ile ayrı transaction kullanır.
- **Test D:** Unique constraint/optimistic conflict/notification failure/permanent failure ayrımı mevcut
  `MatchDispatcherTest` unit testleriyle kapsanıyor; bildirim hatası + retry olmaması ayrıca gerçek
  PostgreSQL entegrasyon testiyle (`MatchNotificationFailureIntegrationTest`) kanıtlandı.
- **Test E:** Kurumlu/kurumsuz ilan, aktif/pasif yönetici, INACTIVE kurum, STAFF/MEMBER, aktif/pasif
  SUPER_ADMIN senaryoları mevcut `NotificationRecipientIntegrationTest` (gerçek PostgreSQL) tarafından
  zaten kapsanıyor; tekrar test eklenmedi.
- **Test F:** Kullanıcı izolasyonu (liste, okundu, read-all, IDOR) mevcut `NotificationAuthorizationTest`
  (gerçek PostgreSQL) ve `NotificationControllerTest`/`NotificationServiceTest` tarafından kapsanıyor;
  alıcı istemciden belirlenemez, DTO hassas alan içermez.

## Eksik kalanlar / üretim kodu değişikliği gerektiren noktalar
- Bildirim insert hatasının `ClaimService`/`HandoverService` ana transaction'ını rollback ettiği gerçek
  PostgreSQL testi (aynı kilit/timeout tekniğiyle eklenebilir); teslim rollback testi bu davranışı dolaylı
  olarak kapsıyor.
- `uk_matches_lost_found` çakışması sonrası dispatcher'ın ikinci denemesinde duplicate bildirim
  üretmediğinin gerçek PG entegrasyon testi (unit test ve mevcut matching concurrency testi ile kısmen
  kapsanıyor).
- Derin sayfalama/performans testi (yükleme testi) yok.

## Çalıştırma Sonuçları
- Önceki test sayısı: 356
- Yeni eklenen test sayısı: 3 (2 Test A + 1 Test B); 2 mevcut Test C metoduna ek assertion eklendi.
- Toplam test: **359**
- Başarılı: **359**, Başarısız: **0**, Atlanan: **0**
- `mvnw clean test` (gerçek PostgreSQL, `JWT_SECRET` ortam değişkeniyle): **BUILD SUCCESS**
- Test sonrası DB: users/reports/matches/claims/handovers/notifications/institutions = 0,
  categories = 23 seed kaydı korunuyor.
