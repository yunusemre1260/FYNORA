# Sahiplik Talebi ve Teslim Modülü (Claim / Handover)

## Amaç
Otomatik eşleştirme yalnızca olası bir eşleşme önerir; **sahiplik kanıtı değildir**. Bu modül kullanıcının
bulunan eşya için sahiplik talebi oluşturmasını, kurum yöneticisinin özel doğrulama bilgilerini ve kanıtları
inceleyerek karar vermesini, onaydan sonra teslimin yetkili kontrolünde tamamlanmasını yönetir.
Kullanıcılar arasında doğrudan mesajlaşma veya iletişim bilgisi paylaşımı yoktur.

## Entity ve veritabanı
Mevcut `OwnershipClaim`, `ClaimEvidence`, `Handover` entity'leri korunarak genişletildi:
- `OwnershipClaim.ClaimStatus`: `PENDING, APPROVED, REJECTED, CANCELLED,` **`COMPLETED`** (yeni).
- Yeni alanlar: `institution` (`institution_id`, nullable — ilan oluşturulduğu andaki kurum; genel ilanlarda null),
  `verificationDetails` (text — yalnızca sahibi ve yetkili yöneticilerin gördüğü özel doğrulama bilgileri),
  `version` (`@Version`, iyimser kilitleme; varsayılan 0).
- Korunanlar: `uk_claims_claimant_report` (kullanıcı+ilan tekilliği), `ClaimEvidence` (metin/dosya kanıt),
  `Handover` (claim başına tek kayıt, `confirmationCode`, `performedBy`, `receivedBy`, `handedOverAt`).
- Migration: `docs/migrations/2026-12-20_claim_module.sql` (idempotent; kolonlar, `version`, index, FK, CHECK'e `COMPLETED` ekleme).

## Durum yaşam döngüsü
```
(oluşturma) ─▶ PENDING ──onay (yönetici)──▶ APPROVED ──teslim (yönetici)──▶ COMPLETED
                  ├──ret (yönetici)──▶ REJECTED
                  └──iptal (sahibi)──▶ CANCELLED
APPROVED ──iptal (sahibi)──▶ CANCELLED
```
- Onay: aynı ilan için başka bir `APPROVED/COMPLETED` talep varsa engellenir; ilandaki diğer `PENDING/APPROVED`
  talepler otomatik `REJECTED` yapılır (karar notu ile).
- Teslim (`completeHandover`): yalnızca `APPROVED` talep ve `PUBLISHED` ilan için; `Handover` kaydı `COMPLETED` olarak
  oluşturulur (sunucu tarafında rastgele 8 karakterli `confirmationCode`), talep `COMPLETED`, ilgili FOUND ilan `CLOSED`,
  ilgili eşleşme(ler) (`claim.matchSuggestion` + talebin sahibinin LOST ilanı ile bu FOUND ilanı arasındaki öneriler)
  `ACCEPTED` yapılır, ilandaki diğer aktif talepler `REJECTED` yapılır.
- İlan kapandığı için kalan `PENDING` eşleşme önerileri teslim transaction'ı içinde doğrudan `EXPIRED` yapılır; bu işlem
  commit-sonrası `MatchDispatcher`'a bağımlı değildir (`ACCEPTED`/`REJECTED` korunur). Böylece ilan `CLOSED` iken
  `PENDING` eşleşme kalmaması aynı transaction atomikliğiyle garanti edilir.
- Otomatik eşleştirme hiçbir aşamada `ACCEPTED` geçişi yapmaz.

## İş kuralları
1. Talep yalnızca `PUBLISHED` durumundaki `FOUND` ilanına oluşturulabilir (aksi 409/400).
2. Kullanıcı kendi ilanına talep oluşturamaz (409).
3. Aynı kullanıcı aynı ilan için ikinci talep oluşturamaz; mevcut talep aktifse 409, önceki talep
   ret/iptal/tamamlandıysa `uk_claims_claimant_report` gereği yeniden talep oluşturulamaz (409).
4. Kullanıcı yalnızca kendi taleplerini görür ve `PENDING`/`APPROVED` talebini iptal edebilir.
5. `INSTITUTION_MANAGER` yalnızca kendi kurumuna bağlı talepleri yönetir; kurumu boş (genel ilanlara ait)
   talepleri yalnızca `SUPER_ADMIN` yönetir.
6. `SUPER_ADMIN` tüm kurumları yönetir.
7. Sahiplik doğrulaması (`approve`) ve teslim (`completeHandover`) daima yönetici kontrolündedir; eşleşme puanı
   otomatik kabul değildir.
8. Kullanıcılar arası mesajlaşma/iletişim bilgisi paylaşımı yoktur; API yanıtlarında e-posta/telefon/şifre özeti
   hiçbir DTO'da yer almaz. Yönetim DTO'larında yalnızca talep sahibinin kimliği ve adı bulunur.
9. Sahiplik doğrulanmadan (talep `APPROVED` olmadan) teslim tamamlanamaz (409).
10. Teslim tamamlandığında talep `COMPLETED`, FOUND ilan `CLOSED`, ilgili eşleşme `ACCEPTED` olur.
    Teslimde yalnızca `PENDING` eşleşmeler kabul edilir; önceden `REJECTED` (yönetici kararı) veya `EXPIRED`
    olmuş eşleşmeler ile başka kullanıcının/başka LOST raporunun eşleşmeleri değiştirilmez.
11. Aynı ilan için ikinci onay ve eşzamanlı çift teslim engellenir: kilit sırası her yerde **önce ilan (`PESSIMISTIC_WRITE`),
    sonra talep (`PESSIMISTIC_WRITE`)**; `handovers.claim_id` unique kısıtı son savunmadır.
    Kilit öncesinde talep entity'si persistence context'e yüklenmez (yalnızca `findReportIdForClaim` scalar projeksiyonu);
    böylece kilitli okumalar güncel DB durumunu taze yükler. Ayrıca `OwnershipClaim` üzerindeki `@Version` eski state'in
    yeni durumu ezmesini Hibernate seviyesinde engeller; çakışma durumunda işlem rollback olur ve 409 `BUSINESS_RULE_VIOLATION`
    döner (terminal durumlar ezilmez, körlemesine retry yapılmaz).
12. Diğer aktif talepler (onay ve teslimde) otomatik `REJECTED` yapılarak tutarlı durum sağlanır.
13. Özel doğrulama bilgileri (`verificationDetails`), sahiplik açıklaması ve kanıtlar yalnızca talep sahibi ve
    yetkili yöneticilere döner; kanıt dosyaları yalnızca bu kişilerce indirilebilir. Talep sahibine dönen teslim özeti
    `OwnerHandoverResponse` yalnızca id/durum/teslim zamanını içerir; yönetici notları (`notes`), `performedBy`,
    `receivedBy` ve teslim onay kodu (`confirmationCode`) yalnızca yönetim yanıtında (`HandoverResponse`) bulunur.

## Kanıtlar
- Talep oluştururken en fazla 5 metin kanıtı (`evidences[].description`).
- Yükleme sonrası `POST /api/claims/{id}/evidences` ile dosya kanıtı (JPEG/PNG/WEBP, magic-byte doğrulaması,
  boyut sınırı `fynora.storage.max-file-size`, toplam en fazla 5 kanıt; yalnızca sahibi ve `PENDING` talep).
- Dosyalar `StorageService` üzerinden (`target` dışında yapılandırılabilir depolama) saklanır; kullanıcı dosya adı
  kullanılmaz. `GET /api/claims/{id}/evidences/{evidenceId}`: `X-Content-Type-Options: nosniff`, `inline`,
  `Cache-Control: private`.
- Metin kanıtlarının dosya indirme uç noktası yoktur (400).

## API
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| POST | `/api/claims` | Kimlik doğrulamalı | Talep oluşturur (201) — `{itemReportId, matchSuggestionId?, justification, verificationDetails, evidences?}` |
| GET | `/api/claims/my` | Kimlik doğrulamalı | Kendi talepleri (sayfalı, `status/createdAt/updatedAt/decidedAt/id` sıralaması) |
| GET | `/api/claims/my/{id}` | Talep sahibi | Kendi talep detayı (özel doğrulama bilgileri ve kanıtlar dahil; onay kodu hariç) |
| PATCH | `/api/claims/{id}/cancel` | Talep sahibi | `PENDING`/`APPROVED` → `CANCELLED` |
| POST | `/api/claims/{id}/evidences` | Talep sahibi | `multipart/form-data`: `file` + `description` → 201 |
| GET | `/api/claims/{id}/evidences/{evidenceId}` | Sahip / ilgili yönetici / SUPER_ADMIN | Kanıt dosyası içeriği |
| GET | `/api/admin/claims?status=&institutionId=&reportId=&page=&size=&sort=` | SUPER_ADMIN / kurum yöneticisi (kendi kurumu) | Yönetim listesi (müdür kapsamı sunucuda zorunlu) |
| GET | `/api/admin/claims/{id}` | SUPER_ADMIN / ilgili kurum yöneticisi | Detay (özel doğrulama, kanıtlar, karar, teslim + onay kodu) |
| PATCH | `/api/admin/claims/{id}/approve` | SUPER_ADMIN / ilgili kurum yöneticisi | `PENDING → APPROVED`; opsiyonel `{note}` (≤1000, serviste de doğrulanır) |
| PATCH | `/api/admin/claims/{id}/reject` | SUPER_ADMIN / ilgili kurum yöneticisi | `PENDING → REJECTED`; opsiyonel `{note}` |
| POST | `/api/admin/claims/{id}/handover` | SUPER_ADMIN / ilgili kurum yöneticisi | `APPROVED → COMPLETED` teslim; opsiyonel `{notes}` (≤1000) |

Ownership/Security: `/api/admin/**` mevcut `SecurityConfig` kuralıyla `SUPER_ADMIN`/`INSTITUTION_MANAGER`;
`/api/claims/**` `anyRequest().authenticated()` kapsamında. Ek güvenlik matcher'ı gerekmedi.

## Eşzamanlılık
- Tüm durum geçişleri kilit sırasına uyar: **ilan satırı → talep satırı** (`findForClaimUpdateById` + `findForUpdateById`).
  Böylece aynı ilan üzerindeki onay/teslim işlemleri serileşir ve diğer talep satırlarının güncellenmesi deadlock
  üretmez. Talep oluşturma da ilan satırını kilitler; iptal/ret/kanıt ekleme yalnızca talep satırını kilitler
  (ilan kilidi almaz, döngü oluşmaz).
- `ClaimConcurrencyIntegrationTest` gerçek PostgreSQL üzerinde iki thread ile doğrular: aynı ilan için iki talebin
  eşzamanlı onayından yalnızca biri başarılı olur (diğeri 409 ve tutarlı biçimde `REJECTED`), aynı talep için
  eşzamanlı iki teslimden yalnızca bir `Handover` kaydı oluşur.

## Test kapsamı
- `ClaimServiceTest` (20) — oluşturma kuralları (tür/durum/kendi ilanı/tekrar/eşleşme bağlantısı), sahip erişimi/iptal,
  onay/ret/otomatik ret, not doğrulama, yönetim kapsamı ve sıralama doğrulaması.
- `ClaimEvidenceServiceTest` (9) — yükleme doğrulamaları (MIME, gizlenmiş içerik, boş, boyut, limit), sahiplik,
  indirme yetkileri, metin kanıtı uç durumu.
- `HandoverServiceTest` (8) — teslim kuralları (onaysız teslim reddi, tekrar teslim, yetki, kapalı ilan,
  diğer taleplerin reddi, eşleşme kabulü, not doğrulama).
- `ClaimControllerTest` (18) — 401/403/400, multipart kanıt yükleme/indirme başlıkları, hassas alan yokluğu.
- `ClaimModuleIntegrationTest` (3) — gerçek PostgreSQL üzerinde uçtan uca talep→kanıt→onay→teslim→eşleşme ACCEPTED,
  kurum kapsamı, genel ilan talebi yalnızca SUPER_ADMIN.
- `ClaimConcurrencyIntegrationTest` (1) — eşzamanlı onay ve eşzamanlı teslim gerçek DB.

## Bilinen sınırlamalar
- `REJECTED`/`CANCELLED` sonrası kullanıcı aynı ilana yeniden talep oluşturamaz (mevcut unique kısıt korundu; kural 3'ün
  bir üst kümesi). Ürün dilerse kısıt kısmi unique index'e taşınabilir.
- `STAFF` rolü bu modülde yetkili sayılmaz; yalnızca `INSTITUTION_MANAGER` ve `SUPER_ADMIN` yönetir.
- Bildirim (`Notification`) kayıtları bu modülde üretilmez; mevcut `MATCH_SUGGESTED/CLAIM_*` türleri ileride bağlanabilir.
- Teslim iptali (HandoverStatus.CANCELLED) uç noktası tanımlı değildir.
- Onay/teslim sonrası ilan kapatma, eşleştirme `PENDING` önerilerinin `EXPIRED` edilmesi `MatchDispatcher`'ın
  commit-sonrası mekanizmasıyla yapılır (Görev 5.3'te gerçek commit testiyle doğrulanmıştır).
