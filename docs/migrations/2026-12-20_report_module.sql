-- FYNORA – Görev 4 (ilan yönetimi modülü) veritabanı geçişi
-- Mevcut veritabanına uygulanır; veri silmez. Yalnızca bir kez çalıştırılmalıdır.
-- Yeni kolonlar (brand, color, model, distinguishing_features, moderation_note,
-- published_at, sub_category_id, categories.active) Hibernate ddl-auto=update
-- tarafından otomatik eklenir; bu script enum CHECK kısıtlarını ve NULL iznini düzeltir.

BEGIN;

-- 1) İlan durumları: OPEN/MATCHED/RESOLVED/CANCELLED -> PENDING_REVIEW/PUBLISHED/REJECTED/CLOSED/ARCHIVED
ALTER TABLE item_reports DROP CONSTRAINT IF EXISTS item_reports_status_check;
ALTER TABLE item_reports ADD CONSTRAINT item_reports_status_check
    CHECK (status::text = ANY (ARRAY['PENDING_REVIEW','PUBLISHED','REJECTED','CLOSED','ARCHIVED']::text[]));

-- 2) Kurum ilişkisi opsiyonel (kurum üyeliği olmayan kullanıcılar genel ilan açabilir)
ALTER TABLE item_reports ALTER COLUMN institution_id DROP NOT NULL;

-- 3) Kurum rolü: eski INSTITUTION_ADMIN -> INSTITUTION_MANAGER (STAFF, MEMBER aynı)
ALTER TABLE institution_memberships DROP CONSTRAINT IF EXISTS institution_memberships_role_check;
ALTER TABLE institution_memberships ADD CONSTRAINT institution_memberships_role_check
    CHECK (role::text = ANY (ARRAY['INSTITUTION_MANAGER','STAFF','MEMBER']::text[]));

COMMIT;
