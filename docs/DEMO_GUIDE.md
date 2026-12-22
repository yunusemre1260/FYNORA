# FYNORA Demo Sunum Rehberi

## 1. Hızlı Başlatma (Windows)
> En kolay yol: masaüstündeki **FYNORA** kısayoluna çift tıklayın (bkz. bölüm 2). Aşağıdaki adımlar kısayol kurulumundan önceki manuel yoldur.
1. PostgreSQL servisinin çalıştığından emin olun (5432 portu).
2. Proje kökündeki **`start-demo.bat`** dosyasına çift tıklayın.
3. İstenirse PostgreSQL `postgres` kullanıcı şifresini (`DB_PASSWORD`) girin. `JWT_SECRET` boşsa betik çalışma anında rastgele üretir (dosyaya yazılmaz).
4. Backend (`http://localhost:8080`) ve frontend (`http://localhost:5173`) ayağa kalkınca tarayıcı otomatik açılır.
5. Sunum sonunda **`stop-demo.bat`** dosyasını çalıştırarak yalnızca bu demo için başlatılan süreçleri kapatın.

Loglar: `%TEMP%\fynora-demo\backend.log`, `backend.err.log`, `frontend.log`, `frontend.err.log`.
Betikler zaten çalışan backend/frontend’i tekrar başlatmaz; PID dosyaları üzerinden yalnızca kendi başlattığı süreç ağacını durdurur.

## 2. Tek Tıkla Başlatma ve Otomatik Başlangıç (Windows)

### İlk kurulum (bir kez)
Proje kökündeki **`setup-demo.bat`** dosyasına çift tıklayın. Bu işlem:
- Masaüstünde **FYNORA** adlı bir kısayol oluşturur,
- Windows oturum açılışında otomatik başlatmayı etkinleştirir (Startup klasörüne kısayol koyar).

Her iki kısayol da `scripts\fynora-silent.vbs` üzerinden çalışır: konsol penceresi açmaz, yönetici izni istemez. PostgreSQL kontrol edilir (duruyorsa servisi başlatmayı dener), backend ve frontend arka planda başlatılır; tüm sağlık kontrolleri geçildiğinde tarayıcı `http://localhost:5173` adresiyle otomatik açılır.

### Kısayol davranışı
- FYNORA zaten çalışıyorsa süreçler tekrar başlatılmaz; yalnızca tarayıcı açılır.
- PostgreSQL `postgres` şifresi ilk girişte `%LOCALAPPDATA%\FYNORA\db.secret` dosyasına kullanıcıya özel DPAPI ile şifreli kaydedilir; otomatik başlangıçta şifre sorulmaz.
- Hata olursa ekranda uyarı görünür ve ayrıntılı kayıt loglara yazılır.

### Otomatik başlatmayı kapatma / yeniden açma
- **`disable-autostart.bat`** — Windows açılışında otomatik başlatmayı kapatır (masaüstü kısayolu etkilenmez).
- **`enable-autostart.bat`** — otomatik başlatmayı yeniden açar.

### Durdurma
Sunum sonunda **`stop-demo.bat`** yalnızca FYNORA başlatıcısının başlattığı backend/frontend süreçlerini kapatır; PostgreSQL servisi ve diğer uygulamaların 8080/5173 portlarını kullanan süreçlerine dokunmaz.

### Logları bulma
Tüm loglar `%TEMP%\fynora-demo` klasöründedir:
- `launcher.log` — başlatma adımları (PostgreSQL durumu, kullanılan portlar, tarayıcının açılması, hata mesajları)
- `backend.log` / `backend.err.log` — backend çıktısı
- `frontend.log` / `frontend.err.log` — frontend çıktısı

## 3. Manuel Başlatma
### Backend (PowerShell)
```powershell
$env:DB_PASSWORD = "<postgres-sifresi>"
$env:JWT_SECRET = "<en-az-32-bayt-rastgele-anahtar>"
cd backend
.\mvnw.cmd spring-boot:run
```
Sağlık kontrolü: `http://localhost:8080/api/health`

### Frontend (ayrı terminal)
```powershell
cd frontend
npm install
npm run dev
```
Tarayıcı: `http://localhost:5173`

CORS ayarı backend’de `fynora.cors.allowed-origins` (varsayılan `http://localhost:5173`, ortam değişkeni `FYNORA_CORS_ORIGINS`) ile yönetilir.

## 4. Demo Hesapları (yalnızca geliştirme/demo veritabanı)
| Rol | E-posta | Şifre | Açıklama |
|---|---|---|---|
| Kullanıcı | `demo.user@fynora.local` | `Demo1234!` | Kayıp ilanları ve sahiplik talebi olan kullanıcı |
| Kullanıcı (bulan) | `demo.finder@fynora.local` | `Demo1234!` | Buluntu ilanlarının sahibi |
| Süper Yönetici | `demo.admin@fynora.local` | `Demo1234!` | Yönetim paneli (moderasyon, talepler, eşleşmeler, kategoriler) |

> Bu hesaplar sadece demo amaçlıdır. Gerçek kullanıcı hesaplarıyla çakışmaz (`@fynora.local`).

## 5. Hazır Demo Verileri
- **Siyah deri cüzdan** (LOST — Çanta ve Cüzdan) — `demo.user`
- **Kaybolan öğrenci kartı** (LOST — Belgeler ve Kartlar / Öğrenci kartı) — `demo.user`
- **Mavi sırt çantası** (LOST — Çanta ve Cüzdan) — `demo.user`
- **Bulunan kablosuz kulaklık** (FOUND — Elektronik / Kulaklık) — `demo.finder`
- **Bulunan anahtarlık** (FOUND — Anahtar) — `demo.finder`
- `demo.user` tarafından “Bulunan kablosuz kulaklık” ilanına **PENDING** sahiplik talebi (metin kanıtıyla) oluşturulmuştur; yönetim panelinde incelenebilir.

## 6. Önerilen Sunum Senaryosu
1. **Ana sayfa:** Platform tanıtımı; “Eşyamı kaybettim” / “Bir eşya buldum” butonları.
2. **İlanlar:** `http://localhost:5173/ilanlar` — arama/filtre (ör. tür=Buluntu, kategori=Elektronik), ilan kartları.
3. **İlan detayı:** “Bulunan kablosuz kulaklık” ilanını açın; sahiplik talebi formu görünür.
4. **Giriş:** `demo.user@fynora.local` / `Demo1234!`.
5. **Kullanıcı paneli:** Dashboard sayaçları, İlanlarım (3 kayıp ilan), yeni LOST/FOUND ilan oluşturma ve fotoğraf yükleme.
6. **Taleplerim:** PENDING sahiplik talebi detayı, kanıt yükleme ve iptal akışı.
7. **Bildirimler:** Okundu/tümünü okundu.
8. **Çıkış → Yönetici girişi:** `demo.admin@fynora.local` / `Demo1234!`.
9. **Yönetim paneli:** Moderasyon kuyruğu, Sahiplik Talepleri → talebi açıp onaylama ve teslim tamamlama akışı, Eşleşmeler, Kategoriler.
10. **Yetkisiz erişim:** Normal kullanıcı ile `/yonetim` adresine gidilemez (yönlendirilir); API’de `/api/admin/**` 403 döner.

## 7. Bilinen Sınırlamalar (sunumda dikkat)
- Kurum yöneticisi paneli şu an yalnızca `SUPER_ADMIN` ile çalışır (backend global rollerinde `INSTITUTION_MANAGER` yoktur; kurum üyeliği JWT yetkisine yansımaz).
- Kurum/kullanıcı/rol yönetimi için backend uç noktası yoktur; ilgili ekranlar bilinçli olarak yer almaz.
- Gerçek zamanlı WebSocket bildirimi yoktur; bildirim sayacı kontrollü yenilenir.
- Refresh token yoktur; token süresi dolunca yeniden giriş gerekir.
