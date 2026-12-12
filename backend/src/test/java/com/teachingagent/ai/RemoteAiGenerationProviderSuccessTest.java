package com.teachingagent.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiUnderstandingRequest;
import com.teachingagent.ai.provider.RemoteAiGenerationProvider;
import com.teachingagent.ai.service.AiRequestAssembler;
import com.teachingagent.ai.support.AiGenerationTestData;
import com.teachingagent.ai.support.TestAiHttpServer;
import com.teachingagent.common.trace.TraceIdContext;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RemoteAiGenerationProviderSuccessTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldCallRemoteUnderstandEndpointWithBearerTokenAndTraceId() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            AtomicReference<String> authHeader = new AtomicReference<>();
            AtomicReference<String> traceHeader = new AtomicReference<>();
            AtomicReference<String> requestBody = new AtomicReference<>();
            server.stub("/understand", exchange -> {
                authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
                traceHeader.set(exchange.getRequestHeaders().getFirst("X-Trace-Id"));
                requestBody.set(TestAiHttpServer.body(exchange));
                TestAiHttpServer.write(exchange, 200, """
                        {
                          "success": true,
                          "structuredParams": {
                            "intent": "GENERATE_COURSEWARE",
                            "subject": "语文",
                            "gradeLevel": "七年级"
                          },
                          "resultSummary": "remote understanding generated",
                          "warnings": ["remote-provider"],
                          "errorCode": null,
                          "errorMessage": null
                        }
                        """);
            });

            RemoteAiGenerationProvider provider = new RemoteAiGenerationProvider(
                    server.baseUrl(),
                    "test-ai-key",
                    3000,
                    1000,
                    2000,
                    objectMapper
            );
            TraceIdContext.set("trace-ai-understand-123");
            try {
                var response = provider.understand(new AiUnderstandingRequest("帮我生成一个关于荷塘月色的PPT，学科是语文，七年级"));

                assertThat(response.success()).isTrue();
                assertThat(response.structuredParams().path("intent").asText()).isEqualTo("GENERATE_COURSEWARE");
                assertThat(response.resultSummary()).isEqualTo("remote understanding generated");
                assertThat(authHeader.get()).isEqualTo("Bearer test-ai-key");
                assertThat(traceHeader.get()).isEqualTo("trace-ai-understand-123");
                assertThat(requestBody.get()).contains("\"instruction\":\"帮我生成一个关于荷塘月色的PPT，学科是语文，七年级\"");
            } finally {
                TraceIdContext.clear();
            }
        }
    }

    @Test
    void shouldCallRemoteSlideOutlineEndpointWithBearerTokenAndTraceId() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            AtomicReference<String> authHeader = new AtomicReference<>();
            AtomicReference<String> traceHeader = new AtomicReference<>();
            AtomicReference<String> requestBody = new AtomicReference<>();
            server.stub("/slide-outline", exchange -> {
                authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
                traceHeader.set(exchange.getRequestHeaders().getFirst("X-Trace-Id"));
                requestBody.set(TestAiHttpServer.body(exchange));
                TestAiHttpServer.write(exchange, 200, """
                        {
                          "success": true,
                          "outline": {"deckTitle": "远端课件", "slides": [{"index": 1, "layout": "cover", "title": "远端课件"}]},
                          "resultSummary": "remote courseware generated",
                          "warnings": ["remote-provider"],
                          "errorCode": null,
                          "errorMessage": null
                        }
                        """);
            });

            RemoteAiGenerationProvider provider = new RemoteAiGenerationProvider(
                    server.baseUrl(),
                    "test-ai-key",
                    3000,
                    1000,
                    2000,
                    objectMapper
            );
            TraceIdContext.set("trace-ai-123");
            try {
                var request = new AiRequestAssembler(objectMapper).toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper));
                var response = provider.generateSlideOutline(request);

                assertThat(response.success()).isTrue();
                assertThat(response.outline().path("slides").get(0).path("layout").asText()).isEqualTo("cover");
                assertThat(response.resultSummary()).isEqualTo("remote courseware generated");
                assertThat(authHeader.get()).isEqualTo("Bearer test-ai-key");
                assertThat(traceHeader.get()).isEqualTo("trace-ai-123");
                assertThat(requestBody.get()).contains("\"projectId\":\"proj_1\"");
                assertThat(requestBody.get()).contains("\"targetFormat\":\"SLIDE_DECK_JSON\"");
            } finally {
                TraceIdContext.clear();
            }
        }
    }

    @Test
    void shouldCallRemoteGameEndpointWithBearerTokenAndTraceId() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            AtomicReference<String> authHeader = new AtomicReference<>();
            AtomicReference<String> traceHeader = new AtomicReference<>();
            AtomicReference<String> requestBody = new AtomicReference<>();
            server.stub("/game", exchange -> {
                authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
                traceHeader.set(exchange.getRequestHeaders().getFirst("X-Trace-Id"));
                requestBody.set(TestAiHttpServer.body(exchange));
                TestAiHttpServer.write(exchange, 200, """
                        {
                          "success": true,
                          "gameSpec": {
                            "gameType": "SINGLE_CHOICE",
                            "title": "远端小游戏",
                            "items": [
                              {
                                "id": "q1",
                                "question": "问题",
                                "options": ["A", "B"],
                                "correctAnswer": "A"
                              }
                            ]
                          },
                          "resultSummary": "remote game generated",
                          "warnings": ["remote-provider"],
                          "errorCode": null,
                          "errorMessage": null
                        }
                        """);
            });

            RemoteAiGenerationProvider provider = new RemoteAiGenerationProvider(
                    server.baseUrl(),
                    "test-ai-key",
                    3000,
                    1000,
                    2000,
                    objectMapper
            );
            TraceIdContext.set("trace-ai-game-123");
            try {
                var request = new AiRequestAssembler(objectMapper).toGameRequest(AiGenerationTestData.gameContext(objectMapper));
                var response = provider.generateGame(request);

                assertThat(response.success()).isTrue();
                assertThat(response.gameSpec().path("gameType").asText()).isEqualTo("SINGLE_CHOICE");
                assertThat(response.resultSummary()).isEqualTo("remote game generated");
                assertThat(authHeader.get()).isEqualTo("Bearer test-ai-key");
                assertThat(traceHeader.get()).isEqualTo("trace-ai-game-123");
                assertThat(requestBody.get()).contains("\"outputType\":\"GAME\"");
                assertThat(requestBody.get()).contains("\"targetFormat\":\"GAME_SPEC_JSON\"");
            } finally {
                TraceIdContext.clear();
            }
        }
    }
}
