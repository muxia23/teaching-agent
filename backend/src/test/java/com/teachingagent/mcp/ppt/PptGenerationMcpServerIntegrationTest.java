package com.teachingagent.mcp.ppt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.TeachingAgentApplication;
import com.teachingagent.mcp.common.GenerationToolModels;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

@SpringBootTest(
        classes = TeachingAgentApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.ai.mcp.server.enabled=false",
                "spring.ai.mcp.client.enabled=false"
        }
)
class PptGenerationMcpServerIntegrationTest {

    @Autowired
    private ObjectMapper objectMapper;

    @LocalServerPort
    private int port;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    @Test
    void shouldListAllToolsAndCompletePptHappyPath() throws Exception {
        String token = login();
        String projectId = createProject(token);

        try (McpHarness harness = startClient(true, token, null)) {
            assertToolList(harness.client());

            GenerationToolModels.CreateGenerationJobResult created = callTool(
                    harness.client(),
                    "create_ppt_generation_job",
                    Map.of(
                            "projectId", projectId,
                            "title", "MCP 课件",
                            "subject", "语文",
                            "grade", "七年级",
                            "lessonTitle", "静夜思"
                    ),
                    GenerationToolModels.CreateGenerationJobResult.class
            );
            assertThat(created.generationJobId()).startsWith("gj_");
            assertThat(created.status()).isEqualTo("PENDING");

            GenerationToolModels.UploadSourceResult uploaded = callTool(
                    harness.client(),
                    "upload_ppt_deck_source",
                    Map.of(
                            "generationJobId", created.generationJobId(),
                            "deckJson", """
                                    {"deckTitle":"静夜思","slides":[
                                      {"index":1,"layout":"cover","title":"静夜思"},
                                      {"index":2,"layout":"content","title":"课堂流程","slots":{"body":"导入、朗读、赏析"}}]}
                                    """
                    ),
                    GenerationToolModels.UploadSourceResult.class
            );
            assertThat(uploaded.generationSourceId()).startsWith("gsrc_");
            assertThat(uploaded.status()).isEqualTo("UPLOADED");

            GenerationToolModels.GenerationJobStatusResult status = waitUntilFinished(
                    harness.client(),
                    "get_generation_job_status",
                    created.generationJobId()
            );
            assertThat(status.status()).isEqualTo("SUCCEEDED");

            GenerationToolModels.ArtifactsResult artifacts = callTool(
                    harness.client(),
                    "get_ppt_artifacts",
                    Map.of("generationJobId", created.generationJobId()),
                    GenerationToolModels.ArtifactsResult.class
            );
            assertThat(artifacts.total()).isGreaterThanOrEqualTo(1);
            assertThat(artifacts.items()).isNotEmpty();

            GenerationToolModels.ArtifactItem firstArtifact = artifacts.items().get(0);
            GenerationToolModels.DownloadUrlResult download = callTool(
                    harness.client(),
                    "get_ppt_download_url",
                    Map.of("artifactId", firstArtifact.artifactId()),
                    GenerationToolModels.DownloadUrlResult.class
            );
            assertThat(download.url()).isNotBlank();
            assertThat(download.provider()).isNotBlank();

            assertThat(harness.stderrText()).doesNotContain("No tool callbacks found");
        }
    }

    @Test
    void shouldReturnReadableErrorsForValidationAndAuthFailures() throws Exception {
        String token = login();
        String projectId = createProject(token);

        try (McpHarness harness = startClient(true, token, 64)) {
            GenerationToolModels.CreateGenerationJobResult pptJob = callTool(
                    harness.client(),
                    "create_ppt_generation_job",
                    Map.of(
                            "projectId", projectId,
                            "title", "错误用例课件"
                    ),
                    GenerationToolModels.CreateGenerationJobResult.class
            );

            String blankDeckError = callToolExpectError(
                    harness.client(),
                    "upload_ppt_deck_source",
                    Map.of(
                            "generationJobId", pptJob.generationJobId(),
                            "deckJson", "   "
                    )
            );
            assertThat(blankDeckError).contains("deckJson 不能为空");

            String oversizedDeckError = callToolExpectError(
                    harness.client(),
                    "upload_ppt_deck_source",
                    Map.of(
                            "generationJobId", pptJob.generationJobId(),
                            "deckJson", "{\"deckTitle\":\"" + "a".repeat(80) + "\",\"slides\":[]}"
                    )
            );
            assertThat(oversizedDeckError).contains("deckJson 超出限制");

            String notFoundError = callToolExpectError(
                    harness.client(),
                    "get_generation_job_status",
                    Map.of("generationJobId", "gj_missing")
            );
            assertThat(notFoundError).contains("生成任务不存在");
        }

        try (McpHarness harness = startClient(false, null, null)) {
            String authError = callToolExpectError(
                    harness.client(),
                    "create_ppt_generation_job",
                    Map.of(
                            "projectId", projectId,
                            "title", "无 Token 课件"
                    )
            );
            assertThat(authError).contains("Bearer Token");
            assertThat(authError).contains("401");
        }
    }

    private void assertToolList(McpSyncClient client) {
        List<String> toolNames = client.listTools().tools().stream()
                .map(McpSchema.Tool::name)
                .toList();
        assertThat(toolNames).containsExactlyInAnyOrder(
                "create_ppt_generation_job",
                "upload_ppt_deck_source",
                "get_generation_job_status",
                "get_ppt_artifacts",
                "get_ppt_download_url"
        );
    }

    private McpHarness startClient(boolean bearerEnabled, String token, Integer maxSourceBytesOverride) {
        String javaCommand = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classPath = resolveTestClasspath();
        ServerParameters.Builder builder = ServerParameters.builder(javaCommand)
                .args(List.of(
                        "-cp",
                        classPath,
                        "com.teachingagent.mcp.ppt.PptGenerationMcpServerApplication",
                        "--app.mcp.ppt.backend-base-url=" + backendBaseUrl(),
                        "--app.mcp.ppt.auth.bearer-enabled=" + bearerEnabled,
                        "--logging.level.root=WARN"
                ));
        if (token != null) {
            builder.arg("--app.mcp.ppt.auth.bearer-token=" + token);
        }
        if (maxSourceBytesOverride != null) {
            builder.arg("--app.mcp.ppt.max-source-bytes=" + maxSourceBytesOverride);
        }

        StringBuilder stderr = new StringBuilder();
        StdioClientTransport transport = new StdioClientTransport(builder.build(), objectMapper.copy());
        transport.setStdErrorHandler(line -> stderr.append(line).append('\n'));

        McpSyncClient client = McpClient.sync(transport)
                .clientInfo(new McpSchema.Implementation("teaching-agent-test-client", "0.1.0"))
                .initializationTimeout(Duration.ofSeconds(20))
                .requestTimeout(Duration.ofSeconds(20))
                .build();
        try {
            client.initialize();
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Failed to initialize MCP stdio client. classPathSource=" + classPathSource()
                            + "\nchild stderr:\n" + stderr,
                    ex
            );
        }
        return new McpHarness(client, stderr);
    }

    private GenerationToolModels.GenerationJobStatusResult waitUntilFinished(McpSyncClient client,
                                                                             String statusToolName,
                                                                             String generationJobId) throws Exception {
        long deadline = System.currentTimeMillis() + Duration.ofSeconds(8).toMillis();
        while (System.currentTimeMillis() < deadline) {
            GenerationToolModels.GenerationJobStatusResult status = callTool(
                    client,
                    statusToolName,
                    Map.of("generationJobId", generationJobId),
                    GenerationToolModels.GenerationJobStatusResult.class
            );
            if (List.of("SUCCEEDED", "FAILED", "CANCELED").contains(status.status())) {
                return status;
            }
            Thread.sleep(100);
        }
        fail("generation job timeout");
        return null;
    }

    private <T> T callTool(McpSyncClient client, String toolName, Map<String, Object> arguments, Class<T> responseType) throws Exception {
        McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(toolName, arguments));
        assertThat(result.isError()).as("tool call should succeed: " + toolName).isFalse();
        return objectMapper.readValue(readTextContent(result), responseType);
    }

    private String callToolExpectError(McpSyncClient client, String toolName, Map<String, Object> arguments) {
        try {
            McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(toolName, arguments));
            if (Boolean.TRUE.equals(result.isError())) {
                return readTextContent(result);
            }
            fail("Expected tool call to fail: " + toolName);
            return null;
        } catch (Exception ex) {
            return ex.getMessage();
        }
    }

    private String readTextContent(McpSchema.CallToolResult result) {
        return result.content().stream()
                .filter(McpSchema.TextContent.class::isInstance)
                .map(McpSchema.TextContent.class::cast)
                .map(McpSchema.TextContent::text)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Tool result does not contain text content: " + result));
    }

    private String login() throws Exception {
        JsonNode body = postJson(
                "/sessions",
                Map.of(
                        "username", "teacher01",
                        "password", "123456"
                ),
                null
        );
        return body.path("data").path("accessToken").asText();
    }

    private String createProject(String token) throws Exception {
        JsonNode body = postJson(
                "/projects",
                Map.of(
                        "name", "MCP 项目-" + System.nanoTime(),
                        "subject", "语文"
                ),
                token
        );
        return body.path("data").path("id").asText();
    }

    private JsonNode postJson(String path, Map<String, Object> payload, String token) throws Exception {
        RestClient.RequestBodySpec spec = backendRestClient().post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload);
        if (token != null) {
            spec = spec.header("Authorization", "Bearer " + token);
        }
        String response = spec.retrieve().body(String.class);
        return objectMapper.readTree(response);
    }

    private RestClient backendRestClient() {
        return RestClient.builder()
                .baseUrl(backendBaseUrl())
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    private String backendBaseUrl() {
        return "http://127.0.0.1:" + port + (contextPath == null ? "" : contextPath);
    }

    private String resolveTestClasspath() {
        String[] candidates = {
                System.getProperty("surefire.test.class.path"),
                System.getProperty("surefire.real.class.path"),
                System.getProperty("java.class.path")
        };
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate;
            }
        }
        throw new IllegalStateException("No usable classpath found for child MCP process");
    }

    private String classPathSource() {
        if (System.getProperty("surefire.test.class.path") != null && !System.getProperty("surefire.test.class.path").isBlank()) {
            return "surefire.test.class.path";
        }
        if (System.getProperty("surefire.real.class.path") != null && !System.getProperty("surefire.real.class.path").isBlank()) {
            return "surefire.real.class.path";
        }
        return "java.class.path";
    }

    private record McpHarness(McpSyncClient client, StringBuilder stderr) implements AutoCloseable {

        @Override
        public void close() {
            client.closeGracefully();
            client.close();
        }

        private String stderrText() {
            return stderr.toString();
        }
    }
}
