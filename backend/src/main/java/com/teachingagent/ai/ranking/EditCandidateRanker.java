package com.teachingagent.ai.ranking;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.provider.OpenAiCompatibleAiGenerationProvider;
import com.teachingagent.generation.pipeline.prompt.PromptTemplateLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Picks the best of several candidates for a teacher's one-slide edit with the ranking model
 * (Qwen3-4B in the report). Each candidate gets its own score against the request and the teacher's
 * saved preferences.
 *
 * <p>With {@code app.ranking-ai.reward-url} set, the scores come from the trained reward head
 * ({@code ai-service/scripts/serve_reward.py}); they are shown to the teacher as 0–100 through a
 * logistic of the raw scalar. When that service fails, or is not set, a chat model scores each candidate
 * with a prompt ({@code app.ranking-ai.model}). With neither, nothing is scored, a direct rewrite keeps
 * a single candidate as before, and the first version is recommended.
 */
@Component
public class EditCandidateRanker {

    private static final Logger log = LoggerFactory.getLogger(EditCandidateRanker.class);
    private static final String SYSTEM = "You score candidate slide edits for a teacher. Reply with JSON only.";

    private final OpenAiCompatibleAiGenerationProvider model;
    private final PromptTemplateLoader prompts;
    private final ObjectMapper json;
    private final RewardModelClient reward;
    private final int candidates;
    private final double candidateTemperature;

    EditCandidateRanker(@Value("${app.ranking-ai.enabled:true}") boolean enabled,
                        @Value("${app.ranking-ai.base-url:}") String baseUrl,
                        @Value("${app.ranking-ai.api-key:}") String apiKey,
                        @Value("${app.ranking-ai.model:}") String modelName,
                        @Value("${app.ranking-ai.timeout-ms:30000}") int timeoutMs,
                        @Value("${app.ranking-ai.candidates:3}") int candidates,
                        @Value("${app.ranking-ai.candidate-temperature:0.7}") double candidateTemperature,
                        @Value("${app.ranking-ai.reward-url:}") String rewardUrl,
                        @Value("${app.ranking-ai.reward-token:}") String rewardToken,
                        @Value("${app.ranking-ai.reward-timeout-ms:60000}") int rewardTimeoutMs,
                        ObjectMapper json, PromptTemplateLoader prompts) {
        this.json = json;
        this.prompts = prompts;
        boolean configured = enabled && !baseUrl.isBlank() && !apiKey.isBlank() && !modelName.isBlank();
        this.model = configured ? new OpenAiCompatibleAiGenerationProvider(baseUrl, apiKey, modelName, timeoutMs,
                Math.min(5000, timeoutMs), timeoutMs, 0.0, 2000, json, prompts) : null;
        this.reward = enabled && !rewardUrl.isBlank() ? new RewardModelClient(rewardUrl, rewardToken, rewardTimeoutMs, json) : null;
        this.candidates = Math.max(1, Math.min(candidates, 5));
        this.candidateTemperature = candidateTemperature;
        log.info("Edit candidate ranking {}{}", reward != null ? "uses the reward model at " + rewardUrl + ", " : "",
                configured ? "prompt scoring with " + modelName + ", " + this.candidates + " candidates"
                        : reward != null ? this.candidates + " candidates" : "is off");
    }

    /** Whether a reward model or a ranking model is configured. */
    public boolean enabled() {
        return reward != null || model != null;
    }

    /** How many versions the teacher is offered for an Ask AI request. */
    public int candidates() {
        return candidates;
    }

    /** Sampling temperature of candidate {@code i}: the first uses the configured one, the others vary. */
    public Double temperature(int i) {
        return i == 0 ? null : candidateTemperature;
    }

    /**
     * Index of the best candidate. The first one wins ties and is kept when scoring fails, so ranking
     * never gives a worse result than writing one candidate.
     */
    public Choice choose(String instruction, JsonNode preferences, JsonNode before, List<JsonNode> options) {
        return choose("", instruction, preferences, before, options);
    }

    /** As {@link #choose(String, JsonNode, JsonNode, List)}, with the lesson topic for the reward model. */
    public Choice choose(String topic, String instruction, JsonNode preferences, JsonNode before, List<JsonNode> options) {
        if (!enabled() || options.size() < 2) {
            return new Choice(0, List.of());
        }
        if (reward != null) {
            try {
                List<String> statements = preferences == null ? List.of() : preferences.findValuesAsText("statement");
                List<Double> raw = reward.score(topic, instruction, statements, before, options);
                int best = 0;
                for (int i = 1; i < raw.size(); i++) {
                    if (raw.get(i) > raw.get(best)) {
                        best = i;
                    }
                }
                List<Integer> shown = raw.stream().map(value -> (int) Math.round(100 / (1 + Math.exp(-value)))).toList();
                log.info("Edit candidates scored by the reward model {} -> picked {}", raw, best + 1);
                return new Choice(best, shown);
            } catch (RuntimeException ex) {
                log.warn("Reward model scoring failed{}: {}", model != null ? ", using prompt scoring" : "", ex.getMessage());
                if (model == null) {
                    return new Choice(0, List.of());
                }
            }
        }
        String preferenceText = preferences == null || preferences.isEmpty() ? "(none)" : preferences
                .findValuesAsText("statement").stream().map(text -> "- " + text).collect(Collectors.joining("\n"));
        List<CompletableFuture<Integer>> futures = new ArrayList<>();
        for (JsonNode option : options) {
            String prompt = prompts.render("edit-candidate-score-prompt", Map.of(
                    "instruction", instruction, "preferences", preferenceText,
                    "before", before == null ? "(a new slide)" : compact(before), "candidate", compact(option)));
            futures.add(CompletableFuture.supplyAsync(() -> score(prompt)));
        }
        List<Integer> scores = futures.stream().map(CompletableFuture::join).toList();
        int best = 0;
        for (int i = 1; i < scores.size(); i++) {
            if (scores.get(i) != null && (scores.get(best) == null || scores.get(i) > scores.get(best))) {
                best = i;
            }
        }
        log.info("Edit candidates scored {} -> picked {}", scores, best + 1);
        return new Choice(best, scores);
    }

    public record Choice(int index, List<Integer> scores) {}

    private Integer score(String prompt) {
        try {
            return parse(json, model.rawChatCompletion("edit-candidate-score", SYSTEM, prompt));
        } catch (RuntimeException ex) {
            log.warn("Edit candidate scoring failed: {}", ex.getMessage());
            return null;
        }
    }

    /** The score in the first JSON object of the reply, clamped to 0–100; null when there is none. */
    static Integer parse(ObjectMapper json, String reply) {
        if (reply == null) {
            return null;
        }
        int start = reply.indexOf('{');
        int end = reply.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode score = json.readTree(reply.substring(start, end + 1)).path("score");
            return score.isNumber() ? Math.max(0, Math.min(100, score.asInt())) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    /** The slide's teaching content (title, slots, notes) without layout bookkeeping. */
    private String compact(JsonNode slide) {
        Map<String, Object> content = new java.util.LinkedHashMap<>();
        content.put("title", slide.path("title").asText(""));
        content.put("slots", slide.path("slots"));
        content.put("notes", slide.path("notes").asText(""));
        try {
            return json.writeValueAsString(content);
        } catch (Exception ex) {
            return slide.toString();
        }
    }
}
