-- FYNORA – Görev 9: gereksiz legacy bildirim indexlerinin kaldırılması (idempotent)
-- ix_notifications_recipient, (recipient_id, created_at) ve (recipient_id, is_read) bileşik
-- indexlerinin ön eki olduğu için; ix_notifications_is_read tek başına sorgulanmadığı için gereksizdi.
-- Veri silinmez; mevcut bileşik indexler, unique index ve FK/CHECK kısıtları korunur.
DROP INDEX IF EXISTS ix_notifications_recipient;
DROP INDEX IF EXISTS ix_notifications_is_read;
