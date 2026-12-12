package com.teachingagent.ai.patch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.provider.OpenAiCompatibleAiGenerationProvider;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.pipeline.prompt.PromptTemplateLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Asks the operations model (the SFT-adapted Qwen3-32B in the report) for a {@code Patch.v1} that
 * changes only the elements a teacher's request may touch. The patch is checked and applied by the
 * caller; this class only writes it. Uses {@code app.ai.*} with {@code app.ai.operations-model}, falling
 * back to {@code app.ai.model}.
 */
@Component
public class SlidePatchWriter {

    private static final Logger log = LoggerFactory.getLogger(SlidePatchWriter.class);
    private static final String SYSTEM = "You edit lecture slides by returning Patch.v1 JSON objects. Reply with JSON only.";

    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int timeoutMs;
    private final int connectTimeoutMs;
    private final int maxTokens;
    private final double temperature;
    private final ObjectMapper json;
    private final PromptTemplateLoader prompts;
    private final Map<Double, OpenAiCompatibleAiGenerationProvider> clients = new ConcurrentHashMap<>();

    SlidePatchWriter(@Value("${app.ai.base-url:}") String baseUrl,
                     @Value("${app.ai.api-key:}") String apiKey,
                     @Value("${app.ai.model:}") String model,
                     @Value("${app.ai.operations-model:}") String operationsModel,
                     @Value("${app.ai.timeout-ms:90000}") int timeoutMs,
                     @Value("${app.ai.connect-timeout-ms:10000}") int connectTimeoutMs,
                     @Value("${app.ai.max-tokens:8192}") int maxTokens,
                     @Value("${app.ai.temperature:0.0}") double temperature,
                     ObjectMapper json, PromptTemplateLoader prompts) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = operationsModel == null || operationsModel.isBlank() ? model : operationsModel;
        this.timeoutMs = timeoutMs;
        this.connectTimeoutMs = connectTimeoutMs;
        this.maxTokens = maxTokens;
        this.temperature = temperature;
        this.json = json;
        this.prompts = prompts;
    }

    /** Whether a model is configured; without one, part edits fall back to rewriting the slide. */
    public boolean enabled() {
        return !baseUrl.isBlank() && !apiKey.isBlank() && model != null && !model.isBlank();
    }

    /** What the model sees: the slide's elements with values and hashes, and what it may change. */
    public record Input(String instruction, JsonNode preferences, String slideId, String layout,
                        Map<String, JsonNode> elements, Map<String, String> hashes, List<String> allowed,
                        List<String> locked, int version) {}

    /** The model's patch for {@code input}; {@code sampling} null uses the configured temperature. */
    public JsonNode write(Input input, Double sampling) {
        if (!enabled()) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "No AI model is configured for slide edits.");
        }
        StringBuilder elements = new StringBuilder();
        input.elements().forEach((id, value) -> elements.append("- ").append(id).append(" (hash ")
                .append(input.hashes().get(id)).append("): ").append(value.toString()).append('\n'));
        String preferences = input.preferences() == null || input.preferences().isEmpty() ? "(none)" : input.preferences()
                .findValuesAsText("statement").stream().map(text -> "- " + text).collect(Collectors.joining("\n"));
        String prompt = prompts.render("slide-patch-prompt", Map.of(
                "instruction", input.instruction(),
                "preferences", preferences.isBlank() ? "(none)" : preferences,
                "layout", input.layout(),
                "elements", elements.toString().strip(),
                "allowed", String.join(", ", input.allowed()),
                "locked", input.locked().isEmpty() ? "(none)" : String.join(", ", input.locked()),
                "version", String.valueOf(input.version()),
                "slideId", input.slideId()));
        String reply = client(sampling == null ? temperature : sampling).rawChatCompletion("slide-patch", SYSTEM, prompt);
        JsonNode patch = parse(reply);
        if (patch == null) {
            log.warn("Slide patch reply had no JSON object: {}", reply == null ? null
                    : reply.substring(0, Math.min(200, reply.length())));
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "The AI did not return a usable edit. Try again.");
        }
        return patch;
    }

    private OpenAiCompatibleAiGenerationProvider client(double sampling) {
        return clients.computeIfAbsent(sampling, t -> new OpenAiCompatibleAiGenerationProvider(baseUrl, apiKey, model,
                timeoutMs, connectTimeoutMs, timeoutMs, t, maxTokens, json, prompts));
    }

    /** The first JSON object in the reply, or null. */
    private JsonNode parse(String reply) {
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
            return node.isObject() ? node : null;
        } catch (Exception ex) {
            return null;
        }
    }
}
