package com.teachingagent.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.TeachingAgentApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.client.RestClient;

import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP uploads: MockMvc does not apply the servlet upload size limit. */
@SpringBootTest(
        classes = TeachingAgentApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.ai.mcp.server.enabled=false",
                "spring.ai.mcp.client.enabled=false"
        }
)
class UploadSizeLimitIntegrationTest {

    private static final int MB = 1024 * 1024;

    @Autowired
    private ObjectMapper objectMapper;

    @LocalServerPort
    private int port;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    @Test
    void courseImportOverOneMegabyteReachesTheApplication() throws Exception {
        JsonNode body = importCourse(login(), "outline.txt", 2 * MB);

        assertThat(body.path("status").asInt()).as(body.toString()).isEqualTo(413);
        assertThat(body.path("message").asText()).contains("40,000 characters");
    }

    @Test
    void courseImportOverTwentyMegabytesIsRejectedWithItsLimit() throws Exception {
        JsonNode body = importCourse(login(), "outline.txt", 21 * MB);

        assertThat(body.path("status").asInt()).as(body.toString()).isEqualTo(413);
        assertThat(body.path("message").asText()).isEqualTo("Choose a file up to 20 MB.");
    }

    private JsonNode importCourse(String token, String filename, int size) throws Exception {
        byte[] content = new byte[size];
        Arrays.fill(content, (byte) 'x');
        MultipartBodyBuilder parts = new MultipartBodyBuilder();
        parts.part("name", "Upload size check");
        parts.part("semester", "Spring 2027");
        parts.part("file", new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return filename;
            }
        }).contentType(MediaType.TEXT_PLAIN);
        String raw = client().post()
                .uri("/courses")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(parts.build())
                .exchange((request, response) -> new String(response.getBody().readAllBytes()));
        return objectMapper.readTree(raw);
    }

    private String login() throws Exception {
        String raw = client().post()
                .uri("/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", "teacher01", "password", "123456"))
                .retrieve()
                .body(String.class);
        return objectMapper.readTree(raw).path("data").path("accessToken").asText();
    }

    private RestClient client() {
        return RestClient.builder().baseUrl("http://localhost:" + port + contextPath).build();
    }
}
