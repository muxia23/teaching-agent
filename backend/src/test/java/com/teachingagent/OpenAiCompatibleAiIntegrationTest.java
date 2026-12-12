package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.support.TestAiHttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OpenAiCompatibleAiIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String REAL_BASE_URL = trim(System.getenv("AI_BASE_URL"));
    private static final String REAL_API_KEY = trim(System.getenv("AI_API_KEY"));
    private static final String REAL_MODEL = trim(System.getenv("AI_MODEL"));
    private static final boolean REAL_MODE = "true".equalsIgnoreCase(trim(System.getenv("AI_REAL_SMOKE")))
            && hasText(REAL_BASE_URL)
            && hasText(REAL_API_KEY);
    private static final TestAiHttpServer SERVER = REAL_MODE ? null : startServer();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("app.providers.ai", () -> "openai-compatible");
        registry.add("app.ai.base-url", () -> REAL_MODE ? REAL_BASE_URL : SERVER.baseUrl() + "/v1");
        registry.add("app.ai.api-key", () -> REAL_MODE ? REAL_API_KEY : "test-ai-key");
        registry.add("app.ai.model", () -> REAL_MODE && hasText(REAL_MODEL) ? REAL_MODEL : "MiniMax-M2.5");
    }

    @AfterAll
    static void closeServer() {
        if (SERVER != null) {
            SERVER.close();
        }
    }

    @Test
    void shouldForwardInstructionThroughOpenAiCompatibleProvider() throws Exception {
        String accessToken = login();

        MvcResult result = mockMvc.perform(post("/ai/understand")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instruction": "帮我生成一个关于荷塘月色的PPT，学科是语文，七年级"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.success").value(true))
                .andReturn();

        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsByteArray()).path("data");
        assertThat(data.path("structuredParams").path("intent").asText()).isNotBlank();
        assertThat(data.path("structuredParams").path("targetType").asText()).isNotBlank();
        assertThat(data.path("structuredParams").path("rawInstruction").asText()).contains("荷塘月色");
        if (!REAL_MODE) {
            assertThat(data.path("structuredParams").path("intent").asText()).isEqualTo("GENERATE_COURSEWARE");
            assertThat(data.path("structuredParams").path("targetType").asText()).isEqualTo("COURSEWARE");
            assertThat(data.path("structuredParams").path("topic").asText()).isEqualTo("荷塘月色");
            assertThat(data.path("structuredParams").path("subject").asText()).isEqualTo("语文");
            assertThat(data.path("structuredParams").path("gradeLevel").asText()).isEqualTo("七年级");
        }
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"teacher01\",\"password\":\"123456\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "data", "accessToken");
    }

    private String read(MvcResult result, String... path) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        for (String p : path) {
            node = node.path(p);
        }
        return node.asText();
    }

    private static TestAiHttpServer startServer() {
        try {
            TestAiHttpServer server = new TestAiHttpServer();
            server.stubJson("/v1/models", 200, "{\"data\":[{\"id\":\"MiniMax-M2.5\"}]}");
            server.stub("/v1/chat/completions", exchange -> {
                JsonNode request = JSON.readTree(TestAiHttpServer.body(exchange));
                String prompt = request.path("messages").path(1).path("content").asText("");
                String content;
                if (prompt.contains("\"structuredParams\"")) {
                    content = """
                            {
                              "success": true,
                              "structuredParams": {
                                "intent": "GENERATE_COURSEWARE",
                                "targetType": "COURSEWARE",
                                "topic": "荷塘月色",
                                "subject": "语文",
                                "gradeLevel": "七年级",
                                "rawInstruction": "帮我生成一个关于荷塘月色的PPT，学科是语文，七年级"
                              },
                              "resultSummary": "understood raw instruction into structured params",
                              "warnings": [],
                              "errorCode": null,
                              "errorMessage": null
                            }
                            """;
                } else {
                    content = """
                            {
                              "success": false,
                              "resultSummary": "unsupported prompt in test stub",
                              "warnings": ["unexpected-prompt"],
                              "errorCode": "UNSUPPORTED_TEST_PROMPT",
                              "errorMessage": "unexpected prompt"
                            }
                            """;
                }

                TestAiHttpServer.write(exchange, 200, chatCompletion(content));
            });
            return server;
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String chatCompletion(String content) throws IOException {
        var root = JSON.createObjectNode();
        root.put("id", "chatcmpl_test");
        root.put("object", "chat.completion");
        var choice = root.putArray("choices").addObject();
        choice.put("index", 0);
        var message = choice.putObject("message");
        message.put("role", "assistant");
        message.put("content", content);
        choice.put("finish_reason", "stop");
        return JSON.writeValueAsString(root);
    }
}
