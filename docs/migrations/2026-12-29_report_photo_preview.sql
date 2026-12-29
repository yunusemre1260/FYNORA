-- FYNORA – ilan listesindeki bulanık önizleme sütunu
-- Yalnızca boş bir sütun ekler; mevcut kayıtlar değişmez. ddl-auto=update bunu kendisi de yapar.
ALTER TABLE report_photos ADD COLUMN IF NOT EXISTS preview text;
