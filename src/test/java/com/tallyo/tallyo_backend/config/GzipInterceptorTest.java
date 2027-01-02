package com.tallyo.tallyo_backend.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Against a real server, because the packed length and the connection are the client's business. */
class GzipInterceptorTest {

    private final RestTemplate restTemplate = new RestTemplateConfig().restTemplate();
    private final AtomicReference<String> accepted = new AtomicReference<>();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void packedAnswerIsUnpacked() {
        answer(200, "{\"name\": \"Señor\"}", true);

        assertThat(restTemplate.getForObject(url(), Map.class)).isEqualTo(Map.of("name", "Señor"));
        assertThat(accepted.get()).isEqualTo("gzip");
    }

    @Test
    void plainAnswerStaysAsItIs() {
        answer(200, "{\"name\": \"plain\"}", false);

        assertThat(restTemplate.getForObject(url(), Map.class)).isEqualTo(Map.of("name", "plain"));
    }

    @Test
    void packedErrorCanBeRead() {
        answer(404, "{\"code\": 404}", true);

        assertThatThrownBy(() -> restTemplate.getForObject(url(), Map.class))
                .isInstanceOfSatisfying(HttpClientErrorException.class,
                        e -> assertThat(e.getResponseBodyAsString()).isEqualTo("{\"code\": 404}"));
    }

    @Test
    void emptyAnswerMarkedAsPackedIsEmpty() {
        answer(200, null, true);

        assertThat(restTemplate.getForObject(url(), Map.class)).isNull();
    }

    private String url() {
        return "http://localhost:" + server.getAddress().getPort() + "/";
    }

    private void answer(int status, String body, boolean packed) {
        server.createContext("/", exchange -> {
            accepted.set(exchange.getRequestHeaders().getFirst("Accept-Encoding"));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            if (packed) {
                exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            }
            byte[] bytes = body == null ? new byte[0] : packed ? pack(body) : body.getBytes(UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }

    private static byte[] pack(String body) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(body.getBytes(UTF_8));
        }
        return bytes.toByteArray();
    }
}
