# KVKK: veri envanteri, saklama ve olay planı

Teknik uygulamayı anlatır; hukuki görüş değildir. **[HUKUK]** işaretli maddelere veri sorumlusu, uzman desteğiyle karar vermelidir.

## Veri envanteri
| Veri | Amaç | Zorunlu mu? | Kim erişir? | Nerede? | Hukuki sebep [HUKUK] | Silinme |
|---|---|---|---|---|---|---|
| Ad, e-posta, şifre özeti (BCrypt) | Hesap ve oturum | Evet | Kullanıcı; talep sahibinin adını yetkili yönetici | PostgreSQL (Railway); ad ve e-posta ayrıca Brevo | m. 5/2-c | Hesap silinince |
| İlan metni, konum, fotoğraf (ve listedeki 20 piksellik bulanık önizlemesi) | İlan ve eşleştirme | Metin ve konum evet, fotoğraf hayır | Yayındaysa herkes | PostgreSQL, Railway Bucket | m. 5/2-c | Hesap silinince veya süre dolunca |
| Ayırt edici özellikler, gizli not | Eşleştirme (yalnızca ilki) ve doğrulama | Hayır | İlan sahibi, yetkili yönetici | PostgreSQL | m. 5/2-c, e | İlanla birlikte |
| Sahiplik talebi ve kanıtlar | Gerçek sahibi belirlemek | Talep için evet, kanıt hayır | Talep sahibi, yetkili yönetici | PostgreSQL, Railway Bucket | m. 5/2-c, e | Hesap silinince veya süre dolunca |
| Doğrudan teslim: gizli soru ve cevabı, bırakılan yer, buluşma yeri ve saati, bildirilen sorun | Kurumsuz ilanda eşyayı sahibine ulaştırmak | Yalnızca bu yolda | Soru herkese açık; cevabı bulan kişi ve yetkili yönetici; bırakılan yeri cevabı kabul edilen kişi | PostgreSQL | m. 5/2-c, e | Teslim olunca buluşma silinir; kalanı taleple birlikte |
| Teslim kaydı, alanın adı | Teslimi ispat | Evet | Yönetici; hesabı silinen kişinin adı hiçbir ekranda görünmez | PostgreSQL | m. 5/2-e | Süre dolunca |
| Bildirimler | Bilgilendirme | Evet | Kullanıcı | PostgreSQL | m. 5/2-c | Hesap silinince veya süre dolunca |
| İlan bildirimi (bildiren, sebep, tarih) | Yalan ve uygunsuz ilanı, haksız bildirimi önlemek | Yalnızca bildirimde | Yetkili yönetici; ilan sahibi görmez | PostgreSQL | m. 5/2-f | Bildirenin hesabı veya ilan silinince |
| IP adresi | Deneme sınırı | Evet | Kimse (yalnızca bellekte) | Sunucu belleği | m. 5/2-f | Kısa sürede kendiliğinden |
| Yönetici erişim kaydı | Denetim | Evet | Veritabanı yöneticisi | PostgreSQL | m. 5/2-f, m. 12 | Süre dolunca |
| Metin sürümü kaydı | Aydınlatmanın ispatı | Evet | Kullanıcı | PostgreSQL | m. 5/2-ç, m. 10 | Otomatik silinmez [HUKUK] |
| KVKK başvurusu | Başvuruyu yanıtlamak | Başvuru için evet | Başvuran, SUPER_ADMIN | PostgreSQL | m. 5/2-ç, m. 13 | Süre dolunca |

Vercel ve Railway kendi erişim loglarını (IP dahil) tutar; süreleri bu projeden yönetilmez [HUKUK].
Telefon numarası toplanmaz; kullanılmayan `users.phone` sütunu 29 Aralık 2026'da kaldırıldı.

## Aydınlatma ve açık rıza
- Metin `/kvkk` sayfasındadır. Metin veya veri sorumlusu bilgisi değişince `frontend/src/config/site.ts` içindeki `privacyNoticeVersion` de değiştirilir.
- Kimin hangi sürümü ne zaman gördüğü `privacy_notice_views` tablosuna yazılır. Bu kayıt rıza değildir ve kaydın koşulu değildir.
- Açık rızaya dayanan bir işlem yoktur; bu yüzden rıza kutusu ve rıza tablosu yoktur. Pazarlama e-postası, analiz aracı gibi bir işlem eklenirse **önce** ayrı, isteğe bağlı ve geri alınabilir bir rıza kaydı yapılmalıdır.

## Saklama süreleri
Kod süre önermez. **Boş bırakılan süre uygulanmaz ve o türde hiçbir kayıt kendiliğinden silinmez.** Süreler Railway'deki sunucu servisinin değişkenlerine gün olarak yazılır:

| Değişken | Kapsam | Öneri (gün), onaylanmadı [HUKUK] |
|---|---|---|
| `FYNORA_RETENTION_CLOSED_REPORT_DAYS` | Kapanan, reddedilen veya arşivlenen ilan; teslim edilmişse teslim kaydı silinene kadar bekler | 365 |
| `FYNORA_RETENTION_CLOSED_CLAIM_DAYS` | Reddedilen veya iptal edilen talep ve kanıtları | 730 |
| `FYNORA_RETENTION_HANDOVER_DAYS` | Teslim edilmiş talebin içeriği, teslim notu, kodu ve alanın saklanan adı | 1826 |
| `FYNORA_RETENTION_NOTIFICATION_DAYS` | Bildirimler | 180 |
| `FYNORA_RETENTION_PRIVACY_REQUEST_DAYS` | Sonuçlanmış KVKK başvuruları | 1098 |
| `FYNORA_RETENTION_ACCESS_RECORD_DAYS` | Yönetici erişim kayıtları | 730 |
| `FYNORA_RETENTION_DISPOSAL_RECORD_DAYS` | İmha kayıtları (en az 1098; daha kısası sunucuyu başlatmaz) | 1098 |

Yedekler için öneri `scripts/backup-live.ps1` içinde `$maxAgeDays = 90`. Gerekçeler KVKK uyum raporundadır.

Süre yazmak canlıda **kalıcı silme** başlatır: önce yedek alın. İş, sunucu her açıldıktan 2 dakika sonra ve ardından günde bir çalışır; her türde en fazla 200 kaydı işler. Yapılan imha `disposal_records` tablosuna yazılır. Uzun süredir girilmeyen hesaplar otomatik silinmez [HUKUK].

## Otomatik sonuçlar
Üç farklı kişi kişisel bilgi veya uygunsuz içerik bildirirse ilan karar verilene kadar gizlenir; ilan sahibine haber verilir ve son kararı yönetici verir. Üç bildirimi haksız bulunan kişinin sonraki bildirimleri eşiğe sayılmaz [HUKUK].

## Doğrudan teslim [HUKUK]
Kurumsuz ilanda taraflar birbirinin adını, e-postasını ve telefonunu görmez; cevaplarda bu bilgiler sunucuda reddedilir. Türk Medeni Kanunu m. 769 kamuya açık yerde bulunan eşyanın görevliye bırakılmasını, değeri yüksek eşyanın kolluğa bildirilmesini öngörür. Elden teslim seçeneği gerçek kullanıcılara açılmadan önce bir hukukçu tarafından değerlendirilmelidir; gerekirse `FYNORA_DIRECT_HANDOVER=false` ile kapatılır.

## Hesap silme
Kullanıcı Profil sayfasından şifresiyle siler. Başkasının sonuçlanmamış talebi olan ilan varsa ve yönetici hesaplarında silme durdurulur. Tamamlanmış teslim varsa talep içeriği silinir, teslim kaydı ve alanın adı kalır.

**Yedekten geri dönülürse** silinmiş kişiler de geri gelir. Önce geri yüklenecek yedekten sonraki `disposal_records` satırlarını dışarı alın; geri yükledikten sonra `subject_user_id` değerlerindeki hesapları yeniden silin. Yedekler (`scripts/backup-live.ps1`) sayıya göre tutulur; güne göre sınır için `$maxAgeDays` kullanılır [HUKUK].

## Veritabanı yetkisi
Canlı uygulama `postgres` yerine `fynora_app` kullanıcısıyla bağlanır. Bu kullanıcı yalnızca FYNORA tablolarına erişir; sunucu dosyalarını ve şifre özetlerini okuyamaz, kullanıcı veya veritabanı açamaz. Uygulama şemasını kendisi güncellediği için kendi tablolarını değiştirebilir.
- Kurulum ve şifre yenileme: `veritabani-yetkisi.bat` (önce yedek alır, uygulama açılmazsa eski ayara kendisi döner).
- Elle geri dönüş: proje klasöründe `veritabani-yetkisi.bat -Undo`.
- Ayar: Railway'deki `SPRING_DATASOURCE_USERNAME` ve `SPRING_DATASOURCE_PASSWORD`. Yedekler `postgres` ile alınmaya devam eder.

## Veri ihlali olursa
1. Erişimi kesin: Railway'de `JWT_SECRET` değişirse bütün oturumlar kapanır; sızan anahtarları (Brevo, depo, veritabanı) yenileyin.
2. Kanıtı koruyun: logları, `admin_access_records` tablosunu ve veritabanı yedeğini saklayın; hiçbir şeyi silmeyin.
3. Belirleyin: hangi veri, kaç kişi, ne zaman, nasıl.
4. İhlali öğrendikten sonra **en geç 72 saat içinde** Kurul'a bildirin (Kurul kararı 2019/10); etkilenen kişilere de en kısa sürede haber verin. https://www.kvkk.gov.tr/Icerik/5362/Veri-Ihlali-Bildirimi
5. Bilinmeyen bilgi için beklemeyin; bildirimi yapıp sonra tamamlayın. Olayı ve alınan önlemleri yazılı tutun.
