# FYNORA – Bulut Yayınlama Rehberi (Railway + Vercel)

Mimari:

| Katman | Platform | Not |
|---|---|---|
| Frontend (React + Vite) | **Vercel** | Statik build (`dist/`), SPA yönlendirmesi `frontend/vercel.json` içinde |
| Backend (Java 21 + Spring Boot) | **Railway** | Maven ile build edilir, Dockerfile gerekmez |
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

### 2.2 PostgreSQL bağlantısı
`application.yaml` sırasıyla şu ortam değişkenlerini arar (tanımsızsa localhost'a döner):

| Değişken | Açıklama |
|---|---|
| `JDBC_DATABASE_URL` | `jdbc:postgresql://...` biçiminde tam bağlantı adresi |
| `JDBC_DATABASE_USERNAME` | Veritabanı kullanıcı adı |
| `JDBC_DATABASE_PASSWORD` | Veritabanı parolası |

Railway'de PostgreSQL eklentisini ekledikten sonra backend servisine **Reference Variable**
olarak bağlayın (Variables → New Variable → Add Reference):

```
JDBC_DATABASE_URL      = ${{Postgres.JDBC_DATABASE_URL}}
JDBC_DATABASE_USERNAME = ${{Postgres.JDBC_DATABASE_USERNAME}}
JDBC_DATABASE_PASSWORD = ${{Postgres.JDBC_DATABASE_PASSWORD}}
```

> Alternatif: Railway PostgreSQL değişkenlerinden (`DATABASE_URL` vb.) değerleri kopyalayıp
> aynı adlarla düz değişken olarak da girebilirsiniz.

### 2.3 Zorunlu diğer değişkenler

| Değişken | Açıklama |
|---|---|
| `JWT_SECRET` | HS256 imzalama anahtarı, **en az 32 bayt**. Örnek üretim: `powershell -Command "[Convert]::ToBase64String((1..48|%{Get-Random -Max 256}))"` veya `openssl rand -base64 48`. Kodda/depoda saklanmaz; tanımsızsa uygulama başlamaz. |
| `FYNORA_CORS_ORIGINS` | Vercel adresiniz (ör. `https://fynora.vercel.app`). Birden fazla origin virgülle ayrılır. |

### 2.4 Önerilen (opsiyonel) değişkenler

| Değişken | Açıklama |
|---|---|
| `FYNORA_DDL_AUTO` | Varsayılan `update` (şema otomatik güncellenir). İlk dağıtımdan şema oturduktan sonra `validate` yapılabilir. |
| `FYNORA_SHOW_SQL` | Varsayılan `true`; üretimde `false` önerilir. |
| `FYNORA_STORAGE_PATH` | Yükleme kökü (bkz. §4). |

### 2.5 Servis ayarları
- **Root Directory:** `backend/`
- **Build Command:** otomatik (Maven wrapper algılanır)
- **Start Command:** otomatik (Spring Boot plugin)
- **Healthcheck path:** `/api/health`
- Java 21: Railway'in varsayılan JDK'sı kullanılır (`pom.xml` `java.version=21`).

## 3. Frontend – Vercel

- **Root Directory:** `frontend/`
- **Build Command:** `npm run build`
- **Output Directory:** `dist` (otomatik)
- **Ortam değişkeni:** `VITE_API_BASE_URL=https://<railway-backend-domain>/api`
  (Railway servisinin Settings → Networking → Generate Domain ile aldığı adres)

SPA yönlendirmesi `frontend/vercel.json` ile hazırdır: `/ilanlar/5`, `/giris` gibi tüm
derin bağlantılar `index.html`'e yönlendirilir, statik `assets/` dosyaları aynen sunulur.

`VITE_API_BASE_URL` derleme sırasında gömülür (Vite davranışı): Railway backend adresi
değişirse Vercel projesinin **yeniden dağıtılması** gerekir.

CORS: tarayıcı yalnızca backend'in izin verdiği originlerden istek yapabilir; Vercel
adresini Railway'de `FYNORA_CORS_ORIGINS` değişkenine yazın (bkz. §2.3).

## 4. Dosya yükleme kalıcılığı (ÖNEMLİ)

Fotoğraflar ve sahiplik talebi kanıtları `LocalFileStorageService` ile **kapsayıcı dosya
sistemine** yazılır (`FYNORA_STORAGE_PATH`, varsayılan `${user.home}/fynora/uploads`).
Railway'de dosya sistemi **geçicidir**: yeniden dağıtımda yüklenen dosyalar kaybolur
(veritabanı kayıtları kalır, dosyalar gider).

Çözüm seçenekleri (artan çaba sırasıyla):

1. **Railway Volume (önerilen ilk adım):** Backend servisine bir volume bağlayın
   (mount yolu örn. `/data`) ve `FYNORA_STORAGE_PATH=/data/uploads` ayarlayın.
   Kod değişikliği gerektirmez; volume yeniden dağıtımlarda korunur.
2. **Nesne depolama (uzun vadeli):** `StorageService` arayüzü zaten S3'e geçiş için
   soyutlanmıştır (`backend/src/main/java/com/fynora/storage/StorageService.java`).
   Cloudflare R2 / AWS S3 için yeni bir implementasyon eklenip profil ile seçilebilir.
   Bu, kod değişikliği gerektiren bir sonraki adımdır (bu görevde yapılmadı).

## 5. Veritabanı şeması ve demo veriler

- Şema: `ddl-auto: update` ile Hibernate tabloları oluşturur/günceller. Yeni kurulan
  Railway veritabanında ek işlem gerekmez.
- `docs/migrations/*.sql` dosyaları yalnızca **mevcut/eski** yerel veritabanları için
  geçiş scriptleridir; sıfırdan kurulan üretim veritabanında çalıştırılması gerekmez.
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

- `JWT_SECRET` ve `DB_PASSWORD`/`JDBC_DATABASE_PASSWORD` yalnızca ortam değişkenleriyle
  sağlanır; kaynak kodda ve depoda gizli değer yoktur (`.env` dosyaları `.gitignore`'dadır).
- Parolalar BCrypt ile özetlenir, kimlik doğrulama Bearer JWT (HS256) ile stateless çalışır.
- CORS yalnızca `FYNORA_CORS_ORIGINS` ile listelenen originlere açıktır.
