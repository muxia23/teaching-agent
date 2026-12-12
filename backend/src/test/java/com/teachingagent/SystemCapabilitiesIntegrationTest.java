package com.teachingagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SystemCapabilitiesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldExposeCapabilitiesForDemoAndPptDiagnostics() throws Exception {
        mockMvc.perform(get("/system/capabilities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.providers.objectStorage").value("stub"))
                .andExpect(jsonPath("$.data.providers.ai").value("openai-compatible"))
                .andExpect(jsonPath("$.data.providers.sessionStore").value("memory"))
                .andExpect(jsonPath("$.data.ppt.status").isString())
                .andExpect(jsonPath("$.data.ppt.runningInStubMode").value(true))
                .andExpect(jsonPath("$.data.ppt.recommendation").isString());

        mockMvc.perform(get("/system/diagnostics/object-storage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("STUB"))
                .andExpect(jsonPath("$.data.provider").value("mock"))
                .andExpect(jsonPath("$.data.officePreviewReady").value(false));

        mockMvc.perform(get("/system/diagnostics/media"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").isString())
                .andExpect(jsonPath("$.data.ffmpeg.command").isString())
                .andExpect(jsonPath("$.data.recommendation").isString());

        mockMvc.perform(get("/system/diagnostics/ai"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("MOCK"))
                .andExpect(jsonPath("$.data.provider").value("mock"));

        mockMvc.perform(get("/system/diagnostics/ppt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").isString())
                .andExpect(jsonPath("$.data.runningInStubMode").value(true));
    }

    @Test
    void shouldAllowAnonymousAccessToHealthAndDiagnosticsUnderApiContextPath() throws Exception {
        mockMvc.perform(get("/api/v1/health").contextPath("/api/v1"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/capabilities").contextPath("/api/v1"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/diagnostics/object-storage").contextPath("/api/v1"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/diagnostics/ppt").contextPath("/api/v1"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/diagnostics/media").contextPath("/api/v1"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/diagnostics/ai").contextPath("/api/v1"))
                .andExpect(status().isOk());
    }

    @Test
    void shouldAllowAuthenticatedAccessToHealthAndDiagnosticsToo() throws Exception {
        String accessToken = loginAndGetAccessToken();

        mockMvc.perform(get("/api/v1/health")
                        .contextPath("/api/v1")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/capabilities")
                        .contextPath("/api/v1")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/diagnostics/object-storage")
                        .contextPath("/api/v1")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/diagnostics/ppt")
                        .contextPath("/api/v1")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/diagnostics/media")
                        .contextPath("/api/v1")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/diagnostics/ai")
                        .contextPath("/api/v1")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
    }

    private String loginAndGetAccessToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"teacher01\",\"password\":\"123456\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
    }
}
