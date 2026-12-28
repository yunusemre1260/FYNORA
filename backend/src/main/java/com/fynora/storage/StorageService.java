package com.fynora.storage;

/**
 * Nesne/dosya depolama soyutlaması. Uygulama kodu yalnızca bu arayüze bağlıdır;
 * yerel disk implementasyonu ({@link LocalFileStorageService}) ileride S3 benzeri
 * bir nesne deposuyla değiştirilebilir.
 */
public interface StorageService {

    /**
     * İçeriği depolar ve tahmin edilmesi zor, benzersiz bir depolama anahtarı döner.
     *
     * @param content   depolanacak baytlar
     * @param extension nokta olmadan dosya uzantısı (ör. {@code jpg}); içerik türünden türetilmiş olmalıdır
     */
    String store(byte[] content, String extension);

    /**
     * Anahtara karşılık gelen içeriği okur. Dosya yoksa 404 iş kuralı istisnası fırlatır.
     */
    byte[] load(String key);

    /** Dosyayı siler; dosya artık depoda değilse {@code true}, silinemediyse {@code false} döner. */
    boolean tryDelete(String key);

    /** Dosyayı siler; zaten yoksa sessizce döner. */
    void delete(String key);
}
