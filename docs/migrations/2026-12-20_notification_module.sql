-- FYNORA – Görev 7 (merkezi bildirim sistemi) veritabanı geçişi
-- Mevcut veritabanına uygulanır; veri silmez ve birden çok kez çalıştırılabilir (idempotent).
-- Mevcut indexler ve FK korunur; notifications_type_check yeni bildirim türleriyle güncellenir.

BEGIN;

-- 1) Yeni bildirim türleri (CLAIM_CREATED, CLAIM_CANCELLED, CLAIM_COMPLETED eklendi)
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_type_check;
ALTER TABLE notifications ADD CONSTRAINT notifications_type_check
    CHECK (type::text = ANY (ARRAY[
        'MATCH_SUGGESTED','CLAIM_SUBMITTED','CLAIM_CREATED','CLAIM_APPROVED','CLAIM_REJECTED',
        'CLAIM_CANCELLED','HANDOVER_COMPLETED','CLAIM_COMPLETED','SYSTEM']::text[]));

-- 2) Kullanıcı bildirim listesi sorgusu için bileşik index (recipient_id, created_at)
CREATE INDEX IF NOT EXISTS ix_notifications_recipient_created
    ON notifications (recipient_id, created_at);

COMMIT;
