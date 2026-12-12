package com.teachingagent.preference;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.provider.OpenAiCompatibleAiGenerationProvider;
import com.teachingagent.generation.pipeline.prompt.PromptTemplateLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Asks a small OpenAI-compatible model (DeepSeek flash class) to judge a signal. It has its own
 * settings ({@code app.memory-ai.*}), which default to the main model's.
 */
@Component
class ModelPreferenceJudge implements PreferenceJudge {

    private static final Logger log = LoggerFactory.getLogger(ModelPreferenceJudge.class);
    private static final String SYSTEM = "You classify teacher feedback for a slide generator. Reply with JSON only.";

    private final OpenAiCompatibleAiGenerationProvider model;
    private final PromptTemplateLoader prompts;
    private final ObjectMapper json;

    ModelPreferenceJudge(@Value("${app.memory-ai.enabled:true}") boolean enabled,
                         @Value("${app.memory-ai.base-url:}") String baseUrl,
                         @Value("${app.memory-ai.api-key:}") String apiKey,
                         @Value("${app.memory-ai.model:}") String modelName,
                         @Value("${app.memory-ai.timeout-ms:20000}") int timeoutMs,
                         ObjectMapper json, PromptTemplateLoader prompts) {
        this.json = json;
        this.prompts = prompts;
        boolean configured = enabled && !baseUrl.isBlank() && !apiKey.isBlank() && !modelName.isBlank();
        this.model = configured ? new OpenAiCompatibleAiGenerationProvider(baseUrl, apiKey, modelName, timeoutMs,
                Math.min(5000, timeoutMs), timeoutMs, 0.0, 600, json, prompts) : null;
        log.info("Preference memory judge {}", configured ? "uses model " + modelName : "is off");
    }

    @Override
    public Verdict judge(String source, String text, List<Known> known) {
        if (model == null) {
            return null;
        }
        String knownText = known.isEmpty() ? "(nothing yet)" : known.stream()
                .map(item -> "- " + item.id() + " [" + item.scope() + "]: " + item.statement())
                .collect(Collectors.joining("\n"));
        String prompt = prompts.render("preference-judge-prompt",
                Map.of("source", source, "text", text, "known", knownText));
        try {
            return parse(json, model.rawChatCompletion("preference-judge", SYSTEM, prompt));
        } catch (RuntimeException ex) {
            log.warn("Preference judge failed: {}", ex.getMessage());
            return null;
        }
    }

    /** Reads the first JSON object in the reply; null when there is none. */
    static Verdict parse(ObjectMapper json, String reply) {
        if (reply == null) {
            return null;
        }
        int start = reply.indexOf('{');
        int end = reply.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode node = json.readTree(reply.substring(start, end + 1));
            return new Verdict(node.path("isPreference").asBoolean(false), node.path("lasting").asBoolean(false),
                    text(node, "confidence"), text(node, "category"), text(node, "statement"),
                    text(node, "relation"), text(node, "relatedId"));
        } catch (Exception ex) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() && !"null".equals(value.asText()) ? value.asText().trim() : null;
    }
}
