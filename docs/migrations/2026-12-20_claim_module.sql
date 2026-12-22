-- FYNORA – Görev 6 (sahiplik talebi ve teslim yönetimi) veritabanı geçişi
-- Mevcut veritabanına uygulanır; veri silmez ve birden çok kez çalıştırılabilir (idempotent).
-- Mevcut UNIQUE kısıtları (uk_claims_claimant_report, handovers claim_id unique) ve FK'ler korunur.
--
-- Kapsam:
--   1) ownership_claims: institution_id, verification_details kolonları
--   2) ownership_claims: ix_claims_institution indexi ve institution_id yabancı anahtarı
--   3) ownership_claims_status_check: COMPLETED durumunun eklenmesi

BEGIN;

-- 1) Yeni OwnershipClaim kolonları
ALTER TABLE ownership_claims ADD COLUMN IF NOT EXISTS institution_id bigint;
ALTER TABLE ownership_claims ADD COLUMN IF NOT EXISTS verification_details text;
-- İyimser kilitleme (@Version) kolonu; mevcut satırlar 0 ile başlar.
ALTER TABLE ownership_claims ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

-- 2) Eksik index ve yabancı anahtar (kısıt adı ortamdan ortama değişebileceği için kolon üzerinden kontrol)
CREATE INDEX IF NOT EXISTS ix_claims_institution ON ownership_claims (institution_id);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
        WHERE c.conrelid = 'ownership_claims'::regclass
          AND c.contype = 'f'
          AND a.attname = 'institution_id'
    ) THEN
        ALTER TABLE ownership_claims
            ADD CONSTRAINT fk_claims_institution FOREIGN KEY (institution_id) REFERENCES institutions (id);
    END IF;
END $$;

-- 3) Talep durumlarına COMPLETED eklenir (teslim tamamlandığında alınır)
ALTER TABLE ownership_claims DROP CONSTRAINT IF EXISTS ownership_claims_status_check;
ALTER TABLE ownership_claims ADD CONSTRAINT ownership_claims_status_check
    CHECK (status::text = ANY (ARRAY['PENDING','APPROVED','REJECTED','CANCELLED','COMPLETED']::text[]));

COMMIT;
