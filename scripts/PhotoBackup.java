import com.fynora.storage.S3Client;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Canli fotograf deposunun tamamini bir zip dosyasina indirir ve zip'i yeniden okuyarak dener.
 * Depoda yalnizca OKUMA yapar. scripts/backup-live.ps1 tarafindan "railway run" ile calistirilir;
 * depo anahtarlari yalnizca bu islemin ortam degiskenlerinde bulunur, diske veya ekrana yazilmaz.
 */
public class PhotoBackup {

    public static void main(String[] args) {
        try {
            System.out.println("DOSYA=" + run(Path.of(args[0])));
        } catch (Exception e) {
            System.out.println("HATA: " + e.getClass().getSimpleName() + " " + e.getMessage());
            System.exit(1);
        }
    }

    private static int run(Path target) throws IOException {
        S3Client client = new S3Client(env("FYNORA_S3_ENDPOINT"), env("FYNORA_S3_REGION"), env("FYNORA_S3_BUCKET"),
                env("FYNORA_S3_ACCESS_KEY_ID"), env("FYNORA_S3_SECRET_ACCESS_KEY"),
                "true".equals(System.getenv("FYNORA_S3_PATH_STYLE")), Duration.ofMinutes(2), Clock.systemUTC());
        List<String> keys = client.list();
        int saved = 0;
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(target))) {
            for (String key : keys) {
                byte[] content = client.get(key);
                if (content == null) {
                    continue; // Liste alindiktan sonra kullanici silmis.
                }
                zip.putNextEntry(new ZipEntry(key));
                zip.write(content);
                zip.closeEntry();
                saved++;
            }
        }
        int readable = 0;
        try (ZipFile zip = new ZipFile(target.toFile())) {
            for (var entries = zip.entries(); entries.hasMoreElements(); ) {
                zip.getInputStream(entries.nextElement()).readAllBytes(); // CRC burada denetlenir.
                readable++;
            }
        }
        if (readable != saved) {
            throw new IOException("Zip eksik: " + readable + "/" + saved);
        }
        return saved;
    }

    private static String env(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " tanimli degil.");
        }
        return value;
    }
}
