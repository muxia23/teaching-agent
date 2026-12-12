package com.teachingagent.generation.renderer.pptmaster;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.support.TestAiHttpServer;
import com.teachingagent.common.exception.AppException;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PptMasterClientTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private static void stubRender(TestAiHttpServer server, com.sun.net.httpserver.HttpHandler handler) {
        for (String path : new String[]{"/v1/render", "/v1/render/j1", "/v1/render/j1/result"}) {
            server.stub(path, handler);
        }
    }

    private PptMasterClient client(String baseUrl, long pollMaxMs) {
        return new PptMasterClient(baseUrl, "secret", 500, 2000, 10, pollMaxMs, "pptmaster", mapper);
    }

    @Test
    void submitsPollsAndFetchesResultWithBearerToken() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            AtomicReference<String> auth = new AtomicReference<>();
            AtomicReference<String> submitted = new AtomicReference<>();
            AtomicInteger polls = new AtomicInteger();
            String pptx = Base64.getEncoder().encodeToString("PK-fake".getBytes());
            stubRender(server, exchange -> {
                String path = exchange.getRequestURI().getPath();
                auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
                if (path.equals("/v1/render")) {
                    submitted.set(TestAiHttpServer.body(exchange));
                    TestAiHttpServer.write(exchange, 200, "{\"jobId\":\"j1\"}");
                } else if (path.equals("/v1/render/j1")) {
                    String status = polls.incrementAndGet() < 3 ? "running" : "done";
                    TestAiHttpServer.write(exchange, 200, "{\"status\":\"" + status + "\"}");
                } else {
                    TestAiHttpServer.write(exchange, 200, "{\"pptx\":\"" + pptx + "\",\"pages\":[{\"index\":1,\"svg\":\"<svg/>\"}],\"warnings\":[\"w\"]}");
                }
            });

            var result = client(server.baseUrl(), 5000).render("Deck", "CS353FZ", mapper.readTree("[{\"layout\":\"cover\"}]"));

            assertThat(new String(result.pptx())).isEqualTo("PK-fake");
            assertThat(result.pages()).hasSize(1);
            assertThat(result.warnings()).containsExactly("w");
            assertThat(auth.get()).isEqualTo("Bearer secret");
            assertThat(submitted.get()).contains("\"template\":\"maynooth-light\"").contains("\"footer\":\"CS353FZ\"");
            assertThat(polls.get()).isEqualTo(3);
        }
    }

    @Test
    void reportsFailedRenderWithServiceError() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            stubRender(server, exchange -> {
                if (exchange.getRequestURI().getPath().equals("/v1/render")) {
                    TestAiHttpServer.write(exchange, 200, "{\"jobId\":\"j1\"}");
                } else {
                    TestAiHttpServer.write(exchange, 200, "{\"status\":\"failed\",\"error\":\"converter exploded\"}");
                }
            });
            assertThatThrownBy(() -> client(server.baseUrl(), 5000).render("Deck", "", mapper.createArrayNode()))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("converter exploded");
        }
    }

    @Test
    void timesOutWhenJobNeverFinishes() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            stubRender(server, exchange -> TestAiHttpServer.write(exchange, 200,
                    exchange.getRequestURI().getPath().equals("/v1/render") ? "{\"jobId\":\"j1\"}" : "{\"status\":\"running\"}"));
            assertThatThrownBy(() -> client(server.baseUrl(), 100).render("Deck", "", mapper.createArrayNode()))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("超时");
        }
    }

    @Test
    void explainsUnauthorizedAndBusy() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stubJson("/v1/check", 401, "{\"detail\":\"invalid token\"}");
            server.stubJson("/v1/render", 429, "{\"detail\":\"render queue is full\"}");
            PptMasterClient client = client(server.baseUrl(), 1000);
            assertThatThrownBy(() -> client.check(mapper.createObjectNode()))
                    .isInstanceOf(AppException.class).hasMessageContaining("401");
            assertThatThrownBy(() -> client.render("Deck", "", mapper.createArrayNode()))
                    .isInstanceOf(AppException.class).hasMessageContaining("429");
        }
    }

    @Test
    void reportsUnreachableService() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        assertThatThrownBy(() -> client("http://127.0.0.1:" + port, 1000).check(mapper.createObjectNode()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("PPT 转换服务不可达");
    }

    @Test
    void parsesCheckIssues() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stubJson("/v1/check", 200, "{\"passed\":false,\"issues\":[{\"severity\":\"error\",\"slot\":\"body\",\"message\":\"too long\"},"
                    + "{\"severity\":\"warning\",\"slot\":\"title\",\"message\":\"close\"}],\"svg\":\"<svg/>\"}");
            var result = client(server.baseUrl(), 1000).check(mapper.createObjectNode());
            assertThat(result.passed()).isFalse();
            assertThat(result.issues()).hasSize(2);
            assertThat(result.issues().get(0).isError()).isTrue();
            assertThat(result.issues().get(1).isError()).isFalse();
        }
    }

    @Test
    void retriesACheckWhoseReplyWasCutOff() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
            server.stub("/v1/check", exchange -> {
                if (calls.incrementAndGet() == 1) {
                    // what a dropped link looks like: a reply with no JSON content type
                    exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
                    exchange.sendResponseHeaders(200, 3);
                    try (var os = exchange.getResponseBody()) {
                        os.write(new byte[]{1, 2, 3});
                    } finally {
                        exchange.close();
                    }
                    return;
                }
                TestAiHttpServer.write(exchange, 200, "{\"passed\":true,\"issues\":[]}");
            });
            var result = client(server.baseUrl(), 1000).check(mapper.createObjectNode());
            assertThat(result.passed()).isTrue();
            assertThat(calls.get()).isEqualTo(2);
        }
    }
}
