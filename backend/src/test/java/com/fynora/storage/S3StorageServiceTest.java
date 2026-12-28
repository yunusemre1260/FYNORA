package com.fynora.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

/** Bellekte çalışan küçük bir S3 taklidiyle dosya deposu davranışı. */
class S3StorageServiceTest {

    private static final int PAGE = 2;

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final AtomicInteger failures = new AtomicInteger();
    private final AtomicInteger requests = new AtomicInteger();
    private volatile String errorBody = "";
    private volatile int errorStatus = 503;
    private HttpServer server;
    private S3Client client;
    private S3StorageService storage;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        client = new S3Client("http://127.0.0.1:" + server.getAddress().getPort(), "auto", "fynora-test", "kimlik",
                "cok-gizli", true, Duration.ofSeconds(5), Clock.systemUTC());
        storage = new S3StorageService(client);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void storesLoadsAndDeletes() {
        byte[] content = {1, 2, 3, (byte) 0xFF, 0, 10, 13};

        String key = storage.store(content, "JPG");

        assertThat(key).matches("\\d{4}/\\d{2}/[0-9a-f\\-]{36}\\.jpg");
        assertThat(storage.load(key)).isEqualTo(content);
        storage.delete(key);
        storage.delete(key);
        assertThat(objects).isEmpty();
        assertThatThrownBy(() -> storage.load(key)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }

    @Test
    void retriesTemporaryFailure() {
        failures.set(1);
        String key = storage.store(new byte[]{7}, "png");
        assertThat(objects).containsKey(key);
        assertThat(requests).hasValue(2);
    }

    @Test
    void persistentFailure_isReportedAsUnavailable_andNeverAsMissing() {
        failures.set(100);
        assertUnavailable(() -> storage.store(new byte[]{7}, "png"));
        assertUnavailable(() -> storage.load("2026/12/a.png"));
        storage.delete("2026/12/a.png");

        errorStatus = 404;
        errorBody = "<Error><Code>NoSuchBucket</Code></Error>";
        assertUnavailable(() -> storage.load("2026/12/a.png"));
    }

    @Test
    void wrongCredentials_areNotRetried_andErrorCarriesOnlyTheCode() {
        failures.set(100);
        errorStatus = 403;
        errorBody = "<Error><Code>SignatureDoesNotMatch</Code><AWSAccessKeyId>kimlik</AWSAccessKeyId></Error>";
        assertThatThrownBy(() -> client.get("2026/12/a.png"))
                .hasMessage("Dosya deposu HTTP 403 SignatureDoesNotMatch");
        assertThat(requests).hasValue(1);
    }

    @Test
    void unreachableStore_isReportedAsUnavailable() {
        server.stop(0);
        assertUnavailable(() -> storage.load("2026/12/a.png"));
    }

    @Test
    void rejectsKeysThatCouldLeaveTheBucket() {
        for (String key : new String[]{"../a", "a/../../b", "/a", "a?x=1", "a b", "a//b", "", null}) {
            assertThatThrownBy(() -> storage.load(key)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.delete(key)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> storage.store(new byte[]{1}, "../x")).isInstanceOf(IllegalArgumentException.class);
        assertThat(requests).hasValue(0);
    }

    @Test
    void listsAllPages() {
        for (int i = 0; i < 5; i++) {
            objects.put("2026/12/" + i + ".jpg", new byte[]{1});
        }
        assertThat(client.list()).hasSize(5).contains("2026/12/0.jpg", "2026/12/4.jpg");
    }

    /** Beklenen imzalar AWS'nin resmi Python kütüphanesi (botocore) ile üretildi. */
    @Test
    void signatureMatchesReferenceImplementation() {
        S3Client signer = new S3Client("https://t3.storageapi.dev", "auto", "fynora-test", "ORNEKKIMLIK", "ornek-gizli",
                false, Duration.ofSeconds(5), Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC));

        HttpRequest put = signer.sign("PUT", "/2026/12/abc.jpg", "", "foto".getBytes(StandardCharsets.UTF_8));
        HttpRequest list = signer.sign("GET", "/", "continuation-token=a%2Fb%2B%3D&list-type=2", new byte[0]);

        assertThat(put.uri()).hasToString("https://fynora-test.t3.storageapi.dev/2026/12/abc.jpg");
        assertThat(put.headers().firstValue("Authorization").orElseThrow())
                .endsWith("Signature=a853c03ac4b6203391be8756450e904c3faa02c017ab890c4a53298c2de4bcee");
        assertThat(list.headers().firstValue("Authorization").orElseThrow())
                .endsWith("Signature=1fa84083925c7a971d1f7691f52464cad3966c612bad09aea0880cff5babd74e");
    }

    @Test
    void configChoosesStore_andRefusesHalfOrMissingSettings(@TempDir Path dir) {
        StorageConfig config = new StorageConfig();
        StorageProperties local = new StorageProperties(dir, DataSize.ofMegabytes(5), 5);
        StorageProperties unresolved =
                new StorageProperties(Path.of("${RAILWAY_VOLUME_MOUNT_PATH}/uploads"), DataSize.ofMegabytes(5), 5);
        S3StorageProperties none = new S3StorageProperties("", "auto", "", "", "", false);
        S3StorageProperties full =
                new S3StorageProperties("https://t3.storageapi.dev", "auto", "fynora-test", "k", "cok-gizli", false);

        assertThat(config.storageService(local, none)).isInstanceOf(LocalFileStorageService.class);
        assertThat(config.storageService(unresolved, full)).isInstanceOf(S3StorageService.class);
        assertThatThrownBy(() -> config.storageService(unresolved, none)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new S3StorageProperties("https://x.dev", "auto", "b", "", "", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(full.toString()).doesNotContain("cok-gizli");
    }

    private static void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
    }

    private void handle(HttpExchange exchange) throws IOException {
        requests.incrementAndGet();
        byte[] body = exchange.getRequestBody().readAllBytes();
        String key = exchange.getRequestURI().getPath().replaceFirst("^/fynora-test/?", "");
        String query = exchange.getRequestURI().getQuery();
        int status = 200;
        byte[] answer = new byte[0];
        if (failures.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
            status = errorStatus;
            answer = errorBody.getBytes(StandardCharsets.UTF_8);
        } else if (exchange.getRequestMethod().equals("PUT")) {
            objects.put(key, body);
        } else if (exchange.getRequestMethod().equals("DELETE")) {
            objects.remove(key);
            status = 204;
        } else if (key.isEmpty()) {
            answer = page(query).getBytes(StandardCharsets.UTF_8);
        } else if (objects.containsKey(key)) {
            answer = objects.get(key);
        } else {
            status = 404;
            answer = "<Error><Code>NoSuchKey</Code></Error>".getBytes(StandardCharsets.UTF_8);
        }
        exchange.sendResponseHeaders(status, answer.length == 0 ? -1 : answer.length);
        exchange.getResponseBody().write(answer);
        exchange.close();
    }

    private String page(String query) {
        int from = query.contains("continuation-token=") ? Integer.parseInt(query.replaceAll(".*token=s\\+/(\\d+)=.*", "$1")) : 0;
        StringBuilder xml = new StringBuilder("<ListBucketResult xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\">");
        new TreeMap<>(objects).keySet().stream().skip(from).limit(PAGE)
                .forEach(k -> xml.append("<Contents><Key>").append(k).append("</Key></Contents>"));
        if (from + PAGE < objects.size()) {
            xml.append("<NextContinuationToken>s+/").append(from + PAGE).append("=</NextContinuationToken>");
        }
        return xml.append("</ListBucketResult>").toString();
    }
}
