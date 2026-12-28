package com.fynora.storage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/**
 * S3 uyumlu dosya deposu (Railway Bucket) için küçük istemci; istekleri AWS Signature V4 ile imzalar.
 * Küçük sunucuda bellek harcamamak için AWS SDK yerine yalnızca JDK kullanılır; aynı sınıfı
 * {@code scripts/PhotoBackup.java} da kullandığından Spring'e bağımlı değildir. Anahtarlar loglanmaz.
 */
public final class S3Client {

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final int ATTEMPTS = 2;
    private static final byte[] EMPTY = new byte[0];

    private final HttpClient httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(CONNECT_TIMEOUT).build();
    private final URI base;
    private final String basePath;
    private final String region;
    private final String accessKeyId;
    private final String secretAccessKey;
    private final Duration requestTimeout;
    private final Clock clock;

    public S3Client(String endpoint, String region, String bucket, String accessKeyId, String secretAccessKey,
                    boolean pathStyle, Duration requestTimeout, Clock clock) {
        URI uri = URI.create(endpoint.trim());
        if (uri.getHost() == null || !bucket.matches("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]")) {
            throw new IllegalArgumentException("Dosya deposunun adresi veya adı geçersiz.");
        }
        this.base = pathStyle ? URI.create(uri.getScheme() + "://" + uri.getAuthority())
                : URI.create(uri.getScheme() + "://" + bucket + "." + uri.getAuthority());
        this.basePath = pathStyle ? "/" + bucket : "";
        this.region = region;
        this.accessKeyId = accessKeyId;
        this.secretAccessKey = secretAccessKey;
        this.requestTimeout = requestTimeout;
        this.clock = clock;
    }

    public void put(String key, byte[] content) {
        expectSuccess(send("PUT", objectPath(key), "", content));
    }

    /** Dosyanın içeriği; dosya yoksa {@code null}. */
    public byte[] get(String key) {
        HttpResponse<byte[]> response = send("GET", objectPath(key), "", EMPTY);
        // Bucket'ın kendisi yoksa da 404 döner; bu bir ayar hatasıdır, "dosya yok" sayılmaz.
        if (response.statusCode() == 404 && !text(response).contains("NoSuchBucket")) {
            return null;
        }
        expectSuccess(response);
        return response.body();
    }

    public void delete(String key) {
        HttpResponse<byte[]> response = send("DELETE", objectPath(key), "", EMPTY);
        if (response.statusCode() != 404) {
            expectSuccess(response);
        }
    }

    /** Depodaki tüm dosya anahtarları. */
    public List<String> list() {
        List<String> keys = new ArrayList<>();
        String token = null;
        do {
            // İmza, sorgu parametrelerinin alfabetik sırada olmasını ister.
            String query = (token == null ? "" : "continuation-token=" + encode(token) + "&") + "list-type=2";
            HttpResponse<byte[]> response = send("GET", basePath + "/", query, EMPTY);
            expectSuccess(response);
            Document document = parse(response.body());
            NodeList found = document.getElementsByTagNameNS("*", "Key");
            for (int i = 0; i < found.getLength(); i++) {
                keys.add(found.item(i).getTextContent());
            }
            NodeList next = document.getElementsByTagNameNS("*", "NextContinuationToken");
            token = next.getLength() == 0 ? null : next.item(0).getTextContent();
        } while (token != null && !token.isEmpty());
        return keys;
    }

    private String objectPath(String key) {
        // Anahtarları sunucu üretir; bu karakterlerin hiçbiri URL kodlaması gerektirmez.
        if (key == null || !key.matches("[A-Za-z0-9][A-Za-z0-9/._-]*") || key.contains("..") || key.contains("//")) {
            throw new IllegalArgumentException("Geçersiz depolama anahtarı.");
        }
        return basePath + "/" + key;
    }

    private HttpResponse<byte[]> send(String method, String path, String query, byte[] body) {
        for (int attempt = 1; ; attempt++) {
            try {
                HttpResponse<byte[]> response = httpClient.send(sign(method, path, query, body),
                        HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() < 500 || attempt == ATTEMPTS) {
                    return response;
                }
            } catch (IOException e) {
                if (attempt == ATTEMPTS) {
                    throw new UncheckedIOException("Dosya deposuna ulaşılamadı.", e);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Dosya deposu isteği kesildi.", e);
            }
            pause(attempt * 300L);
        }
    }

    HttpRequest sign(String method, String path, String query, byte[] body) {
        String timestamp = ZonedDateTime.now(clock).withZoneSameInstant(ZoneOffset.UTC).format(TIMESTAMP);
        String date = timestamp.substring(0, 8);
        String bodyHash = sha256(body);
        String signedHeaders = "host;x-amz-content-sha256;x-amz-date";
        String canonical = method + "\n" + path + "\n" + query + "\n"
                + "host:" + base.getAuthority() + "\n"
                + "x-amz-content-sha256:" + bodyHash + "\n"
                + "x-amz-date:" + timestamp + "\n\n"
                + signedHeaders + "\n" + bodyHash;
        String scope = date + "/" + region + "/s3/aws4_request";
        String toSign = "AWS4-HMAC-SHA256\n" + timestamp + "\n" + scope + "\n"
                + sha256(canonical.getBytes(StandardCharsets.UTF_8));
        byte[] key = hmac(("AWS4" + secretAccessKey).getBytes(StandardCharsets.UTF_8), date);
        key = hmac(hmac(hmac(key, region), "s3"), "aws4_request");
        String signature = HexFormat.of().formatHex(hmac(key, toSign));

        return HttpRequest.newBuilder(URI.create(base + path + (query.isEmpty() ? "" : "?" + query)))
                .timeout(requestTimeout)
                .header("x-amz-content-sha256", bodyHash)
                .header("x-amz-date", timestamp)
                .header("Authorization", "AWS4-HMAC-SHA256 Credential=" + accessKeyId + "/" + scope
                        + ",SignedHeaders=" + signedHeaders + ",Signature=" + signature)
                .method(method, method.equals("PUT") ? HttpRequest.BodyPublishers.ofByteArray(body)
                        : HttpRequest.BodyPublishers.noBody())
                .build();
    }

    private static void expectSuccess(HttpResponse<byte[]> response) {
        if (response.statusCode() / 100 != 2) {
            // Yanıtın tamamı anahtar kimliği içerebilir; yalnızca hata kodu alınır.
            String code = text(response).replaceAll("(?s).*<Code>([A-Za-z]{1,60})</Code>.*", "$1");
            throw new IllegalStateException("Dosya deposu HTTP " + response.statusCode()
                    + (code.matches("[A-Za-z]{1,60}") ? " " + code : ""));
        }
    }

    private static String text(HttpResponse<byte[]> response) {
        return new String(response.body(), StandardCharsets.UTF_8);
    }

    private static Document parse(byte[] xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        } catch (Exception e) {
            throw new IllegalStateException("Dosya deposunun listesi okunamadı.", e);
        }
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Dosya deposu isteği kesildi.", e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8)
                .replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
