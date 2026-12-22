-- FYNORA – Görev 5.2 / 5.3 (otomatik eşleştirme modülü) veritabanı geçişi
-- Mevcut veritabanına uygulanır; veri silmez ve birden çok kez çalıştırılabilir (idempotent).
-- Mevcut CHECK ve UNIQUE kısıtları (match_suggestions_status_check, uk_matches_lost_found) korunur.
--
-- Kapsam:
--   1) match_suggestions: decided_by, decided_at, decision_note, score_breakdown, version kolonları
--   2) match_suggestions: ix_matches_lost_report, ix_matches_found_report indexleri
--   3) match_suggestions.decided_by yabancı anahtarı (users.id)
--   4) users.global_role CHECK kısıtı: SYSTEM_ADMIN -> SUPER_ADMIN (önceden kalan şema kayması)

BEGIN;

-- 1) Yeni MatchSuggestion kolonları
ALTER TABLE match_suggestions ADD COLUMN IF NOT EXISTS decided_by bigint;
ALTER TABLE match_suggestions ADD COLUMN IF NOT EXISTS decided_at timestamp(6) with time zone;
ALTER TABLE match_suggestions ADD COLUMN IF NOT EXISTS decision_note character varying(1000);
ALTER TABLE match_suggestions ADD COLUMN IF NOT EXISTS score_breakdown text;
-- İyimser kilitleme (@Version) kolonu; mevcut satırlar 0 ile başlar.
ALTER TABLE match_suggestions ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

-- 2) Eksik indexler
CREATE INDEX IF NOT EXISTS ix_matches_lost_report ON match_suggestions (lost_report_id);
CREATE INDEX IF NOT EXISTS ix_matches_found_report ON match_suggestions (found_report_id);

-- 3) decided_by yabancı anahtarı (kısıt adı ortamdan ortama değişebileceği için kolon üzerinden kontrol edilir)
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
        WHERE c.conrelid = 'match_suggestions'::regclass
          AND c.contype = 'f'
          AND a.attname = 'decided_by'
    ) THEN
        ALTER TABLE match_suggestions
            ADD CONSTRAINT fk_matches_decided_by FOREIGN KEY (decided_by) REFERENCES users (id);
    END IF;
END $$;

-- 4) Kullanıcı global rolü: eski SYSTEM_ADMIN -> SUPER_ADMIN (User.GlobalRole ile uyumlu)
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_global_role_check;
ALTER TABLE users ADD CONSTRAINT users_global_role_check
    CHECK (global_role::text = ANY (ARRAY['SUPER_ADMIN','USER']::text[]));

COMMIT;
