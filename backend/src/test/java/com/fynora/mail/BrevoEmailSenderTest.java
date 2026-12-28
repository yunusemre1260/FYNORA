package com.fynora.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Gerçek Brevo'ya gitmez; istek biçimi yerel bir sahte sunucuyla doğrulanır. */
class BrevoEmailSenderTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> key = new AtomicReference<>();
    private HttpServer server;
    private int status = 201;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            key.set(exchange.getRequestHeaders().getFirst("api-key"));
            byte[] answer = "{\"code\":\"invalid_parameter\",\"message\":\"a@example.com is not valid\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void send_postsExpectedJson() {
        sender("anahtar ").send("ali@example.com", "Ali Şen", "Konu", "metin", "<p>html</p>");

        JsonNode json = mapper.readTree(body.get());
        assertThat(key.get()).isEqualTo("anahtar");
        assertThat(json.at("/sender/email").asString()).isEqualTo("fynora@example.com");
        assertThat(json.at("/to/0/email").asString()).isEqualTo("ali@example.com");
        assertThat(json.at("/to/0/name").asString()).isEqualTo("Ali Şen");
        assertThat(json.at("/htmlContent").asString()).isEqualTo("<p>html</p>");
    }

    @Test
    void send_errorStatus_throwsWithoutLeakingKey() {
        status = 401;
        assertThatThrownBy(() -> sender("anahtar").send("a@example.com", "A", "K", "t", "h"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("401").hasMessageNotContaining("anahtar");
    }

    @Test
    void send_errorStatus_reportsOnlyErrorCode_notRecipient() {
        status = 400;
        assertThatThrownBy(() -> sender("anahtar").send("a@example.com", "A", "K", "t", "h"))
                .hasMessage("Brevo HTTP 400: invalid_parameter");
    }

    @Test
    void withoutKey_isNotConfigured() {
        assertThat(sender(" ").isConfigured()).isFalse();
        assertThat(sender("anahtar").isConfigured()).isTrue();
    }

    private BrevoEmailSender sender(String apiKey) {
        return new BrevoEmailSender(mapper, apiKey, "fynora@example.com",
                "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort() + "/");
    }
}
