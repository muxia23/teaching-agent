package com.teachingagent.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiSlideContentRequest;
import com.teachingagent.ai.dto.AiUnderstandingRequest;
import com.teachingagent.ai.provider.OpenAiCompatibleAiGenerationProvider;
import com.teachingagent.ai.service.AiRequestAssembler;
import com.teachingagent.ai.support.AiGenerationTestData;
import com.teachingagent.ai.support.TestAiHttpServer;
import com.teachingagent.generation.pipeline.prompt.PromptTemplateLoader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class OpenAiCompatibleAiGenerationProviderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldRepairMalformedSlideOutlineJson() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            AtomicInteger requestCount = new AtomicInteger();
            AtomicReference<String> repairRequestBody = new AtomicReference<>();
            server.stub("/v1/chat/completions", exchange -> {
                String requestBody = TestAiHttpServer.body(exchange);
                JsonNode request = objectMapper.readTree(requestBody);
                String systemPrompt = request.path("messages").path(0).path("content").asText("");
                requestCount.incrementAndGet();
                if (systemPrompt.contains("JSON 修复器")) {
                    repairRequestBody.set(requestBody);
                    TestAiHttpServer.write(exchange, 200, chatCompletion("""
                            {
                              "success": true,
                              "outline": {"deckTitle": "Binary search trees", "slides": []},
                              "resultSummary": "repaired malformed json",
                              "warnings": [],
                              "errorCode": null,
                              "errorMessage": null
                            }
                            """));
                    return;
                }
                TestAiHttpServer.write(exchange, 200, chatCompletion("""
                        {
                          "success": true,
                          "outline": {"deckTitle": "Binary "search" trees", "slides": []},
                          "resultSummary": "broken json from upstream",
                          "warnings": [],
                          "errorCode": null,
                          "errorMessage": null
                        }
                        """));
            });

            OpenAiCompatibleAiGenerationProvider provider = provider(server.baseUrl() + "/v1", 0.0d, 90000, 10000, 90000);

            var response = provider.generateSlideOutline(new AiRequestAssembler(objectMapper)
                    .toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper)));

            assertThat(response.success()).isTrue();
            assertThat(response.outline().path("deckTitle").asText()).isEqualTo("Binary search trees");
            assertThat(response.resultSummary()).isEqualTo("repaired malformed json");
            assertThat(requestCount.get()).isEqualTo(2);
            assertThat(repairRequestBody.get()).contains("JSON 修复器");
        }
    }

    @Test
    void shouldSendZeroTemperatureWhenConfigured() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            AtomicReference<String> requestBody = new AtomicReference<>();
            server.stub("/v1/chat/completions", exchange -> {
                requestBody.set(TestAiHttpServer.body(exchange));
                TestAiHttpServer.write(exchange, 200, chatCompletion("""
                        {
                          "success": true,
                          "structuredParams": {
                            "intent": "GENERAL_UNDERSTANDING",
                            "targetType": "UNKNOWN",
                            "rawInstruction": "测试"
                          },
                          "resultSummary": "ok",
                          "warnings": [],
                          "errorCode": null,
                          "errorMessage": null
                        }
                        """));
            });

            OpenAiCompatibleAiGenerationProvider provider = provider(server.baseUrl() + "/v1", 0.0d, 90000, 10000, 90000);

            var response = provider.understand(new AiUnderstandingRequest("测试"));
            JsonNode sent = objectMapper.readTree(requestBody.get());

            assertThat(response.success()).isTrue();
            assertThat(sent.path("temperature").asDouble()).isEqualTo(0.0d);
        }
    }

    @Test
    void shouldReadAStreamWithoutCharsetAsUtf8() throws Exception {
        // Gateways often send "text/event-stream" with no charset; the text must still come out intact.
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stub("/v1/chat/completions", exchange -> {
                String json = "{\"success\":true,\"structuredParams\":{\"intent\":\"GENERAL_UNDERSTANDING\"},"
                        + "\"resultSummary\":\"Graphs · Lecture 9 — BFS\",\"warnings\":[]}";
                var chunk = objectMapper.createObjectNode();
                chunk.putArray("choices").addObject().putObject("delta").put("content", json);
                String sse = "data: " + objectMapper.writeValueAsString(chunk) + "\n\ndata: [DONE]\n\n";
                byte[] bytes = sse.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, bytes.length);
                try (var os = exchange.getResponseBody()) {
                    os.write(bytes);
                } finally {
                    exchange.close();
                }
            });

            OpenAiCompatibleAiGenerationProvider provider = provider(server.baseUrl() + "/v1", 0.0d, 90000, 10000, 90000);

            var response = provider.understand(new AiUnderstandingRequest("test"));

            assertThat(response.resultSummary()).isEqualTo("Graphs · Lecture 9 — BFS");
        }
    }

    @Test
    void shouldStreamAndAssembleServerSentEvents() throws Exception {
        // Gateways in front of the model cut silent requests at ~30s; streaming keeps them alive.
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            AtomicReference<String> requestBody = new AtomicReference<>();
            server.stub("/v1/chat/completions", exchange -> {
                requestBody.set(TestAiHttpServer.body(exchange));
                String json = "{\"success\":true,\"structuredParams\":{\"intent\":\"GENERAL_UNDERSTANDING\","
                        + "\"targetType\":\"UNKNOWN\",\"rawInstruction\":\"测试\"},\"resultSummary\":\"streamed\","
                        + "\"warnings\":[],\"errorCode\":null,\"errorMessage\":null}";
                StringBuilder sse = new StringBuilder(": keepalive\n\n");
                sse.append("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"},\"index\":0}]}\n\n");
                sse.append("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"thinking\"},\"index\":0}]}\n\n");
                int half = json.length() / 2;
                for (String part : new String[]{json.substring(0, half), json.substring(half)}) {
                    var chunk = objectMapper.createObjectNode();
                    chunk.putArray("choices").addObject().putObject("delta").put("content", part);
                    sse.append("data: ").append(objectMapper.writeValueAsString(chunk)).append("\n\n");
                }
                sse.append("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\",\"index\":0}]}\n\n");
                sse.append("data: [DONE]\n\n");
                TestAiHttpServer.write(exchange, 200, sse.toString());
            });

            OpenAiCompatibleAiGenerationProvider provider = provider(server.baseUrl() + "/v1", 0.0d, 90000, 10000, 90000);

            var response = provider.understand(new AiUnderstandingRequest("测试"));

            assertThat(objectMapper.readTree(requestBody.get()).path("stream").asBoolean()).isTrue();
            assertThat(response.success()).isTrue();
            assertThat(response.resultSummary()).isEqualTo("streamed");
        }
    }

    @Test
    void sendsTeacherEditsToTheOperationsModelAndNewSlidesToTheGenerationModel() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            java.util.List<JsonNode> sent = new java.util.concurrent.CopyOnWriteArrayList<>();
            server.stub("/v1/chat/completions", exchange -> {
                sent.add(objectMapper.readTree(TestAiHttpServer.body(exchange)));
                TestAiHttpServer.write(exchange, 200, chatCompletion(
                        "{\"success\":true,\"slide\":{\"title\":\"t\"},\"warnings\":[]}"));
            });
            OpenAiCompatibleAiGenerationProvider provider = new OpenAiCompatibleAiGenerationProvider(
                    server.baseUrl() + "/v1", "test-ai-key", "gen-model", "ops-model", 90000, 10000, 90000, 0.0d,
                    8192, objectMapper, new PromptTemplateLoader());
            var deck = new AiRequestAssembler(objectMapper)
                    .toCoursewareRequest(AiGenerationTestData.coursewareContext(objectMapper));
            JsonNode outline = objectMapper.createObjectNode().put("index", 1).put("title", "t");

            provider.generateSlideContent(new AiSlideContentRequest(deck, "Deck", outline, 1, null, null, null));
            provider.generateSlideContent(new AiSlideContentRequest(deck, "Deck", outline, 1, outline, null,
                    "Add a check question"), 0.7);

            assertThat(sent).extracting(body -> body.path("model").asText()).containsExactly("gen-model", "ops-model");
            assertThat(sent.get(0).path("temperature").asDouble()).isEqualTo(0.0d);
            assertThat(sent.get(1).path("temperature").asDouble()).isEqualTo(0.7d);
        }
    }

    @Test
    void retriesWithALargerBudgetWhenTheModelRanOutOfTokensWhileReasoning() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            java.util.List<JsonNode> sent = new java.util.concurrent.CopyOnWriteArrayList<>();
            server.stub("/v1/chat/completions", exchange -> {
                sent.add(objectMapper.readTree(TestAiHttpServer.body(exchange)));
                String sse;
                if (sent.size() == 1) {
                    sse = "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"thinking...\"},\"index\":0}]}\n\n"
                            + "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"length\",\"index\":0}]}\n\ndata: [DONE]\n\n";
                } else {
                    var chunk = objectMapper.createObjectNode();
                    chunk.putArray("choices").addObject().putObject("delta").put("content",
                            "{\"success\":true,\"structuredParams\":{\"intent\":\"GENERAL_UNDERSTANDING\"},"
                                    + "\"resultSummary\":\"answered\",\"warnings\":[]}");
                    sse = "data: " + objectMapper.writeValueAsString(chunk) + "\n\ndata: [DONE]\n\n";
                }
                TestAiHttpServer.write(exchange, 200, sse);
            });
            OpenAiCompatibleAiGenerationProvider provider = provider(server.baseUrl() + "/v1", 0.0d, 90000, 10000, 90000);

            var response = provider.understand(new AiUnderstandingRequest("test"));

            assertThat(response.resultSummary()).isEqualTo("answered");
            assertThat(sent).extracting(body -> body.path("max_tokens").asInt()).containsExactly(8192, 32768);
        }
    }

    private OpenAiCompatibleAiGenerationProvider provider(String baseUrl,
                                                          double temperature,
                                                          int timeoutMs,
                                                          int connectTimeoutMs,
                                                          int readTimeoutMs) {
        return new OpenAiCompatibleAiGenerationProvider(
                baseUrl,
                "test-ai-key",
                "MiniMax-M2.5",
                timeoutMs,
                connectTimeoutMs,
                readTimeoutMs,
                temperature,
                8192,
                objectMapper,
                new PromptTemplateLoader()
        );
    }

    private String chatCompletion(String content) throws IOException {
        var root = objectMapper.createObjectNode();
        root.put("id", "chatcmpl_test");
        root.put("object", "chat.completion");
        var choice = root.putArray("choices").addObject();
        choice.put("index", 0);
        var message = choice.putObject("message");
        message.put("role", "assistant");
        message.put("content", content);
        choice.put("finish_reason", "stop");
        return objectMapper.writeValueAsString(root);
    }
}
