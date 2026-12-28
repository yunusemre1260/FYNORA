-- FYNORA – kullanılmayan telefon sütununun kaldırılması (veri minimizasyonu)
-- Uygulamanın bu sütunu kullanmayan sürümü açıldıktan SONRA çalıştırılır; ddl-auto=update sütun silmez.
-- Dolu tek bir kayıt varsa hiçbir şey silinmeden durur. Geri dönüşte eski sürüm sütunu boş olarak yeniden oluşturur.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'phone') THEN
        IF EXISTS (SELECT 1 FROM users WHERE phone IS NOT NULL) THEN
            RAISE EXCEPTION 'users.phone dolu kayıt içeriyor; sütun silinmedi.';
        END IF;
        ALTER TABLE users DROP COLUMN phone;
    END IF;
END $$;
