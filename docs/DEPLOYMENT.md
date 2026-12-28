# FYNORA – Bulut Yayınlama Rehberi (Railway + Vercel)

Mimari:

| Katman | Platform | Not |
|---|---|---|
| Frontend (React + Vite) | **Vercel** | Statik build (`dist/`), SPA yönlendirmesi `frontend/vercel.json` içinde |
| Backend (Java 21 + Spring Boot) | **Railway** | `backend/Dockerfile` ile build edilir |
| PostgreSQL | **Railway** (PostgreSQL eklentisi) | Yönetilen veritabanı |

## 1. Genel akış

1. Proje bir **GitHub deposuna** gönderilir (Railway ve Vercel depodan dağıtır).
2. Railway'de PostgreSQL + backend servisi oluşturulur.
3. Vercel'de frontend projesi oluşturulur, `VITE_API_BASE_URL` ve CORS ayarlanır.
4. Dağıtım sonrası sağlık kontrolleri yapılır.

> Bu rehberdeki değişiklikler yerel geliştirmeyi bozmaz: hiçbir ortam değişkeni tanımlı
> olmadığında uygulama `localhost:5432` / `localhost:8080` varsayılanlarına döner.

## 2. Backend – Railway

### 2.1 Port
`application.yaml` içinde `server.port: ${PORT:8080}`. Railway `PORT` değişkenini otomatik
sağlar ve gelen trafiği bu porta yönlendirir; ek ayar gerekmez.

### 2.2 Canlı ayarları (`prod` profili)
`backend/Dockerfile`, uygulamayı `SPRING_PROFILES_ACTIVE=prod` ile başlatır ve `application-prod.yaml`
devreye girer. Yerel demo bu dosyayı kullanmaz.

### 2.3 Backend servisine girilecek değişkenler

| Değişken | Değer |
|---|---|
| `PGHOST` | `${{Postgres.PGHOST}}` |
| `PGPORT` | `${{Postgres.PGPORT}}` |
| `PGDATABASE` | `${{Postgres.PGDATABASE}}` |
| `PGUSER` | `${{Postgres.PGUSER}}` |
| `PGPASSWORD` | `${{Postgres.PGPASSWORD}}` |
| `JWT_SECRET` | En az 32 baytlık rastgele anahtar; kodda, depoda veya sohbette paylaşılmaz |
| `FYNORA_CORS_ORIGINS` | Canlı site adresi (ör. `https://fynora-ochre.vercel.app`), sonda `/` olmadan |
| `BREVO_API_KEY` | Brevo API anahtarı (şifre yenileme ve bildirim e-postaları); boşsa özellik kapalıdır |
| `FYNORA_MAIL_FROM` | Brevo'da doğrulanmış gönderen e-posta adresi |

Brevo'da **Security → Authorized IPs** altında bilinmeyen IP engeli kapalı olmalıdır; Railway'in çıkış
adresi sabit değildir. `FYNORA_SITE_URL` isteğe bağlıdır (varsayılan: `FYNORA_CORS_ORIGINS` içindeki ilk adres).

`Postgres`, veritabanı servisinin Railway'deki adıdır; farklıysa ona göre yazılır.
`FYNORA_DDL_AUTO` isteğe bağlıdır (varsayılan `update`; şema oturunca `validate` yapılabilir).

### 2.4 Fotoğraf deposu (zorunlu)
Projede **Create → Bucket** ile bir depo açın (adı `fotograflar`) ve backend servisine şu değişkenleri ekleyin:

| Değişken | Değer |
|---|---|
| `FYNORA_S3_ENDPOINT` | `${{fotograflar.ENDPOINT}}` |
| `FYNORA_S3_REGION` | `${{fotograflar.REGION}}` |
| `FYNORA_S3_BUCKET` | `${{fotograflar.BUCKET}}` |
| `FYNORA_S3_ACCESS_KEY_ID` | `${{fotograflar.ACCESS_KEY_ID}}` |
| `FYNORA_S3_SECRET_ACCESS_KEY` | `${{fotograflar.SECRET_ACCESS_KEY}}` |

Bunlar yoksa bağlı bir Volume (`/data`) kullanılır; o da yoksa uygulama açıklayıcı bir hatayla **başlamaz**.
Railway'in ücretsiz planı tek Volume verir ve onu PostgreSQL kullanır; fotoğraflar bu yüzden Bucket'tadır.

### 2.5 Servis ayarları
- **Root Directory:** `backend/`
- Build `backend/Dockerfile` ile yapılır; healthcheck Railway panelinden (servis → Settings) ayarlanır.
- Yayın: `yayinla.bat` testleri çalıştırır, GitHub'a gönderir (Railway backend'i kendisi günceller) ve siteyi Vercel'e yükler.
- Healthcheck: `/api/health`

### 2.6 İlk süper yönetici
Demo hesapları canlıda kullanılmaz. Kişi önce siteden kendi e-postası ve güçlü bir şifreyle kayıt olur;
ardından Railway PostgreSQL sorgu ekranında çalıştırılır:
```sql
update users set global_role = 'SUPER_ADMIN' where email = '<kayit-olunan-eposta>';
```

### 2.7 Giriş denemesi sınırı
`AuthRateLimiter` şifre denemelerini ve toplu kaydı sınırlar (429). Sayaçlar bellektedir ve tek sunucu
içindir. İstemci adresi canlıda Railway'in yazdığı `X-Real-IP` başlığından okunur.

## 3. Frontend – Vercel

- **Root Directory:** `frontend/`
- **Build Command:** `frontend/vercel.json` içindeki `buildCommand` (backend adresi burada yazılıdır)
- **Output Directory:** `dist` (otomatik)
- **Backend adresi:** `vercel.json` içinde `VITE_API_BASE_URL=https://<railway-backend-domain>/api`
  (Railway servisinin Settings → Networking → Generate Domain ile aldığı adres)

SPA yönlendirmesi `frontend/vercel.json` ile hazırdır: `/ilanlar/5`, `/giris` gibi tüm
derin bağlantılar `index.html`'e yönlendirilir, statik `assets/` dosyaları aynen sunulur.

`VITE_API_BASE_URL` derleme sırasında gömülür (Vite davranışı): Railway backend adresi
değişirse Vercel projesinin **yeniden dağıtılması** gerekir.

CORS: tarayıcı yalnızca backend'in izin verdiği originlerden istek yapabilir; Vercel
adresini Railway'de `FYNORA_CORS_ORIGINS` değişkenine yazın (bkz. §2.3).

## 4. Dosya yükleme kalıcılığı
Fotoğraflar ve kanıtlar Railway Bucket içinde tutulur (bkz. §2.4 ve `FILE_STORAGE.md`).

### 4.1 Yedek
`yedekle.bat` canlı veritabanını ve depodaki fotoğrafları (zip) `%LOCALAPPDATA%\FYNORA\yedek` klasörüne alır.
Veritabanı için Railway'in şifreli SSH bağlantısı kullanılır: veritabanı internete açılmaz, veritabanı şifresi istenmez. Her yedek
geçici bir yerel veritabanına geri yüklenerek denenir; son 14 yedek saklanır. İlk çalıştırmada Railway girişi istenir.
Kurulumdan sonra `yayinla.bat` da her yayından önce yedek alır; yedek alınamazsa yayın durur.

Yedekler kişisel veri içerir: GitHub'a, OneDrive'a veya mesajla kimseye gönderilmez.

Yerel bir veritabanına geri yükleme (canlıya geri yükleme mevcut verinin yerini alır, ayrıca planlanmalıdır):
```
createdb -U postgres fynora_geri
pg_restore -U postgres --no-owner --no-privileges --exit-on-error -d fynora_geri veritabani-<tarih>.dump
```

## 5. Veritabanı şeması ve demo veriler

- Şema: `ddl-auto: update` ile Hibernate tabloları oluşturur/günceller. Yeni kurulan
  Railway veritabanında ek işlem gerekmez.
- `docs/migrations/*.sql` dosyaları yalnızca **mevcut/eski** yerel veritabanları için
  geçiş scriptleridir; sıfırdan kurulan üretim veritabanında çalıştırılması gerekmez
  (`uk_notifications_event` index'ini uygulama başlangıçta kendisi oluşturur).
- **Demo verileri production'a otomatik eklenmez:** `scripts/seed-demo.mjs` yalnızca
  elle çalıştırılan bir betiktir; backend başlangıcında demo hesabı/ilanı oluşturmaz.
  Başlangıçta yalnızca **kategoriler** tohumlanır (`CategorySeeder`, idempotent referans
  verisi; uygulamanın çalışması için gereklidir).

## 6. Dağıtım sonrası kontrol listesi

1. `https://<railway-domain>/api/health` → HTTP 200
2. `https://<vercel-domain>` → ana sayfa açılır
3. Vercel domaininden kayıt/giriş yapılır (CORS hatası yok)
4. İlan oluşturma + fotoğraf yükleme testi
5. Railway loglarında hata yok

## 7. Güvenlik özeti

- `JWT_SECRET` ve veritabanı parolası yalnızca ortam değişkenleriyle
  sağlanır; kaynak kodda ve depoda gizli değer yoktur (`.env` dosyaları `.gitignore`'dadır).
- Parolalar BCrypt ile özetlenir, kimlik doğrulama Bearer JWT (HS256) ile stateless çalışır.
- CORS yalnızca `FYNORA_CORS_ORIGINS` ile listelenen originlere açıktır.
