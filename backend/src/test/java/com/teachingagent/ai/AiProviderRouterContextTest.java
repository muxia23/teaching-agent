package com.teachingagent.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.ai.provider.MockAiGenerationProvider;
import com.teachingagent.ai.provider.OpenAiCompatibleAiGenerationProvider;
import com.teachingagent.ai.provider.RemoteAiGenerationProvider;
import com.teachingagent.generation.pipeline.prompt.PromptTemplateLoader;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class AiProviderRouterContextTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfig.class);

    @Test
    void shouldUseMockProviderByDefault() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(AiProviderRouter.class);
            assertThat(context).hasSingleBean(MockAiGenerationProvider.class);
            assertThat(context).doesNotHaveBean(RemoteAiGenerationProvider.class);
            assertThat(context.getBean(AiProviderRouter.class).provider()).isEqualTo("mock");
        });
    }

    @Test
    void shouldSwitchToRemoteProviderWhenConfigured() {
        contextRunner.withPropertyValues(
                        "app.providers.ai=remote",
                        "app.ai.base-url=https://ai.example.com",
                        "app.ai.api-key=test-key"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(AiProviderRouter.class);
                    assertThat(context).hasSingleBean(RemoteAiGenerationProvider.class);
                    assertThat(context).doesNotHaveBean(MockAiGenerationProvider.class);
                    assertThat(context.getBean(AiProviderRouter.class).provider()).isEqualTo("remote");
                });
    }

    @Test
    void shouldSwitchToOpenAiCompatibleProviderWhenConfigured() {
        contextRunner.withPropertyValues(
                        "app.providers.ai=openai-compatible",
                        "app.ai.base-url=https://api.minimaxi.com/v1",
                        "app.ai.api-key=test-key",
                        "app.ai.model=MiniMax-M2.5"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(AiProviderRouter.class);
                    assertThat(context).hasSingleBean(OpenAiCompatibleAiGenerationProvider.class);
                    assertThat(context).doesNotHaveBean(MockAiGenerationProvider.class);
                    assertThat(context).doesNotHaveBean(RemoteAiGenerationProvider.class);
                    assertThat(context.getBean(AiProviderRouter.class).provider()).isEqualTo("openai-compatible");
                });
    }

    @Configuration(proxyBeanMethods = false)
    @Import({MockAiGenerationProvider.class, RemoteAiGenerationProvider.class, OpenAiCompatibleAiGenerationProvider.class, AiProviderRouter.class, PromptTemplateLoader.class})
    static class TestConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
