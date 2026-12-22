-- FYNORA – Görev 7.2 (bildirim sistemi güvenilirlik ve performans iyileştirmeleri) veritabanı geçişi
-- Mevcut veritabanına uygulanır; veri silmez ve birden çok kez çalıştırılabilir (idempotent).
-- Mevcut indexler (ix_notifications_recipient, ix_notifications_is_read, ix_notifications_recipient_created)
-- ve FK'ler korunur.
--
-- Kapsam:
--   1) Bildirim olayı tekilleştirmesi için kısmi unique index (NULL referanslar hariç)
--   2) Okunmamış bildirim sayacı için (recipient_id, is_read) indexi

BEGIN;

-- 1) Unique index öncesi mevcut verilerde duplicate kontrolü.
--    Duplicate varsa otomatik SİLİNMEZ; index oluşturma güvenli biçimde durdurulur ve operatörden
--    manuel inceleme/çözüm istenir.
DO $$
DECLARE
    duplicate_group_count bigint;
BEGIN
    SELECT count(*) INTO duplicate_group_count
    FROM (
        SELECT recipient_id, type, reference_type, reference_id
        FROM notifications
        WHERE reference_type IS NOT NULL AND reference_id IS NOT NULL
        GROUP BY recipient_id, type, reference_type, reference_id
        HAVING count(*) > 1
    ) duplicates;

    IF duplicate_group_count > 0 THEN
        RAISE EXCEPTION
            'notifications tablosunda % adet duplicate (recipient_id, type, reference_type, reference_id) grubu bulundu. '
            'uk_notifications_event indexi oluşturulmadan önce bu kayıtlar manuel olarak incelenip çözülmelidir.',
            duplicate_group_count;
    END IF;
END $$;

-- Kısmi unique index: referansı olmayan (ör. SYSTEM) kayıtlar kapsam dışıdır; aynı olay aynı alıcıya
-- iki kez yazılamaz. NotificationRepository.insertIfAbsent bu index ile ON CONFLICT DO NOTHING kullanır.
CREATE UNIQUE INDEX IF NOT EXISTS uk_notifications_event
    ON notifications (recipient_id, type, reference_type, reference_id)
    WHERE reference_type IS NOT NULL AND reference_id IS NOT NULL;

-- 2) Okunmamış bildirim sayacı (count where recipient_id = ? and is_read = false) için index.
--    (recipient_id, type, reference_type, reference_id) için ayrıca ikinci index eklenmez;
--    uk_notifications_event kısmi unique indexi bu sorguları da (recipient_id önekiyle) destekler.
CREATE INDEX IF NOT EXISTS ix_notifications_recipient_is_read
    ON notifications (recipient_id, is_read);

COMMIT;
