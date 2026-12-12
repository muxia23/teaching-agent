package com.teachingagent.generation.pipeline.quality;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.provider.OpenAiCompatibleAiGenerationProvider;
import com.teachingagent.generation.pipeline.prompt.PromptTemplateLoader;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiRefinementEditorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final OpenAiCompatibleAiGenerationProvider provider = mock(OpenAiCompatibleAiGenerationProvider.class);
    private final PromptTemplateLoader promptLoader = mock(PromptTemplateLoader.class);

    private final AiRefinementEditor editor = new AiRefinementEditor(provider, promptLoader, objectMapper);

    @Test
    void shouldExtractJsonFromMarkdownCodeBlock() {
        when(provider.rawChatCompletion(eq("refinement"), any(), any())).thenReturn("""
                ```json
                {"gameType":"SINGLE_CHOICE"}
                ```
                """);

        String result = editor.refine("game-spec-json", "{}", new QualityReport(false, 0, "bad", List.of("missing gameType")));

        assertThat(result).isEqualTo("{\"gameType\":\"SINGLE_CHOICE\"}");
    }

    @Test
    void shouldExtractJsonFromPlainText() {
        when(provider.rawChatCompletion(eq("refinement"), any(), any())).thenReturn("""
                Some explanation before
                {"gameType":"SINGLE_CHOICE","title":"test"}
                Some explanation after
                """);

        String result = editor.refine("game-spec-json", "{}", new QualityReport(false, 0, "bad", List.of("missing gameType")));

        assertThat(result).isEqualTo("{\"gameType\":\"SINGLE_CHOICE\",\"title\":\"test\"}");
    }

    @Test
    void shouldPassContextHintsToPromptLoader() {
        when(promptLoader.load("refiner-system-instruction")).thenReturn("system");
        when(promptLoader.render(eq("refiner-prompt"), any())).thenReturn("rendered prompt");
        when(provider.rawChatCompletion(eq("refinement"), eq("system"), eq("rendered prompt"))).thenReturn("fixed");

        Map<String, String> hints = Map.of("学科", "语文", "年级", "七年级");
        String result = editor.refine("slide-outline-json", "<html></html>", new QualityReport(false, 0, "bad", List.of("issue")), hints);

        assertThat(result).isEqualTo("fixed");
    }

    @Test
    void shouldUseFallbackWhenPromptLoaderReturnsBlank() {
        when(promptLoader.load("refiner-system-instruction")).thenReturn("");
        when(promptLoader.render(eq("refiner-prompt"), any())).thenReturn("");
        when(provider.rawChatCompletion(eq("refinement"), any(), any())).thenReturn("fixed");

        String result = editor.refine("courseware-markdown", "# bad", new QualityReport(false, 0, "bad", List.of("issue")));

        assertThat(result).isEqualTo("fixed");
    }

    @Test
    void shouldReturnContentAsIsForNonJsonType() {
        when(provider.rawChatCompletion(eq("refinement"), any(), any())).thenReturn("<html><body>fixed</body></html>");

        String result = editor.refine("slide-outline-json", "<html></html>", new QualityReport(false, 0, "bad", List.of("issue")));

        assertThat(result).isEqualTo("<html><body>fixed</body></html>");
    }
}
