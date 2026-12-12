package com.teachingagent.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.provider.RemoteAiGenerationProvider;
import com.teachingagent.ai.service.AiRequestAssembler;
import com.teachingagent.ai.support.AiGenerationTestData;
import com.teachingagent.ai.support.TestAiHttpServer;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;

import static org.assertj.core.api.Assertions.assertThat;

class RemoteAiGenerationProviderErrorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldReturnMisconfiguredWhenBaseUrlOrApiKeyMissing() throws Exception {
        RemoteAiGenerationProvider provider = new RemoteAiGenerationProvider(
                "",
                "",
                3000,
                1000,
                2000,
                objectMapper
        );

        var response = provider.generateSlideOutline(new AiRequestAssembler(objectMapper)
                .toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper)));

        assertThat(response.success()).isFalse();
        assertThat(response.errorCode()).isEqualTo("AI_REMOTE_MISCONFIGURED");
    }

    @Test
    void shouldReturnUpstreamErrorWhenRemoteReturnsHttp500() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stubJson("/slide-outline", 500, "{\"errorMessage\":\"upstream exploded\"}");
            RemoteAiGenerationProvider provider = provider(server.baseUrl(), 3000, 1000, 2000);

            var response = provider.generateSlideOutline(new AiRequestAssembler(objectMapper)
                    .toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper)));

            assertThat(response.success()).isFalse();
            assertThat(response.errorCode()).isEqualTo("AI_REMOTE_UPSTREAM_ERROR");
            assertThat(response.errorMessage()).contains("HTTP 500").contains("upstream exploded");
        }
    }

    @Test
    void shouldReturnTimeoutWhenRemoteSleepsPastReadTimeout() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stub("/slide-outline", exchange -> {
                try {
                    Thread.sleep(300);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                TestAiHttpServer.write(exchange, 200, "{\"success\":true,\"outline\":{}}");
            });
            RemoteAiGenerationProvider provider = provider(server.baseUrl(), 200, 100, 100);

            var response = provider.generateSlideOutline(new AiRequestAssembler(objectMapper)
                    .toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper)));

            assertThat(response.success()).isFalse();
            assertThat(response.errorCode()).isEqualTo("AI_REMOTE_TIMEOUT");
        }
    }

    @Test
    void shouldReturnInvalidResponseWhenRemoteReturnsBrokenJson() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stubJson("/slide-outline", 200, "{broken-json");
            RemoteAiGenerationProvider provider = provider(server.baseUrl(), 3000, 1000, 2000);

            var response = provider.generateSlideOutline(new AiRequestAssembler(objectMapper)
                    .toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper)));

            assertThat(response.success()).isFalse();
            assertThat(response.errorCode()).isEqualTo("AI_REMOTE_INVALID_RESPONSE");
        }
    }

    @Test
    void shouldReturnEmptyResponseWhenRemoteReturnsBlankBody() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stub("/slide-outline", exchange -> TestAiHttpServer.write(exchange, 200, ""));
            RemoteAiGenerationProvider provider = provider(server.baseUrl(), 3000, 1000, 2000);

            var response = provider.generateSlideOutline(new AiRequestAssembler(objectMapper)
                    .toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper)));

            assertThat(response.success()).isFalse();
            assertThat(response.errorCode()).isEqualTo("AI_REMOTE_EMPTY_RESPONSE");
        }
    }

    @Test
    void shouldReturnInvalidResponseWhenAnimationEndpointReturnsBrokenJson() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stubJson("/animation", 200, "{broken-json");
            RemoteAiGenerationProvider provider = provider(server.baseUrl(), 3000, 1000, 2000);

            var response = provider.generateAnimation(new AiRequestAssembler(objectMapper)
                    .toAnimationRequest(AiGenerationTestData.animationContext(objectMapper)));

            assertThat(response.success()).isFalse();
            assertThat(response.errorCode()).isEqualTo("AI_REMOTE_INVALID_RESPONSE");
        }
    }

    @Test
    void shouldReturnUnreachableWhenPortIsClosed() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        RemoteAiGenerationProvider provider = provider("http://127.0.0.1:" + port, 300, 100, 200);

        var response = provider.generateSlideOutline(new AiRequestAssembler(objectMapper)
                .toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper)));

        assertThat(response.success()).isFalse();
        assertThat(response.errorCode()).isEqualTo("AI_REMOTE_UNREACHABLE");
    }

    private RemoteAiGenerationProvider provider(String baseUrl, int timeoutMs, int connectTimeoutMs, int readTimeoutMs) {
        return new RemoteAiGenerationProvider(
                baseUrl,
                "test-ai-key",
                timeoutMs,
                connectTimeoutMs,
                readTimeoutMs,
                objectMapper
        );
    }
}
