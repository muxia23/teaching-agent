package com.teachingagent.ai;

import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.ai.provider.MockAiGenerationProvider;
import com.teachingagent.ai.provider.RemoteAiGenerationProvider;
import com.teachingagent.infra.adapter.FfmpegAdapter;
import com.teachingagent.infra.adapter.FunAsrAdapter;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.health.CommandProbeService;
import com.teachingagent.infra.health.SystemCapabilitiesService;
import com.teachingagent.infra.health.SystemDiagnosticsService;
import com.teachingagent.ai.support.TestAiHttpServer;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class SystemDiagnosticsAiTest {

    @Test
    void shouldReportMockAiStatus() {
        SystemDiagnosticsService service = diagnostics(
                new AiProviderRouter(new MockAiGenerationProvider(new com.fasterxml.jackson.databind.ObjectMapper())),
                "mock",
                "",
                ""
        );

        var diagnostics = service.ai();

        assertThat(diagnostics.status()).isEqualTo("MOCK");
        assertThat(diagnostics.ready()).isTrue();
    }

    @Test
    void shouldReportMissingConfigurationForRemoteAi() {
        SystemDiagnosticsService service = diagnostics(
                new AiProviderRouter(new RemoteAiGenerationProvider("", "", 3000, 1000, 2000, new com.fasterxml.jackson.databind.ObjectMapper())),
                "remote",
                "",
                ""
        );

        var diagnostics = service.ai();

        assertThat(diagnostics.status()).isEqualTo("MISSING_CONFIGURATION");
        assertThat(diagnostics.configured()).isFalse();
    }

    @Test
    void shouldReportReadyWhenRemoteHealthResponds() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stubJson("/health", 200, "{\"status\":\"ok\"}");
            SystemDiagnosticsService service = diagnostics(
                    new AiProviderRouter(new RemoteAiGenerationProvider(
                            server.baseUrl(),
                            "test-ai-key",
                            3000,
                            1000,
                            2000,
                            new com.fasterxml.jackson.databind.ObjectMapper()
                    )),
                    "remote",
                    server.baseUrl(),
                    "test-ai-key"
            );

            var diagnostics = service.ai();

            assertThat(diagnostics.status()).isEqualTo("READY");
            assertThat(diagnostics.healthEndpoint()).isEqualTo(server.baseUrl() + "/health");
            assertThat(diagnostics.ready()).isTrue();
        }
    }

    private SystemDiagnosticsService diagnostics(AiProviderRouter aiProviderRouter,
                                                 String aiProvider,
                                                 String aiBaseUrl,
                                                 String aiApiKey) {
        SystemCapabilitiesService capabilitiesService = new SystemCapabilitiesService(
                new MockEnvironment().withProperty("spring.profiles.active", "test"),
                new com.teachingagent.generation.renderer.pptmaster.PptMasterClient(
                        "http://localhost:1", "", 1000, 1000, 10, 100, "stub", new com.fasterxml.jackson.databind.ObjectMapper()),
                "stub",
                "stub",
                "stub",
                "stub",
                "stub",
                aiProvider,
                "stub",
                "memory"
        );
        ObjectStorageAdapter objectStorageAdapter = Mockito.mock(ObjectStorageAdapter.class);
        Mockito.when(objectStorageAdapter.provider()).thenReturn("stub");
        Mockito.when(objectStorageAdapter.isHealthy()).thenReturn(true);
        @SuppressWarnings("unchecked")
        ObjectProvider<FfmpegAdapter> ffmpegProvider = Mockito.mock(ObjectProvider.class);
        Mockito.when(ffmpegProvider.getIfAvailable()).thenReturn(null);
        FunAsrAdapter funAsrAdapter = Mockito.mock(FunAsrAdapter.class);
        Mockito.when(funAsrAdapter.provider()).thenReturn("stub");
        return new SystemDiagnosticsService(
                capabilitiesService,
                new CommandProbeService(),
                aiProviderRouter,
                objectStorageAdapter,
                ffmpegProvider,
                funAsrAdapter,
                "stub",
                "",
                "",
                "",
                "",
                "",
                "stub",
                aiProvider,
                "ffmpeg",
                aiBaseUrl,
                aiApiKey,
                3000,
                1000,
                2000,
                "stub",
                "",
                "",
                false,
                "stub",
                "",
                ""
        );
    }
}
