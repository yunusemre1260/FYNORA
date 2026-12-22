# Kategori Modülü (Category)

## Amaç
Kayıp/buluntu ilanlarının merkezi, hiyerarşik (üst → alt) kategori ağacı üzerinden sınıflandırılmasını sağlar.
Kategoriler platform genelindedir; kurumdan bağımsızdır ve tek merkezden `SUPER_ADMIN` tarafından yönetilir.

## Mimari
- **Entity:** `com.fynora.category.entity.Category`
  - `name` (benzersiz, `uk_categories_name`, uygulamada büyük/küçük harf duyarsız kontrol)
  - `description`
  - `parentCategory` (`@ManyToOne`, kendi kendine referans; kök kategori için `null`)
  - `active` (boolean, varsayılan `true`) — pasifleştirme için kullanılır, fiziksel silme yapılmaz
- **Repository:** `CategoryRepository` (`existsByNameIgnoreCase`, `findByActiveTrueOrderByNameAsc`,
  `findByParentCategoryIdAndActiveTrueOrderByNameAsc`, ...)
- **Servis:** `CategoryService`
  - `listActiveTree()` — tek sorguda aktif kategorileri yükleyip bellekte ağaç kurar (N+1 yok).
  - `getActiveById(id)` — pasif/olmayan kategori 404.
  - `requireUsableCategory(id)` — ilan oluşturma/güncellemede kullanılır; olmayan kategori 404, pasif kategori 400.
  - `create`, `update`, `changeStatus` — yönetim işlemleri.
    - Döngü koruması: kategori kendisinin veya alt kategorisinin altına taşınamaz.
    - Pasif üst kategori altına yeni kategori eklenemez.
    - Üst kategori pasifleştirilince aktif alt kategorileri de pasifleştirilir.
- **Seed:** `CategorySeeder` (`ApplicationRunner`) — başlangıç kategorilerini **idempotent** ekler.
  Adı zaten mevcut olan kategoriler (büyük/küçük harf duyarsız) atlanır; mevcut kayıtlar değiştirilmez.
- **Controller'lar:**
  - `CategoryController` — herkese açık okuma (`/api/categories`, `/api/categories/{id}`)
  - `AdminCategoryController` — `SUPER_ADMIN` yönetimi (`/api/admin/categories/**`)

## Başlangıç Kategorileri
| Üst Kategori | Alt Kategoriler |
|---|---|
| Elektronik | Telefon, Bilgisayar, Tablet, Kulaklık, Şarj cihazı |
| Kişisel Eşyalar | Gözlük, Saat, Şemsiye, Su matarası |
| Giyim | — |
| Çanta ve Cüzdan | — |
| Anahtar | — |
| Belgeler ve Kartlar | Öğrenci kartı, Kimlik, Banka kartı, Sürücü belgesi |
| Takı ve Aksesuar | — |
| Kitap ve Kırtasiye | — |
| Spor Ekipmanları | — |
| Diğer | — |

## Endpoint'ler
| Method | URL | Yetki | Açıklama |
|---|---|---|---|
| GET | `/api/categories` | Herkese açık | Aktif kategoriler ağaç yapısında |
| GET | `/api/categories/{id}` | Herkese açık | Aktif kategori ve (kökeyse) aktif alt kategorileri |
| GET | `/api/admin/categories` | SUPER_ADMIN | Aktif + pasif tüm kategoriler ağaç yapısında |
| POST | `/api/admin/categories` | SUPER_ADMIN | Kategori oluşturur (201) |
| PUT | `/api/admin/categories/{id}` | SUPER_ADMIN | Kategori adı/açıklama/üst kategorisini günceller |
| PATCH | `/api/admin/categories/{id}/status` | SUPER_ADMIN | `{"active": false}` ile pasifleştirir / `true` ile aktifleştirir |

## Hata durumları
- 400 — boş/geçersiz alan, pasif üst kategori, döngüsel üst kategori, pasif kategoriyle ilan oluşturma
- 401 — kimlik doğrulama yok (yönetim uç noktaları)
- 403 — `SUPER_ADMIN` dışındaki roller yönetim uç noktalarına erişemez (standart `ErrorResponse`, `code=FORBIDDEN`)
- 404 — kategori bulunamadı / pasif kategori detayı
- 409 — aynı isimde kategori (`code=DUPLICATE_RESOURCE`)

## Test senaryoları
- `CategoryServiceTest` — ağaç kurulumu, mükerrer isim, pasif üst kategori, döngü engeli, pasifleştirme yayılımı, pasif/olmayan kategori reddi
- `CategorySeederTest` — ilk çalıştırmada 23 kategori ekleme, ikinci çalıştırmada hiç eklememe (idempotent), varsayılan isimler
- `CategoryControllerTest` — herkese açık listeleme, SUPER_ADMIN oluşturma/pasifleştirme, USER ve INSTITUTION_MANAGER için 403, doğrulama hatası 400
- `ReportModuleIntegrationTest` — seed verisinin gerçek PostgreSQL'de doğrulanması

## Bilinen sınırlamalar
- Kategori silme uç noktası bilinçli olarak yoktur; pasifleştirme kullanılır (mevcut ilanların ilişkisi bozulmaz).
- Pasifleştirilmiş üst kategori yeniden aktifleştirildiğinde alt kategoriler otomatik aktifleşmez; gerekiyorsa ayrı ayrı aktifleştirilmelidir.
- Kategori adı benzersizliği uygulama katmanında büyük/küçük harf duyarsız, veritabanında `uk_categories_name` (PostgreSQL varsayılanı büyük/küçük harf duyarlı) ile korunur.
