package com.teachingagent.generation.pipeline.prompt;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PromptTemplateLoaderTest {

    private final PromptTemplateLoader loader = new PromptTemplateLoader();

    @Test
    void shouldLoadExistingPrompt() {
        String content = loader.load("json-only-instruction");
        assertThat(content).contains("你必须只返回一个 JSON 对象");
    }

    @Test
    void shouldRenderWithVariables() {
        String rendered = loader.render("json-repair-prompt", Map.of("rawOutput", "{broken"));
        assertThat(rendered).contains("原始输出：").contains("{broken");
    }

    @Test
    void shouldThrowWhenPromptNotFound() {
        assertThatThrownBy(() -> loader.load("non-existent-prompt"))
                .isInstanceOf(com.teachingagent.common.exception.AppException.class)
                .hasMessageContaining("Prompt template not found");
    }
}
